package com.darkwisp.app.repo

import android.content.Context
import android.content.SharedPreferences
import com.darkwisp.app.nostr.Blossom
import com.darkwisp.app.nostr.Stories
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

internal enum class BlossomProbeResult { AVAILABLE, MISSING, UNKNOWN }

enum class BlossomAvailability { AVAILABLE, UNAVAILABLE, UNKNOWN }

data class BlossomAvailabilityResult(
    val availability: BlossomAvailability,
    val resolvedUrl: String? = null,
    val checkedAtMillis: Long = System.currentTimeMillis()
)

internal object BlossomAvailabilityPolicy {
    const val AVAILABLE_TTL_MS = 30L * 60L * 1000L
    const val UNKNOWN_TTL_MS = 3L * 60L * 1000L
    const val UNAVAILABLE_TTL_MS = 3L * 24L * 60L * 60L * 1000L

    fun fromHttpStatus(code: Int): BlossomProbeResult = when {
        code in 200..299 -> BlossomProbeResult.AVAILABLE
        code == 404 || code == 410 -> BlossomProbeResult.MISSING
        else -> BlossomProbeResult.UNKNOWN
    }

    fun shouldFallbackFromHead(code: Int): Boolean = code == 405 || code == 501

    fun decide(
        authorServerListUsable: Boolean,
        allKnownServersChecked: Boolean,
        results: List<BlossomProbeResult>
    ): BlossomAvailability = when {
        results.any { it == BlossomProbeResult.AVAILABLE } -> BlossomAvailability.AVAILABLE
        authorServerListUsable && allKnownServersChecked &&
            results.isNotEmpty() && results.all { it == BlossomProbeResult.MISSING } ->
            BlossomAvailability.UNAVAILABLE
        else -> BlossomAvailability.UNKNOWN
    }

    fun ttlMillis(availability: BlossomAvailability): Long = when (availability) {
        BlossomAvailability.AVAILABLE -> AVAILABLE_TTL_MS
        BlossomAvailability.UNKNOWN -> UNKNOWN_TTL_MS
        BlossomAvailability.UNAVAILABLE -> UNAVAILABLE_TTL_MS
    }
}

/**
 * Checks a Blossom blob before rendering it. The cache key combines the SHA-256
 * with the normalized server set, so a new author mirror invalidates an old
 * negative result while a re-published identical list does not.
 */
class BlossomAvailabilityRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("postilla_blossom_availability_v1", Context.MODE_PRIVATE)

    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<BlossomAvailabilityResult>>()
    private val probeSemaphore = Semaphore(MAX_CONCURRENT_PROBES)

    suspend fun check(
        url: String,
        authorServers: List<String>,
        forceRefresh: Boolean = false
    ): BlossomAvailabilityResult =
        withContext(Dispatchers.IO) {
            val hash = Blossom.extractSha256FromUrl(url)
                ?: return@withContext BlossomAvailabilityResult(BlossomAvailability.AVAILABLE, url)

            val parsedOriginal = url.trim().toHttpUrlOrNull()
                ?: return@withContext BlossomAvailabilityResult(BlossomAvailability.UNKNOWN)
            val originalBase = normalizeBlobBase(parsedOriginal)
                ?: return@withContext BlossomAvailabilityResult(BlossomAvailability.UNKNOWN)
            val blobName = parsedOriginal.encodedPath.substringAfterLast('/')
                .takeIf { it.contains(hash) } ?: hash

            val normalizedAuthorServers = authorServers.mapNotNull(::normalizeServerBase).distinct()
            val allBases = (listOf(originalBase) + normalizedAuthorServers).distinct()
            if (allBases.isEmpty()) return@withContext BlossomAvailabilityResult(BlossomAvailability.UNKNOWN)

            val candidates = allBases.take(MAX_CANDIDATES).map { base -> base to "$base/$blobName" }
            val allKnownServersChecked = allBases.size <= MAX_CANDIDATES
            val signature = serverSetSignature(allBases)
            val cacheKey = "blob_${hash}_${signature}"

            if (!forceRefresh) {
                readCache(cacheKey)?.let { cached ->
                    if (cached.expiresAtMillis > System.currentTimeMillis()) return@withContext cached.result
                }
            }

            val gate = CompletableDeferred<BlossomAvailabilityResult>()
            val existing = inFlight.putIfAbsent(cacheKey, gate)
            if (existing != null) return@withContext existing.await()

            try {
                if (!forceRefresh) readCache(cacheKey)?.let { cached ->
                    if (cached.expiresAtMillis > System.currentTimeMillis()) {
                        gate.complete(cached.result)
                        return@withContext cached.result
                    }
                }

                val probeClient = com.darkwisp.app.relay.HttpClientFactory.createHttpClient(
                    connectTimeoutSeconds = 4,
                    readTimeoutSeconds = 4,
                    followRedirects = false
                )
                val probed = try {
                    coroutineScope {
                        val channel = Channel<Pair<String, Pair<BlossomProbeResult, String?>>>(Channel.UNLIMITED)
                        val jobs = candidates.map { (serverBase, candidateUrl) ->
                            launch(Dispatchers.IO) {
                                probeSemaphore.withPermit {
                                    channel.send(
                                        serverBase to probeCached(hash, serverBase, candidateUrl, probeClient, forceRefresh)
                                    )
                                }
                            }
                        }
                        val results = mutableListOf<Pair<String, Pair<BlossomProbeResult, String?>>>()
                        var available: Pair<String, Pair<BlossomProbeResult, String?>>? = null
                        while (results.size < candidates.size && available == null) {
                            val item = channel.receive()
                            results += item
                            if (item.second.first == BlossomProbeResult.AVAILABLE) available = item
                        }
                        jobs.forEach { it.cancelAndJoin() }
                        channel.close()
                        results to available
                    }
                } finally {
                    com.darkwisp.app.relay.HttpClientFactory.safeShutdownClient(probeClient)
                }
                val probes = probed.first.map { it.second.first }
                val resolvedUrl = probed.second?.second?.second

                val availability = BlossomAvailabilityPolicy.decide(
                    authorServerListUsable = normalizedAuthorServers.isNotEmpty(),
                    allKnownServersChecked = allKnownServersChecked && probes.size == candidates.size,
                    results = probes
                )
                val result = BlossomAvailabilityResult(availability, resolvedUrl)
                writeCache(cacheKey, result)
                gate.complete(result)
                result
            } catch (cancelled: CancellationException) {
                val unknown = BlossomAvailabilityResult(BlossomAvailability.UNKNOWN)
                gate.complete(unknown)
                throw cancelled
            } catch (_: Exception) {
                val unknown = BlossomAvailabilityResult(BlossomAvailability.UNKNOWN)
                writeCache(cacheKey, unknown)
                gate.complete(unknown)
                unknown
            } finally {
                inFlight.remove(cacheKey, gate)
            }
        }

    private fun probeCached(
        hash: String,
        serverBase: String,
        candidateUrl: String,
        client: okhttp3.OkHttpClient,
        forceRefresh: Boolean
    ): Pair<BlossomProbeResult, String?> {
        val key = "probe_${hash}_${serverSetSignature(listOf(serverBase))}"
        if (!forceRefresh) {
            readProbeCache(key)?.let { cached ->
                if (cached.expiresAtMillis > System.currentTimeMillis()) {
                    return cached.result to cached.resolvedUrl
                }
            }
        }
        val result = probe(candidateUrl, client)
        writeProbeCache(key, result)
        return result
    }

    private fun probe(
        initialUrl: String,
        client: okhttp3.OkHttpClient
    ): Pair<BlossomProbeResult, String?> {
        var currentUrl = initialUrl.toHttpUrlOrNull()
            ?: return BlossomProbeResult.UNKNOWN to null

        repeat(MAX_REDIRECTS + 1) {
            val head = Request.Builder().url(currentUrl).head().build()
            val headResult = runCatching {
                client.newCall(head).execute().use { response ->
                    Triple(response.code, response.header("Location"), response.request.url)
                }
            }.getOrElse { return BlossomProbeResult.UNKNOWN to null }

            if (headResult.first == 307 || headResult.first == 308) {
                val next = headResult.second?.let { headResult.third.resolve(it) }
                    ?: return BlossomProbeResult.UNKNOWN to null
                if (!isSafePublicUrl(next)) return BlossomProbeResult.UNKNOWN to null
                currentUrl = next
                return@repeat
            }

            val responseCode = if (BlossomAvailabilityPolicy.shouldFallbackFromHead(headResult.first)) {
                val range = Request.Builder()
                    .url(currentUrl)
                    .get()
                    .header("Range", "bytes=0-0")
                    .build()
                val rangeResult = runCatching {
                    client.newCall(range).execute().use { response ->
                        Triple(response.code, response.header("Location"), response.request.url)
                    }
                }.getOrElse { return BlossomProbeResult.UNKNOWN to null }

                if (rangeResult.first == 307 || rangeResult.first == 308) {
                    val next = rangeResult.second?.let { rangeResult.third.resolve(it) }
                        ?: return BlossomProbeResult.UNKNOWN to null
                    if (!isSafePublicUrl(next)) return BlossomProbeResult.UNKNOWN to null
                    currentUrl = next
                    return@repeat
                }
                rangeResult.first
            } else {
                headResult.first
            }

            val result = BlossomAvailabilityPolicy.fromHttpStatus(responseCode)
            return result to if (result == BlossomProbeResult.AVAILABLE) currentUrl.toString() else null
        }
        return BlossomProbeResult.UNKNOWN to null
    }

    private fun isSafePublicUrl(url: HttpUrl): Boolean =
        (url.scheme == "https" || url.scheme == "http") &&
            url.host.isNotBlank() &&
            url.username.isEmpty() &&
            url.password.isEmpty() &&
            !Stories.isLocalOrPrivateHost(url.host)

    private fun normalizeServerBase(rawUrl: String): String? {
        val parsed = rawUrl.trim().toHttpUrlOrNull() ?: return null
        if (!isSafePublicUrl(parsed)) return null
        val path = parsed.encodedPath.trimEnd('/')
        return parsed.newBuilder()
            .encodedPath(if (path.isEmpty()) "/" else "$path/")
            .query(null)
            .fragment(null)
            .build()
            .toString()
            .trimEnd('/')
    }

    private fun normalizeBlobBase(parsed: HttpUrl): String? {
        if (!isSafePublicUrl(parsed)) return null
        val path = parsed.encodedPath
        val parent = path.substringBeforeLast('/', missingDelimiterValue = "")
        return parsed.newBuilder()
            .encodedPath(if (parent.isBlank()) "/" else "$parent/")
            .query(null)
            .fragment(null)
            .build()
            .toString()
            .trimEnd('/')
    }

    private fun serverSetSignature(bases: List<String>): String {
        val normalized = bases.distinct().sorted().joinToString("\n")
        return MessageDigest.getInstance("SHA-256")
            .digest(normalized.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    private data class CachedProbe(
        val result: BlossomProbeResult,
        val resolvedUrl: String?,
        val expiresAtMillis: Long
    )

    private data class CachedResult(
        val result: BlossomAvailabilityResult,
        val expiresAtMillis: Long
    )

    private fun readProbeCache(key: String): CachedProbe? {
        val raw = prefs.getString(key, null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            CachedProbe(
                result = BlossomProbeResult.valueOf(json.getString("result")),
                resolvedUrl = json.optString("resolvedUrl").takeIf { it.isNotBlank() },
                expiresAtMillis = json.optLong("expiresAtMillis", 0L)
            )
        }.getOrNull()
    }

    private fun writeProbeCache(key: String, probe: Pair<BlossomProbeResult, String?>) {
        val ttl = when (probe.first) {
            BlossomProbeResult.AVAILABLE, BlossomProbeResult.MISSING -> PER_SERVER_RESULT_TTL_MS
            BlossomProbeResult.UNKNOWN -> BlossomAvailabilityPolicy.UNKNOWN_TTL_MS
        }
        val raw = JSONObject()
            .put("result", probe.first.name)
            .put("resolvedUrl", probe.second.orEmpty())
            .put("expiresAtMillis", System.currentTimeMillis() + ttl)
            .toString()
        prefs.edit().putString(key, raw).apply()
    }

    fun invalidate(sha256Hex: String) {
        val hash = sha256Hex.lowercase().takeIf { it.matches(Regex("^[0-9a-f]{64}$")) } ?: return
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith("blob_${hash}_") || it.startsWith("probe_${hash}_") }
            .forEach(editor::remove)
        editor.apply()
    }

    private fun readCache(key: String): CachedResult? {
        val raw = prefs.getString(key, null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val availability = BlossomAvailability.valueOf(json.getString("availability"))
            val result = BlossomAvailabilityResult(
                availability = availability,
                resolvedUrl = json.optString("resolvedUrl").takeIf { it.isNotBlank() },
                checkedAtMillis = json.optLong("checkedAtMillis", 0L)
            )
            CachedResult(result, json.optLong("expiresAtMillis", 0L))
        }.getOrNull()
    }

    private fun writeCache(key: String, result: BlossomAvailabilityResult) {
        val expiresAt = System.currentTimeMillis() + BlossomAvailabilityPolicy.ttlMillis(result.availability)
        val raw = JSONObject()
            .put("availability", result.availability.name)
            .put("resolvedUrl", result.resolvedUrl.orEmpty())
            .put("checkedAtMillis", result.checkedAtMillis)
            .put("expiresAtMillis", expiresAt)
            .toString()
        prefs.edit().putString(key, raw).apply()
    }

    companion object {
        private const val MAX_CANDIDATES = 8
        private const val MAX_CONCURRENT_PROBES = 2
        private const val MAX_REDIRECTS = 3
        private const val PER_SERVER_RESULT_TTL_MS = 30L * 60L * 1000L

        @Volatile private var sharedInstance: BlossomAvailabilityRepository? = null

        fun getInstance(context: Context): BlossomAvailabilityRepository =
            sharedInstance ?: synchronized(this) {
                sharedInstance ?: BlossomAvailabilityRepository(context.applicationContext).also {
                    sharedInstance = it
                }
            }
    }
}
