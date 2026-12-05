package com.darkwisp.app.viewmodel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinListRevisionTrackerTest {
    @Test
    fun keepsNewestPinListWhenAnOlderRelayResponseArrivesLate() {
        val tracker = PinListRevisionTracker()

        assertTrue(tracker.shouldAccept(200))
        assertFalse(tracker.shouldAccept(100))
        assertFalse(tracker.shouldAccept(200))
        assertTrue(tracker.shouldAccept(201))
    }

    @Test
    fun resetAllowsTheNextProfileToStartWithItsOwnNewestRevision() {
        val tracker = PinListRevisionTracker()
        assertTrue(tracker.shouldAccept(200))

        tracker.reset()

        assertTrue(tracker.shouldAccept(100))
    }
}
