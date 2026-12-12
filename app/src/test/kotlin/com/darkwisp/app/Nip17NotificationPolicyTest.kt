package com.darkwisp.app

import com.darkwisp.app.nostr.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class Nip17NotificationPolicyTest {
    private val sub = "postilla_background_nip17"

    @Test fun backgroundAuthUsesAnObjectAndOnlyMatchingOkUnlocksInbox() {
        val key = Keys.generate()
        try {
            val state = Nip42RelayAuthState()
            val challenge = "test-challenge"
            val event = NostrEvent.create(key.privkey, key.pubkey, 22242, "",
                listOf(listOf("relay", "wss://inbox.example"), listOf("challenge", challenge)))
            assertTrue(state.onChallengeReceived(challenge))
            assertEquals(Nip42RelayAuthState.SubscriptionAction.WAIT_FOR_AUTH,
                state.onSubscriptionClosed(sub, setOf(sub), "auth-required: inbox"))
            val frame = state.prepareAuthFrame(challenge, event)!!
            assertEquals(ClientMessage.auth(event), frame)
            val items = Json.parseToJsonElement(frame).jsonArray
            assertEquals("AUTH", items[0].jsonPrimitive.content)
            assertTrue(items[1] is JsonObject)
            val received = NostrEvent.fromJson(items[1].toString())
            assertEquals(event, received)
            assertTrue(received.verifySignature())
            assertNull(state.onAuthOk("unrelated", true))
            assertEquals(Nip42RelayAuthState.AuthResult.ACCEPTED_AND_RETRY_SUBSCRIPTION,
                state.onAuthOk(received.id, true))
            assertEquals(listOf(sub), state.takePendingSubscriptionRetries())
            assertNull(state.onAuthOk(received.id, true))
        } finally { key.wipe() }
    }

    @Test fun newChallengeRequiresNewAuth() {
        val state = Nip42RelayAuthState()
        assertTrue(state.onChallengeReceived("a"))
        assertTrue(state.onAuthEventSigned("a", "1"))
        assertEquals(Nip42RelayAuthState.AuthResult.ACCEPTED, state.onAuthOk("1", true))
        assertTrue(state.onChallengeReceived("b"))
        assertNull(state.onAuthOk("1", true))
        assertEquals(Nip42RelayAuthState.SubscriptionAction.WAIT_FOR_AUTH,
            state.onSubscriptionClosed(sub, setOf(sub), "auth-required: inbox"))
    }

    @Test fun retriesAreBoundedAndResetOnlyAfterReady() {
        val recovery = Nip17Recovery()
        var calls = 0
        for (ms in listOf(2000L, 4000L, 8000L, 16000L)) {
            val (task, delay) = recovery.schedule(false) { calls++ }!!
            assertEquals(ms, delay)
            assertNull(recovery.schedule(false) { calls++ })
            task.run()
            task.run()
        }
        assertEquals(4, calls)
        assertTrue(recovery.exhausted)
        assertNull(recovery.schedule(false) { calls++ })
        recovery.onReady()
        assertEquals(2000L, recovery.schedule(false) { calls++ }!!.second)
    }

    @Test fun successfulAuthInvalidatesTimersAndDenialStopsRetries() {
        val recovery = Nip17Recovery()
        var calls = 0
        val old = recovery.schedule(false) { calls++ }!!.first
        recovery.waitForAuth()
        val timeout = recovery.schedule(true) { calls++ }!!.first
        assertNull(recovery.schedule(false) { calls++ })
        old.run()
        recovery.afterAuth()
        timeout.run()
        assertEquals(0, calls)
        val current = recovery.schedule(false) { calls++ }!!.first
        recovery.onDenied()
        current.run()
        assertEquals(0, calls)
        assertNull(recovery.schedule(false) { calls++ })
        assertTrue(Nip17Recovery.permanent("restricted: denied"))
        assertFalse(Nip17Recovery.permanent("rate-limited: later"))
    }

    @Test fun aStaleSocketCannotRetryOnItsReplacement() {
        val recovery = Nip17Recovery()
        recovery.waitForAuth()
        var calls = 0
        val timer = recovery.schedule(true) { calls++ }!!
        assertEquals(30000L, timer.second)
        recovery.onNewSocket()
        timer.first.run()
        assertEquals(0, calls)
        assertEquals(4000L, recovery.schedule(false) { calls++ }!!.second)
    }

    @Test fun inFlightIsNotPersistedUntilDelivery() {
        val gate = Nip17DeliveryGate()
        assertTrue(gate.begin("wrap", false))
        assertFalse(gate.begin("wrap", false))
        gate.finish("wrap")
        assertTrue(gate.begin("wrap", false))
        gate.finish("wrap")
        assertFalse(gate.begin("wrap", true))
        assertTrue(Nip17DeliveryGate().begin("wrap", false))
    }

    @Test fun silentTwoStepDecryptionResolvesSenderAndMissingPermissionStaysOpaque() = runBlocking {
        val sender = Keys.generate()
        val recipient = Keys.generate()
        try {
            val wrap = Nip17.createGiftWrap(sender.privkey, sender.pubkey, recipient.pubkey, "test")
            val signer = LocalSigner(recipient.privkey, recipient.pubkey)
            var steps = 0
            val result = Nip17.unwrapGiftWrapWithDecrypt(wrap) { cipher, peer ->
                steps++
                signer.nip44Decrypt(cipher, peer)
            }
            assertEquals(2, steps)
            val rumor = (result as Nip17.GiftWrapUnwrapResult.Success).rumor
            assertEquals(sender.pubkey.toHex(),
                DmNotificationTargetResolver.resolve(rumor, recipient.pubkey.toHex())?.peerPubkeyHex)
            assertNull(DmNotificationTargetResolver.resolve(rumor, sender.pubkey.toHex()))
            val opaque = Nip17.unwrapGiftWrapWithDecrypt(wrap) { cipher, peer ->
                if (peer == wrap.pubkey) signer.nip44Decrypt(cipher, peer) else null
            }
            assertEquals(Nip17.GiftWrapUnwrapResult.DecryptionUnavailable, opaque)
            val invalid = Nip17.unwrapGiftWrapWithDecrypt(wrap.copy(content = "invalid")) { _, _ -> null }
            assertEquals(Nip17.GiftWrapUnwrapResult.Invalid, invalid)
        } finally { sender.wipe(); recipient.wipe() }
    }
}
