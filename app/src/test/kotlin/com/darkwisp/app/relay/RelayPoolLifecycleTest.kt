package com.darkwisp.app.relay

import java.util.concurrent.ConcurrentHashMap
import org.junit.Assert.*
import org.junit.Test

class RelayPoolLifecycleTest {
    @Test
    fun staleFailureCannotRemoveNewRelayForSameUrl() {
        val currentRelays = ConcurrentHashMap<String, Any>()
        val failedRelay = Any()
        val replacementRelay = Any()
        currentRelays["wss://relay.example"] = replacementRelay

        assertFalse(removeIfExpectedInstance(currentRelays, "wss://relay.example", failedRelay))
        assertSame(replacementRelay, currentRelays["wss://relay.example"])
    }

    @Test
    fun currentFailedRelayCanBeRemoved() {
        val currentRelays = ConcurrentHashMap<String, Any>()
        val failedRelay = Any()
        currentRelays["wss://relay.example"] = failedRelay

        assertTrue(removeIfExpectedInstance(currentRelays, "wss://relay.example", failedRelay))
        assertFalse(currentRelays.containsKey("wss://relay.example"))
    }
}
