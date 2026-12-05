package com.darkwisp.app.viewmodel

/**
 * Keeps delayed relay responses from replacing a profile pin list with an older revision.
 * Reset this tracker whenever UserProfileViewModel starts loading a profile.
 */
internal class PinListRevisionTracker {
    private var latestTimestamp: Long = 0

    fun shouldAccept(createdAt: Long): Boolean {
        if (createdAt <= latestTimestamp) return false
        latestTimestamp = createdAt
        return true
    }

    fun reset() {
        latestTimestamp = 0
    }
}
