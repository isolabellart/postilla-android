package com.darkwisp.app.ui.component

import org.junit.Assert.assertEquals
import org.junit.Test

class StoryQuotePreviewTextTest {
    @Test
    fun removesImageAndVideoLinksButKeepsOrdinaryLinks() {
        val content = "A note https://cdn.example/photo.jpg and https://cdn.example/clip.mp4 https://example.com/article"
        val actual = removeStoryQuoteMediaLinks(content, emptySet())
        assertEquals("A note https://example.com/article", actual)
    }

    @Test
    fun removesTaggedMediaUrlWithoutExtension() {
        val content = "Look here https://media.example/asset?id=123"
        val actual = removeStoryQuoteMediaLinks(content, setOf("https://media.example/asset?id=123"))
        assertEquals("Look here", actual)
    }

    @Test
    fun preservesNormalTextAndLineBreaks() {
        val content = "First line\n\nSecond line"
        assertEquals(content, removeStoryQuoteMediaLinks(content, emptySet()))
    }
}
