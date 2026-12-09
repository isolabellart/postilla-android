package com.darkwisp.app.nostr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Nip47LightningAddressTest {
    @Test
    fun connectionUriAddressHasPriority() {
        assertEquals(
            "uri@getalby.com",
            Nip47.resolveLightningAddress(
                " uri@getalby.com ",
                "account@domain.com",
                "service@wallet.com"
            )
        )
    }

    @Test
    fun backupAuthorsProfileIsUsedWhenUriHasNoAddress() {
        assertEquals(
            "artist@getalby.com",
            Nip47.resolveLightningAddress(null, " artist@getalby.com ", "service@wallet.com")
        )
    }

    @Test
    fun walletServiceProfileIsLastFallback() {
        assertEquals(
            "service@wallet.com",
            Nip47.resolveLightningAddress(null, null, " service@wallet.com ")
        )
    }

    @Test
    fun blankAddressesAreIgnored() {
        assertNull(Nip47.resolveLightningAddress("  ", "", null))
    }

    @Test
    fun parsesLightningAddressFromNwcConnectionUri() {
        val connection = Nip47.parseConnectionString(
            "nostr+walletconnect://${"a".repeat(64)}" +
                "?relay=wss%3A%2F%2Frelay.example&secret=${"b".repeat(64)}" +
                "&lud16=keith%40getalby.com"
        )

        assertEquals("keith@getalby.com", connection?.lud16)
    }
}
