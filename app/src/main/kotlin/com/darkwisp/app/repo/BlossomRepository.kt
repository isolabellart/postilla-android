package com.darkwisp.app.repo

import android.content.Context
import android.content.SharedPreferences
import com.darkwisp.app.nostr.Blossom
import com.darkwisp.app.nostr.EncryptedMedia
import com.darkwisp.app.nostr.NostrEvent
import com.darkwisp.app.nostr.NostrSigner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class BlossomRepository(private val context: Context, pubkeyHex: String? = null) {
    private var prefs: SharedPreferences =
        context.getSharedPreferences(prefsName(pubkeyHex), Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val keyRepo = KeyRepository(context)

    private val _servers = MutableStateFlow(loadServers())
    val servers: StateFlow<List<String>> = _servers

    // Strong reference to prevent GC — syncs flow when prefs change from any instance
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "blossom_servers") _servers.value = loadServers()
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
    }

    private val httpClient
        get() = com.darkwisp.app.relay.HttpClientFactory.createHttpClient(
            connectTimeoutSeconds = 30,
            readTimeoutSeconds = 60,
            writeTimeoutSeconds = 60
        )

    fun updateFromEvent(event: NostrEvent) {
        if (event.kind != Blossom.KIND_SERVER_LIST) return
        val urls = Blossom.parseServerList(event)
        saveBlossomServers(urls)
    }

    /**
     * Persists the exact list, including an intentionally empty one received from kind:10063.
     * First-run defaults are applied only when this preference has never been stored.
     */
    fun saveBlossomServers(urls: List<String>) {
        prefs.edit().putString("blossom_servers", json.encodeToString(urls)).apply()
        _servers.value = urls
    }

    // In-memory reset only. `prefs` is shared with KeyRepository
    // (`wisp_prefs_{pubkey}`), so `prefs.edit().clear()` would also wipe
    // `local_relay`, `relays`, `dm_relays`, etc. `reload(newPubkey)` below
    // repoints to the new account's file.
    fun clear() {
        _servers.value = Blossom.DEFAULT_SERVERS
    }

    fun reload(pubkeyHex: String?) {
        clear()
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        prefs = context.getSharedPreferences(prefsName(pubkeyHex), Context.MODE_PRIVATE)
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
        _servers.value = loadServers()
    }

    fun refreshFromPrefs() {
        _servers.value = loadServers()
    }

    private fun loadServers(): List<String> {
        val str = prefs.getString("blossom_servers", null) ?: return Blossom.DEFAULT_SERVERS
        return try {
            json.decodeFromString<List<String>>(str)
        } catch (_: Exception) {
            Blossom.DEFAULT_SERVERS
        }
    }

    suspend fun uploadMedia(
        fileBytes: ByteArray,
        mimeType: String,
        ext: String,
        signer: NostrSigner? = null
    ): String = withContext(Dispatchers.IO) {
        val sha256Hex = Blossom.sha256Hex(fileBytes)
        val mediaAuthHeader = if (signer != null) {
            Blossom.createMediaAuth(signer, sha256Hex)
        } else {
            val keypair = keyRepo.getKeypair() ?: throw IllegalStateException("Not logged in")
            Blossom.createMediaAuth(keypair.privkey, keypair.pubkey, sha256Hex)
        }
        var uploadAuthHeader: String? = null
        suspend fun getUploadAuthHeader(): String {
            uploadAuthHeader?.let { return it }
            val header = if (signer != null) {
                Blossom.createUploadAuth(signer, sha256Hex)
            } else {
                val keypair = keyRepo.getKeypair() ?: throw IllegalStateException("Not logged in")
                Blossom.createUploadAuth(keypair.privkey, keypair.pubkey, sha256Hex)
            }
            uploadAuthHeader = header
            return header
        }
        val mediaType = mimeType.toMediaType()
        val body = fileBytes.toRequestBody(mediaType)

        // Build ordered server list with Primal as final fallback
        // nostr.build uses blossom.band for their Blossom endpoint — substitute transparently
        val serverList = loadServers().map { url ->
            if (url.trimEnd('/').equals("https://nostr.build", ignoreCase = true)) {
                "https://blossom.band"
            } else url
        }
        val candidates = (serverList + Blossom.DEFAULT_SERVER).distinct()

        var lastException: Exception? = null
        for (server in candidates) {
            try {
                return@withContext uploadToServer(
                    server, body, mediaAuthHeader, mimeType, ::getUploadAuthHeader
                )
            } catch (e: Exception) {
                lastException = e
            }
        }
        throw lastException ?: Exception("Upload failed: no servers available")
    }

    private suspend fun uploadToServer(
        server: String,
        body: okhttp3.RequestBody,
        mediaAuthHeader: String,
        mimeType: String,
        getUploadAuthHeader: suspend () -> String
    ): String {
        // BUD-05 uses a distinct kind 24242 action (t=media) from BUD-02 (t=upload).
        // If the server does not implement /media, fall back to /upload with its own token.
        val mediaUrl = server.trimEnd('/') + "/media"
        val mediaResult = uploadToEndpoint(
            mediaUrl,
            body,
            mediaAuthHeader,
            mimeType,
            unsupportedStatusCodes = setOf(404, 405, 501)
        )
        if (mediaResult != null) return mediaResult

        val uploadUrl = server.trimEnd('/') + "/upload"
        return uploadToEndpoint(uploadUrl, body, getUploadAuthHeader(), mimeType)
            ?: throw Exception("Upload failed: unsupported /upload endpoint")
    }

    private fun uploadToEndpoint(
        url: String,
        body: okhttp3.RequestBody,
        authHeader: String,
        mimeType: String,
        unsupportedStatusCodes: Set<Int> = emptySet()
    ): String? {
        require(url.startsWith("https://", ignoreCase = true)) { "Blossom endpoint must use HTTPS" }
        val request = Request.Builder()
            .url(url)
            .put(body)
            .header("Authorization", authHeader)
            .header("Content-Type", mimeType)
            .build()

        return httpClient.newCall(request).execute().use { response ->
            when {
                response.isSuccessful -> {
                    val bodyObj = response.body ?: throw Exception("Empty response")
                    if (bodyObj.contentLength() > MAX_BLOSSOM_JSON_BYTES) throw Exception("Response too large")
                    val responseBody = bodyObj.byteStream().use { stream ->
                        com.darkwisp.app.relay.HttpClientFactory.readBoundedBytes(stream, MAX_BLOSSOM_JSON_BYTES)
                    }.toString(Charsets.UTF_8)
                    val responseJson = json.parseToJsonElement(responseBody)
                    val returnedUrl = (responseJson as? kotlinx.serialization.json.JsonObject)
                        ?.get("url")
                        ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
                        ?: throw Exception("No url in response")
                    require(returnedUrl.startsWith("https://", ignoreCase = true)) { "Blossom server returned non-HTTPS URL" }
                    returnedUrl
                }
                response.code in unsupportedStatusCodes -> null
                else -> throw Exception("Upload failed: ${response.code} ${response.message}")
            }
        }
    }

    /**
     * Upload an already-encrypted binary blob directly to `/upload` (skipping `/media`)
     * so servers do not attempt media metadata inspection or transcoding on ciphertext.
     */
    suspend fun uploadEncryptedBlob(
        encryptedBytes: ByteArray,
        signer: NostrSigner? = null
    ): String = withContext(Dispatchers.IO) {
        val sha256Hex = Blossom.sha256Hex(encryptedBytes)
        val authHeader = if (signer != null) {
            Blossom.createUploadAuth(signer, sha256Hex)
        } else {
            val keypair = keyRepo.getKeypair() ?: throw IllegalStateException("Not logged in")
            Blossom.createUploadAuth(keypair.privkey, keypair.pubkey, sha256Hex)
        }
        val body = encryptedBytes.toRequestBody("application/octet-stream".toMediaType())
        val serverList = loadServers().map { url ->
            if (url.trimEnd('/').equals("https://nostr.build", ignoreCase = true)) {
                "https://blossom.band"
            } else url
        }
        val candidates = (serverList + Blossom.DEFAULT_SERVER).filter(Blossom::isValidServerUrl).distinct()
        var lastException: Exception? = null
        for (server in candidates) {
            try {
                return@withContext uploadToServerRaw(server, body, authHeader)
            } catch (e: Exception) {
                lastException = e
            }
        }
        throw lastException ?: Exception("Upload failed: no servers available")
    }

    data class EncryptedUploadResult(
        val url: String,
        val keyHex: String,
        val nonceHex: String,
        val originalSha256Hex: String,
        val encryptedSha256Hex: String,
        val originalSize: Long
    )

    /**
     * Encrypt a file with AES-256-GCM and upload the encrypted blob to Blossom.
     * Always uses /upload (not /media) since media processing would corrupt the ciphertext.
     */
    suspend fun uploadEncryptedMedia(
        fileBytes: ByteArray,
        mimeType: String,
        signer: NostrSigner? = null
    ): EncryptedUploadResult = withContext(Dispatchers.IO) {
        val encrypted = EncryptedMedia.encryptFile(fileBytes)
        val sha256Hex = encrypted.encryptedSha256Hex
        val authHeader = if (signer != null) {
            Blossom.createUploadAuth(signer, sha256Hex)
        } else {
            val keypair = keyRepo.getKeypair() ?: throw IllegalStateException("Not logged in")
            Blossom.createUploadAuth(keypair.privkey, keypair.pubkey, sha256Hex)
        }
        val body = encrypted.encryptedBytes.toRequestBody("application/octet-stream".toMediaType())

        val serverList = loadServers().map { url ->
            if (url.trimEnd('/').equals("https://nostr.build", ignoreCase = true)) {
                "https://blossom.band"
            } else url
        }
        val candidates = (serverList + Blossom.DEFAULT_SERVER).distinct()

        var lastException: Exception? = null
        for (server in candidates) {
            try {
                val url = uploadToServerRaw(server, body, authHeader)
                return@withContext EncryptedUploadResult(
                    url = url,
                    keyHex = encrypted.keyHex,
                    nonceHex = encrypted.nonceHex,
                    originalSha256Hex = encrypted.originalSha256Hex,
                    encryptedSha256Hex = encrypted.encryptedSha256Hex,
                    originalSize = fileBytes.size.toLong()
                )
            } catch (e: Exception) {
                lastException = e
            }
        }
        throw lastException ?: Exception("Upload failed: no servers available")
    }

    /**
     * Upload directly to /upload endpoint only (no /media fallback).
     * Used for encrypted blobs where media processing would corrupt the data.
     */
    private fun uploadToServerRaw(
        server: String,
        body: okhttp3.RequestBody,
        authHeader: String
    ): String {
        require(Blossom.isValidServerUrl(server)) { "Blossom server must use HTTPS" }
        val url = server.trimEnd('/') + "/upload"
        val request = Request.Builder()
            .url(url)
            .put(body)
            .header("Authorization", authHeader)
            .header("Content-Type", "application/octet-stream")
            .build()

        return httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw Exception("Upload failed: ${response.code} ${response.message}")
            }
            val bodyObj = response.body ?: throw Exception("Empty response")
            if (bodyObj.contentLength() > MAX_BLOSSOM_JSON_BYTES) throw Exception("Response too large")
            val responseBody = bodyObj.byteStream().use { stream ->
                com.darkwisp.app.relay.HttpClientFactory.readBoundedBytes(stream, MAX_BLOSSOM_JSON_BYTES)
            }.toString(Charsets.UTF_8)
            val responseJson = json.parseToJsonElement(responseBody)
            val urlField = (responseJson as? kotlinx.serialization.json.JsonObject)
                ?.get("url")
                ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
                ?: throw Exception("No url in response")
            require(urlField.startsWith("https://", ignoreCase = true)) { "Blossom server returned non-HTTPS URL" }
            urlField
        }
    }

    suspend fun deleteBlob(
        serverBaseUrl: String,
        sha256Hex: String,
        signer: NostrSigner? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val normalizedServer = serverBaseUrl.trim().trimEnd('/')
        if (!Blossom.isValidServerUrl(normalizedServer)) return@withContext false
        val normalizedHash = sha256Hex.lowercase()
        if (!Regex("^[0-9a-f]{64}$").matches(normalizedHash)) return@withContext false
        val authHeader = if (signer != null) {
            Blossom.createDeleteAuth(signer, normalizedHash)
        } else {
            val keypair = keyRepo.getKeypair() ?: return@withContext false
            Blossom.createDeleteAuth(keypair.privkey, keypair.pubkey, normalizedHash)
        }
        val request = Request.Builder()
            .url("$normalizedServer/$normalizedHash")
            .delete()
            .header("Authorization", authHeader)
            .build()
        runCatching {
            httpClient.newCall(request).execute().use { response ->
                response.isSuccessful || response.code == 404
            }
        }.getOrDefault(false)
    }

    companion object {
        private const val MAX_BLOSSOM_JSON_BYTES = 512 * 1024
        private fun prefsName(pubkeyHex: String?): String =
            if (pubkeyHex != null) "wisp_prefs_$pubkeyHex" else "wisp_prefs"
    }
}
