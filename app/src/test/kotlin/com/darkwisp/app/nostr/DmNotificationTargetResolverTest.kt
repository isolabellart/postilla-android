package com.darkwisp.app.nostr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DmNotificationTargetResolverTest {
    private val me = "11".repeat(32)
    private val alice = "22".repeat(32)
    private val bob = "33".repeat(32)

    @Test
    fun oneToOneMessageTargetsTheOtherParticipant() {
        val rumor = Nip17.Rumor(alice, 1_800_000_000L, 14, "hello", listOf(listOf("p", me)))
        val target = DmNotificationTargetResolver.resolve(rumor, me)
        assertEquals(alice, target?.peerPubkeyHex)
        assertNull(target?.groupConversationKey)
    }

    @Test
    fun groupMessageBuildsStableKeyIncludingTheLocalAccount() {
        val rumor = Nip17.Rumor(
            alice, 1_800_000_000L, 14, "hello group",
            listOf(listOf("p", me), listOf("p", bob))
        )
        val target = DmNotificationTargetResolver.resolve(rumor, me)
        assertNull(target?.peerPubkeyHex)
        assertEquals(listOf(alice, bob, me).sorted().joinToString(","), target?.groupConversationKey)
    }

    @Test
    fun ignoresMessagesNotAddressedToThisAccountOrUnsupportedRumorKinds() {
        val notForMe = Nip17.Rumor(alice, 1_800_000_000L, 14, "hello", listOf(listOf("p", bob)))
        val privateReaction = Nip17.Rumor(alice, 1_800_000_000L, 7, "❤️", listOf(listOf("p", me)))
        assertNull(DmNotificationTargetResolver.resolve(notForMe, me))
        assertNull(DmNotificationTargetResolver.resolve(privateReaction, me))
    }
}
