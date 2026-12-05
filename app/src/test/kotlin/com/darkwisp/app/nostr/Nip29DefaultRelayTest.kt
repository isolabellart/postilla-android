package com.darkwisp.app.nostr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Nip29DefaultRelayTest {
    @Test
    fun discoveryUsesOnlyTheThreeRequestedDefaultGroupRelays() {
        assertEquals(
            listOf(
                "wss://pyramid.fiatjaf.com",
                "wss://spatia-arcana.com",
                "wss://groups.hzrd149.com"
            ),
            Nip29.DEFAULT_GROUP_RELAYS
        )
        assertFalse(Nip29.DEFAULT_GROUP_RELAYS.contains("wss://nostr.isolabellart.it.com"))
    }

    @Test
    fun closedGroupsRequireAdmissionAlongWithPrivateAndRestrictedGroups() {
        val open = Nip29.GroupMetadata("test", null, null, null, false, false, false, false)
        assertFalse(Nip29.requiresJoinRequest(open))
        assertTrue(Nip29.requiresJoinRequest(open.copy(isPrivate = true)))
        assertTrue(Nip29.requiresJoinRequest(open.copy(isRestricted = true)))
        assertTrue(Nip29.requiresJoinRequest(open.copy(isClosed = true)))
    }
}
