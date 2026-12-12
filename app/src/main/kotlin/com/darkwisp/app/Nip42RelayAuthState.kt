package com.darkwisp.app

import com.darkwisp.app.nostr.ClientMessage
import com.darkwisp.app.nostr.NostrEvent

/**
 * Per-connection NIP-42 state for background notification sockets.
 *
 * A CLOSED auth-required response blocks the subscription until the relay
 * acknowledges the matching kind-22242 AUTH event with OK=true.
 */
internal class Nip42RelayAuthState {
    enum class AuthResult {
        ACCEPTED,
        ACCEPTED_AND_RETRY_SUBSCRIPTION,
        REJECTED
    }

    enum class SubscriptionAction {
        WAIT_FOR_AUTH,
        RESUBSCRIBE
    }

    private var pendingChallenge: String? = null
    private var pendingEventId: String? = null
    private var signingInProgress = false
    private var acceptedChallenge: String? = null
    private var authenticatedOnConnection = false
    private val pendingSubscriptionRetries = linkedSetOf<String>()

    fun onChallengeReceived(challenge: String): Boolean {
        if (challenge.isBlank() || challenge == acceptedChallenge) return false
        if (challenge == pendingChallenge && (signingInProgress || pendingEventId != null)) {
            return false
        }
        // An ACK from the previous challenge must never unlock the new one.
        authenticatedOnConnection = false
        acceptedChallenge = null
        pendingChallenge = challenge
        pendingEventId = null
        signingInProgress = true
        return true
    }

    fun onSubscriptionClosed(
        subscriptionId: String,
        expectedSubscriptionIds: Set<String>,
        reason: String
    ): SubscriptionAction? {
        if (subscriptionId !in expectedSubscriptionIds ||
            !reason.contains("auth-required", ignoreCase = true)
        ) {
            return null
        }
        return onSubscriptionAwaitingAuthentication(subscriptionId)
    }

    fun onEoseAuthHint(
        subscriptionId: String,
        expectedSubscriptionIds: Set<String>
    ): SubscriptionAction? {
        if (subscriptionId !in expectedSubscriptionIds) return null
        return onSubscriptionAwaitingAuthentication(subscriptionId)
    }

    private fun onSubscriptionAwaitingAuthentication(subscriptionId: String): SubscriptionAction {
        if (authenticatedOnConnection) return SubscriptionAction.RESUBSCRIBE
        pendingSubscriptionRetries += subscriptionId
        return SubscriptionAction.WAIT_FOR_AUTH
    }

    fun takePendingSubscriptionRetries(): List<String> {
        val pending = pendingSubscriptionRetries.toList()
        pendingSubscriptionRetries.clear()
        return pending
    }

    /** Use the same JSON object representation as RelayPool, never a quoted event. */
    fun prepareAuthFrame(challenge: String, event: NostrEvent): String? {
        if (event.kind != 22242 || !onAuthEventSigned(challenge, event.id)) return null
        return ClientMessage.auth(event)
    }

    fun onAuthEventSigned(challenge: String, eventId: String): Boolean {
        if (!signingInProgress || pendingChallenge != challenge || eventId.isBlank()) {
            return false
        }
        signingInProgress = false
        pendingEventId = eventId
        return true
    }

    fun onAuthSigningFailed(challenge: String) {
        if (pendingChallenge == challenge && pendingEventId == null) {
            pendingChallenge = null
            signingInProgress = false
        }
    }

    fun onAuthEventSendFailed(challenge: String, eventId: String) {
        if (pendingChallenge == challenge && pendingEventId == eventId) {
            pendingChallenge = null
            pendingEventId = null
            signingInProgress = false
        }
    }

    fun onAuthOk(eventId: String, accepted: Boolean): AuthResult? {
        if (eventId.isBlank() || eventId != pendingEventId) return null

        if (accepted) {
            acceptedChallenge = pendingChallenge
            authenticatedOnConnection = true
        }
        pendingChallenge = null
        pendingEventId = null
        signingInProgress = false

        val shouldRetry = accepted && pendingSubscriptionRetries.isNotEmpty()
        // Pending subscription IDs survive a rejected AUTH and are drained only
        // after a later challenge is accepted on this still-open socket.
        return when {
            !accepted -> AuthResult.REJECTED
            shouldRetry -> AuthResult.ACCEPTED_AND_RETRY_SUBSCRIPTION
            else -> AuthResult.ACCEPTED
        }
    }
}
