package com.darkwisp.app.ui.component

import com.darkwisp.app.nostr.NostrEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class StoryQuoteCardContentTest {
    @Test
    fun stripsImageAndVideoUrlsButKeepsOrdinaryLinks() {
        val content = "Look at this image: https://media.example/file.bin\n" +
            "And this clip: https://cdn.example/clip.mp4?token=abc\n" +
            "Read more: https://example.com/article"
        val event = NostrEvent(
            id = "a".repeat(64),
            pubkey = "b".repeat(64),
            created_at = 1L,
            kind = 1,
            tags = listOf(listOf("imeta", "url https://media.example/file.bin", "m image/jpeg")),
            content = content,
            sig = ""
        )

        assertEquals(
            "Look at this image:\nAnd this clip:\nRead more: https://example.com/article",
            stripStoryMediaLinksForQuoteCard(event)
        )
    }

    @Test
    fun stripsTaggedMediaUrlWithoutFileExtension() {
        val event = NostrEvent(
            id = "c".repeat(64),
            pubkey = "d".repeat(64),
            created_at = 1L,
            kind = 1,
            tags = listOf(listOf("imeta", "url https://media.example/watch?id=123", "m video/mp4")),
            content = "A video https://media.example/watch?id=123 is attached.",
            sig = ""
        )

        assertEquals("A video is attached.", stripStoryMediaLinksForQuoteCard(event))
    }

    @Test
    fun leavesNonMediaLinksAndTextUnchanged() {
        val event = NostrEvent(
            id = "e".repeat(64),
            pubkey = "f".repeat(64),
            created_at = 1L,
            kind = 1,
            tags = emptyList(),
            content = "A note with https://example.com/nostr and no media.",
            sig = ""
        )

        assertEquals(event.content, stripStoryMediaLinksForQuoteCard(event))
    }
}
