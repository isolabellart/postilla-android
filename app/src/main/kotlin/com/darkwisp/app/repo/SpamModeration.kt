package com.darkwisp.app.repo

import android.content.Context
import android.util.Log
import com.darkwisp.app.ml.NSpamClassifier
import com.darkwisp.app.ml.NSpamWeights
import com.darkwisp.app.ml.NoteInput
import com.darkwisp.app.nostr.Nip10
import com.darkwisp.app.nostr.Nip22
import com.darkwisp.app.nostr.NostrEvent

/** One in-process model instance shared by FeedViewModel and the Android notification service. */
internal object SpamModerationRuntime {
    @Volatile private var sharedClassifier: NSpamClassifier? = null
    @Volatile private var initializationAttempted = false

    @Synchronized
    fun loadClassifier(context: Context): NSpamClassifier? {
        sharedClassifier?.let { return it }
        if (initializationAttempted) return null
        initializationAttempted = true
        val loaded = runCatching {
            NSpamClassifier(NSpamWeights.loadFromAssets(context.applicationContext))
        }.onFailure {
            Log.e("NSpam", "Failed to load NSpam weights", it)
        }.getOrNull()
        sharedClassifier = loaded
        return loaded
    }
}

/** Shared author-level spam decision used by feed threads and Marketplace discussions. */
internal const val SPAM_AUTHOR_SCORE_THRESHOLD = 0.7f

internal fun shouldHideSpamAuthor(
    pubkey: String,
    currentUserPubkey: String?,
    isFollowing: Boolean,
    isSafelisted: Boolean,
    spamFilterEnabled: Boolean,
    score: Float?
): Boolean =
    spamFilterEnabled &&
        pubkey != currentUserPubkey &&
        !isFollowing &&
        !isSafelisted &&
        score != null &&
        score >= SPAM_AUTHOR_SCORE_THRESHOLD

/**
 * Matches exactly the reply/comment events that the in-app NSpam moderation scores.
 * Standalone mentions and quote posts are deliberately not treated as spam replies.
 */
internal fun isSpamModerationCandidate(event: NostrEvent): Boolean = when (event.kind) {
    1 -> !event.tags.any { it.size >= 2 && it[0] == "q" } &&
        Nip10.getReplyTargetWithHint(event) != null
    Nip22.KIND_COMMENT -> Nip22.getAddressableRootTag(event) != null
    else -> false
}

/**
 * Merge one author's public kind-1 history into the exact bounded sample used by NSpam.
 * The current event is included when it is itself a public kind-1 note (a new reply).
 */
internal fun mergeSpamAuthorHistory(
    pubkey: String,
    persistedNotes: List<NostrEvent>,
    remoteNotes: List<NostrEvent>,
    currentEvent: NostrEvent? = null,
    limit: Int = 10
): List<NostrEvent> {
    if (pubkey.isBlank() || limit <= 0) return emptyList()
    return (persistedNotes + remoteNotes + listOfNotNull(currentEvent))
        .asSequence()
        .filter { it.pubkey == pubkey && it.kind == 1 && it.id.isNotBlank() }
        .distinctBy { it.id }
        .sortedWith(compareByDescending<NostrEvent> { it.created_at }.thenBy { it.id })
        .take(limit)
        .toList()
}

/** Stable identity of the note set, independent of collection order. */
internal fun spamAuthorHistoryFingerprint(notes: List<NostrEvent>): String =
    notes.asSequence()
        .filter { it.kind == 1 && it.id.isNotBlank() }
        .distinctBy { it.id }
        .sortedWith(compareByDescending<NostrEvent> { it.created_at }.thenBy { it.id })
        .joinToString("|") { it.id }

/** Score an author's public kind-1 notes and cache the exact event sample used. */
internal fun scoreSpamAuthor(
    pubkey: String,
    notes: List<NostrEvent>,
    classifier: NSpamClassifier,
    cache: SpamAuthorCache
): Float? {
    val sample = notes.asSequence()
        .filter { it.pubkey == pubkey && it.kind == 1 && it.id.isNotBlank() }
        .distinctBy { it.id }
        .sortedWith(compareByDescending<NostrEvent> { it.created_at }.thenBy { it.id })
        .take(10)
        .toList()
    if (sample.isEmpty()) return null
    cache.get(pubkey, sample)?.let { return it }
    val inputs = sample.map { event -> NoteInput(event.content, event.tags, event.created_at) }
    val score = classifier.score(inputs) ?: return null
    cache.put(pubkey, score, sample)
    return score
}
