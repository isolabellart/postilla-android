package com.darkwisp.app.repo

import com.darkwisp.app.nostr.NostrEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpamModerationTest {
    @Test
    fun highScoreUnfollowedAuthorIsHiddenWhenFilterIsEnabled() {
        assertTrue(shouldHideSpamAuthor("stranger", "me", false, false, true, 0.9f))
    }

    @Test
    fun followedSafelistedOwnAndLowScoreAuthorsRemainVisible() {
        assertFalse(shouldHideSpamAuthor("stranger", "me", true, false, true, 0.9f))
        assertFalse(shouldHideSpamAuthor("stranger", "me", false, true, true, 0.9f))
        assertFalse(shouldHideSpamAuthor("me", "me", false, false, true, 0.9f))
        assertFalse(shouldHideSpamAuthor("stranger", "me", false, false, true, 0.69f))
        assertFalse(shouldHideSpamAuthor("stranger", "me", false, false, false, 0.99f))
        assertFalse(shouldHideSpamAuthor("stranger", "me", false, false, true, null))
    }

    @Test
    fun backgroundNotificationsUseTheSameReplyOnlySpamScope() {
        val nip10Reply = event(1, listOf(listOf("e", "root", "", "reply")))
        val plainMention = event(1, listOf(listOf("p", "recipient")))
        val quote = event(1, listOf(listOf("e", "quoted", "", "mention"), listOf("q", "quoted")))
        val nip22Comment = event(1111, listOf(listOf("A", "30402:author:listing")))
        val standaloneNip22Event = event(1111, listOf(listOf("p", "recipient")))

        assertTrue(isSpamModerationCandidate(nip10Reply))
        assertFalse(isSpamModerationCandidate(plainMention))
        assertFalse(isSpamModerationCandidate(quote))
        assertTrue(isSpamModerationCandidate(nip22Comment))
        assertFalse(isSpamModerationCandidate(standaloneNip22Event))
    }

    @Test
    fun backgroundHistoryIncludesCurrentReplyAndMergesLocalAndRemoteNotes() {
        val author = "11".repeat(32)
        val oldLocal = event(1, emptyList(), id = "01".repeat(32), pubkey = author, createdAt = 10L)
        val remote = event(1, emptyList(), id = "02".repeat(32), pubkey = author, createdAt = 20L)
        val currentReply = event(
            1,
            listOf(listOf("e", "root", "", "reply")),
            id = "03".repeat(32),
            pubkey = author,
            createdAt = 30L
        )
        val otherAuthor = event(1, emptyList(), id = "04".repeat(32), pubkey = "22".repeat(32), createdAt = 40L)

        val history = mergeSpamAuthorHistory(
            pubkey = author,
            persistedNotes = listOf(oldLocal, otherAuthor),
            remoteNotes = listOf(remote, oldLocal),
            currentEvent = currentReply
        )

        assertEquals(listOf(currentReply.id, remote.id, oldLocal.id), history.map { it.id })
    }

    @Test
    fun historyFingerprintChangesWhenTheSampleChangesButIgnoresInputOrder() {
        val author = "11".repeat(32)
        val older = event(1, emptyList(), id = "01".repeat(32), pubkey = author, createdAt = 10L)
        val newer = event(1, emptyList(), id = "02".repeat(32), pubkey = author, createdAt = 20L)

        assertEquals(
            spamAuthorHistoryFingerprint(listOf(newer, older)),
            spamAuthorHistoryFingerprint(listOf(older, newer))
        )
        assertNotEquals(
            spamAuthorHistoryFingerprint(listOf(older)),
            spamAuthorHistoryFingerprint(listOf(newer, older))
        )
    }

    private fun event(
        kind: Int,
        tags: List<List<String>>,
        id: String = "00".repeat(32),
        pubkey: String = "11".repeat(32),
        createdAt: Long = 1L
    ) = NostrEvent(
        id = id,
        pubkey = pubkey,
        created_at = createdAt,
        kind = kind,
        content = "",
        tags = tags,
        sig = "00".repeat(64)
    )
}
