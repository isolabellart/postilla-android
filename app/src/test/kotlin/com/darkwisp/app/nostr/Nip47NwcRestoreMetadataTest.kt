package com.darkwisp.app.nostr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class Nip47NwcRestoreMetadataTest {
    @Test
    fun extractsLightningAddressAndRelayFromBackupUri() {
        val pubkey = "11".repeat(32)
        val secret = "22".repeat(32)
        val uri = "nostr+walletconnect://$pubkey?relay=wss%3A%2F%2Frelay.example&secret=$secret&lud16=artist%40example.com"

        val connection = Nip47.parseConnectionString(uri)

        assertNotNull(connection)
        assertEquals("artist@example.com", connection?.lud16)
        assertEquals("wss://relay.example", connection?.relayUrl)
    }

    @Test
    fun missingLightningAddressRemainsAbsent() {
        val pubkey = "11".repeat(32)
        val secret = "22".repeat(32)
        val uri = "nostr+walletconnect://$pubkey?relay=wss%3A%2F%2Frelay.example&secret=$secret"

        val connection = Nip47.parseConnectionString(uri)

        assertNotNull(connection)
        assertNull(connection?.lud16)
    }
}
