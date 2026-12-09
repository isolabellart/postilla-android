package com.darkwisp.app.repo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NSpamFeedbackPolicyTest {
    private val repeatedSpam = "limited offer click this link now and claim your reward before it expires ".repeat(2)

    @Test
    fun exactRepeatedSpamTextMatches() {
        val normalized = NSpamFeedbackPolicy.normalize(repeatedSpam)
        val rule = NSpamFeedbackRule(
            eventId = "reported-event",
            reason = NSpamFeedbackReason.SPAM,
            bodyHash = NSpamFeedbackPolicy.fingerprint(normalized)
        )

        assertTrue(
            NSpamFeedbackPolicy.matches(
                eventId = "different-event",
                content = repeatedSpam,
                rules = listOf(rule),
                falsePositiveIds = emptySet()
            )
        )
    }

    @Test
    fun similarButDifferentTextDoesNotMatch() {
        val normalized = NSpamFeedbackPolicy.normalize(repeatedSpam)
        val rule = NSpamFeedbackRule(
            eventId = "reported-event",
            reason = NSpamFeedbackReason.SPAM,
            bodyHash = NSpamFeedbackPolicy.fingerprint(normalized)
        )

        assertFalse(
            NSpamFeedbackPolicy.matches(
                eventId = "different-event",
                content = repeatedSpam + " extra",
                rules = listOf(rule),
                falsePositiveIds = emptySet()
            )
        )
    }

    @Test
    fun scamRuleMatchesExactUrlButDoesNotBlockWholeDomain() {
        val reportedUrl = "https://example.test/claim?token=abc"
        val rule = NSpamFeedbackRule(
            eventId = "reported-scam",
            reason = NSpamFeedbackReason.SCAM,
            urlHashes = NSpamFeedbackPolicy.urlFingerprints(reportedUrl)
        )

        assertTrue(
            NSpamFeedbackPolicy.matches(
                eventId = "new-scam",
                content = "Please visit $reportedUrl",
                rules = listOf(rule),
                falsePositiveIds = emptySet()
            )
        )
        assertFalse(
            NSpamFeedbackPolicy.matches(
                eventId = "legitimate-page",
                content = "Please visit https://example.test/artist",
                rules = listOf(rule),
                falsePositiveIds = emptySet()
            )
        )
    }

    @Test
    fun falsePositiveOverridesExactEventAndLearnedPatterns() {
        val normalized = NSpamFeedbackPolicy.normalize(repeatedSpam)
        val rule = NSpamFeedbackRule(
            eventId = "reported-event",
            reason = NSpamFeedbackReason.SPAM,
            bodyHash = NSpamFeedbackPolicy.fingerprint(normalized)
        )

        assertFalse(
            NSpamFeedbackPolicy.matches(
                eventId = "reported-event",
                content = repeatedSpam,
                rules = listOf(rule),
                falsePositiveIds = setOf("reported-event")
            )
        )
    }

    @Test
    fun notificationPreviewPrefixMatchesFullReply() {
        val preview = "This is a repeated spam message that is long enough to create a robust prefix"
        val normalizedPrefix = NSpamFeedbackPolicy.normalize(preview)
        val rule = NSpamFeedbackRule(
            eventId = "reported-event",
            reason = NSpamFeedbackReason.SPAM,
            previewPrefixHash = NSpamFeedbackPolicy.fingerprint(normalizedPrefix),
            previewPrefixLength = normalizedPrefix.length
        )

        assertTrue(
            NSpamFeedbackPolicy.matches(
                eventId = "different-event",
                content = "$preview followed by more text",
                rules = listOf(rule),
                falsePositiveIds = emptySet()
            )
        )
    }

    @Test
    fun normalizerCollapsesWhitespaceAndCase() {
        assertTrue(
            NSpamFeedbackPolicy.normalize("  MANY   spaces  ") ==
                NSpamFeedbackPolicy.normalize("many spaces")
        )
    }
}
