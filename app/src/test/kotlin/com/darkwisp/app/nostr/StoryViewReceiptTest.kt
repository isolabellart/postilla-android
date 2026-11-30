package com.darkwisp.app.nostr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class StoryViewReceiptTest {
    private val author = "11".repeat(32)
    private val viewer = "22".repeat(32)
    private val storyA = "aa".repeat(32)
    private val storyB = "bb".repeat(32)
    private val now = 1_800_000_000L

    @Test
    fun buildAndParsePrivateReceiptForMultipleStories() {
        val tags = StoryViewReceipt.buildTags(listOf(storyA, storyB, storyA), author)!!
        assertEquals(listOf(listOf("e", storyA), listOf("e", storyB), listOf("p", author)), tags)
        val rumor = Nip17.Rumor(viewer, now, StoryViewReceipt.KIND, "", tags)
        val parsed = StoryViewReceipt.parse(rumor, author, now)!!
        assertEquals(viewer, parsed.viewerPubkey)
        assertEquals(author, parsed.authorPubkey)
        assertEquals(listOf(storyA, storyB), parsed.storyIds)
        assertEquals(now, parsed.viewedAt)
    }

    @Test
    fun rejectsWrongRecipientMalformedIdsContentAndExpiredReceipts() {
        val valid = Nip17.Rumor(viewer, now, StoryViewReceipt.KIND, "", StoryViewReceipt.buildTags(listOf(storyA), author)!!)
        assertNotNull(StoryViewReceipt.parse(valid, author, now))
        assertNull(StoryViewReceipt.parse(valid, "33".repeat(32), now))
        assertNull(StoryViewReceipt.parse(valid.copy(content = "leak"), author, now))
        assertNull(StoryViewReceipt.parse(valid.copy(createdAt = now - StoryViewReceipt.RETENTION_SECONDS - 1), author, now))
        assertNull(StoryViewReceipt.parse(valid.copy(tags = listOf(listOf("e", "bad"), listOf("p", author))), author, now))
    }

    @Test
    fun enforcesMaximumBatchSizeAndValidPubkeys() {
        assertNull(StoryViewReceipt.buildTags(emptyList(), author))
        assertNull(StoryViewReceipt.buildTags(listOf(storyA), "xyz"))
        val many = (1..40).map { "%064x".format(it) }
        val tags = StoryViewReceipt.buildTags(many, author)!!
        assertEquals(StoryViewReceipt.MAX_STORY_IDS + 1, tags.size)
        assertEquals(StoryViewReceipt.MAX_STORY_IDS, tags.count { it[0] == "e" })
    }
}
