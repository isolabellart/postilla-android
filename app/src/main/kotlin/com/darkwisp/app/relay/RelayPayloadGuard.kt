package com.darkwisp.app.relay

/**
 * Bounds application-level work and retention for relay text frames.
 *
 * OkHttp has already assembled the WebSocket text message before onMessage is called,
 * so this guard is not a transport-level frame allocation limit.
 */
internal object RelayPayloadGuard {
    const val MAX_TEXT_CHARS = 1_048_576

    fun accepts(textLength: Int): Boolean =
        textLength in 0..MAX_TEXT_CHARS
}
