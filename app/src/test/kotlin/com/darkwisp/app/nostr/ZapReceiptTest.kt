package com.darkwisp.app.nostr

import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest

class ZapReceiptTest {
    // Synthetic BOLT11 fields, checksum and empty signature area. No payable invoice.
    private fun fixture(description: String, prefix: String): String {
        fun words(input: ByteArray): List<Int> {
            val bits = input.joinToString("") { (it.toInt() and 255).toString(2).padStart(8, '0') }
            return bits.chunked(5).map { it.padEnd(5, '0').toInt(2) }
        }
        val h = MessageDigest.getInstance("SHA-256")
        val data = List(7) { 0 } + listOf(1,1,20) + words(h.digest(ByteArray(32))) +
            listOf(23,1,20) + words(h.digest(description.toByteArray())) + List(104) { 0 }
        val generator = intArrayOf(0x3b6a57b2,0x26508e6d,0x1ea119fa,0x3d4233dd,0x2a1462b3)
        var acc = 1
        val expanded = prefix.map { it.code shr 5 } + 0 + prefix.map { it.code and 31 }
        for (x in expanded + data + List(6) { 0 }) {
            val high = acc ushr 25
            acc = ((acc and 0x1ffffff) shl 5) xor x
            for (i in 0..4) if (((high shr i) and 1) != 0) acc = acc xor generator[i]
        }
        val checksum = List(6) { ((acc xor 1) ushr (5 * (5-it))) and 31 }
        return prefix + "1" + (data + checksum).joinToString("") { "qpzry9x8gf2tvdw0s3jn54khce6mua7l"[it].toString() }
    }

    @Test fun verifiesServiceRecipientAmountAndOriginalDescription() {
        val sender = Keys.generate()
        val provider = Keys.generate()
        val recipient = "ab".repeat(32)
        val raw = NostrEvent.create(privkey=sender.privkey, pubkey=sender.pubkey, kind=9734, content="",
            tags=listOf(listOf("p",recipient),listOf("amount","125000"))).toJson()
        fun receipt(encoded: String) = NostrEvent.create(privkey=provider.privkey, pubkey=provider.pubkey,
            kind=9735, content="", tags=listOf(listOf("p",recipient), listOf("description",raw),
                listOf("bolt11",encoded), listOf("preimage","00".repeat(32))))
        val signer = provider.pubkey.toHex()
        val event = receipt(fixture(raw,"lnbc1250n"))
        assertEquals(125000L, ZapReceipts.checkReceipt(event,recipient,signer)!!.msats)
        assertNull(ZapReceipts.checkReceipt(event,recipient,sender.pubkey.toHex()))
        assertNull(ZapReceipts.checkReceipt(event,signer,signer))
        assertNull(ZapReceipts.checkReceipt(receipt(fixture(raw,"lnbc1251n")),recipient,signer))
        assertNull(ZapReceipts.checkReceipt(receipt(fixture(raw+" ","lnbc1250n")),recipient,signer))
    }
}
