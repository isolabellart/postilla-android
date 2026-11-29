package com.darkwisp.app

import com.darkwisp.app.nostr.Bolt11
import com.darkwisp.app.nostr.Nip57
import com.darkwisp.app.nostr.NostrEvent
import com.darkwisp.app.nostr.hexToByteArray
import com.darkwisp.app.relay.HttpClientFactory
import com.darkwisp.app.relay.RelayConfig
import com.darkwisp.app.repo.ZapSender
import com.darkwisp.app.ui.component.NsecPasteGuard
import com.darkwisp.app.ui.component.isSafeExternalWebUrl
import com.darkwisp.app.ui.component.isSafeImageModelUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class SecurityAuditRegressionTest {

    @After
    fun tearDown() {
        HttpClientFactory.setTorSocks(HttpClientFactory.TorSocks.Off)
    }

    @Test
    fun hexToByteArrayRejectsNonHexCharacters() {
        assertThrows(IllegalArgumentException::class.java) {
            "zzzz".hexToByteArray()
        }
        assertThrows(IllegalArgumentException::class.java) {
            "12g4".hexToByteArray()
        }
    }

    @Test
    fun parseVerifiedOrNullRejectsTamperedOrUnsignedEventsAndHonorsVerifier() {
        val pubkeyHex = "11".repeat(32)
        val createdAt = 1_800_000_000L
        val validId = NostrEvent.computeId(pubkeyHex, createdAt, 1, emptyList(), "hello nostr")
        val candidate = NostrEvent(
            id = validId,
            pubkey = pubkeyHex,
            created_at = createdAt,
            kind = 1,
            tags = emptyList(),
            content = "hello nostr",
            sig = "aa".repeat(64)
        )

        // With an injected verifier simulating valid Schnorr check, event is accepted
        val parsed = NostrEvent.parseVerifiedOrNull(candidate.toJson(), verifier = { true })
        assertNotNull(parsed)
        assertEquals(validId, parsed?.id)

        // Real default verifySignature() rejects tampered content (ID mismatch), missing sig, or non-64-hex pubkey
        val tamperedContent = candidate.copy(content = "tampered content")
        assertNull(NostrEvent.parseVerifiedOrNull(tamperedContent.toJson()))
        assertNull(NostrEvent.parseVerifiedOrNull(candidate.copy(sig = "").toJson()))
        assertNull(NostrEvent.parseVerifiedOrNull(candidate.copy(pubkey = "bad").toJson()))
        assertNull(NostrEvent.parseVerifiedOrNull("not-json"))
    }

    @Test
    fun nip57EmbeddedZapRequestRejectsForgedReceiptsAndFiltersInsecureRelays() {
        val pubkeyHex = "11".repeat(32)
        val createdAt = 1_800_000_000L
        val tags = listOf(
            listOf("p", "22".repeat(32)),
            listOf("relays", "wss://relay.example.com", "ws://evil.example:8080")
        )
        val zapReqId = NostrEvent.computeId(pubkeyHex, createdAt, 9734, tags, "great post")
        val zapReq = NostrEvent(
            id = zapReqId,
            pubkey = pubkeyHex,
            created_at = createdAt,
            kind = 9734,
            tags = tags,
            content = "great post",
            sig = "bb".repeat(64)
        )

        val validReceipt = NostrEvent(
            id = "receipt-id",
            pubkey = "33".repeat(32),
            created_at = createdAt,
            kind = 9735,
            tags = listOf(listOf("description", zapReq.toJson())),
            content = "",
            sig = "44".repeat(64)
        )

        // Tampered kind-9734 inner event (ID mismatch) is rejected by default verification
        val forgedReceipt = validReceipt.copy(
            tags = listOf(listOf("description", zapReq.copy(content = "forged message").toJson()))
        )
        assertNull(Nip57.getZapperPubkey(forgedReceipt))
        assertEquals("", Nip57.getZapMessage(forgedReceipt))
        assertTrue(Nip57.getZapRequestRelays(forgedReceipt).isEmpty())

        // Wrong kind (1 instead of 9734) is rejected even if verifier returns true
        val wrongKind = validReceipt.copy(
            tags = listOf(listOf("description", zapReq.copy(kind = 1).toJson()))
        )
        assertNull(Nip57.parseVerifiedZapRequest(wrongKind, verifier = { true }))

        // Valid verified kind-9734 passes parseVerifiedZapRequest, and RelayConfig filters ws:// relays
        val verified = Nip57.parseVerifiedZapRequest(validReceipt, verifier = { true })
        assertNotNull(verified)
        val filteredRelays = verified!!.tags.first { it[0] == "relays" }.drop(1).filter { RelayConfig.isValidUrl(it) }
        assertEquals(listOf("wss://relay.example.com"), filteredRelays)
    }

    @Test
    fun nip57LnurlUrlBuildersEnforceHttpsAndPreventPathInjection() {
        HttpClientFactory.setTorSocks(HttpClientFactory.TorSocks.Off)

        assertNull(Nip57.buildLud16Url("alice@evil.com/pwn"))
        assertNull(Nip57.buildLud16Url("alice@evil.com:8443"))
        assertNull(Nip57.buildLud16Url("@evil.com"))
        val validLud16 = Nip57.buildLud16Url("alice@example.com")
        assertNotNull(validLud16)
        assertEquals("https://example.com/.well-known/lnurlp/alice", validLud16.toString())

        assertNull(Nip57.buildLnurlCallbackUrl("http://evil.com/callback", 10_000L))
        val validCallback = Nip57.buildLnurlCallbackUrl("https://pay.example.com/lnurl?tag=payRequest", 21_000L)
        assertNotNull(validCallback)
        assertEquals("21000", validCallback?.queryParameter("amount"))
        assertEquals("payRequest", validCallback?.queryParameter("tag"))
    }

    @Test
    fun httpClientFactoryAllowsOnlyHttpsOrTorOnion() {
        HttpClientFactory.setTorSocks(HttpClientFactory.TorSocks.Off)
        assertTrue(HttpClientFactory.isAllowedHttpUrl("https://example.com".toHttpUrl()))
        assertFalse(HttpClientFactory.isAllowedHttpUrl("http://example.com".toHttpUrl()))
        assertFalse(HttpClientFactory.isAllowedHttpUrl("http://exampleonionaddress.onion".toHttpUrl()))
        assertFalse(HttpClientFactory.isAllowedHttpUrl("https://exampleonionaddress.onion".toHttpUrl()))

        HttpClientFactory.setTorSocks(HttpClientFactory.TorSocks.Ready(9050))
        assertTrue(HttpClientFactory.isAllowedHttpUrl("http://exampleonionaddress.onion".toHttpUrl()))
        assertTrue(HttpClientFactory.isAllowedHttpUrl("https://exampleonionaddress.onion".toHttpUrl()))
        assertFalse(HttpClientFactory.isAllowedHttpUrl("http://example.com".toHttpUrl()))
    }

    @Test
    fun readBoundedBytesAbortsOversizedStreams() {
        val stream = ByteArrayInputStream(ByteArray(1024) { 1 })
        assertThrows(IOException::class.java) {
            HttpClientFactory.readBoundedBytes(stream, 512)
        }
    }

    @Test
    fun zapSenderVerifyInvoiceRejectsMismatchedAmountExpiredAndAmountless() {
        val valid = encodeMinimalBolt11(
            hrp = "lnbc21u",
            timestamp = System.currentTimeMillis() / 1000,
            expiry = 3600L
        )
        val ok = ZapSender.verifyZapInvoice(valid, 2_100_000L)
        assertTrue(ok.isSuccess)
        assertEquals(2_100_000L, Bolt11.decode(valid)?.amountMsats)

        assertTrue(ZapSender.verifyZapInvoice(valid, 1_000_000L).isFailure)

        val expired = encodeMinimalBolt11(
            hrp = "lnbc21u",
            timestamp = (System.currentTimeMillis() / 1000) - 7200L,
            expiry = 3600L
        )
        assertTrue(ZapSender.verifyZapInvoice(expired, 2_100_000L).isFailure)

        val amountless = encodeMinimalBolt11(
            hrp = "lnbc",
            timestamp = System.currentTimeMillis() / 1000,
            expiry = 3600L
        )
        assertTrue(ZapSender.verifyZapInvoice(amountless, 2_100_000L).isFailure)
    }

    @Test
    fun nsecPasteGuardDetectsMixedAndUppercaseNsec() {
        val sampleLower = "nsec1" + "a".repeat(58)
        val sampleUpper = "NSEC1" + "A".repeat(58)
        assertTrue(NsecPasteGuard.containsNsec(sampleLower))
        assertTrue(NsecPasteGuard.containsNsec("prefix $sampleUpper suffix"))
    }

    @Test
    fun securityUiHelpersRejectUnsafeUriSchemesAndClearnetImages() {
        assertTrue(isSafeExternalWebUrl("https://postilla.app/docs"))
        assertTrue(isSafeExternalWebUrl("http://example.com"))
        assertFalse(isSafeExternalWebUrl("javascript:alert(1)"))
        assertFalse(isSafeExternalWebUrl("intent://scan/#Intent;end"))
        assertFalse(isSafeExternalWebUrl("file:///etc/passwd"))
        assertFalse(isSafeExternalWebUrl("content://com.darkwisp.app.fileprovider/diagnostics/wisp_diagnostic.log"))

        assertTrue(isSafeImageModelUrl("https://cdn.example.com/pic.jpg"))
        assertTrue(isSafeImageModelUrl("http://exampleonionaddress.onion/pic.jpg"))
        assertFalse(isSafeImageModelUrl("http://cdn.example.com/pic.jpg"))
    }

    private fun encodeMinimalBolt11(hrp: String, timestamp: Long, expiry: Long): String {
        val charset = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"
        val tsChars = CharArray(7) { i ->
            val shift = (6 - i) * 5
            charset[((timestamp ushr shift) and 0x1F).toInt()]
        }
        // Tag 6 (expiry), data length = 3 (15 bits)
        val expChars = charArrayOf(
            charset[6],
            charset[0],
            charset[3],
            charset[((expiry ushr 10) and 0x1F).toInt()],
            charset[((expiry ushr 5) and 0x1F).toInt()],
            charset[(expiry and 0x1F).toInt()]
        )
        val sigAndChecksum = "q".repeat(104 + 6)
        return hrp + "1" + String(tsChars) + String(expChars) + sigAndChecksum
    }
}
