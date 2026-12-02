package com.darkwisp.app.relay

/**
 * Pure timing/state predicates shared by the relay watchdog and its unit tests.
 */
internal object RelayRecoveryPolicy {
    fun shouldRecycleStalledRelay(
        isConnected: Boolean,
        connectTaskPending: Boolean,
        nowMs: Long,
        cooldownUntilMs: Long,
        retryPending: Boolean,
        lastConnectAttemptAtMs: Long,
        staleAfterMs: Long
    ): Boolean {
        if (isConnected || connectTaskPending || nowMs < cooldownUntilMs || retryPending) return false
        return lastConnectAttemptAtMs <= 0L || nowMs - lastConnectAttemptAtMs >= staleAfterMs
    }

    fun shouldRunZeroRelayWatchdog(
        networkAvailable: Boolean,
        appIsActive: Boolean,
        torSwitchInProgress: Boolean,
        isReconnecting: Boolean,
        reconnectJobActive: Boolean,
        managedRelayCount: Int,
        connectedRelayCount: Int,
        zeroRelayDurationMs: Long,
        minimumZeroDurationMs: Long,
        elapsedSinceReconnectMs: Long,
        reconnectQuietPeriodMs: Long,
        elapsedSinceRecoveryMs: Long,
        recoveryCooldownMs: Long
    ): Boolean {
        return networkAvailable &&
            appIsActive &&
            !torSwitchInProgress &&
            !isReconnecting &&
            !reconnectJobActive &&
            managedRelayCount > 0 &&
            connectedRelayCount == 0 &&
            zeroRelayDurationMs >= minimumZeroDurationMs &&
            elapsedSinceReconnectMs >= reconnectQuietPeriodMs &&
            elapsedSinceRecoveryMs >= recoveryCooldownMs
    }
}
