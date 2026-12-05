package com.darkwisp.app.relay

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RelayRecoveryPolicyTest {
    @Test
    fun stalledRelayCanBeRecycledWhenNoRetryOrCooldownIsPending() {
        assertTrue(
            RelayRecoveryPolicy.shouldRecycleStalledRelay(
                isConnected = false,
                connectTaskPending = false,
                connectTaskPendingSinceMs = 0L,
                nowMs = 60_000L,
                cooldownUntilMs = 0L,
                retryPending = false,
                lastConnectAttemptAtMs = 20_000L,
                staleAfterMs = 30_000L
            )
        )
    }

    @Test
    fun stalledRelayRecoveryRespectsConnectedStateQueuedWorkRetryAndCooldown() {
        val nowMs = 60_000L
        val cooldownUntilMs = 0L
        val lastConnectAttemptAtMs = 20_000L
        val staleAfterMs = 30_000L

        assertFalse(
            RelayRecoveryPolicy.shouldRecycleStalledRelay(
                isConnected = true,
                connectTaskPending = false,
                connectTaskPendingSinceMs = 0L,
                nowMs = nowMs,
                cooldownUntilMs = cooldownUntilMs,
                retryPending = false,
                lastConnectAttemptAtMs = lastConnectAttemptAtMs,
                staleAfterMs = staleAfterMs
            )
        )
        assertFalse(
            RelayRecoveryPolicy.shouldRecycleStalledRelay(
                isConnected = false,
                connectTaskPending = true,
                connectTaskPendingSinceMs = 55_000L,
                nowMs = nowMs,
                cooldownUntilMs = cooldownUntilMs,
                retryPending = false,
                lastConnectAttemptAtMs = lastConnectAttemptAtMs,
                staleAfterMs = staleAfterMs
            )
        )
        assertFalse(
            RelayRecoveryPolicy.shouldRecycleStalledRelay(
                isConnected = false,
                connectTaskPending = false,
                connectTaskPendingSinceMs = 0L,
                nowMs = nowMs,
                cooldownUntilMs = 90_000L,
                retryPending = false,
                lastConnectAttemptAtMs = lastConnectAttemptAtMs,
                staleAfterMs = staleAfterMs
            )
        )
        assertFalse(
            RelayRecoveryPolicy.shouldRecycleStalledRelay(
                isConnected = false,
                connectTaskPending = false,
                connectTaskPendingSinceMs = 0L,
                nowMs = nowMs,
                cooldownUntilMs = cooldownUntilMs,
                retryPending = true,
                lastConnectAttemptAtMs = lastConnectAttemptAtMs,
                staleAfterMs = staleAfterMs
            )
        )
        assertFalse(
            RelayRecoveryPolicy.shouldRecycleStalledRelay(
                isConnected = false,
                connectTaskPending = false,
                connectTaskPendingSinceMs = 0L,
                nowMs = nowMs,
                cooldownUntilMs = cooldownUntilMs,
                retryPending = false,
                lastConnectAttemptAtMs = 45_000L,
                staleAfterMs = staleAfterMs
            )
        )
        assertTrue(
            RelayRecoveryPolicy.shouldRecycleStalledRelay(
                isConnected = false,
                connectTaskPending = true,
                connectTaskPendingSinceMs = 20_000L,
                nowMs = nowMs,
                cooldownUntilMs = cooldownUntilMs,
                retryPending = false,
                lastConnectAttemptAtMs = 0L,
                staleAfterMs = staleAfterMs
            )
        )
    }

    @Test
    fun zeroRelayWatchdogRequiresForegroundNetworkAndAStableZeroWindow() {
        assertTrue(RelayRecoveryPolicy.shouldRunZeroRelayWatchdog(
            networkAvailable = true,
            appIsActive = true,
            torSwitchInProgress = false,
            isReconnecting = false,
            reconnectJobActive = false,
            managedRelayCount = 12,
            connectedRelayCount = 0,
            zeroRelayDurationMs = 30_000L,
            minimumZeroDurationMs = 25_000L,
            elapsedSinceReconnectMs = 40_000L,
            reconnectQuietPeriodMs = 25_000L,
            elapsedSinceRecoveryMs = 70_000L,
            recoveryCooldownMs = 60_000L
        ))

        assertFalse(RelayRecoveryPolicy.shouldRunZeroRelayWatchdog(
            networkAvailable = false,
            appIsActive = true,
            torSwitchInProgress = false,
            isReconnecting = false,
            reconnectJobActive = false,
            managedRelayCount = 12,
            connectedRelayCount = 0,
            zeroRelayDurationMs = 30_000L,
            minimumZeroDurationMs = 25_000L,
            elapsedSinceReconnectMs = 40_000L,
            reconnectQuietPeriodMs = 25_000L,
            elapsedSinceRecoveryMs = 70_000L,
            recoveryCooldownMs = 60_000L
        ))
        assertFalse(RelayRecoveryPolicy.shouldRunZeroRelayWatchdog(
            networkAvailable = true,
            appIsActive = false,
            torSwitchInProgress = false,
            isReconnecting = false,
            reconnectJobActive = false,
            managedRelayCount = 12,
            connectedRelayCount = 0,
            zeroRelayDurationMs = 30_000L,
            minimumZeroDurationMs = 25_000L,
            elapsedSinceReconnectMs = 40_000L,
            reconnectQuietPeriodMs = 25_000L,
            elapsedSinceRecoveryMs = 70_000L,
            recoveryCooldownMs = 60_000L
        ))
        assertFalse(RelayRecoveryPolicy.shouldRunZeroRelayWatchdog(
            networkAvailable = true,
            appIsActive = true,
            torSwitchInProgress = false,
            isReconnecting = false,
            reconnectJobActive = false,
            managedRelayCount = 12,
            connectedRelayCount = 1,
            zeroRelayDurationMs = 30_000L,
            minimumZeroDurationMs = 25_000L,
            elapsedSinceReconnectMs = 40_000L,
            reconnectQuietPeriodMs = 25_000L,
            elapsedSinceRecoveryMs = 70_000L,
            recoveryCooldownMs = 60_000L
        ))
        assertFalse(RelayRecoveryPolicy.shouldRunZeroRelayWatchdog(
            networkAvailable = true,
            appIsActive = true,
            torSwitchInProgress = false,
            isReconnecting = false,
            reconnectJobActive = false,
            managedRelayCount = 12,
            connectedRelayCount = 0,
            zeroRelayDurationMs = 20_000L,
            minimumZeroDurationMs = 25_000L,
            elapsedSinceReconnectMs = 40_000L,
            reconnectQuietPeriodMs = 25_000L,
            elapsedSinceRecoveryMs = 70_000L,
            recoveryCooldownMs = 60_000L
        ))
        assertFalse(RelayRecoveryPolicy.shouldRunZeroRelayWatchdog(
            networkAvailable = true,
            appIsActive = true,
            torSwitchInProgress = false,
            isReconnecting = false,
            reconnectJobActive = false,
            managedRelayCount = 0,
            connectedRelayCount = 0,
            zeroRelayDurationMs = 30_000L,
            minimumZeroDurationMs = 25_000L,
            elapsedSinceReconnectMs = 40_000L,
            reconnectQuietPeriodMs = 25_000L,
            elapsedSinceRecoveryMs = 70_000L,
            recoveryCooldownMs = 60_000L
        ))
    }
}
