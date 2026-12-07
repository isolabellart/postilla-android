package com.darkwisp.app.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.darkwisp.app.R
import androidx.lifecycle.viewModelScope
import com.darkwisp.app.nostr.Blossom
import com.darkwisp.app.nostr.ClientMessage
import com.darkwisp.app.nostr.LocalSigner
import com.darkwisp.app.nostr.NostrEvent
import com.darkwisp.app.nostr.NostrSigner
import com.darkwisp.app.relay.RelayPool
import com.darkwisp.app.nostr.toHex
import com.darkwisp.app.repo.BlossomRepository
import com.darkwisp.app.repo.BlossomUploadedMedia
import com.darkwisp.app.repo.KeyRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class BlossomServersViewModel(app: Application) : AndroidViewModel(app) {
    private val keyRepo = KeyRepository(app)
    val blossomRepo = BlossomRepository(app, keyRepo.getPubkeyHex())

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
        blossomRepo.reload(keyRepo.getPubkeyHex())
    }

    fun refreshServers() {
        blossomRepo.refreshFromPrefs()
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
                    if (!blossomRepo.deleteUploadedMedia(media, signer)) failed = true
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
