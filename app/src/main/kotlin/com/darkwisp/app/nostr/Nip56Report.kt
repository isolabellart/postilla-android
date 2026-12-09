package com.darkwisp.app.nostr

import com.darkwisp.app.repo.NSpamFeedbackReason

/** NIP-56 report event helpers. kind 1984 reports are only published after explicit user consent. */
object Nip56Report {
    const val KIND_REPORT = 1984

    fun tags(target: NostrEvent, reason: NSpamFeedbackReason): List<List<String>> {
        val reportType = reason.nip56Type
        return listOf(
            listOf("e", target.id, "", reportType),
            listOf("p", target.pubkey, "", reportType)
        )
    }
}
