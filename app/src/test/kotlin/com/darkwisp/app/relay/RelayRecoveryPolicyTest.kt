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
        val common = mapOf(
            "nowMs" to 60_000L,
            "cooldownUntilMs" to 0L,
            "retryPending" to false,
            "lastConnectAttemptAtMs" to 20_000L,
            "staleAfterMs" to 30_000L
        )
        assertFalse(
            RelayRecoveryPolicy.shouldRecycleStalledRelay(
                isConnected = true,
                connectTaskPending = false,
                connectTaskPendingSinceMs = 0L,
                nowMs = common.getValue("nowMs"),
                cooldownUntilMs = common.getValue("cooldownUntilMs"),
                retryPending = false,
                lastConnectAttemptAtMs = common.getValue("lastConnectAttemptAtMs"),
                staleAfterMs = common.getValue("staleAfterMs")
            )
        )
        assertFalse(
            RelayRecoveryPolicy.shouldRecycleStalledRelay(
                isConnected = false,
                connectTaskPending = true,
                connectTaskPendingSinceMs = 55_000L,
                nowMs = 60_000L,
                cooldownUntilMs = 0L,
                retryPending = false,
                lastConnectAttemptAtMs = 20_000L,
                staleAfterMs = 30_000L
            )
        )
        assertFalse(
            RelayRecoveryPolicy.shouldRecycleStalledRelay(
                isConnected = false,
                connectTaskPending = false,
                connectTaskPendingSinceMs = 0L,
                nowMs = 60_000L,
                cooldownUntilMs = 90_000L,
                retryPending = false,
                lastConnectAttemptAtMs = 20_000L,
                staleAfterMs = 30_000L
            )
        )
        assertFalse(
            RelayRecoveryPolicy.shouldRecycleStalledRelay(
                isConnected = false,
                connectTaskPending = false,
                connectTaskPendingSinceMs = 0L,
                nowMs = 60_000L,
                cooldownUntilMs = 0L,
                retryPending = true,
                lastConnectAttemptAtMs = 20_000L,
                staleAfterMs = 30_000L
            )
        )
        assertFalse(
            RelayRecoveryPolicy.shouldRecycleStalledRelay(
                isConnected = false,
                connectTaskPending = false,
                connectTaskPendingSinceMs = 0L,
                nowMs = 60_000L,
                cooldownUntilMs = 0L,
                retryPending = false,
                lastConnectAttemptAtMs = 45_000L,
                staleAfterMs = 30_000L
            )
        )
        assertTrue(
            RelayRecoveryPolicy.shouldRecycleStalledRelay(
                isConnected = false,
                connectTaskPending = true,
                connectTaskPendingSinceMs = 20_000L,
                nowMs = 60_000L,
                cooldownUntilMs = 0L,
                retryPending = false,
                lastConnectAttemptAtMs = 0L,
                staleAfterMs = 30_000L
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
