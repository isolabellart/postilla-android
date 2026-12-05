package com.darkwisp.app.repo

import android.content.Context
import android.content.SharedPreferences
import com.darkwisp.app.nostr.Blossom
import com.darkwisp.app.nostr.ClientMessage
import com.darkwisp.app.nostr.Filter
import com.darkwisp.app.nostr.LocalSigner
import com.darkwisp.app.nostr.Nip09
import com.darkwisp.app.nostr.Nip17
import com.darkwisp.app.nostr.StoryViewReceipt
import com.darkwisp.app.nostr.NostrEvent
import com.darkwisp.app.nostr.NostrSigner
import com.darkwisp.app.nostr.Stories
import com.darkwisp.app.nostr.StoryItem
import com.darkwisp.app.nostr.StoryMedia
import com.darkwisp.app.nostr.StoryPostLink
import com.darkwisp.app.nostr.StoryTextOverlay
import com.darkwisp.app.relay.OutboxRouter
import com.darkwisp.app.relay.RelayConfig
import com.darkwisp.app.relay.RelayPool
import com.darkwisp.app.ui.util.MediaCompressor
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class StoryAuthorGroup(
    val pubkey: String,
    val stories: List<StoryItem>,
    val hasUnseen: Boolean,
    val latestCreatedAt: Long
)

enum class StoryCleanupStatus {
    LIVE,
    WAITING,
    DELETED,
    KEPT,
    FAILED
}

data class TrackedOwnStory(
    val story: StoryItem,
    val status: StoryCleanupStatus,
    val keepOverride: Boolean?,
    val relaysDone: Boolean,
    val mediaDone: Boolean,
    val remainingHosts: List<String> = emptyList()
)

data class StoryViewer(val pubkey: String, val viewedAt: Long)

class StoryRepository(
    context: Context,
    initialPubkeyHex: String?,
    private val muteRepo: MuteRepository? = null,
    private val deletedEventsRepo: DeletedEventsRepository? = null
) {
    private val appContext = context.applicationContext
    private val interfacePrefs = InterfacePreferences(appContext)
    private val storiesById = ConcurrentHashMap<String, StoryItem>()
    private val seenIds = LinkedHashSet<String>()
    private val cleanupRecords = LinkedHashMap<String, CleanupRecord>()
    private val cleanupMutex = Mutex()
    private val cleanupBusy = AtomicBoolean(false)
    private val viewLock = Any()
    private val viewReceiptMutex = Mutex()
    private val viewersByStory = LinkedHashMap<String, LinkedHashMap<String, Long>>()
    private val heldViewersByStory = LinkedHashMap<String, LinkedHashMap<String, Long>>()
    private val sentViewReceiptIds = LinkedHashSet<String>()
    private val pendingViewReceipts = LinkedHashMap<String, LinkedHashMap<String, Long>>()
    @Volatile private var viewReceiptSender: (suspend (String, List<String>) -> Boolean)? = null

    @Volatile
    var currentUserPubkey: String? = initialPubkeyHex
        private set

    private var seenPrefs: SharedPreferences = openSeenPrefs(initialPubkeyHex)
    private var cleanupPrefs: SharedPreferences = openCleanupPrefs(initialPubkeyHex)
    private var viewPrefs: SharedPreferences = openViewPrefs(initialPubkeyHex)
    private val viewSettingsPrefs = appContext.getSharedPreferences("wisp_settings", Context.MODE_PRIVATE)
    private val viewSettingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == KEY_STORY_VIEW_RECEIPTS_ENABLED && !interfacePrefs.isStoryViewReceiptsEnabled()) {
            synchronized(viewLock) {
                pendingViewReceipts.clear()
                saveStoryViewsLocked()
            }
        }
    }

    private val _storyGroups = MutableStateFlow<List<StoryAuthorGroup>>(emptyList())
    val storyGroups: StateFlow<List<StoryAuthorGroup>> = _storyGroups.asStateFlow()

    private val _trackedOwnStories = MutableStateFlow<List<TrackedOwnStory>>(emptyList())
    val trackedOwnStories: StateFlow<List<TrackedOwnStory>> = _trackedOwnStories.asStateFlow()
    private val _storyViews = MutableStateFlow<Map<String, List<StoryViewer>>>(emptyMap())
    val storyViews: StateFlow<Map<String, List<StoryViewer>>> = _storyViews.asStateFlow()

    private data class CleanupRecord(
        val id: String,
        val event: NostrEvent,
        val story: StoryItem,
        var keepOverride: Boolean? = null,
        var requested: Boolean = false,
        var relaysDone: Boolean = false,
        var mediaDone: Boolean = false,
        var attempts: Int = 0,
        var nextTrySeconds: Long = 0L,
        var deletedAtSeconds: Long? = null,
        var remainingHosts: List<String> = emptyList()
    ) {
        val done: Boolean get() = relaysDone && mediaDone

        fun keeps(defaultAutoDelete: Boolean): Boolean =
            keepOverride ?: if (story.asksToBeKept) true else !defaultAutoDelete

        fun status(nowSeconds: Long, defaultAutoDelete: Boolean): StoryCleanupStatus {
            if (done) return StoryCleanupStatus.DELETED
            if (keeps(defaultAutoDelete)) return StoryCleanupStatus.KEPT
            if (!requested && !story.isExpired(nowSeconds)) return StoryCleanupStatus.LIVE
            return if (attempts >= MAX_ATTEMPTS) StoryCleanupStatus.FAILED else StoryCleanupStatus.WAITING
        }

        fun toJson(): JSONObject = JSONObject().apply {
            put("event", event.toJson())
            keepOverride?.let { put("keep", it) }
            put("requested", requested)
            put("relays_done", relaysDone)
            put("media_done", mediaDone)
            put("attempts", attempts)
            put("next_try", nextTrySeconds)
            deletedAtSeconds?.let { put("deleted_at", it) }
            if (remainingHosts.isNotEmpty()) {
                put("media_left", JSONArray(remainingHosts))
            }
        }

        companion object {
            fun fromJson(obj: JSONObject): CleanupRecord? = runCatching {
                val eventJson = obj.optString("event").takeIf { it.isNotBlank() } ?: return null
                val event = NostrEvent.fromJson(eventJson)
                if (event.id != NostrEvent.computeId(event.pubkey, event.created_at, event.kind, event.tags, event.content)) {
                    return null
                }
                val story = Stories.tryParse(event) ?: return null
                val keep: Boolean? = if (obj.has("keep") && !obj.isNull("keep")) obj.optBoolean("keep") else null
                val hostsJson = obj.optJSONArray("media_left")
                val hosts = buildList {
                    if (hostsJson != null) {
                        for (i in 0 until hostsJson.length()) {
                            hostsJson.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                        }
                    }
                }
                CleanupRecord(
                    id = story.id,
                    event = event,
                    story = story,
                    keepOverride = keep,
                    requested = obj.optBoolean("requested", false),
                    relaysDone = obj.optBoolean("relays_done", false),
                    mediaDone = obj.optBoolean("media_done", false),
                    attempts = obj.optInt("attempts", 0),
                    nextTrySeconds = obj.optLong("next_try", 0L),
                    deletedAtSeconds = if (obj.has("deleted_at") && !obj.isNull("deleted_at")) obj.optLong("deleted_at") else null,
                    remainingHosts = hosts
                )
            }.getOrNull()
        }
    }


    init {
        viewSettingsPrefs.registerOnSharedPreferenceChangeListener(viewSettingsListener)
        loadFromPrefs()
        loadStoryViews()
    }

    fun setStoryViewReceiptSender(sender: suspend (authorPubkey: String, storyIds: List<String>) -> Boolean) {
        viewReceiptSender = sender
    }

    /** Persist the receipt before delivery; failed batches stay queued for the next Story view. */
    suspend fun reportStoryViewed(story: StoryItem) {
        val owner = currentUserPubkey ?: return
        if (story.author == owner || !Stories.HEX_64.matches(story.id) ||
            !Stories.HEX_64.matches(story.author)) return
        if (!interfacePrefs.isStoryViewReceiptsEnabled()) {
            clearPendingViewReceipts()
            return
        }
        synchronized(viewLock) {
            pruneViewReceiptQueueLocked(System.currentTimeMillis() / 1000L)
            if (story.id !in sentViewReceiptIds) {
                val queue = pendingViewReceipts.getOrPut(story.author) { LinkedHashMap() }
                if (story.id !in queue && pendingViewReceipts.values.sumOf { it.size } < MAX_PENDING_VIEW_RECEIPTS) {
                    queue[story.id] = System.currentTimeMillis() / 1000L
                }
                saveStoryViewsLocked()
            }
        }
        flushViewReceipts(story.author)
    }

    private suspend fun flushViewReceipts(authorPubkey: String) {
        viewReceiptMutex.withLock {
            while (interfacePrefs.isStoryViewReceiptsEnabled()) {
                val batch = synchronized(viewLock) {
                    pruneViewReceiptQueueLocked(System.currentTimeMillis() / 1000L)
                    pendingViewReceipts[authorPubkey]?.keys?.take(StoryViewReceipt.MAX_STORY_IDS).orEmpty()
                }
                if (batch.isEmpty()) break
                val sender = viewReceiptSender ?: break
                val delivered = runCatching { sender(authorPubkey, batch) }.getOrDefault(false)
                if (!delivered) break
                synchronized(viewLock) {
                    val remaining = pendingViewReceipts[authorPubkey]
                    batch.forEach { storyId ->
                        if (remaining?.remove(storyId) != null) sentViewReceiptIds.add(storyId)
                    }
                    if (remaining.isNullOrEmpty()) pendingViewReceipts.remove(authorPubkey)
                    while (sentViewReceiptIds.size > MAX_SENT_VIEW_RECEIPTS) {
                        sentViewReceiptIds.remove(sentViewReceiptIds.first())
                    }
                    saveStoryViewsLocked()
                }
            }
        }
    }

    private fun clearPendingViewReceipts() {
        synchronized(viewLock) {
            if (pendingViewReceipts.isNotEmpty()) {
                pendingViewReceipts.clear()
                saveStoryViewsLocked()
            }
        }
    }

    /** Accept only decrypted private kind-1417 receipts addressed to this account. */
    fun ingestStoryView(rumor: Nip17.Rumor): Boolean {
        val owner = currentUserPubkey ?: return false
        val receipt = StoryViewReceipt.parse(rumor, owner) ?: return false
        if (muteRepo?.isBlocked(receipt.viewerPubkey) == true) return false
        var changed = false
        synchronized(viewLock) {
            pruneViewReceiptQueueLocked(System.currentTimeMillis() / 1000L)
            receipt.storyIds.forEach { storyId ->
                val ownCreatedAt = ownStoryCreatedAt(storyId)
                when {
                    ownCreatedAt != null && receipt.viewedAt >= ownCreatedAt ->
                        changed = recordStoryViewerLocked(storyId, receipt.viewerPubkey, receipt.viewedAt) || changed
                    ownCreatedAt == null && deletedEventsRepo?.isDeleted(storyId) != true ->
                        changed = holdStoryViewerLocked(storyId, receipt.viewerPubkey, receipt.viewedAt) || changed
                }
            }
            if (changed) saveStoryViewsLocked()
        }
        return changed
    }

    fun viewersForStory(storyId: String): List<StoryViewer> = _storyViews.value[storyId].orEmpty()

    private fun ownStoryCreatedAt(storyId: String): Long? {
        storiesById[storyId]?.takeIf { it.author == currentUserPubkey }?.let { return it.createdAt }
        return synchronized(cleanupRecords) {
            cleanupRecords[storyId]?.story?.takeIf { it.author == currentUserPubkey }?.createdAt
        }
    }

    private fun recordStoryViewerLocked(storyId: String, viewer: String, viewedAt: Long): Boolean {
        val entries = viewersByStory.getOrPut(storyId) { LinkedHashMap() }
        if (viewer in entries || entries.size >= MAX_VIEWERS_PER_STORY) return false
        entries[viewer] = viewedAt
        publishStoryViewsLocked()
        return true
    }

    private fun holdStoryViewerLocked(storyId: String, viewer: String, viewedAt: Long): Boolean {
        val entries = heldViewersByStory.getOrPut(storyId) { LinkedHashMap() }
        if (viewer in entries) return false
        val total = heldViewersByStory.values.sumOf { it.size }
        val perViewer = heldViewersByStory.values.count { viewer in it }
        if (total >= MAX_HELD_STORY_VIEWS || perViewer >= MAX_HELD_PER_VIEWER) return false
        entries[viewer] = viewedAt
        return true
    }

    private fun verifyHeldStoryViews(story: StoryItem) {
        if (story.author != currentUserPubkey) return
        synchronized(viewLock) {
            val pending = heldViewersByStory.remove(story.id) ?: return
            pending.forEach { (viewer, at) ->
                if (at >= story.createdAt) recordStoryViewerLocked(story.id, viewer, at)
            }
            saveStoryViewsLocked()
        }
    }

    private fun publishStoryViewsLocked() {
        _storyViews.value = viewersByStory.mapValues { (_, entries) ->
            entries.map { (pubkey, at) -> StoryViewer(pubkey, at) }.sortedByDescending { it.viewedAt }
        }
    }

    private fun pruneViewReceiptQueueLocked(nowSeconds: Long) {
        val cutoff = nowSeconds - StoryViewReceipt.RETENTION_SECONDS
        viewersByStory.values.forEach { it.entries.removeAll { entry -> entry.value < cutoff } }
        viewersByStory.entries.removeAll { it.value.isEmpty() }
        heldViewersByStory.values.forEach { it.entries.removeAll { entry -> entry.value < cutoff } }
        heldViewersByStory.entries.removeAll { it.value.isEmpty() }
        pendingViewReceipts.values.forEach { it.entries.removeAll { entry -> entry.value < cutoff } }
        pendingViewReceipts.entries.removeAll { it.value.isEmpty() }
        if (viewersByStory.size > MAX_STORY_VIEW_ITEMS) {
            val keep = viewersByStory.entries.sortedByDescending { it.value.values.maxOrNull() ?: 0L }
                .take(MAX_STORY_VIEW_ITEMS).map { it.key }.toSet()
            viewersByStory.keys.retainAll(keep)
        }
        while (pendingViewReceipts.values.sumOf { it.size } > MAX_PENDING_VIEW_RECEIPTS) {
            val oldest = pendingViewReceipts.flatMap { (author, entries) ->
                entries.map { Triple(author, it.key, it.value) }
            }.minByOrNull { it.third } ?: break
            pendingViewReceipts[oldest.first]?.remove(oldest.second)
            if (pendingViewReceipts[oldest.first].isNullOrEmpty()) pendingViewReceipts.remove(oldest.first)
        }
    }

    private fun loadStoryViews() {
        synchronized(viewLock) {
            viewersByStory.clear()
            heldViewersByStory.clear()
            sentViewReceiptIds.clear()
            pendingViewReceipts.clear()
            val raw = viewPrefs.getString(KEY_STORY_VIEWS_JSON, null)
            if (!raw.isNullOrBlank()) runCatching {
                val root = JSONObject(raw)
                fun readEntries(container: JSONObject?, target: LinkedHashMap<String, LinkedHashMap<String, Long>>) {
                    if (container == null) return
                    val keys = container.keys()
                    while (keys.hasNext()) {
                        val storyId = keys.next().lowercase()
                        if (!Stories.HEX_64.matches(storyId)) continue
                        val entries = container.optJSONObject(storyId) ?: continue
                        val viewers = entries.keys()
                        while (viewers.hasNext()) {
                            val pubkey = viewers.next().lowercase()
                            val at = entries.optLong(pubkey, 0L)
                            if (Stories.HEX_64.matches(pubkey) && at > 0L) {
                                target.getOrPut(storyId) { LinkedHashMap() }[pubkey] = at
                            }
                        }
                    }
                }
                readEntries(root.optJSONObject("views"), viewersByStory)
                readEntries(root.optJSONObject("held"), heldViewersByStory)
                readEntries(root.optJSONObject("pending"), pendingViewReceipts)
                root.optJSONArray("sent")?.let { sent ->
                    for (i in 0 until sent.length()) {
                        sent.optString(i).lowercase().takeIf { Stories.HEX_64.matches(it) }?.let(sentViewReceiptIds::add)
                    }
                }
            }
            pruneViewReceiptQueueLocked(System.currentTimeMillis() / 1000L)
            publishStoryViewsLocked()
            saveStoryViewsLocked()
        }
    }

    private fun saveStoryViewsLocked() {
        fun writeEntries(source: Map<String, Map<String, Long>>): JSONObject = JSONObject().apply {
            source.forEach { (storyId, entries) ->
                val item = JSONObject()
                entries.forEach { (pubkey, at) -> item.put(pubkey, at) }
                put(storyId, item)
            }
        }
        val root = JSONObject()
            .put("version", 1)
            .put("views", writeEntries(viewersByStory))
            .put("held", writeEntries(heldViewersByStory))
            .put("pending", writeEntries(pendingViewReceipts))
            .put("sent", JSONArray(sentViewReceiptIds.toList()))
        viewPrefs.edit().putString(KEY_STORY_VIEWS_JSON, root.toString()).apply()
    }

    fun reload(newPubkey: String?) {
        currentUserPubkey = newPubkey
        storiesById.clear()
        synchronized(seenIds) { seenIds.clear() }
        synchronized(cleanupRecords) { cleanupRecords.clear() }
        seenPrefs = openSeenPrefs(newPubkey)
        cleanupPrefs = openCleanupPrefs(newPubkey)
        viewPrefs = openViewPrefs(newPubkey)
        synchronized(viewLock) {
            viewersByStory.clear()
            heldViewersByStory.clear()
            sentViewReceiptIds.clear()
            pendingViewReceipts.clear()
            publishStoryViewsLocked()
        }
        loadFromPrefs()
        loadStoryViews()
        rebuildGroups()
        publishCleanupState()
    }

    fun ingestEvent(event: NostrEvent): Boolean {
        val story = Stories.tryParse(event) ?: return false
        if (muteRepo?.isBlocked(story.author) == true) return false
        if (muteRepo?.isEventMuted(event) == true) return false
        if (deletedEventsRepo?.isEventDeleted(event) == true) return false

        val isOwn = currentUserPubkey != null && story.author == currentUserPubkey
        if (isOwn) {
            // Expired own stories are tracked too, so a story published from another
            // device (or by MiaLuna) is still taken down once its 24 hours are over.
            trackOwnStory(story, explicitKeep = if (story.asksToBeKept) true else null)
            verifyHeldStoryViews(story)
        }

        val now = System.currentTimeMillis() / 1000L
        if (story.isExpired(now)) return false

        val previous = storiesById.putIfAbsent(story.id, story)
        if (previous != null) return false
        rebuildGroups()
        return true
    }

    fun onDeletionEvent(deletionEvent: NostrEvent) {
        if (deletionEvent.kind != Nip09.KIND_DELETION) return
        val deletedIds = Nip09.getDeletedEventIds(deletionEvent)
        if (deletedIds.isEmpty()) return
        var groupsDirty = false
        var cleanupDirty = false
        val isOwnDeletion = currentUserPubkey != null && deletionEvent.pubkey == currentUserPubkey
        for (id in deletedIds) {
            val existing = storiesById[id]
            if (existing != null && existing.author == deletionEvent.pubkey) {
                storiesById.remove(id)
                deletedEventsRepo?.markDeleted(id)
                groupsDirty = true
            }
            if (isOwnDeletion) {
                synchronized(viewLock) {
                    viewersByStory.remove(id)
                    heldViewersByStory.remove(id)
                    pendingViewReceipts.values.forEach { it.remove(id) }
                    pendingViewReceipts.entries.removeAll { it.value.isEmpty() }
                    publishStoryViewsLocked()
                    saveStoryViewsLocked()
                }
                synchronized(cleanupRecords) {
                    cleanupRecords[id]?.let { rec ->
                        if (rec.event.pubkey == deletionEvent.pubkey && !rec.relaysDone) {
                            rec.relaysDone = true
                            cleanupDirty = true
                        }
                    }
                }
            }
        }
        if (groupsDirty) rebuildGroups()
        if (cleanupDirty) {
            saveCleanupRecords()
            publishCleanupState()
        }
    }

    fun purgeExpired() {
        val now = System.currentTimeMillis() / 1000L
        var removed = false
        val iter = storiesById.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            if (entry.value.isExpired(now) || deletedEventsRepo?.isDeleted(entry.key) == true) {
                iter.remove()
                removed = true
            }
        }
        if (removed) rebuildGroups()
        publishCleanupState()
    }

    fun markSeen(storyId: String) {
        val added = synchronized(seenIds) {
            if (!seenIds.add(storyId)) return@synchronized false
            while (seenIds.size > MAX_SEEN_IDS) {
                val first = seenIds.first()
                seenIds.remove(first)
            }
            seenPrefs.edit().putStringSet(KEY_SEEN_SET, seenIds.toSet()).apply()
            true
        }
        if (added) rebuildGroups()
    }

    fun isSeen(storyId: String): Boolean = synchronized(seenIds) { storyId in seenIds }

    fun storiesForAuthor(pubkey: String): List<StoryItem> {
        val now = System.currentTimeMillis() / 1000L
        return storiesById.values
            .filter {
                it.author == pubkey &&
                    !it.isExpired(now) &&
                    deletedEventsRepo?.isDeleted(it.id) != true &&
                    muteRepo?.isBlocked(it.author) != true
            }
            .sortedBy { it.createdAt }
    }

    suspend fun publishStory(
        rawBytes: ByteArray,
        sourceMime: String,
        isVideo: Boolean,
        dim: String?,
        durationSeconds: Double?,
        caption: String,
        title: String?,
        contentWarning: String?,
        overlays: List<StoryTextOverlay>,
        link: StoryPostLink?,
        keepStory: Boolean,
        signer: NostrSigner,
        relayPool: RelayPool,
        outboxRouter: OutboxRouter,
        blossomRepo: BlossomRepository
    ): Result<StoryItem> = runCatching {
        require(rawBytes.isNotEmpty()) { "Media file is empty" }
        if (isVideo) {
            require(rawBytes.size <= MAX_VIDEO_BYTES) { "Video exceeds the 80 MB story limit" }
        } else {
            require(rawBytes.size <= MAX_IMAGE_BYTES) { "Photo exceeds the 25 MB story limit" }
        }

        val (uploadBytes, uploadMime, uploadExt) = if (!isVideo) {
            MediaCompressor.compressForContent(rawBytes, sourceMime).asTriple()
        } else {
            Triple(rawBytes, sourceMime.ifBlank { "video/mp4" }, "mp4")
        }
        // `dim` describes the uploaded file (EXIF-rotated, maybe scaled down), since
        // readers place story texts on it.
        val uploadedDim = if (isVideo) dim else imageDimensions(uploadBytes) ?: dim
        val sha256 = Blossom.sha256Hex(uploadBytes)
        val mediaUrl = blossomRepo.uploadMedia(uploadBytes, uploadMime, uploadExt, signer)
        require(Stories.isUsableStoryMediaUrl(mediaUrl)) { "Blossom server returned an invalid story URL" }

        val now = System.currentTimeMillis() / 1000L
        val media = StoryMedia(
            url = mediaUrl,
            mimeType = uploadMime,
            sha256 = sha256,
            dim = uploadedDim,
            durationSeconds = durationSeconds
        )
        val tags = Stories.buildStoryTags(
            media = media,
            caption = caption,
            createdAtSeconds = now,
            title = title,
            contentWarning = contentWarning,
            overlays = overlays,
            link = link,
            keepStory = keepStory,
            includeClientTag = interfacePrefs.isClientTagEnabled()
        )
        val signedEvent = signer.signEvent(
            kind = Stories.KIND_STORY,
            content = caption,
            tags = tags,
            createdAt = now
        )
        val story = Stories.tryParse(signedEvent)
            ?: throw IllegalStateException("Signed event failed story validation")

        val broadcastCount = broadcastEvent(signedEvent, relayPool)
        if (broadcastCount == 0) {
            // The file is already on Blossom; without a confirmed relay the story
            // does not exist for anyone else, so report it instead of faking success.
            throw IllegalStateException("No relay confirmed the story")
        }

        storiesById[story.id] = story
        val explicitKeep: Boolean? = if (keepStory) true else if (!interfacePrefs.isAutoDeleteExpiredStories()) true else null
        trackOwnStory(story, explicitKeep = explicitKeep)
        rebuildGroups()
        story
    }

    suspend fun deleteStoryNow(
        storyId: String,
        signer: NostrSigner?,
        relayPool: RelayPool,
        outboxRouter: OutboxRouter,
        blossomRepo: BlossomRepository
    ): Result<Boolean> = runCatching {
        require(signer != null) { "Sign in to delete this story" }
        val existingStory = storiesById[storyId] ?: synchronized(cleanupRecords) { cleanupRecords[storyId]?.story }
            ?: throw IllegalStateException("Story not found")
        require(existingStory.author == signer.pubkeyHex) { "Only the author can delete this story" }

        val record = synchronized(cleanupRecords) {
            cleanupRecords.getOrPut(existingStory.id) {
                CleanupRecord(
                    id = existingStory.id,
                    event = existingStory.event,
                    story = existingStory
                )
            }.apply {
                keepOverride = false
                requested = true
                attempts = 0
                nextTrySeconds = 0L
            }
        }
        saveCleanupRecords()
        publishCleanupState()

        if (!record.relaysDone) {
            val deletionTags = Stories.buildBatchDeletionTags(listOf(existingStory))
            val deletionEvent = signer.signEvent(kind = Nip09.KIND_DELETION, content = "", tags = deletionTags)
            val sent = broadcastEvent(deletionEvent, relayPool)
            if (sent <= 0) {
                throw IllegalStateException("No relay accepted the NIP-09 deletion request")
            }
            record.relaysDone = true
            deletedEventsRepo?.markDeleted(existingStory.id)
            storiesById.remove(existingStory.id)
            rebuildGroups()
        }

        val leftHosts = deleteStoryBlobs(listOf(record), signer, relayPool, blossomRepo)
        if (leftHosts != null) {
            record.remainingHosts = leftHosts
            record.mediaDone = leftHosts.isEmpty()
        }
        if (record.done) {
            record.deletedAtSeconds = System.currentTimeMillis() / 1000L
        }
        saveCleanupRecords()
        publishCleanupState()
        record.done
    }

    fun setKeepOverride(storyId: String, keep: Boolean?) {
        synchronized(cleanupRecords) {
            val record = cleanupRecords[storyId] ?: return
            record.keepOverride = keep
            record.requested = false
            record.attempts = 0
            record.nextTrySeconds = 0L
        }
        saveCleanupRecords()
        publishCleanupState()
    }

    suspend fun runExpiredCleanup(
        askSigner: Boolean,
        activeSigner: NostrSigner?,
        keyRepo: KeyRepository,
        relayPool: RelayPool,
        outboxRouter: OutboxRouter,
        blossomRepo: BlossomRepository
    ): Boolean {
        val signerToUse = if (askSigner) {
            activeSigner
        } else {
            keyRepo.getKeypair()?.let { LocalSigner(it.privkey, it.pubkey) }
        } ?: return false

        if (!cleanupBusy.compareAndSet(false, true)) return false
        return try {
            cleanupMutex.withLock {
                val now = System.currentTimeMillis() / 1000L
                val defaultAutoDelete = interfacePrefs.isAutoDeleteExpiredStories()
                val myPubkey = signerToUse.pubkeyHex
                val due = synchronized(cleanupRecords) {
                    cleanupRecords.values.filter { rec ->
                        rec.event.pubkey == myPubkey &&
                            rec.status(now, defaultAutoDelete) == StoryCleanupStatus.WAITING &&
                            (askSigner || rec.nextTrySeconds <= now)
                    }.toList()
                }
                if (due.isEmpty()) return@withLock true

                val needRelays = due.filter { !it.relaysDone }
                if (needRelays.isNotEmpty()) {
                    for (chunk in needRelays.chunked(BATCH_SIZE)) {
                        runCatching {
                            val tags = Stories.buildBatchDeletionTags(chunk.map { it.story })
                            val del = signerToUse.signEvent(kind = Nip09.KIND_DELETION, content = "", tags = tags)
                            val sent = broadcastEvent(del, relayPool)
                            if (sent > 0) {
                                chunk.forEach { rec ->
                                    rec.relaysDone = true
                                    deletedEventsRepo?.markDeleted(rec.id)
                                    storiesById.remove(rec.id)
                                }
                            }
                        }
                    }
                    rebuildGroups()
                }

                // Files go only after a relay accepted the deletion request, as when
                // deleting a post: otherwise the in-use check below has nothing to read.
                val needMedia = due.filter { it.relaysDone && !it.mediaDone }
                if (needMedia.isNotEmpty()) {
                    val inUse = hashesInUseElsewhere(myPubkey, needMedia.map { it.id }.toSet(), relayPool)
                    if (inUse != null) {
                        for (rec in needMedia) {
                            val remaining = deleteStoryBlobs(listOf(rec), signerToUse, relayPool, blossomRepo, inUse)
                                ?: continue
                            rec.remainingHosts = remaining
                            rec.mediaDone = remaining.isEmpty()
                        }
                    }
                }

                for (rec in due) {
                    if (rec.done) {
                        rec.deletedAtSeconds = now
                    } else {
                        rec.attempts++
                        val delayMins = (15 shl (rec.attempts - 1).coerceIn(0, 5)).coerceAtMost(360)
                        rec.nextTrySeconds = now + delayMins * 60L
                    }
                }
                pruneCleanupRecordsLocked(now)
                saveCleanupRecords()
                publishCleanupState()
                due.all { it.done }
            }
        } finally {
            cleanupBusy.set(false)
        }
    }

    /**
     * BUD-02 deletes the files of [records] and returns the hosts that still hold
     * one, or null when it could not tell which files are still in use (no relay
     * answered): then nothing is deleted and the caller retries later.
     *
     * A file is left alone when a story this account keeps, a live story, or any
     * other post or the profile of the account still mentions its hash: Blossom
     * stores one file per hash, so deleting it would break that post too.
     */
    private suspend fun deleteStoryBlobs(
        records: List<CleanupRecord>,
        signer: NostrSigner,
        relayPool: RelayPool,
        blossomRepo: BlossomRepository,
        knownInUse: Set<String>? = null
    ): List<String>? {
        val targetIds = records.map { it.id }.toSet()
        val inUseOnRelays = knownInUse
            ?: hashesInUseElsewhere(signer.pubkeyHex, targetIds, relayPool)
            ?: return null
        val keptHashes = synchronized(cleanupRecords) {
            val now = System.currentTimeMillis() / 1000L
            val defaultAutoDelete = interfacePrefs.isAutoDeleteExpiredStories()
            cleanupRecords.values
                .filter { it.id !in targetIds }
                .filter {
                    val status = it.status(now, defaultAutoDelete)
                    status == StoryCleanupStatus.KEPT || status == StoryCleanupStatus.LIVE
                }
                .flatMap { it.story.media.allSha256Hashes() }
                .toSet()
        } + inUseOnRelays

        val remainingHosts = linkedSetOf<String>()
        for (rec in records) {
            for (url in rec.story.media.allMediaUrls()) {
                val parsed = url.toHttpUrlOrNull() ?: continue
                val hash = Blossom.extractSha256FromUrl(url) ?: rec.story.media.sha256?.lowercase() ?: continue
                if (hash in keptHashes) continue
                val serverBase = "https://${parsed.host}" + if (parsed.port != 443) ":${parsed.port}" else ""
                val ok = blossomRepo.deleteBlob(serverBase, hash, signer)
                if (!ok) remainingHosts.add(parsed.host)
            }
        }
        return remainingHosts.toList().sorted()
    }

    /**
     * Hashes that another event of [authorPubkey] (posts, live stories, profile)
     * still mentions, read from the account's relays. Mirrors MiaLuna's
     * `_usedByOtherPosts`: expired stories and deleted events do not count.
     * Returns null when no relay answered.
     */
    private suspend fun hashesInUseElsewhere(
        authorPubkey: String,
        excludedIds: Set<String>,
        relayPool: RelayPool
    ): Set<String>? = coroutineScope {
        val targets = (relayPool.getWriteRelayUrls() + relayPool.getReadRelayUrls())
            .filter { RelayConfig.isValidUrl(it) }
            .distinct()
        if (targets.isEmpty()) return@coroutineScope null

        val subId = "story-inuse-${inUseSequence.incrementAndGet()}"
        val request = ClientMessage.req(
            subId,
            listOf(
                Filter(kinds = IN_USE_KINDS, authors = listOf(authorPubkey), limit = IN_USE_LIMIT),
                Filter(kinds = listOf(0), authors = listOf(authorPubkey), limit = 1)
            )
        )
        val used = ConcurrentHashMap.newKeySet<String>()
        val scannedEventIds = ConcurrentHashMap.newKeySet<String>()
        val sent = ConcurrentHashMap.newKeySet<String>()
        val answered = ConcurrentHashMap.newKeySet<String>()
        val now = System.currentTimeMillis() / 1000L

        val events = launch(start = CoroutineStart.UNDISPATCHED) {
            relayPool.relayEvents.filter { it.subscriptionId == subId }.collect { frame ->
                val event = frame.event
                if (event.pubkey != authorPubkey || event.id in excludedIds) return@collect
                if (deletedEventsRepo?.isDeleted(event.id) == true) return@collect
                if (event.kind in IN_USE_KINDS) scannedEventIds.add(event.id)
                if (Stories.isStoryEvent(event)) {
                    // An expired story is not shown any more, even if a relay ignores NIP-40.
                    val story = Stories.tryParse(event) ?: return@collect
                    if (story.isExpired(now)) return@collect
                }
                used.addAll(Stories.blobHashesReferencedBy(event))
            }
        }
        val eose = launch(start = CoroutineStart.UNDISPATCHED) {
            relayPool.relayEoseSignals.filter { it.subscriptionId == subId }
                .collect { answered.add(it.relayUrl) }
        }
        try {
            targets.forEach { url ->
                if (relayPool.sendToRelayOrEphemeral(url, request, skipBadCheck = true)) sent.add(url)
            }
            if (sent.isEmpty()) return@coroutineScope null
            withTimeoutOrNull(IN_USE_TIMEOUT_MS) {
                while (answered.count { it in sent } < sent.size) delay(100L)
            }
            delay(IN_USE_GRACE_MS)
            val completed = mayDeleteStoryMedia(
                targetRelayCount = targets.size,
                sentRelayCount = sent.size,
                answeredRelayCount = answered.count { it in sent },
                scannedEventCount = scannedEventIds.size
            )
            if (completed) used.toSet() else null
        } finally {
            val close = ClientMessage.close(subId)
            sent.forEach { url -> relayPool.sendToRelayOrEphemeral(url, close, skipBadCheck = true) }
            events.cancelAndJoin()
            eose.cancelAndJoin()
        }
    }

    /**
     * Stories go to the write relays, like any note. A deletion request goes to
     * every connected relay: the story may have reached a read relay through
     * another client. Returns the number of relays sent to when at least one
     * relay answered OK, otherwise 0.
     */
    private suspend fun broadcastEvent(
        event: NostrEvent,
        relayPool: RelayPool
    ): Int = withContext(Dispatchers.IO) {
        val msg = ClientMessage.event(event)
        val send: suspend () -> Int = if (event.kind == Nip09.KIND_DELETION) {
            { relayPool.sendToAllRelays(msg) }
        } else {
            { relayPool.sendToWriteRelays(msg) }
        }
        var outcome = relayPool.publishWithConfirmation(event.id, send = send)
        if (!outcome.confirmed && relayPool.ensureWriteRelaysConnected(timeoutMs = 5_000L) > 0) {
            outcome = relayPool.publishWithConfirmation(event.id, send = send)
        }
        if (outcome.confirmed) outcome.sentCount else 0
    }

    private fun imageDimensions(bytes: ByteArray): String? {
        val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        return if (opts.outWidth > 0 && opts.outHeight > 0) "${opts.outWidth}x${opts.outHeight}" else null
    }

    private fun trackOwnStory(story: StoryItem, explicitKeep: Boolean?) {
        val now = System.currentTimeMillis() / 1000L
        synchronized(cleanupRecords) {
            val existing = cleanupRecords[story.id]
            if (existing == null) {
                cleanupRecords[story.id] = CleanupRecord(
                    id = story.id,
                    event = story.event,
                    story = story,
                    keepOverride = explicitKeep
                )
            } else if (explicitKeep != null && existing.keepOverride == null) {
                existing.keepOverride = explicitKeep
            } else {
                // Relays resend the same story on every subscription: nothing to save.
                return
            }
            pruneCleanupRecordsLocked(now)
        }
        saveCleanupRecords()
        publishCleanupState()
    }

    private fun rebuildGroups() {
        val now = System.currentTimeMillis() / 1000L
        val myPubkey = currentUserPubkey
        val seenSnapshot = synchronized(seenIds) { seenIds.toSet() }
        val grouped = storiesById.values
            .asSequence()
            .filter { !it.isExpired(now) && deletedEventsRepo?.isDeleted(it.id) != true && muteRepo?.isBlocked(it.author) != true }
            .groupBy { it.author }
            .map { (author, items) ->
                val ordered = items.sortedBy { it.createdAt }
                val hasUnseen = ordered.any { it.id !in seenSnapshot }
                StoryAuthorGroup(
                    pubkey = author,
                    stories = ordered,
                    hasUnseen = hasUnseen,
                    latestCreatedAt = ordered.last().createdAt
                )
            }
            .sortedWith(
                compareByDescending<StoryAuthorGroup> { it.pubkey == myPubkey }
                    .thenByDescending { it.hasUnseen }
                    .thenByDescending { it.latestCreatedAt }
            )
        _storyGroups.value = grouped
    }

    private fun publishCleanupState() {
        val now = System.currentTimeMillis() / 1000L
        val defaultAutoDelete = interfacePrefs.isAutoDeleteExpiredStories()
        val list = synchronized(cleanupRecords) {
            cleanupRecords.values.map { rec ->
                TrackedOwnStory(
                    story = rec.story,
                    status = rec.status(now, defaultAutoDelete),
                    keepOverride = rec.keepOverride,
                    relaysDone = rec.relaysDone,
                    mediaDone = rec.mediaDone,
                    remainingHosts = rec.remainingHosts
                )
            }.sortedByDescending { it.story.createdAt }
        }
        _trackedOwnStories.value = list
    }

    private fun pruneCleanupRecordsLocked(now: Long) {
        val iter = cleanupRecords.entries.iterator()
        while (iter.hasNext()) {
            val rec = iter.next().value
            if (rec.done && (rec.deletedAtSeconds ?: now) < now - REMEMBERED_SECONDS) {
                iter.remove()
            }
        }
        // Never discard an unfinished record: that would silently lose a pending
        // NIP-09 or Blossom retry. Completed records are the only safe candidates.
        while (cleanupRecords.size > MAX_CLEANUP_ENTRIES) {
            val dropKey = cleanupRecords.entries.firstOrNull { it.value.done }?.key ?: break
            cleanupRecords.remove(dropKey)
        }
    }

    private fun loadFromPrefs() {
        val savedSeen = seenPrefs.getStringSet(KEY_SEEN_SET, emptySet()).orEmpty()
        synchronized(seenIds) {
            seenIds.clear()
            seenIds.addAll(savedSeen.take(MAX_SEEN_IDS))
        }
        val rawJson = cleanupPrefs.getString(KEY_CLEANUP_JSON, null)
        if (!rawJson.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(rawJson)
                synchronized(cleanupRecords) {
                    cleanupRecords.clear()
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val rec = CleanupRecord.fromJson(obj) ?: continue
                        cleanupRecords[rec.id] = rec
                        if (!rec.story.isExpired() && deletedEventsRepo?.isDeleted(rec.id) != true) {
                            storiesById[rec.id] = rec.story
                        }
                    }
                }
            }
        }
        rebuildGroups()
        publishCleanupState()
    }

    private fun saveCleanupRecords() {
        val serialized = synchronized(cleanupRecords) {
            JSONArray().apply {
                cleanupRecords.values.forEach { put(it.toJson()) }
            }.toString()
        }
        cleanupPrefs.edit().putString(KEY_CLEANUP_JSON, serialized).apply()
    }

    private fun openSeenPrefs(pubkeyHex: String?): SharedPreferences {
        val suffix = pubkeyHex?.take(16) ?: "anon"
        return appContext.getSharedPreferences("wisp_story_seen_$suffix", Context.MODE_PRIVATE)
    }

    private fun openCleanupPrefs(pubkeyHex: String?): SharedPreferences {
        val suffix = pubkeyHex?.take(16) ?: "anon"
        return appContext.getSharedPreferences("wisp_story_cleanup_$suffix", Context.MODE_PRIVATE)
    }

    private fun openViewPrefs(pubkeyHex: String?): SharedPreferences {
        val suffix = pubkeyHex?.take(16) ?: "anon"
        return appContext.getSharedPreferences("wisp_story_views_$suffix", Context.MODE_PRIVATE)
    }

    companion object {
        private const val TAG = "StoryRepo"
        private const val KEY_SEEN_SET = "seen_ids"
        private const val KEY_CLEANUP_JSON = "records"
        private const val KEY_STORY_VIEWS_JSON = "receipts"
        private const val KEY_STORY_VIEW_RECEIPTS_ENABLED = "story_view_receipts_enabled"
        private const val MAX_STORY_VIEW_ITEMS = 400
        private const val MAX_VIEWERS_PER_STORY = 2000
        private const val MAX_HELD_STORY_VIEWS = 600
        private const val MAX_HELD_PER_VIEWER = 60
        private const val MAX_PENDING_VIEW_RECEIPTS = 400
        private const val MAX_SENT_VIEW_RECEIPTS = 800
        private const val MAX_SEEN_IDS = 1000
        private const val MAX_CLEANUP_ENTRIES = 200
        private const val MAX_ATTEMPTS = 8
        private const val BATCH_SIZE = 50
        private const val REMEMBERED_SECONDS = 30L * 86_400L
        private const val MAX_IMAGE_BYTES = 25 * 1024 * 1024
        private const val MAX_VIDEO_BYTES = 80 * 1024 * 1024

        /** Kinds whose media may share a Blossom file with a story. */
        private val IN_USE_KINDS = listOf(1, 20, 21, 22, 1063, 1418, 30023, 30402, 34235, 34236)
        private const val IN_USE_LIMIT = 300

        /** Only a complete, non-truncated scan of every target relay may authorize deletion. */
        internal fun mayDeleteStoryMedia(
            targetRelayCount: Int,
            sentRelayCount: Int,
            answeredRelayCount: Int,
            scannedEventCount: Int
        ): Boolean =
            targetRelayCount > 0 &&
                sentRelayCount == targetRelayCount &&
                answeredRelayCount == sentRelayCount &&
                scannedEventCount < IN_USE_LIMIT

        private const val IN_USE_TIMEOUT_MS = 8_000L
        private const val IN_USE_GRACE_MS = 250L
        private val inUseSequence = AtomicLong()
    }
}