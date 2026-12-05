package com.darkwisp.app.repo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DmRelayLookupCacheTest {
    @Test
    fun `uses the shared kind 10050 cache when it has a recipient event`() {
        val sharedRelays = listOf("wss://seller-inbox.example")

        val selected = DmRelayLookup.selectCachedDmRelaySet(
            relayListHasEvent = true,
            relayListUrls = sharedRelays,
            dmCachedUrls = listOf("wss://stale-cache.example")
        )

        assertEquals(sharedRelays, selected)
    }

    @Test
    fun `an explicitly empty kind 10050 event overrides an older cached list`() {
        val selected = DmRelayLookup.selectCachedDmRelaySet(
            relayListHasEvent = true,
            relayListUrls = null,
            dmCachedUrls = listOf("wss://stale-cache.example")
        )

        assertEquals(emptyList<String>(), selected)
    }

    @Test
    fun `uses lookup cache when the shared relay repository has no event`() {
        val cached = listOf("wss://cached-inbox.example")

        val selected = DmRelayLookup.selectCachedDmRelaySet(
            relayListHasEvent = false,
            relayListUrls = null,
            dmCachedUrls = cached
        )

        assertEquals(cached, selected)
    }

    @Test
    fun `returns no cached set when neither repository knows the recipient`() {
        val selected = DmRelayLookup.selectCachedDmRelaySet(
            relayListHasEvent = false,
            relayListUrls = null,
            dmCachedUrls = null
        )

        assertNull(selected)
    }
}
