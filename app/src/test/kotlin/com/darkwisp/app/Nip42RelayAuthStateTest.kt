package com.darkwisp.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Nip42RelayAuthStateTest {
    @Test
    fun authRequiredClosedWaitsForMatchingSuccessfulOkBeforeRetryingReq() {
        val state = Nip42RelayAuthState()

        assertEquals(
            Nip42RelayAuthState.SubscriptionAction.WAIT_FOR_AUTH,
            state.onSubscriptionClosed("postilla_background", "postilla_background", "auth-required: login")
        )
        assertTrue(state.onChallengeReceived("relay-challenge"))
        assertTrue(state.onAuthEventSigned("relay-challenge", "auth-event-id"))

        assertNull(state.onAuthOk("some-other-event", true))
        assertEquals(
            Nip42RelayAuthState.AuthResult.ACCEPTED_AND_RETRY_SUBSCRIPTION,
            state.onAuthOk("auth-event-id", true)
        )
    }

    @Test
    fun unsolicitedChallengeDoesNotCauseUnnecessarySubscriptionRestart() {
        val state = Nip42RelayAuthState()

        assertTrue(state.onChallengeReceived("relay-challenge"))
        assertTrue(state.onAuthEventSigned("relay-challenge", "auth-event-id"))

        assertEquals(
            Nip42RelayAuthState.AuthResult.ACCEPTED,
            state.onAuthOk("auth-event-id", true)
        )
    }

    @Test
    fun ignoresClosedFramesThatAreNotAuthRequiredForOurSubscription() {
        val state = Nip42RelayAuthState()

        assertNull(state.onSubscriptionClosed("another-subscription", "postilla_background", "auth-required"))
        assertNull(state.onSubscriptionClosed("postilla_background", "postilla_background", "restricted: policy"))
        assertTrue(state.onChallengeReceived("relay-challenge"))
        assertTrue(state.onAuthEventSigned("relay-challenge", "auth-event-id"))

        assertEquals(
            Nip42RelayAuthState.AuthResult.ACCEPTED,
            state.onAuthOk("auth-event-id", true)
        )
    }

    @Test
    fun duplicateChallengeIsIgnoredWhileSigningOrWaitingForOk() {
        val state = Nip42RelayAuthState()

        assertTrue(state.onChallengeReceived("relay-challenge"))
        assertFalse(state.onChallengeReceived("relay-challenge"))
        assertTrue(state.onAuthEventSigned("relay-challenge", "auth-event-id"))
        assertFalse(state.onChallengeReceived("relay-challenge"))
    }

    @Test
    fun authEoseHintRetriesSubscriptionOnlyAfterSuccessfulAuthentication() {
        val state = Nip42RelayAuthState()

        assertEquals(
            Nip42RelayAuthState.SubscriptionAction.WAIT_FOR_AUTH,
            state.onEoseAuthHint("postilla_background", "postilla_background")
        )
        assertTrue(state.onChallengeReceived("relay-challenge"))
        assertTrue(state.onAuthEventSigned("relay-challenge", "auth-event-id"))

        assertEquals(
            Nip42RelayAuthState.AuthResult.ACCEPTED_AND_RETRY_SUBSCRIPTION,
            state.onAuthOk("auth-event-id", true)
        )
    }

    @Test
    fun ignoresAuthEoseHintForOtherSubscriptions() {
        val state = Nip42RelayAuthState()

        assertNull(state.onEoseAuthHint("other-subscription", "postilla_background"))
        assertTrue(state.onChallengeReceived("relay-challenge"))
        assertTrue(state.onAuthEventSigned("relay-challenge", "auth-event-id"))

        assertEquals(
            Nip42RelayAuthState.AuthResult.ACCEPTED,
            state.onAuthOk("auth-event-id", true)
        )
    }

    @Test
    fun authOkBeforeClosedFrameImmediatelyRetriesSubscription() {
        val state = Nip42RelayAuthState()

        assertTrue(state.onChallengeReceived("relay-challenge"))
        assertTrue(state.onAuthEventSigned("relay-challenge", "auth-event-id"))
        assertEquals(
            Nip42RelayAuthState.AuthResult.ACCEPTED,
            state.onAuthOk("auth-event-id", true)
        )

        assertEquals(
            Nip42RelayAuthState.SubscriptionAction.RESUBSCRIBE,
            state.onSubscriptionClosed("postilla_background", "postilla_background", "auth-required")
        )
    }

    @Test
    fun authOkBeforeEoseHintImmediatelyRetriesSubscription() {
        val state = Nip42RelayAuthState()

        assertTrue(state.onChallengeReceived("relay-challenge"))
        assertTrue(state.onAuthEventSigned("relay-challenge", "auth-event-id"))
        assertEquals(
            Nip42RelayAuthState.AuthResult.ACCEPTED,
            state.onAuthOk("auth-event-id", true)
        )

        assertEquals(
            Nip42RelayAuthState.SubscriptionAction.RESUBSCRIBE,
            state.onEoseAuthHint("postilla_background", "postilla_background")
        )
    }

    @Test
    fun successfulAuthenticationRetriesEverySubscriptionWaitingForAuth() {
        val state = Nip42RelayAuthState()
        val allowed = setOf("postilla_background", "postilla_background_nip17")

        assertEquals(
            Nip42RelayAuthState.SubscriptionAction.WAIT_FOR_AUTH,
            state.onSubscriptionClosed("postilla_background", allowed, "auth-required: login")
        )
        assertEquals(
            Nip42RelayAuthState.SubscriptionAction.WAIT_FOR_AUTH,
            state.onEoseAuthHint("postilla_background_nip17", allowed)
        )
        assertTrue(state.onChallengeReceived("relay-challenge"))
        assertTrue(state.onAuthEventSigned("relay-challenge", "auth-event-id"))

        assertEquals(
            Nip42RelayAuthState.AuthResult.ACCEPTED_AND_RETRY_SUBSCRIPTION,
            state.onAuthOk("auth-event-id", true)
        )
        assertEquals(
            listOf("postilla_background", "postilla_background_nip17"),
            state.takePendingSubscriptionRetries()
        )
        assertTrue(state.takePendingSubscriptionRetries().isEmpty())
    }

    @Test
    fun rejectedAuthenticationNeverReopensSubscription() {
        val state = Nip42RelayAuthState()

        assertEquals(
            Nip42RelayAuthState.SubscriptionAction.WAIT_FOR_AUTH,
            state.onSubscriptionClosed("postilla_background", "postilla_background", "auth-required")
        )
        assertTrue(state.onChallengeReceived("relay-challenge"))
        assertTrue(state.onAuthEventSigned("relay-challenge", "auth-event-id"))

        assertEquals(
            Nip42RelayAuthState.AuthResult.REJECTED,
            state.onAuthOk("auth-event-id", false)
        )
        assertTrue(state.onChallengeReceived("relay-challenge"))
        assertTrue(state.onAuthEventSigned("relay-challenge", "second-auth-event-id"))
        assertEquals(
            Nip42RelayAuthState.AuthResult.ACCEPTED_AND_RETRY_SUBSCRIPTION,
            state.onAuthOk("second-auth-event-id", true)
        )
    }
}
