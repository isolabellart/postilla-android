package com.darkwisp.app.nostr

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Nip47SecurityTest {
    private fun connection(): Nip47.NwcConnection {
        val service = Keys.generate()
        val client = Keys.generate()
        return Nip47.NwcConnection(
            walletServicePubkey = service.pubkey,
            relayUrl = "wss://relay.example",
            clientSecret = client.privkey
        )
    }

    @Test
    fun acceptsOnlySignedResponseFromConfiguredWalletForPendingRequest() {
        val conn = connection()
        val serviceSecret = Keys.generate().privkey
        // Rebuild the connection with a service key whose public key matches the signer.
        val service = Keys.fromPrivkey(serviceSecret)
        val client = Keys.fromPrivkey(conn.clientSecret)
        val bound = conn.copy(walletServicePubkey = service.pubkey)
        val requestId = "12".repeat(32)
        val event = NostrEvent.create(
            privkey = service.privkey,
            pubkey = service.pubkey,
            kind = 23195,
            content = "encrypted-payload",
            tags = listOf(listOf("e", requestId), listOf("p", client.pubkey.toHex()))
        )

        assertTrue(Nip47.isValidResponseEnvelope(bound, event, requestId))
    }

    @Test
    fun rejectsResponseSignedByAnotherPubkey() {
        val conn = connection()
        val attacker = Keys.generate()
        val client = Keys.fromPrivkey(conn.clientSecret)
        val requestId = "34".repeat(32)
        val event = NostrEvent.create(
            privkey = attacker.privkey,
            pubkey = attacker.pubkey,
            kind = 23195,
            content = "encrypted-payload",
            tags = listOf(listOf("e", requestId), listOf("p", client.pubkey.toHex()))
        )

        assertFalse(Nip47.isValidResponseEnvelope(conn, event, requestId))
    }

    @Test
    fun rejectsTamperedOrMisroutedResponse() {
        val service = Keys.generate()
        val client = Keys.generate()
        val conn = Nip47.NwcConnection(service.pubkey, "wss://relay.example", client.privkey)
        val requestId = "56".repeat(32)
        val signed = NostrEvent.create(
            privkey = service.privkey,
            pubkey = service.pubkey,
            kind = 23195,
            content = "encrypted-payload",
            tags = listOf(listOf("e", requestId), listOf("p", client.pubkey.toHex()))
        )

        assertFalse(Nip47.isValidResponseEnvelope(conn, signed.copy(content = "tampered"), requestId))
        assertFalse(Nip47.isValidResponseEnvelope(conn, signed, "78".repeat(32)))
        val wrongRecipient = signed.copy(
            tags = listOf(listOf("e", requestId), listOf("p", "99".repeat(32)))
        )
        assertFalse(Nip47.isValidResponseEnvelope(conn, wrongRecipient, requestId))
    }

    @Test
    fun rejectsCleartextAndMalformedNwcRelayConnections() {
        val pubkey = "11".repeat(32)
        val secret = "22".repeat(32)
        val cleartext = "nostr+walletconnect://$pubkey?relay=ws%3A%2F%2Frelay.example&secret=$secret"
        val malformed = "nostr+walletconnect://11?relay=wss%3A%2F%2Frelay.example&secret=$secret"

        assertFalse(Nip47.parseConnectionString(cleartext) != null)
        assertFalse(Nip47.parseConnectionString(malformed) != null)
    }

    @Test
    fun validatesPaymentPreimageAgainstInvoiceHash() {
        val preimage = "00".repeat(32)
        val correctHash = "66687aadf862bd776c8fc18b8e9f8e20089714856ee233b3902a591d0d5f2925"

        assertTrue(Nip47.isValidPreimageForPaymentHash(preimage, correctHash))
        assertFalse(Nip47.isValidPreimageForPaymentHash("01".repeat(32), correctHash))
        assertFalse(Nip47.isValidPreimageForPaymentHash("not-hex", correctHash))
    }
}
