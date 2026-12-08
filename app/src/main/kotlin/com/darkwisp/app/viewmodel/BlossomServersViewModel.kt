package com.darkwisp.app.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.darkwisp.app.R
import androidx.lifecycle.viewModelScope
import com.darkwisp.app.nostr.Blossom
import com.darkwisp.app.nostr.ClientMessage
import com.darkwisp.app.nostr.Filter
import com.darkwisp.app.nostr.LocalSigner
import com.darkwisp.app.nostr.NostrEvent
import com.darkwisp.app.nostr.NostrSigner
import com.darkwisp.app.relay.ConnectivityFlow
import com.darkwisp.app.relay.RelayPool
import com.darkwisp.app.repo.BlossomMediaCatalogStore
import com.darkwisp.app.repo.BlossomRepository
import com.darkwisp.app.repo.BlossomUploadedMedia
import com.darkwisp.app.repo.KeyRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

class BlossomServersViewModel(app: Application) : AndroidViewModel(app) {
    private val keyRepo = KeyRepository(app)
    val blossomRepo = BlossomRepository(app, keyRepo.getPubkeyHex())
    private val catalogStore = BlossomMediaCatalogStore(app, keyRepo.getPubkeyHex())
    val historicalMedia: StateFlow<List<BlossomUploadedMedia>> = catalogStore.items
    val historyScanProgress = catalogStore.progress

    private val _isScanningHistory = MutableStateFlow(false)
    val isScanningHistory: StateFlow<Boolean> = _isScanningHistory
    private val _scanEventCount = MutableStateFlow(0)
    val scanEventCount: StateFlow<Int> = _scanEventCount
    private val _scanIncomplete = MutableStateFlow(false)
    val scanIncomplete: StateFlow<Boolean> = _scanIncomplete
    private val _mirrorFailures = MutableStateFlow<List<String>>(emptyList())
    val mirrorFailures: StateFlow<List<String>> = _mirrorFailures

    val servers: StateFlow<List<String>> = blossomRepo.servers
    val pendingMirrors: StateFlow<List<com.darkwisp.app.repo.BlossomPendingMirror>> = blossomRepo.pendingMirrors
    val uploadedMedia: StateFlow<List<BlossomUploadedMedia>> = blossomRepo.uploadedMedia
    val automaticMirroringEnabled: StateFlow<Boolean> = blossomRepo.automaticMirroringEnabled

    private val _mirroringMediaHash = MutableStateFlow<String?>(null)
    val mirroringMediaHash: StateFlow<String?> = _mirroringMediaHash

    private val _deletingMediaHashes = MutableStateFlow<Set<String>>(emptySet())
    val deletingMediaHashes: StateFlow<Set<String>> = _deletingMediaHashes

    private val _retryingMirrors = MutableStateFlow(false)
    val retryingMirrors: StateFlow<Boolean> = _retryingMirrors

    private val _newServerUrl = MutableStateFlow("")
    val newServerUrl: StateFlow<String> = _newServerUrl

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val _published = MutableStateFlow(false)
    val published: StateFlow<Boolean> = _published

    /** Re-point prefs at the current user's file so flows pick up their server data. */
    fun reload() {
        val pubkey = keyRepo.getPubkeyHex()
        blossomRepo.reload(pubkey)
        catalogStore.setAccount(pubkey)
    }

    fun refreshServers() {
        blossomRepo.refreshFromPrefs()
    }

    /**
     * Scan the active account's public events in bounded pages, persisting both
     * discovered media and the last fully acknowledged pagination cursor.
     */
    fun scanHistoricalMedia(relayPool: RelayPool) {
        if (_isScanningHistory.value) return
        if (!ConnectivityFlow.isWifiConnected(getApplication<Application>())) {
            _error.value = getApplication<Application>().getString(R.string.blossom_media_wifi_required)
            return
        }
        viewModelScope.launch {
            val pubkey = keyRepo.getPubkeyHex()
            if (pubkey.isNullOrBlank()) {
                _error.value = getApplication<Application>().getString(R.string.blossom_media_login_required)
                return@launch
            }
            val firstCursor = catalogStore.nextScanUntil(System.currentTimeMillis() / 1000 + 1)
            if (firstCursor == null) return@launch
            _isScanningHistory.value = true
            _scanEventCount.value = 0
            _scanIncomplete.value = false
            _error.value = null
            try {
                relayPool.awaitAnyConnected(minCount = 1, timeoutMs = 10_000)
                val readRelays = relayPool.getReadRelayUrls()
                    .filter { relayPool.isRelayConnected(it) }
                    .toSet()
                if (readRelays.isEmpty()) {
                    _error.value = getApplication<Application>().getString(R.string.blossom_media_no_read_relays)
                    _scanIncomplete.value = true
                    return@launch
                }
                relayPool.registerDedupBypass("media-catalog-")
                var until = firstCursor
                var pageNumber = 0
                while (currentCoroutineContext().isActive && until > 0L) {
                    if (!ConnectivityFlow.isWifiConnected(getApplication<Application>())) {
                        _scanIncomplete.value = true
                        _error.value = getApplication<Application>().getString(R.string.blossom_media_wifi_required)
                        break
                    }
                    pageNumber++
                    val subscriptionId = "media-catalog-${System.currentTimeMillis()}-$pageNumber"
                    val pageEvents = ConcurrentHashMap<String, NostrEvent>()
                    val eoseRelays = ConcurrentHashMap.newKeySet<String>()
                    val pageComplete = CompletableDeferred<Unit>()
                    val eventCollector = launch(start = CoroutineStart.UNDISPATCHED) {
                        relayPool.relayEvents.collect { relayEvent ->
                            if (relayEvent.subscriptionId == subscriptionId) {
                                pageEvents.putIfAbsent(relayEvent.event.id, relayEvent.event)
                            }
                        }
                    }
                    val eoseCollector = launch(start = CoroutineStart.UNDISPATCHED) {
                        relayPool.relayEoseSignals.collect { signal ->
                            if (signal.subscriptionId == subscriptionId) {
                                eoseRelays.add(signal.relayUrl)
                                if (eoseRelays.containsAll(readRelays)) pageComplete.complete(Unit)
                            }
                        }
                    }
                    var wifiInterrupted = false
                    try {
                        relayPool.sendToReadRelays(
                            ClientMessage.req(
                                subscriptionId,
                                Filter(authors = listOf(pubkey), until = until, limit = 500)
                            )
                        )
                        val deadline = System.currentTimeMillis() + 20_000
                        while (!pageComplete.isCompleted && currentCoroutineContext().isActive &&
                            System.currentTimeMillis() < deadline
                        ) {
                            if (!ConnectivityFlow.isWifiConnected(getApplication<Application>())) {
                                wifiInterrupted = true
                                break
                            }
                            delay(250)
                        }
                        if (!wifiInterrupted) delay(300)
                    } finally {
                        relayPool.closeOnAllRelays(subscriptionId)
                        eventCollector.cancelAndJoin()
                        eoseCollector.cancelAndJoin()
                    }
                    if (wifiInterrupted) {
                        _scanIncomplete.value = true
                        _error.value = getApplication<Application>().getString(R.string.blossom_media_wifi_required)
                        break
                    }
                    val page = pageEvents.values.toList()
                    if (page.isEmpty()) {
                        if (eoseRelays.containsAll(readRelays)) {
                            catalogStore.markScanComplete()
                        } else {
                            _scanIncomplete.value = true
                        }
                        break
                    }
                    catalogStore.addAll(page.flatMap(::extractBlossomMediaFromEvent))
                    _scanEventCount.value += page.size
                    val oldest = page.minOfOrNull { it.created_at } ?: break
                    if (oldest >= until) {
                        _scanIncomplete.value = true
                        break
                    }
                    until = oldest - 1
                    if (!eoseRelays.containsAll(readRelays)) {
                        _scanIncomplete.value = true
                        break
                    }
                    // Only advance after every connected read relay confirms the page.
                    catalogStore.saveNextScanUntil(until)
                    delay(350)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _error.value = error.localizedMessage ?: "Historical media scan failed"
                _scanIncomplete.value = true
            } finally {
                _isScanningHistory.value = false
            }
        }
    }

    private fun extractBlossomMediaFromEvent(event: NostrEvent): List<BlossomUploadedMedia> {
        data class MediaMeta(
            val mimeType: String,
            val sizeBytes: Long,
            val fileName: String?,
            val blurhash: String?,
            val thumbhash: String?,
            val previewUrl: String?
        )
        val candidates = linkedMapOf<String, MediaMeta>()
        fun add(
            rawUrl: String?,
            mime: String? = null,
            size: Long = 0L,
            name: String? = null,
            blurhash: String? = null,
            thumbhash: String? = null,
            previewUrl: String? = null
        ) {
            val url = rawUrl?.trim()?.trimEnd('.', ',', ';', ':', ')', ']', '}')
                ?.takeIf { it.startsWith("https://", ignoreCase = true) } ?: return
            if (Blossom.extractSha256FromUrl(url) == null) return
            candidates.putIfAbsent(
                url,
                MediaMeta(mime?.takeIf { it.contains('/') } ?: inferMediaMime(url), size, name, blurhash, thumbhash, previewUrl)
            )
        }
        val urlRegex = Regex("https?://[^\\s<>\\\"']+", RegexOption.IGNORE_CASE)
        event.tags.forEach { tag ->
            when (tag.firstOrNull()) {
                "imeta" -> {
                    val values = tag.drop(1)
                    val url = values.firstOrNull { it.startsWith("url ") }?.substringAfter("url ")
                    val mime = values.firstOrNull { it.startsWith("m ") }?.substringAfter("m ")
                    val size = values.firstOrNull { it.startsWith("size ") }?.substringAfter("size ")?.toLongOrNull() ?: 0L
                    val blurhash = values.firstOrNull { it.startsWith("blurhash ") }?.substringAfter("blurhash ")
                    val thumbhash = values.firstOrNull { it.startsWith("thumbhash ") }?.substringAfter("thumbhash ")
                    val previewUrl = values.firstOrNull { it.startsWith("image ") }?.substringAfter("image ")
                    add(url, mime, size, blurhash = blurhash, thumbhash = thumbhash, previewUrl = previewUrl)
                }
                "url" -> {
                    val mime = event.tags.firstOrNull { it.firstOrNull() == "m" }?.getOrNull(1)
                    val size = event.tags.firstOrNull { it.firstOrNull() == "size" }?.getOrNull(1)?.toLongOrNull() ?: 0L
                    add(tag.getOrNull(1), mime, size)
                }
                "image", "video", "audio" -> add(tag.getOrNull(1))
            }
        }
        urlRegex.findAll(event.content).forEach { add(it.value) }
        return candidates.mapNotNull { (url, metadata) ->
            val hash = Blossom.extractSha256FromUrl(url) ?: return@mapNotNull null
            BlossomUploadedMedia(
                sha256Hex = hash,
                url = url,
                fileName = metadata.fileName?.takeIf { it.isNotBlank() }
                    ?: url.substringBefore('?').substringAfterLast('/').ifBlank { hash },
                mimeType = metadata.mimeType,
                sizeBytes = metadata.sizeBytes,
                uploadedAtMillis = event.created_at * 1000L,
                blurhash = metadata.blurhash,
                thumbhash = metadata.thumbhash,
                previewUrl = metadata.previewUrl
            )
        }
    }

    private fun inferMediaMime(url: String): String {
        val ext = url.substringBefore('?').substringAfterLast('.').lowercase()
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "avif" -> "image/avif"
            "mp4", "m4v", "mov" -> "video/mp4"
            "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"
            "m4a", "aac" -> "audio/mp4"
            "ogg", "oga" -> "audio/ogg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "pdf" -> "application/pdf"
            else -> "application/octet-stream"
        }
    }

    fun resolvePrimaryMediaUrl(media: BlossomUploadedMedia, onResolved: (String) -> Unit) {
        viewModelScope.launch { onResolved(blossomRepo.resolvePrimaryMediaUrl(media)) }
    }

    fun mirrorAllMedia(mediaItems: List<BlossomUploadedMedia>, signer: NostrSigner?) {
        val requested = mediaItems.distinctBy { it.sha256Hex.lowercase() }
        if (requested.isEmpty() || _mirroringMediaHash.value != null) return
        if (!ConnectivityFlow.isWifiConnected(getApplication<Application>())) {
            _error.value = getApplication<Application>().getString(R.string.blossom_media_wifi_required)
            return
        }
        viewModelScope.launch {
            _mirrorFailures.value = emptyList()
            val failedServers = linkedSetOf<String>()
            try {
                for (media in requested) {
                    _mirroringMediaHash.value = media.sha256Hex
                    if (!blossomRepo.mirrorUploadedMedia(media, signer)) {
                        blossomRepo.pendingMirrors.value
                            .filter { it.sha256Hex.equals(media.sha256Hex, true) }
                            .forEach { failedServers += it.destinationServer }
                    }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failedServers += (error.localizedMessage ?: "Unknown server error")
            } finally {
                _mirroringMediaHash.value = null
            }
            _mirrorFailures.value = failedServers.toList()
            _error.value = if (failedServers.isEmpty()) null
                else getApplication<Application>().getString(R.string.blossom_media_mirror_failed_servers)
        }
    }

    fun retryPendingMirrors(signer: NostrSigner?) {
        if (_retryingMirrors.value) return
        viewModelScope.launch {
            _retryingMirrors.value = true
            try {
                blossomRepo.retryPendingMirrors(signer)
            } catch (error: Exception) {
                _error.value = error.localizedMessage ?: "Mirror retry failed"
            } finally {
                _retryingMirrors.value = false
            }
        }
    }

    fun setAutomaticMirroringEnabled(enabled: Boolean) {
        blossomRepo.setAutomaticMirroringEnabled(enabled)
    }

    fun mirrorUploadedMedia(media: BlossomUploadedMedia, signer: NostrSigner?) {
        if (_mirroringMediaHash.value != null) return
        viewModelScope.launch {
            _mirroringMediaHash.value = media.sha256Hex
            try {
                val complete = blossomRepo.mirrorUploadedMedia(media, signer)
                _error.value = if (complete) null else getApplication<Application>().getString(R.string.blossom_media_center_mirror_pending)
            } catch (error: Exception) {
                _error.value = error.localizedMessage ?: "Mirror failed"
            } finally {
                _mirroringMediaHash.value = null
            }
        }
    }

    fun deleteUploadedMedia(mediaItems: List<BlossomUploadedMedia>, signer: NostrSigner?) {
        val requested = mediaItems.distinctBy { it.sha256Hex }
        if (requested.isEmpty() || requested.any { it.sha256Hex in _deletingMediaHashes.value }) return
        viewModelScope.launch {
            _deletingMediaHashes.value = _deletingMediaHashes.value + requested.map { it.sha256Hex }
            var failed = false
            try {
                for (media in requested) {
                    if (blossomRepo.deleteUploadedMedia(media, signer)) {
                        catalogStore.remove(media.sha256Hex)
                    } else {
                        failed = true
                    }
                }
                _error.value = if (failed)
                    getApplication<Application>().getString(R.string.blossom_media_center_delete_partial)
                else null
            } catch (error: Exception) {
                _error.value = error.localizedMessage ?: "Delete failed"
            } finally {
                _deletingMediaHashes.value = _deletingMediaHashes.value - requested.map { it.sha256Hex }.toSet()
            }
        }
    }

    fun updateNewServerUrl(url: String) {
        _newServerUrl.value = url
    }

    /** Adds a recommended server without changing the existing order or duplicates. */
    fun addRecommendedServer(url: String): Boolean {
        val current = servers.value
        if (current.any { normalizeServerUrl(it) == normalizeServerUrl(url) }) return false
        blossomRepo.saveBlossomServers(current + url)
        _error.value = null
        return true
    }

    /** Adds every missing free recommendation; does not publish kind:10063. */
    fun addRecommendedServers(): Int {
        val current = servers.value
        val currentKeys = current.mapTo(mutableSetOf(), ::normalizeServerUrl)
        val additions = Blossom.RECOMMENDED_FREE_SERVERS
            .map { it.url }
            .filter { normalizeServerUrl(it) !in currentKeys }
        if (additions.isEmpty()) return 0
        blossomRepo.saveBlossomServers(current + additions)
        _error.value = null
        return additions.size
    }

    private fun normalizeServerUrl(url: String): String =
        url.trim().trimEnd('/').lowercase()

    fun addServer() {
        val raw = _newServerUrl.value.trim().trimEnd('/')
        if (raw.isBlank()) return
        if (raw.startsWith("http://")) {
            _error.value = "Only HTTPS servers are supported"
            return
        }
        val url = if (raw.startsWith("https://")) raw else "https://$raw"
        val current = servers.value.toMutableList()
        if (current.contains(url)) {
            _error.value = "Server already added"
            return
        }
        current.add(url)
        blossomRepo.saveBlossomServers(current)
        _newServerUrl.value = ""
        _error.value = null
    }

    fun removeServer(url: String) {
        val current = servers.value.toMutableList()
        current.remove(url)
        blossomRepo.saveBlossomServers(current)
    }

    fun moveServer(from: Int, to: Int) {
        val current = servers.value.toMutableList()
        if (from !in current.indices || to !in current.indices) return
        val item = current.removeAt(from)
        current.add(to, item)
        blossomRepo.saveBlossomServers(current)
    }

    fun publishServerList(relayPool: RelayPool, signer: NostrSigner? = null) {
        val s = signer ?: keyRepo.getKeypair()?.let { LocalSigner(it.privkey, it.pubkey) } ?: return
        val tags = Blossom.buildServerListTags(servers.value)
        _published.value = false
        viewModelScope.launch {
            try {
                val event = s.signEvent(kind = Blossom.KIND_SERVER_LIST, content = "", tags = tags)
                relayPool.sendToWriteRelays(ClientMessage.event(event))
                _published.value = true
                _error.value = null
            } catch (e: Exception) {
                _error.value = "Failed to sign event: ${e.message}"
            }
        }
    }
}
