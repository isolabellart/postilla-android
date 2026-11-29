package com.darkwisp.app

import com.darkwisp.app.nostr.NostrEvent
import com.darkwisp.app.nostr.hexToByteArray
import com.darkwisp.app.relay.RelayConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class EventSecurityRegressionTest {
    @Test
    fun verifiedParserRejectsMalformedAndTamperedEmbeddedEvents() {
        val pubkey = "11".repeat(32)
        val timestamp = 1_800_000_000L
        val content = "original event"
        val id = NostrEvent.computeId(pubkey, timestamp, 1, emptyList(), content)
        val event = NostrEvent(
            id = id,
            pubkey = pubkey,
            created_at = timestamp,
            kind = 1,
            tags = emptyList(),
            content = content,
            sig = "aa".repeat(64)
        )

        assertNotNull(NostrEvent.parseVerifiedOrNull(event.toJson(), verifier = { true }))
        assertNull(NostrEvent.parseVerifiedOrNull(event.copy(content = "tampered").toJson()))
        assertNull(NostrEvent.parseVerifiedOrNull("not-json"))
    }

    @Test
    fun publicHostWithExplicitPortIsNotTreatedAsLocalRelay() {
        assertFalse(RelayConfig.isLocalRelayUrl("ws://evil.example:8080"))
        assertFalse(RelayConfig.isLocalRelayUrl("ws://relay.example:443"))
        assert(RelayConfig.isLocalRelayUrl("ws://localhost:7777"))
    }

    @Test
    fun hexDecoderRejectsNonHexCharacters() {
        assertThrows(IllegalArgumentException::class.java) { "zzzz".hexToByteArray() }
        assertThrows(IllegalArgumentException::class.java) { "12g4".hexToByteArray() }
    }
}
