package com.darkwisp.app.nostr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Nip78NwcBackupMetadataTest {
    @Test
    fun extractsClientTagFromNwcBackup() {
        val event = NostrEvent.createUnsigned(
            pubkeyHex = "a".repeat(64),
            kind = Nip78.KIND,
            content = "encrypted",
            tags = listOf(
                listOf("d", Nip78.NWC_BACKUP_D_TAG),
                listOf("client", "Sidecar"),
                listOf("encryption", "nip44")
            )
        )

        assertEquals("Sidecar", Nip78.extractNwcBackupClient(event))
    }

    @Test
    fun missingOrBlankClientTagIsUnknown() {
        val missing = NostrEvent.createUnsigned(
            pubkeyHex = "a".repeat(64),
            kind = Nip78.KIND,
            content = "encrypted"
        )
        val blank = NostrEvent.createUnsigned(
            pubkeyHex = "a".repeat(64),
            kind = Nip78.KIND,
            content = "encrypted",
            tags = listOf(listOf("client", "   "))
        )

        assertNull(Nip78.extractNwcBackupClient(missing))
        assertNull(Nip78.extractNwcBackupClient(blank))
    }
}
