package com.darkwisp.app.repo

import com.darkwisp.app.nostr.NostrEvent
import org.junit.Assert.assertFalse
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

    private fun event(kind: Int, tags: List<List<String>>) = NostrEvent(
        id = "00".repeat(32),
        pubkey = "11".repeat(32),
        created_at = 1L,
        kind = kind,
        content = "",
        tags = tags,
        sig = "00".repeat(64)
    )
}
