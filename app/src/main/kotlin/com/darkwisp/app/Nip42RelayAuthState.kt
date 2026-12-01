package com.darkwisp.app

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
    private var subscriptionRetryRequired = false

    fun onChallengeReceived(challenge: String): Boolean {
        if (challenge.isBlank() || challenge == acceptedChallenge) return false
        if (challenge == pendingChallenge && (signingInProgress || pendingEventId != null)) {
            return false
        }
        pendingChallenge = challenge
        pendingEventId = null
        signingInProgress = true
        return true
    }

    fun onSubscriptionClosed(
        subscriptionId: String,
        expectedSubscriptionId: String,
        reason: String
    ): SubscriptionAction? {
        if (subscriptionId != expectedSubscriptionId ||
            !reason.contains("auth-required", ignoreCase = true)
        ) {
            return null
        }
        return if (authenticatedOnConnection) {
            SubscriptionAction.RESUBSCRIBE
        } else {
            subscriptionRetryRequired = true
            SubscriptionAction.WAIT_FOR_AUTH
        }
    }

    fun onEoseAuthHint(
        subscriptionId: String,
        expectedSubscriptionId: String
    ): SubscriptionAction? {
        if (subscriptionId != expectedSubscriptionId) return null
        return if (authenticatedOnConnection) {
            SubscriptionAction.RESUBSCRIBE
        } else {
            subscriptionRetryRequired = true
            SubscriptionAction.WAIT_FOR_AUTH
        }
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

        val shouldRetry = accepted && subscriptionRetryRequired
        // Keep the retry requirement after a rejected AUTH: a later valid
        // challenge on this still-open socket may authenticate successfully.
        if (accepted) subscriptionRetryRequired = false
        return when {
            !accepted -> AuthResult.REJECTED
            shouldRetry -> AuthResult.ACCEPTED_AND_RETRY_SUBSCRIPTION
            else -> AuthResult.ACCEPTED
        }
    }
}
