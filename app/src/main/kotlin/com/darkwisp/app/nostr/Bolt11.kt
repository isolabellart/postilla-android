package com.darkwisp.app.nostr

object Bolt11 {
    private val bech32Charset = "qpzry9x8gf2tvdw0s3jn54khce6mua7l"
    private val hrpAmountRegex = Regex("""ln\w+?(\d+)([munp]?)$""")

    data class DecodedInvoice(
        val amountSats: Long?,
        val paymentHash: String?,
        val description: String?,
        val expiry: Long,
        val timestamp: Long,
        val amountMsats: Long? = amountSats?.times(1000),
        val descriptionHash: String? = null
    ) {
        fun isExpired(nowSeconds: Long = System.currentTimeMillis() / 1000): Boolean {
            return nowSeconds > timestamp + expiry
        }
    }

    fun decode(invoice: String): DecodedInvoice? {
        val trimmed = invoice.trim()
        val normalized = if (trimmed.startsWith("lightning:", ignoreCase = true)) trimmed.substring("lightning:".length) else trimmed
        if (normalized.any { it.isLowerCase() } && normalized.any { it.isUpperCase() }) return null
        val lower = normalized.lowercase()
        val pos = lower.lastIndexOf('1')
        if (pos < 1) return null

        val hrp = lower.substring(0, pos)
        val dataStr = lower.substring(pos + 1)
        if (dataStr.length < 7 + 104) return null // timestamp(7) + signature(104) minimum

        // Decode bech32 data characters to 5-bit values
        val data5 = IntArray(dataStr.length)
        for (i in dataStr.indices) {
            val idx = bech32Charset.indexOf(dataStr[i])
            if (idx < 0) return null
            data5[i] = idx
        }

        // Remove 6-char bech32 checksum from end
        if (!verifyChecksum(hrp, data5)) return null
        val dataLen = data5.size - 6
        if (dataLen < 7 + 104) return null

        // Parse amount from HRP
        val amountSats = parseHrpAmount(hrp)

        // Timestamp: first 7 x 5-bit values = 35-bit big-endian unix timestamp
        var timestamp = 0L
        for (i in 0 until 7) {
            timestamp = (timestamp shl 5) or data5[i].toLong()
        }

        // Parse tagged fields (between timestamp and signature)
        val sigStart = dataLen - 104
        var offset = 7
        var paymentHash: String? = null
        var description: String? = null
        var descriptionHash: String? = null
        var expiry = 3600L // default 1 hour

        while (offset < sigStart) {
            if (offset + 3 > sigStart) break
            val tag = data5[offset]
            val dataLength = (data5[offset + 1] shl 5) or data5[offset + 2]
            offset += 3

            if (offset + dataLength > sigStart) break

            when (tag) {
                1 -> { // payment hash: 52 x 5-bit = 260 bits = 32 bytes + 4 padding bits
                    if (dataLength == 52) {
                        paymentHash = convert5to8(data5, offset, dataLength)?.toHex()
                    }
                }
                13 -> { // description: variable length UTF-8
                    val bytes = convert5to8(data5, offset, dataLength)
                    if (bytes != null) {
                        description = String(bytes, Charsets.UTF_8)
                    }
                }
                23 -> { // description_hash: 32-byte SHA-256 digest
                    if (dataLength == 52) {
                        descriptionHash = convert5to8(data5, offset, dataLength)?.toHex()
                    }
                }
                6 -> { // expiry: variable length integer
                    var exp = 0L
                    for (i in 0 until dataLength) {
                        exp = (exp shl 5) or data5[offset + i].toLong()
                    }
                    expiry = exp
                }
            }
            offset += dataLength
        }

        return DecodedInvoice(
            amountSats = amountSats,
            paymentHash = paymentHash,
            description = description,
            expiry = expiry,
            timestamp = timestamp,
            amountMsats = parseHrpAmountMsats(hrp),
            descriptionHash = descriptionHash
        )
    }

    private fun parseHrpAmount(hrp: String): Long? {
        val match = hrpAmountRegex.find(hrp) ?: return null
        val amount = match.groupValues[1].toLongOrNull() ?: return null
        val multiplier = match.groupValues[2]
        return when (multiplier) {
            "m" -> amount * 100_000
            "u" -> amount * 100
            "n" -> amount / 10
            "p" -> amount / 10_000
            "" -> amount * 100_000_000
            else -> null
        }
    }

    private fun parseHrpAmountMsats(hrp: String): Long? {
        val match = hrpAmountRegex.find(hrp) ?: return null
        val amount = match.groupValues[1].toLongOrNull() ?: return null
        val multiplier = match.groupValues[2]
        return try {
            when (multiplier) {
                "m" -> Math.multiplyExact(amount, 100_000_000L)
                "u" -> Math.multiplyExact(amount, 100_000L)
                "n" -> Math.multiplyExact(amount, 100L)
                "p" -> if (amount % 10L == 0L) amount / 10L else null
                "" -> Math.multiplyExact(amount, 100_000_000_000L)
                else -> null
            }
        } catch (_: ArithmeticException) {
            null
        }
    }

    /** BOLT11 uses the original Bech32 checksum (constant 1), not Bech32m. */
    private fun verifyChecksum(hrp: String, data: IntArray): Boolean {
        val expanded = buildList {
            hrp.forEach { add(it.code shr 5) }
            add(0)
            hrp.forEach { add(it.code and 31) }
        }
        var checksum = 1
        for (value in expanded + data.toList()) {
            val top = checksum ushr 25
            checksum = ((checksum and 0x1ffffff) shl 5) xor value
            val generators = intArrayOf(0x3b6a57b2, 0x26508e6d, 0x1ea119fa, 0x3d4233dd, 0x2a1462b3)
            for (i in 0..4) if (((top ushr i) and 1) != 0) checksum = checksum xor generators[i]
        }
        return checksum == 1
    }

    /** Convert 5-bit values to 8-bit byte array (bech32 to bytes) */
    private fun convert5to8(data: IntArray, offset: Int, length: Int): ByteArray? {
        var acc = 0
        var bits = 0
        val result = mutableListOf<Byte>()
        for (i in 0 until length) {
            acc = (acc shl 5) or data[offset + i]
            bits += 5
            while (bits >= 8) {
                bits -= 8
                result.add(((acc shr bits) and 0xFF).toByte())
            }
        }
        // Reject excess or non-zero padding bits; a 32-byte field must decode canonically.
        if (bits >= 5 || (bits > 0 && ((acc shl (8 - bits)) and 0xFF) != 0)) return null
        return result.toByteArray()
    }
}
