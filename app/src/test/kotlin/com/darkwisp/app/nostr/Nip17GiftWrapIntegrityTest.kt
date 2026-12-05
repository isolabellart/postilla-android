package com.darkwisp.app.nostr

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Nip17GiftWrapIntegrityTest {
    @Test
    fun validGiftWrapUnwrapsOnlyAfterVerifyingEveryLayer() = runBlocking {
        val sender = Keys.generate()
        val recipient = Keys.generate()
        try {
            val wrap = Nip17.createGiftWrap(
                senderPrivkey = sender.privkey,
                senderPubkey = sender.pubkey,
                recipientPubkey = recipient.pubkey,
                message = "A private hello",
                createdAt = 1_800_000_000L
            )
            val rumor = Nip17.unwrapGiftWrap(recipient.privkey, wrap)
            assertTrue(wrap.verifySignature())
            assertEquals(sender.pubkey.toHex(), rumor?.pubkey)
            assertEquals(14, rumor?.kind)
            assertEquals("A private hello", rumor?.content)
        } finally {
            sender.privkey.fill(0)
            recipient.privkey.fill(0)
        }
    }

    @Test
    fun rejectsGiftWrapWhoseOuterContentWasChanged() = runBlocking {
        val sender = Keys.generate()
        val recipient = Keys.generate()
        try {
            val wrap = Nip17.createGiftWrap(
                senderPrivkey = sender.privkey,
                senderPubkey = sender.pubkey,
                recipientPubkey = recipient.pubkey,
                message = "A private hello",
                createdAt = 1_800_000_001L
            )
            val tampered = wrap.copy(content = wrap.content + "x")
            assertNull(Nip17.unwrapGiftWrap(recipient.privkey, tampered))
        } finally {
            sender.privkey.fill(0)
            recipient.privkey.fill(0)
        }
    }

    @Test
    fun rejectsRumorWhoseClaimedAuthorDiffersFromTheSignedSeal() {
        val sender = Keys.generate()
        val rogue = Keys.generate()
        val recipient = Keys.generate()
        try {
            val rumor = Nip17.buildRumor(
                senderPubkeyHex = rogue.pubkey.toHex(),
                message = "A forged sender",
                pTag = recipient.pubkey.toHex(),
                createdAt = 1_800_000_002L
            )
            val wrap = createWrapSignedBy(sender, recipient, rumor)
            assertNull(Nip17.unwrapGiftWrap(recipient.privkey, wrap))
        } finally {
            sender.privkey.fill(0)
            rogue.privkey.fill(0)
            recipient.privkey.fill(0)
        }
    }

    @Test
    fun distinguishesUnavailableSilentDecryptFromInvalidGiftWrap() = runBlocking {
        val sender = Keys.generate()
        val recipient = Keys.generate()
        try {
            val wrap = Nip17.createGiftWrap(
                senderPrivkey = sender.privkey,
                senderPubkey = sender.pubkey,
                recipientPubkey = recipient.pubkey,
                message = "A private hello",
                createdAt = 1_800_000_003L
            )
            val result = Nip17.unwrapGiftWrapWithDecrypt(wrap) { _, _ -> null }
            assertTrue(result is Nip17.GiftWrapUnwrapResult.DecryptionUnavailable)
        } finally {
            sender.privkey.fill(0)
            recipient.privkey.fill(0)
        }
    }

    private fun createWrapSignedBy(
        sealAuthor: Keys.Keypair,
        recipient: Keys.Keypair,
        rumor: Nip17.Rumor
    ): NostrEvent {
        val sealKey = Nip44.getConversationKey(sealAuthor.privkey, recipient.pubkey)
        val encryptedRumor = try {
            Nip44.encrypt(Nip17.rumorToJson(rumor), sealKey)
        } finally {
            sealKey.fill(0)
        }
        val seal = NostrEvent.create(
            privkey = sealAuthor.privkey,
            pubkey = sealAuthor.pubkey,
            kind = 13,
            content = encryptedRumor,
            tags = emptyList(),
            createdAt = 1_800_000_010L
        )
        val throwaway = Keys.generate()
        val wrapKey = Nip44.getConversationKey(throwaway.privkey, recipient.pubkey)
        val encryptedSeal = try {
            Nip44.encrypt(seal.toJson(), wrapKey)
        } finally {
            wrapKey.fill(0)
        }
        return try {
            NostrEvent.create(
                privkey = throwaway.privkey,
                pubkey = throwaway.pubkey,
                kind = 1059,
                content = encryptedSeal,
                tags = listOf(listOf("p", recipient.pubkey.toHex())),
                createdAt = 1_800_000_011L
            )
        } finally {
            throwaway.privkey.fill(0)
        }
    }
}
