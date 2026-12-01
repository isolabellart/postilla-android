package com.darkwisp.app.viewmodel

import com.darkwisp.app.nostr.Nip23
import com.darkwisp.app.nostr.Nip69
import com.darkwisp.app.nostr.Nip88
import com.darkwisp.app.nostr.Nip99
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedContentFilterTest {
    @Test
    fun allAndTextFiltersKeepArticlesSeparate() {
        assertNull(FeedContentFilter.ALL.postKinds)
        assertEquals(listOf(1, 6), FeedContentFilter.TEXT_ONLY.postKinds)
        assertFalse(FeedContentFilter.TEXT_ONLY.postKinds.orEmpty().contains(Nip23.KIND_LONG_FORM))
        assertEquals(listOf(Nip23.KIND_LONG_FORM), FeedContentFilter.ARTICLES_ONLY.postKinds)
    }

    @Test
    fun galleryAndPollFiltersUseTheirSupportedEventKinds() {
        assertEquals(listOf(20, 21, 22, 34235, 34236), FeedContentFilter.GALLERY_ONLY.postKinds)
        assertEquals(
            listOf(Nip88.KIND_POLL, Nip69.KIND_ZAP_POLL),
            FeedContentFilter.POLLS_ONLY.postKinds
        )
    }

    @Test
    fun marketplaceFilterIncludesCurrentAndLegacyListings() {
        assertEquals(
            listOf(Nip99.KIND_LISTING, Nip99.KIND_LEGACY_PRODUCT),
            FeedContentFilter.MARKETPLACE_ONLY.postKinds
        )
        assertTrue(FeedSubscriptionManager.FEED_KINDS.contains(Nip99.KIND_LEGACY_PRODUCT))
    }

    @Test
    fun storiesAndLiveStreamsUseDedicatedRepositoriesRatherThanNoteFeed() {
        assertTrue(FeedContentFilter.STORIES_ONLY.postKinds.orEmpty().isEmpty())
        assertTrue(FeedContentFilter.LIVE_STREAMS_ONLY.postKinds.orEmpty().isEmpty())
    }
}
