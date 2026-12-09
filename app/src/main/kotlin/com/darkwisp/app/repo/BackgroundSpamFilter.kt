package com.darkwisp.app.repo

import android.content.Context
import android.util.Log
import com.darkwisp.app.db.EventPersistence
import com.darkwisp.app.db.WispObjectBox
import com.darkwisp.app.ml.NSpamClassifier
import com.darkwisp.app.nostr.NostrEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/**
 * Applies the same account-level NSpam policy to notifications received while the UI is closed.
 *
 * The author sample is assembled from persisted notes, bounded public history fetched from the
 * source/read relays, and the just-arrived kind-1 event. Missing sources remain fail-open, but
 * absence of ObjectBox history alone no longer bypasses relay history retrieval.
 */
internal class BackgroundSpamFilter(
    context: Context,
    private val userPubkey: String,
    private val relayClient: OkHttpClient,
    private val readRelays: List<String>
) : AutoCloseable {
    private val appContext = context.applicationContext
    private val safetyPreferences = SafetyPreferences(appContext, userPubkey)
    private val contactRepository = ContactRepository(appContext, userPubkey)
    private val authorCache = SpamAuthorCache.shared
    private val feedbackRepository = NSpamFeedbackRepository(appContext, userPubkey)

    @Volatile private var closed = false
    @Volatile private var persistence: EventPersistence? = null

    suspend fun shouldSuppress(event: NostrEvent, sourceRelayUrl: String): Boolean {
        if (closed || !isSpamModerationCandidate(event)) return false
        return withContext(Dispatchers.IO) {
            if (closed) return@withContext false

            safetyPreferences.reload(userPubkey)
            contactRepository.reload(userPubkey)

            if (feedbackRepository.isFalsePositive(event.id)) return@withContext false
            if (feedbackRepository.shouldSuppress(event)) return@withContext true

            val spamEnabled = safetyPreferences.spamFilterEnabled.value
            val isFollowing = contactRepository.isFollowing(event.pubkey)
            val isSafelisted = safetyPreferences.isSpamSafelisted(event.pubkey)
            if (!spamEnabled || event.pubkey == userPubkey || isFollowing || isSafelisted) {
                return@withContext false
            }

            val persistedNotes = runCatching {
                loadPersistence()?.getEventsByAuthorAndKind(event.pubkey, kind = 1, limit = MAX_AUTHOR_NOTES)
                    .orEmpty()
            }.onFailure {
                Log.w(TAG, "Unable to read persisted author history for Android spam moderation", it)
            }.getOrDefault(emptyList())

            val localSample = mergeSpamAuthorHistory(
                pubkey = event.pubkey,
                persistedNotes = persistedNotes,
                remoteNotes = emptyList(),
                currentEvent = event
            )
            val remoteNotes = if (localSample.size < MAX_AUTHOR_NOTES) {
                fetchRemoteAuthorHistory(event.pubkey, sourceRelayUrl)
            } else {
                emptyList()
            }
            val notes = mergeSpamAuthorHistory(
                pubkey = event.pubkey,
                persistedNotes = persistedNotes,
                remoteNotes = remoteNotes,
                currentEvent = event
            )
            if (notes.isEmpty()) {
                Log.d(TAG, "NSpam background decision: no public author history available")
                return@withContext false
            }

            val model = loadClassifier() ?: run {
                Log.w(TAG, "NSpam background decision: classifier unavailable; allowing notification")
                return@withContext false
            }
            val score = scoreSpamAuthor(event.pubkey, notes, model, authorCache)
            val suppress = shouldHideSpamAuthor(
                pubkey = event.pubkey,
                currentUserPubkey = userPubkey,
                isFollowing = isFollowing,
                isSafelisted = isSafelisted,
                spamFilterEnabled = spamEnabled,
                score = score
            )
            Log.d(
                TAG,
                "NSpam background decision author=${event.pubkey.take(8)} notes=${notes.size} " +
                    "score=${score?.let { "%.3f".format(java.util.Locale.US, it) } ?: "unavailable"} " +
                    "suppressed=$suppress"
            )
            suppress
        }
    }

    /**
     * Query at most two configured public read relays in parallel. Each request is bounded by
     * a short timeout and asks only for the author's public kind-1 notes.
     */
    private suspend fun fetchRemoteAuthorHistory(
        authorPubkey: String,
        sourceRelayUrl: String
    ): List<NostrEvent> {
        val relays = (listOf(sourceRelayUrl) + readRelays)
            .filter { it.startsWith("wss://") || it.startsWith("ws://") }
            .distinct()
            .take(MAX_REMOTE_RELAYS)
        if (relays.isEmpty()) return emptyList()

        return coroutineScope {
            relays.map { relay ->
                async { queryRelayForAuthorHistory(relay, authorPubkey) }
            }.awaitAll()
                .flatten()
                .distinctBy { it.id }
                .sortedByDescending { it.created_at }
                .take(MAX_AUTHOR_NOTES)
        }
    }

    private suspend fun queryRelayForAuthorHistory(
        relayUrl: String,
        authorPubkey: String
    ): List<NostrEvent> {
        val events = linkedMapOf<String, NostrEvent>()
        val eventsLock = Any()
        fun snapshot(): List<NostrEvent> = synchronized(eventsLock) { events.values.toList() }

        val subscriptionId = "nspam_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val response = CompletableDeferred<List<NostrEvent>>()
        val socketRef = AtomicReference<WebSocket?>(null)
        response.invokeOnCompletion {
            socketRef.getAndSet(null)?.close(1000, "NSpam history lookup complete")
        }

        val relayFilter = JSONObject()
            .put("kinds", JSONArray().put(1))
            .put("authors", JSONArray().put(authorPubkey))
            .put("limit", MAX_AUTHOR_NOTES)

        val socket = runCatching {
            relayClient.newWebSocket(
                Request.Builder().url(relayUrl).build(),
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, responseInfo: Response) {
                        if (response.isCompleted) {
                            webSocket.close(1000, "NSpam history lookup cancelled")
                            return
                        }
                        val request = JSONArray()
                            .put("REQ")
                            .put(subscriptionId)
                            .put(relayFilter)
                            .toString()
                        if (!webSocket.send(request)) response.complete(snapshot())
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        if (response.isCompleted) return
                        try {
                            val frame = JSONArray(text)
                            when (frame.optString(0)) {
                                "EVENT" -> {
                                    if (frame.length() < 3 || frame.optString(1) != subscriptionId) return
                                    val eventObject = frame.optJSONObject(2) ?: return
                                    val candidate = runCatching {
                                        NostrEvent.fromJson(eventObject.toString())
                                    }.getOrNull() ?: return
                                    if (
                                        candidate.kind == 1 &&
                                        candidate.pubkey == authorPubkey &&
                                        candidate.id.isNotBlank() &&
                                        candidate.verifySignature()
                                    ) {
                                        synchronized(eventsLock) { events[candidate.id] = candidate }
                                    }
                                }
                                "EOSE", "CLOSED" -> {
                                    if (frame.length() >= 2 && frame.optString(1) == subscriptionId) {
                                        response.complete(snapshot())
                                    }
                                }
                            }
                        } catch (error: Exception) {
                            Log.d(TAG, "Ignoring malformed NSpam history relay frame", error)
                        }
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, responseInfo: Response?) {
                        response.complete(snapshot())
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        if (!response.isCompleted) response.complete(snapshot())
                    }
                }
            )
        }.getOrNull() ?: return emptyList()

        socketRef.set(socket)
        return try {
            withTimeoutOrNull(REMOTE_HISTORY_TIMEOUT_MS) { response.await() } ?: snapshot()
        } finally {
            socketRef.getAndSet(null)?.close(1000, "NSpam history lookup finished")
        }
    }

    private fun loadClassifier(): NSpamClassifier? =
        SpamModerationRuntime.loadClassifier(appContext)

    @Synchronized
    private fun loadPersistence(): EventPersistence? {
        persistence?.let { return it }
        val loaded = runCatching {
            synchronized(WispObjectBox) {
                if (!WispObjectBox.isInitialized) WispObjectBox.init(appContext)
            }
            EventPersistence(userPubkey)
        }.onFailure {
            Log.w(TAG, "Unable to open local event history for Android spam moderation", it)
        }.getOrNull() ?: return null
        persistence = loaded
        return loaded
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        persistence?.close()
        persistence = null
    }

    private companion object {
        const val TAG = "PostillaSpamFilter"
        const val MAX_AUTHOR_NOTES = 10
        const val MAX_REMOTE_RELAYS = 2
        const val REMOTE_HISTORY_TIMEOUT_MS = 1800L
    }
}
