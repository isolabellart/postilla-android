package com.darkwisp.app

/** Owned by the notification service main thread, one instance per account generation. */
internal class Nip17DeliveryGate {
    private val pending = mutableSetOf<String>()

    fun begin(id: String, alreadyPosted: Boolean): Boolean =
        id.isNotBlank() && !alreadyPosted && pending.size < 512 && pending.add(id)

    // Successful posts are persisted separately, failures must be eligible for a later replay.
    fun finish(id: String) { pending.remove(id) }
}

/** Per DM relay. Retain the backoff across short-lived sockets, reset on a working inbox. */
internal class Nip17Recovery {
    private var retries = 0
    private var awaitingAuth = false
    private var suspended = false
    var pending: Runnable? = null
        private set

    val exhausted: Boolean get() = suspended || (retries >= 4 && pending == null)

    fun onNewSocket() {
        awaitingAuth = false
        suspended = false
        pending = null
    }

    fun waitForAuth() {
        if (!awaitingAuth) pending = null
        awaitingAuth = true
    }

    fun onDenied() {
        suspended = true
        pending = null
    }

    fun onReady() {
        if (!awaitingAuth && !suspended) {
            retries = 0
            pending = null
        }
    }

    fun afterAuth() {
        awaitingAuth = false
        suspended = false
        pending = null
    }

    fun schedule(reconnect: Boolean, action: () -> Unit): Pair<Runnable, Long>? {
        if (pending != null || suspended || reconnect != awaitingAuth || retries >= 4) return null
        val delayMs = (if (reconnect) 30_000L else 2_000L) * (1L shl retries++)
        val task = object : Runnable {
            override fun run() {
                if (pending !== this) return
                pending = null
                if (!suspended && reconnect == awaitingAuth) action()
            }
        }
        pending = task
        return task to delayMs
    }

    companion object {
        const val INBOX_TARGET = "postilla://notification/private-inbox"
        fun permanent(reason: String): Boolean =
            reason.substringBefore(':').trim().lowercase() in setOf("restricted", "blocked", "invalid")
    }
}
