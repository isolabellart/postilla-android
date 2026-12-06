package com.darkwisp.app.repo

import android.content.Context
import android.util.Log
import com.darkwisp.app.db.EventPersistence
import com.darkwisp.app.db.WispObjectBox
import com.darkwisp.app.ml.NSpamClassifier
import com.darkwisp.app.ml.NSpamWeights
import com.darkwisp.app.nostr.NostrEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Applies the same account-level NSpam policy to notifications received while the UI is closed.
 * It reads only the author's locally persisted public kind-1 history; when that history or
 * the model is unavailable, it fails open so a legitimate notification is not silently lost.
 */
internal class BackgroundSpamFilter(
    context: Context,
    private val userPubkey: String
) : AutoCloseable {
    private val appContext = context.applicationContext
    private val safetyPreferences = SafetyPreferences(appContext, userPubkey)
    private val contactRepository = ContactRepository(appContext, userPubkey)
    private val authorCache = SpamAuthorCache.shared

    @Volatile private var closed = false
    @Volatile private var classifier: NSpamClassifier? = null
    @Volatile private var persistence: EventPersistence? = null

    suspend fun shouldSuppress(event: NostrEvent): Boolean {
        if (closed || !isSpamModerationCandidate(event)) return false
        return withContext(Dispatchers.IO) {
            if (closed) return@withContext false

            // Refresh account-scoped preferences: they may have changed while the service stayed alive.
            safetyPreferences.reload(userPubkey)
            contactRepository.reload(userPubkey)

            val spamEnabled = safetyPreferences.spamFilterEnabled.value
            val isFollowing = contactRepository.isFollowing(event.pubkey)
            val isSafelisted = safetyPreferences.isSpamSafelisted(event.pubkey)
            if (!spamEnabled || event.pubkey == userPubkey || isFollowing || isSafelisted) {
                return@withContext false
            }

            val model = loadClassifier() ?: return@withContext false
            val store = loadPersistence() ?: return@withContext false
            val notes = store.getEventsByAuthorAndKind(event.pubkey, kind = 1, limit = 10)
            // Prefer a score already computed by the foreground feed/thread when available.
            val score = authorCache.get(event.pubkey, notes.size)
                ?: scoreSpamAuthor(event.pubkey, notes, model, authorCache)

            shouldHideSpamAuthor(
                pubkey = event.pubkey,
                currentUserPubkey = userPubkey,
                isFollowing = isFollowing,
                isSafelisted = isSafelisted,
                spamFilterEnabled = spamEnabled,
                score = score
            )
        }
    }

    @Synchronized
    private fun loadClassifier(): NSpamClassifier? {
        classifier?.let { return it }
        val loaded = runCatching {
            NSpamClassifier(NSpamWeights.loadFromAssets(appContext))
        }.onFailure {
            Log.w(TAG, "Unable to load NSpam model for Android notifications", it)
        }.getOrNull() ?: return null
        classifier = loaded
        return loaded
    }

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
    }
}
