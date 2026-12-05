package com.darkwisp.app.nostr

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.security.SecureRandom

object Nip17 {
    private val json = Json { ignoreUnknownKeys = true }
    private val random = SecureRandom()

    data class Rumor(
        val pubkey: String,
        val createdAt: Long,
        val kind: Int,
        val content: String,
        val tags: List<List<String>>
    )

    sealed interface GiftWrapUnwrapResult {
        data class Success(val rumor: Rumor) : GiftWrapUnwrapResult
        object DecryptionUnavailable : GiftWrapUnwrapResult
        object Invalid : GiftWrapUnwrapResult
    }

    /**
     * Create a gift-wrapped DM (kind 1059) from sender to recipient.
     * Implements the 3-layer NIP-17 scheme: rumor(14) -> seal(13) -> gift wrap(1059).
     */
    suspend fun createGiftWrap(
        senderPrivkey: ByteArray,
        senderPubkey: ByteArray,
        recipientPubkey: ByteArray,
        message: String,
        replyTags: List<List<String>> = emptyList(),
        rumorPTag: String? = null,
        rumorKind: Int = 14,
        targetDifficulty: Int = 0,
        onProgress: ((Long) -> Unit)? = null,
        createdAt: Long = System.currentTimeMillis() / 1000
    ): NostrEvent {
        val senderPubkeyHex = senderPubkey.toHex()
        val recipientPubkeyHex = recipientPubkey.toHex()

        // Layer 1: Build unsigned rumor (id but no sig)
        val rumorTags = mutableListOf<List<String>>()
        if (rumorKind == 14 || rumorKind == 15) rumorTags.add(listOf("p", rumorPTag ?: recipientPubkeyHex))
        rumorTags.addAll(replyTags)

        val now = createdAt
        val rumorId = NostrEvent.computeId(senderPubkeyHex, now, rumorKind, rumorTags, message)
        val rumorJson = buildJsonObject {
            put("id", JsonPrimitive(rumorId))
            put("kind", JsonPrimitive(rumorKind))
            put("pubkey", JsonPrimitive(senderPubkeyHex))
            put("created_at", JsonPrimitive(now))
            put("tags", buildJsonArray {
                for (tag in rumorTags) {
                    add(buildJsonArray { for (t in tag) add(JsonPrimitive(t)) })
                }
            })
            put("content", JsonPrimitive(message))
        }.toString()

        // Layer 2: Seal (kind 13) — encrypt rumor with sender→recipient conversation key
        val senderRecipientKey = Nip44.getConversationKey(senderPrivkey, recipientPubkey)
        val encryptedRumor = Nip44.encrypt(rumorJson, senderRecipientKey)
        senderRecipientKey.wipe()
        val sealTimestamp = randomizeTimestamp(now)
        val seal = NostrEvent.create(
            privkey = senderPrivkey,
            pubkey = senderPubkey,
            kind = 13,
            content = encryptedRumor,
            tags = emptyList(),
            createdAt = sealTimestamp
        )

        // Layer 3: Gift wrap (kind 1059) — encrypt seal with throwaway→recipient key
        val throwaway = Keys.generate()
        val throwawayRecipientKey = Nip44.getConversationKey(throwaway.privkey, recipientPubkey)
        val encryptedSeal = Nip44.encrypt(seal.toJson(), throwawayRecipientKey)
        val wrapTimestamp = randomizeTimestamp(now)
        val baseTags = listOf(listOf("p", recipientPubkeyHex))

        val finalTags: List<List<String>>
        val finalCreatedAt: Long
        if (targetDifficulty > 0) {
            val result = Nip13.mine(
                pubkeyHex = throwaway.pubkey.toHex(),
                kind = 1059,
                content = encryptedSeal,
                tags = baseTags,
                targetDifficulty = targetDifficulty,
                createdAt = wrapTimestamp,
                onProgress = onProgress
            )
            finalTags = result.tags
            finalCreatedAt = result.createdAt
        } else {
            finalTags = baseTags
            finalCreatedAt = wrapTimestamp
        }

        val giftWrap = NostrEvent.create(
            privkey = throwaway.privkey,
            pubkey = throwaway.pubkey,
            kind = 1059,
            content = encryptedSeal,
            tags = finalTags,
            createdAt = finalCreatedAt
        )

        // Wipe throwaway private key — no reason for it to persist
        throwaway.wipe()
        throwawayRecipientKey.wipe()

        return giftWrap
    }

    /**
     * Unwrap a received gift wrap (kind 1059) and verify every signed layer.
     * The rumor is unsigned by design, so its claimed author and ID must match
     * the authenticated seal author and the canonical Nostr event serialization.
     */
    fun unwrapGiftWrap(recipientPrivkey: ByteArray, giftWrap: NostrEvent): Rumor? {
        if (giftWrap.kind != 1059 || !giftWrap.verifySignature()) return null

        return try {
            val throwawayPubkey = giftWrap.pubkey.hexToByteArray()
            val throwawayKey = Nip44.getConversationKey(recipientPrivkey, throwawayPubkey)
            val sealJson = try {
                Nip44.decrypt(giftWrap.content, throwawayKey)
            } finally {
                throwawayKey.wipe()
            }

            val seal = runCatching { NostrEvent.fromJson(sealJson) }.getOrNull() ?: return null
            if (!isValidSeal(seal)) return null

            val sealKey = Nip44.getConversationKey(recipientPrivkey, seal.pubkey.hexToByteArray())
            val rumorJson = try {
                Nip44.decrypt(seal.content, sealKey)
            } finally {
                sealKey.wipe()
            }
            parseVerifiedRumor(seal, rumorJson)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Unwrap through an asynchronous NIP-44 decrypt operation. Background
     * services can pass a silent ContentResolver-only capability and avoid
     * opening a signer activity while Android is in the background.
     */
    suspend fun unwrapGiftWrapWithDecrypt(
        giftWrap: NostrEvent,
        decrypt: suspend (ciphertext: String, peerPubkeyHex: String) -> String?
    ): GiftWrapUnwrapResult {
        if (giftWrap.kind != 1059 || !giftWrap.verifySignature()) {
            return GiftWrapUnwrapResult.Invalid
        }

        val sealJson = try {
            decrypt(giftWrap.content, giftWrap.pubkey)
        } catch (_: Exception) {
            null
        } ?: return GiftWrapUnwrapResult.DecryptionUnavailable

        val seal = runCatching { NostrEvent.fromJson(sealJson) }.getOrNull()
            ?: return GiftWrapUnwrapResult.Invalid
        if (!isValidSeal(seal)) return GiftWrapUnwrapResult.Invalid

        val rumorJson = try {
            decrypt(seal.content, seal.pubkey)
        } catch (_: Exception) {
            null
        } ?: return GiftWrapUnwrapResult.DecryptionUnavailable

        val rumor = parseVerifiedRumor(seal, rumorJson) ?: return GiftWrapUnwrapResult.Invalid
        return GiftWrapUnwrapResult.Success(rumor)
    }

    private fun isValidSeal(seal: NostrEvent): Boolean =
        seal.kind == 13 && seal.tags.isEmpty() && seal.verifySignature()

    private fun parseVerifiedRumor(seal: NostrEvent, rumorJson: String): Rumor? {
        val rumorObj = json.parseToJsonElement(rumorJson).jsonObject
        val kind = rumorObj["kind"]?.jsonPrimitive?.content?.toIntOrNull() ?: return null
        if (kind != 14 && kind != 7 && kind != 15 && kind != 1 &&
            kind != Stories.KIND_STORY_VIEW_RECEIPT
        ) return null

        val declaredId = rumorObj["id"]?.jsonPrimitive?.content ?: return null
        val rumorPubkey = rumorObj["pubkey"]?.jsonPrimitive?.content ?: return null
        val createdAt = rumorObj["created_at"]?.jsonPrimitive?.content?.toLongOrNull() ?: return null
        val tags = rumorObj["tags"]?.jsonArray?.map { tagArr ->
            tagArr.jsonArray.map { it.jsonPrimitive.content }
        } ?: return null
        val content = rumorObj["content"]?.jsonPrimitive?.content ?: return null

        if (rumorPubkey != seal.pubkey) return null
        if (!rumorPubkey.matches(Regex("^[0-9a-f]{64}$"))) return null
        if (!declaredId.matches(Regex("^[0-9a-f]{64}$"))) return null
        if (declaredId != NostrEvent.computeId(rumorPubkey, createdAt, kind, tags, content)) return null

        return Rumor(
            pubkey = rumorPubkey,
            createdAt = createdAt,
            kind = kind,
            content = content,
            tags = tags
        )
    }

    /**
     * Create a gift-wrapped DM using a NostrSigner (for remote signer support).
     * The seal is encrypted and signed via the signer. The gift wrap layer
     * still uses a local throwaway key (no reason to involve the signer).
     */
    suspend fun createGiftWrapRemote(
        signer: NostrSigner,
        recipientPubkeyHex: String,
        message: String,
        replyTags: List<List<String>> = emptyList(),
        rumorPTag: String? = null,
        rumorKind: Int = 14,
        targetDifficulty: Int = 0,
        onProgress: ((Long) -> Unit)? = null,
        createdAt: Long = System.currentTimeMillis() / 1000
    ): NostrEvent {
        val senderPubkeyHex = signer.pubkeyHex

        // Layer 1: Build unsigned rumor (id but no sig)
        val rumorTags = mutableListOf<List<String>>()
        if (rumorKind == 14 || rumorKind == 15) rumorTags.add(listOf("p", rumorPTag ?: recipientPubkeyHex))
        rumorTags.addAll(replyTags)

        val now = createdAt
        val rumorId = NostrEvent.computeId(senderPubkeyHex, now, rumorKind, rumorTags, message)
        val rumorJson = buildJsonObject {
            put("id", JsonPrimitive(rumorId))
            put("kind", JsonPrimitive(rumorKind))
            put("pubkey", JsonPrimitive(senderPubkeyHex))
            put("created_at", JsonPrimitive(now))
            put("tags", buildJsonArray {
                for (tag in rumorTags) {
                    add(buildJsonArray { for (t in tag) add(JsonPrimitive(t)) })
                }
            })
            put("content", JsonPrimitive(message))
        }.toString()

        // Layer 2: Seal (kind 13) — encrypt rumor with signer, sign seal with signer
        val encryptedRumor = signer.nip44Encrypt(rumorJson, recipientPubkeyHex)
        val sealTimestamp = randomizeTimestamp(now)
        val seal = signer.signEvent(
            kind = 13,
            content = encryptedRumor,
            tags = emptyList(),
            createdAt = sealTimestamp
        )

        // Layer 3: Gift wrap (kind 1059) — local throwaway key (no signer needed)
        val throwaway = Keys.generate()
        val throwawayRecipientKey = Nip44.getConversationKey(throwaway.privkey, recipientPubkeyHex.hexToByteArray())
        val encryptedSeal = Nip44.encrypt(seal.toJson(), throwawayRecipientKey)
        val wrapTimestamp = randomizeTimestamp(now)
        val baseTags = listOf(listOf("p", recipientPubkeyHex))

        val finalTags: List<List<String>>
        val finalCreatedAt: Long
        if (targetDifficulty > 0) {
            val result = Nip13.mine(
                pubkeyHex = throwaway.pubkey.toHex(),
                kind = 1059,
                content = encryptedSeal,
                tags = baseTags,
                targetDifficulty = targetDifficulty,
                createdAt = wrapTimestamp,
                onProgress = onProgress
            )
            finalTags = result.tags
            finalCreatedAt = result.createdAt
        } else {
            finalTags = baseTags
            finalCreatedAt = wrapTimestamp
        }

        val giftWrap = NostrEvent.create(
            privkey = throwaway.privkey,
            pubkey = throwaway.pubkey,
            kind = 1059,
            content = encryptedSeal,
            tags = finalTags,
            createdAt = finalCreatedAt
        )

        throwaway.wipe()
        throwawayRecipientKey.wipe()

        return giftWrap
    }

    /**
     * Unwrap a received gift wrap using a NostrSigner with the same integrity checks.
     */
    suspend fun unwrapGiftWrapRemote(signer: NostrSigner, giftWrap: NostrEvent): Rumor? =
        when (val result = unwrapGiftWrapWithDecrypt(giftWrap) { ciphertext, peerPubkey ->
            signer.nip44Decrypt(ciphertext, peerPubkey)
        }) {
            is GiftWrapUnwrapResult.Success -> result.rumor
            else -> null
        }

    /**
     * Compute the deterministic event ID for a rumor (kind 14), using the same
     * SHA-256 serialization as regular Nostr events. This ID is used as the e-tag
     * target for replies and private reactions.
     */
    fun computeRumorId(rumor: Rumor): String =
        NostrEvent.computeId(rumor.pubkey, rumor.createdAt, rumor.kind, rumor.tags, rumor.content)

    /** Serialize a Rumor to a JSON string (for debug inspection). */
    fun rumorToJson(rumor: Rumor): String = buildJsonObject {
        put("id", JsonPrimitive(computeRumorId(rumor)))
        put("pubkey", JsonPrimitive(rumor.pubkey))
        put("created_at", JsonPrimitive(rumor.createdAt))
        put("kind", JsonPrimitive(rumor.kind))
        put("tags", buildJsonArray {
            for (tag in rumor.tags) {
                add(buildJsonArray { for (t in tag) add(JsonPrimitive(t)) })
            }
        })
        put("content", JsonPrimitive(rumor.content))
    }.toString()

    /**
     * Build the same Rumor structure that createGiftWrap/createGiftWrapRemote uses internally.
     * Pass the same [createdAt] you'll give to createGiftWrap to get the matching rumorId.
     */
    fun buildRumor(
        senderPubkeyHex: String,
        message: String,
        pTag: String? = null,
        replyTags: List<List<String>> = emptyList(),
        kind: Int = 14,
        createdAt: Long = System.currentTimeMillis() / 1000
    ): Rumor {
        val tags = mutableListOf<List<String>>()
        if ((kind == 14 || kind == 15) && pTag != null) tags.add(listOf("p", pTag))
        tags.addAll(replyTags)
        return Rumor(senderPubkeyHex, createdAt, kind, message, tags)
    }

    /**
     * Returns true if a decrypted rumor is a private DM reaction rather than a message.
     * A reaction has an e-tag pointing to the target message and short emoji content.
     */
    fun isReaction(rumor: Rumor): Boolean = rumor.kind == 7

    fun isFileMessage(rumor: Rumor): Boolean = rumor.kind == 15

    /**
     * Extract all conversation participants from a rumor, excluding [myPubkey].
     * Returns a stable sorted list of pubkeys for use as a conversation key.
     */
    fun getConversationParticipants(rumor: Rumor, myPubkey: String): List<String> {
        val all = mutableSetOf<String>()
        all.add(rumor.pubkey)
        rumor.tags.filter { it.size >= 2 && it[0] == "p" }.forEach { all.add(it[1]) }
        all.remove(myPubkey)
        return all.toSortedSet().toList()
    }

    /**
     * Create a single gift-wrapped reaction (kind 7 rumor) for [recipientPubkey].
     * Call in a loop over all conversation participants to broadcast the reaction.
     *
     * The inner rumor carries the emoji as content and an e-tag pointing to
     * [targetRumorId] so recipients can associate it with the right message.
     * [targetKind] (the kind of the message being reacted to — 14 for DMs, 1 for
     * a NIP-17 private reply) becomes the "k" tag, letting receivers route the
     * reaction to the right repository (DM conversation vs. note thread).
     */
    suspend fun createGiftWrappedReaction(
        senderPrivkey: ByteArray,
        senderPubkey: ByteArray,
        recipientPubkey: ByteArray,
        targetRumorId: String,
        targetAuthor: String,
        targetKind: Int,
        emoji: String,
        emojiUrl: String? = null,
        createdAt: Long = System.currentTimeMillis() / 1000
    ): NostrEvent {
        val tags = mutableListOf(
            listOf("e", targetRumorId),
            listOf("p", targetAuthor),
            listOf("k", targetKind.toString())
        )
        if (emojiUrl != null) {
            tags.add(listOf("emoji", emoji.removeSurrounding(":"), emojiUrl))
        }
        return createGiftWrap(
            senderPrivkey = senderPrivkey,
            senderPubkey = senderPubkey,
            recipientPubkey = recipientPubkey,
            message = emoji,
            rumorKind = 7,
            replyTags = tags,
            createdAt = createdAt
        )
    }

    /** Remote-signer variant of [createGiftWrappedReaction]. */
    suspend fun createGiftWrappedReactionRemote(
        signer: NostrSigner,
        recipientPubkeyHex: String,
        targetRumorId: String,
        targetAuthor: String,
        targetKind: Int,
        emoji: String,
        emojiUrl: String? = null,
        createdAt: Long = System.currentTimeMillis() / 1000
    ): NostrEvent {
        val tags = mutableListOf(
            listOf("e", targetRumorId),
            listOf("p", targetAuthor),
            listOf("k", targetKind.toString())
        )
        if (emojiUrl != null) {
            tags.add(listOf("emoji", emoji.removeSurrounding(":"), emojiUrl))
        }
        return createGiftWrapRemote(
            signer = signer,
            recipientPubkeyHex = recipientPubkeyHex,
            message = emoji,
            rumorKind = 7,
            replyTags = tags,
            createdAt = createdAt
        )
    }

    /** DM-targeted reaction. Thin wrapper around [createGiftWrappedReaction] with `k=14`. */
    suspend fun createDmReaction(
        senderPrivkey: ByteArray,
        senderPubkey: ByteArray,
        recipientPubkey: ByteArray,
        targetRumorId: String,
        originalSenderPubkey: String,
        emoji: String,
        emojiUrl: String? = null
    ): NostrEvent = createGiftWrappedReaction(
        senderPrivkey = senderPrivkey,
        senderPubkey = senderPubkey,
        recipientPubkey = recipientPubkey,
        targetRumorId = targetRumorId,
        targetAuthor = originalSenderPubkey,
        targetKind = 14,
        emoji = emoji,
        emojiUrl = emojiUrl
    )

    /** Remote-signer variant of [createDmReaction]. */
    suspend fun createDmReactionRemote(
        signer: NostrSigner,
        recipientPubkeyHex: String,
        targetRumorId: String,
        originalSenderPubkey: String,
        emoji: String,
        emojiUrl: String? = null
    ): NostrEvent = createGiftWrappedReactionRemote(
        signer = signer,
        recipientPubkeyHex = recipientPubkeyHex,
        targetRumorId = targetRumorId,
        targetAuthor = originalSenderPubkey,
        targetKind = 14,
        emoji = emoji,
        emojiUrl = emojiUrl
    )

    private fun randomizeTimestamp(base: Long): Long {
        // 0 to 1 day in the past — NIP-17 spec allows up to 2 days, but keeping it to 1 day
        // ensures interop with clients (e.g. Amethyst) whose kind-1059 subscription may use
        // a `since` filter tighter than 2 days, which would silently drop our gift wraps.
        val oneDay = 24 * 60 * 60
        return base - random.nextInt(oneDay)
    }
}
