package com.darkwisp.app.repo

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class BlossomCatalogScanProgress(
    val nextUntil: Long? = null,
    val complete: Boolean = false
)

/**
 * Account-scoped, unbounded local index of Blossom media found in public Nostr events.
 * Both the catalog and pagination cursor are atomically persisted so an interrupted
 * historical scan can continue without walking all previously completed pages again.
 */
class BlossomMediaCatalogStore(context: Context, pubkeyHex: String?) {
    private val appContext = context.applicationContext
    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }
    private var accountKey = accountKey(pubkeyHex)
    private val _items = MutableStateFlow(readItems())
    val items: StateFlow<List<BlossomUploadedMedia>> = _items
    private val _progress = MutableStateFlow(readProgress())
    val progress: StateFlow<BlossomCatalogScanProgress> = _progress

    fun setAccount(pubkeyHex: String?) = synchronized(lock) {
        accountKey = accountKey(pubkeyHex)
        _items.value = readItems()
        _progress.value = readProgress()
    }

    fun addAll(media: List<BlossomUploadedMedia>) = synchronized(lock) {
        if (media.isEmpty()) return@synchronized
        val merged = (readItems() + media)
            .distinctBy { it.sha256Hex.lowercase() }
            .sortedByDescending { it.uploadedAtMillis }
        writeItems(merged)
        _items.value = merged
    }

    fun remove(sha256Hex: String) = synchronized(lock) {
        val updated = readItems().filterNot { it.sha256Hex.equals(sha256Hex, ignoreCase = true) }
        if (updated.size != _items.value.size) {
            writeItems(updated)
            _items.value = updated
        }
    }

    fun nextScanUntil(defaultUntil: Long): Long? = synchronized(lock) {
        val current = readProgress()
        if (current.complete) null else current.nextUntil ?: defaultUntil
    }

    fun saveNextScanUntil(nextUntil: Long) = synchronized(lock) {
        val next = BlossomCatalogScanProgress(nextUntil = nextUntil, complete = false)
        writeProgress(next)
        _progress.value = next
    }

    fun markScanComplete() = synchronized(lock) {
        val complete = BlossomCatalogScanProgress(nextUntil = null, complete = true)
        writeProgress(complete)
        _progress.value = complete
    }

    private fun catalogFile() =
        AtomicFile(File(appContext.filesDir, "postilla_blossom_catalog_${accountKey}.json"))

    private fun progressFile() =
        AtomicFile(File(appContext.filesDir, "postilla_blossom_catalog_progress_${accountKey}.json"))

    private fun readItems(): List<BlossomUploadedMedia> = runCatching {
        val file = catalogFile().baseFile
        if (!file.exists()) emptyList()
        else json.decodeFromString<List<BlossomUploadedMedia>>(file.readText(Charsets.UTF_8))
    }.getOrDefault(emptyList())

    private fun readProgress(): BlossomCatalogScanProgress = runCatching {
        val file = progressFile().baseFile
        if (!file.exists()) BlossomCatalogScanProgress()
        else json.decodeFromString<BlossomCatalogScanProgress>(file.readText(Charsets.UTF_8))
    }.getOrDefault(BlossomCatalogScanProgress())

    private fun writeItems(items: List<BlossomUploadedMedia>) {
        writeAtomic(catalogFile(), json.encodeToString(items))
    }

    private fun writeProgress(progress: BlossomCatalogScanProgress) {
        writeAtomic(progressFile(), json.encodeToString(progress))
    }

    private fun writeAtomic(atomic: AtomicFile, contents: String) {
        val stream = atomic.startWrite()
        try {
            stream.write(contents.toByteArray(Charsets.UTF_8))
            atomic.finishWrite(stream)
        } catch (error: Exception) {
            atomic.failWrite(stream)
            throw error
        }
    }

    private fun accountKey(pubkeyHex: String?): String =
        pubkeyHex?.lowercase()?.filter { it in '0'..'9' || it in 'a'..'f' }
            ?.take(64)?.takeIf { it.isNotBlank() } ?: "anonymous"
}
