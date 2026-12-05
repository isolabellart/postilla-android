package com.darkwisp.app.relay

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RelayPayloadGuardTest {
    @Test
    fun acceptsMessagesWithinLimit() {
        assertTrue(RelayPayloadGuard.accepts(0))
        assertTrue(RelayPayloadGuard.accepts(RelayPayloadGuard.MAX_TEXT_CHARS))
    }

    @Test
    fun rejectsMessagesAboveLimit() {
        assertFalse(RelayPayloadGuard.accepts(RelayPayloadGuard.MAX_TEXT_CHARS + 1))
        assertFalse(RelayPayloadGuard.accepts(-1))
    }
}
