package com.darkwisp.app.repo

import com.darkwisp.app.ml.NSpamClassifier
import android.content.Context
import android.util.Log
import com.darkwisp.app.ml.NSpamWeights
import com.darkwisp.app.ml.NoteInput
import com.darkwisp.app.nostr.Nip10
import com.darkwisp.app.nostr.Nip22
import com.darkwisp.app.nostr.NostrEvent

/** One in-process model instance shared by FeedViewModel and the background notification service. */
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

/** Score an author's cached public notes, reusing the same bounded cache in every surface. */
internal fun scoreSpamAuthor(
    pubkey: String,
    notes: List<NostrEvent>,
    classifier: NSpamClassifier,
    cache: SpamAuthorCache
): Float? {
    if (notes.isEmpty()) return null
    cache.get(pubkey, notes.size)?.let { return it }
    val inputs = notes.map { event -> NoteInput(event.content, event.tags, event.created_at) }
    val score = classifier.score(inputs) ?: return null
    cache.put(pubkey, score, inputs.size)
    return score
}
