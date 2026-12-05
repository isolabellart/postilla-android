package com.darkwisp.app.relay

/**
 * Pure timing/state predicates shared by the relay watchdog and its unit tests.
 */
internal object RelayRecoveryPolicy {
    fun shouldRecycleStalledRelay(
        isConnected: Boolean,
        connectTaskPending: Boolean,
        connectTaskPendingSinceMs: Long,
        nowMs: Long,
        cooldownUntilMs: Long,
        retryPending: Boolean,
        lastConnectAttemptAtMs: Long,
        staleAfterMs: Long
    ): Boolean {
        if (isConnected || nowMs < cooldownUntilMs || retryPending) return false
        val queuedTaskStalled = connectTaskPending &&
            connectTaskPendingSinceMs > 0L &&
            nowMs - connectTaskPendingSinceMs >= staleAfterMs
        if (connectTaskPending && !queuedTaskStalled) return false
        val lastAttemptStalled = lastConnectAttemptAtMs <= 0L ||
            nowMs - lastConnectAttemptAtMs >= staleAfterMs
        return queuedTaskStalled || lastAttemptStalled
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
