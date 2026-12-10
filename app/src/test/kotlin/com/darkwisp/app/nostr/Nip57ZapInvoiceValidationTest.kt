package com.darkwisp.app.nostr

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

class Nip57ZapInvoiceValidationTest {
    private data class Fixture(
        val request: NostrEvent,
        val recipient: String,
        val lud16: String,
        val decoded: Bolt11.DecodedInvoice
    )

    private fun fixture(): Fixture {
        val sender = Keys.generate()
        val recipient = "ab".repeat(32)
        val lud16 = "artist@example.com"
        val amountMsats = 125_000L
        val request = NostrEvent.create(
            privkey = sender.privkey,
            pubkey = sender.pubkey,
            kind = 9734,
            content = "test zap",
            tags = listOf(
                listOf("p", recipient),
                listOf("amount", amountMsats.toString()),
                listOf("lnurl", lud16)
            )
        )
        val descriptionHash = MessageDigest.getInstance("SHA-256")
            .digest(request.toJson().toByteArray(Charsets.UTF_8)).toHex()
        return Fixture(
            request = request,
            recipient = recipient,
            lud16 = lud16,
            decoded = Bolt11.DecodedInvoice(
                amountSats = 125,
                paymentHash = "cd".repeat(32),
                description = null,
                expiry = 3600,
                timestamp = 1_000,
                amountMsats = amountMsats,
                descriptionHash = descriptionHash
            )
        )
    }

    @Test
    fun acceptsInvoiceBoundToExactZapRequestAndRecipient() {
        val f = fixture()
        assertTrue(
            Nip57.validateZapInvoice(
                f.decoded, 125_000L, f.request, f.recipient, f.lud16, "ef".repeat(32),
                nowSeconds = 2_000
            )
        )
    }

    @Test
    fun rejectsWrongAmountAndMalformedOrMissingLnurlServiceIdentity() {
        val f = fixture()
        assertFalse(Nip57.validateZapInvoice(f.decoded, 126_000L, f.request, f.recipient, f.lud16, "ef".repeat(32), 2_000))
        assertFalse(Nip57.validateZapInvoice(f.decoded, 125_000L, f.request, f.recipient, f.lud16, "not-a-pubkey", 2_000))
        assertFalse(Nip57.validateZapInvoice(f.decoded, 125_000L, f.request, f.recipient, f.lud16, null, 2_000))
    }

    @Test
    fun rejectsMismatchedDescriptionHashExpiredInvoiceAndTamperedRequest() {
        val f = fixture()
        assertFalse(
            Nip57.validateZapInvoice(
                f.decoded.copy(descriptionHash = "ef".repeat(32)),
                125_000L, f.request, f.recipient, f.lud16, "ef".repeat(32), 2_000
            )
        )
        assertFalse(
            Nip57.validateZapInvoice(
                f.decoded.copy(timestamp = 0, expiry = 1),
                125_000L, f.request, f.recipient, f.lud16, "ef".repeat(32), 2_000
            )
        )
        assertFalse(
            Nip57.validateZapInvoice(
                f.decoded, 125_000L, f.request.copy(content = "tampered"),
                f.recipient, f.lud16, "ef".repeat(32), 2_000
            )
        )
    }

    @Test
    fun callbackMustUseHttpsWithoutEmbeddedCredentials() {
        assertTrue(Nip57.isSecureCallbackUrl("https://wallet.example/lnurl/callback"))
        assertFalse(Nip57.isSecureCallbackUrl("http://wallet.example/callback"))
        assertFalse(Nip57.isSecureCallbackUrl("https://user:pass@wallet.example/callback"))
        assertFalse(Nip57.isSecureCallbackUrl("https://wallet.example/callback#fragment"))
    }
}
