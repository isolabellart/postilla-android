package com.darkwisp.app.repo

import android.util.LruCache
import com.darkwisp.app.nostr.NostrEvent

class SpamAuthorCache(maxEntries: Int = 2000) {
    private val cache = LruCache<String, CacheEntry>(maxEntries)

    data class CacheEntry(
        val score: Float,
        val noteCount: Int,
        val noteFingerprint: String? = null
    )

    /**
     * Legacy count-based lookup retained for compatibility with older call sites.
     * New moderation paths should use the exact sample overload below.
     */
    fun get(pubkey: String, currentNoteCount: Int = 0): Float? {
        val entry = cache.get(pubkey) ?: return null
        if (entry.noteFingerprint != null) return null
        if (entry.noteCount < RESCORE_THRESHOLD && currentNoteCount >= RESCORE_THRESHOLD) return null
        return entry.score
    }

    fun get(pubkey: String, notes: List<NostrEvent>): Float? {
        val entry = cache.get(pubkey) ?: return null
        val fingerprint = spamAuthorHistoryFingerprint(notes)
        return entry.score.takeIf { entry.noteFingerprint == fingerprint }
    }

    fun put(pubkey: String, score: Float, noteCount: Int) {
        cache.put(pubkey, CacheEntry(score, noteCount))
    }

    fun put(pubkey: String, score: Float, notes: List<NostrEvent>) {
        cache.put(
            pubkey,
            CacheEntry(
                score = score,
                noteCount = notes.size,
                noteFingerprint = spamAuthorHistoryFingerprint(notes)
            )
        )
    }

    companion object {
        /** Process-wide cache shared by foreground UI and the Android notification service. */
        val shared = SpamAuthorCache()

        private const val RESCORE_THRESHOLD = 5
    }
}
