package com.darkwisp.app.relay

/** A single transient 5xx must not remove a relay from the candidate pool. */
internal object RelayHealthPolicy {
    const val SERVER_ERROR_THRESHOLD = 3

    fun shouldMarkBad(consecutiveServerErrors: Int): Boolean =
        consecutiveServerErrors >= SERVER_ERROR_THRESHOLD
}
