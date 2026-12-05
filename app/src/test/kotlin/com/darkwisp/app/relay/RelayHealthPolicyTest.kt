package com.darkwisp.app.relay

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RelayHealthPolicyTest {
    @Test
    fun oneOrTwoTransientServerErrorsDoNotBlacklistRelay() {
        assertFalse(RelayHealthPolicy.shouldMarkBad(1))
        assertFalse(RelayHealthPolicy.shouldMarkBad(2))
    }

    @Test
    fun repeatedServerErrorsWithinTrackedWindowCanTemporarilyExcludeRelay() {
        assertTrue(RelayHealthPolicy.shouldMarkBad(3))
        assertTrue(RelayHealthPolicy.shouldMarkBad(4))
    }
}
