package com.darkwisp.app.nostr

import com.darkwisp.app.relay.HttpClientFactory
import java.security.MessageDigest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Never derive the trusted provider from an incoming receipt or its embedded URL. */
internal object ZapReceipts {
    data class Proof(val request: NostrEvent, val msats: Long, val hash: String)
    private data class Provider(val key: String?, val expires: Long)
    private val providers = LinkedHashMap<String, Provider>()
    private val verified = LinkedHashMap<String, Pair<String, Long>>()
    private val lookup = Mutex()

    @Synchronized fun rememberProvider(address: String, key: String?) {
        if (providers.size >= 256) providers.remove(providers.keys.first())
        providers[address] = Provider(key, System.nanoTime() + if (key == null) 30_000_000_000L else 900_000_000_000L)
    }

    private fun cached(address: String) = synchronized(this) {
        providers[address]?.takeIf { it.expires > System.nanoTime() }
    }

    // Only the active account's own address may trigger automatic resolution.
    // Other profiles use provider information learned during user-initiated lookups.
    suspend fun authenticate(event: NostrEvent, recipient: String, address: String, own: Boolean): Boolean {
        if (address.isBlank() || recipient != event.unique("p")) return false
        if (own && cached(address) == null) lookup.withLock {
            if (cached(address) == null) {
                val info = Nip57.resolveLud16(address, HttpClientFactory.getShortTimeoutClient())
                rememberProvider(address, info?.takeIf { it.allowsNostr }?.nostrPubkey)
            }
        }
        val signer = cached(address)?.key ?: return false
        val proof = checkReceipt(event, recipient, signer) ?: return false
        synchronized(this) {
            if (verified.size >= 4096) verified.remove(verified.keys.first())
            verified[event.id] = proof.hash to proof.msats
        }
        return true
    }

    @Synchronized fun amount(event: NostrEvent): Long = (verified[event.id]?.second ?: 0L) / 1000L
    @Synchronized fun payment(event: NostrEvent): String? = verified[event.id]?.first

    private fun NostrEvent.unique(name: String) =
        tags.singleOrNull { it.firstOrNull() == name }?.getOrNull(1)

    fun checkReceipt(receipt: NostrEvent, recipient: String, signer: String): Proof? = runCatching {
        if (receipt.kind != 9735 || !receipt.pubkey.equals(signer, true) ||
            receipt.unique("p") != recipient || !receipt.verifySignature()) return null
        val raw = receipt.unique("description")?.takeIf { it.length <= 65536 } ?: return null
        val request = NostrEvent.fromJson(raw)
        if (request.kind != 9734 || request.unique("p") != recipient || !request.verifySignature()) return null
        for (name in listOf("e", "a")) {
            val a = receipt.tags.filter { it.firstOrNull() == name }.map { it.getOrNull(1) }
            val b = request.tags.filter { it.firstOrNull() == name }.map { it.getOrNull(1) }
            if (a != b || a.size > 1 || null in a) return null
        }
        val invoice = receipt.unique("bolt11")?.takeIf { it.length <= 16384 } ?: return null
        val decoded = Bolt11.decode(invoice) ?: return null
        val amount = decoded.amountMsats?.takeIf { it > 0 } ?: return null
        if (request.tags.any { it.firstOrNull() == "amount" } &&
            request.unique("amount")?.toLongOrNull() != amount) return null
        val hash = decoded.paymentHash ?: return null
        val commitment = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray()).toHex()
        if (!decoded.descriptionHash.equals(commitment, true)) return null
        if (receipt.tags.any { it.firstOrNull() == "preimage" } &&
            !Nip47.isValidPreimageForPaymentHash(receipt.unique("preimage") ?: return null, hash)) return null
        // Historical receipts need not have an invoice still payable today.
        Proof(request, amount, hash)
    }.getOrNull()
}
