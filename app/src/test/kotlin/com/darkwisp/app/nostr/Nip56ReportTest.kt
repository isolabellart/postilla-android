package com.darkwisp.app.nostr

import com.darkwisp.app.repo.NSpamFeedbackReason
import org.junit.Assert.assertEquals
import org.junit.Test

class Nip56ReportTest {
    @Test
    fun reportContainsEventAndAuthorWithSameReportType() {
        val target = NostrEvent(
            id = "a".repeat(64),
            pubkey = "b".repeat(64),
            created_at = 1L,
            kind = 1,
            tags = emptyList(),
            content = "reported note",
            sig = "c".repeat(128)
        )

        assertEquals(
            listOf(
                listOf("e", target.id, "", "malware"),
                listOf("p", target.pubkey, "", "malware")
            ),
            Nip56Report.tags(target, NSpamFeedbackReason.SCAM)
        )
    }
}
