package com.darkwisp.app.db

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Called on the serial persistence worker. Keep only the routing indexes outside the envelope. */
internal object DmVault {
    private const val MARKER = "postilla.dm.aesgcm.v1:"
    private val store by lazy { KeyStore.getInstance("AndroidKeyStore").apply { load(null) } }

    private fun key(owner: String, create: Boolean): SecretKey {
        val alias = "postilla.dm.v1.$owner"
        val current = store.getKey(alias, null)
        if (current != null) return current as SecretKey
        check(create && !store.containsAlias(alias))
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec) }.generateKey()
    }

    fun isSealed(row: DmMessageEntity) = row.participantsJson == MARKER
    private fun aad(r: DmMessageEntity) = Json.encodeToString(listOf(
        MARKER, r.ownerPubkey, r.giftWrapId, r.ownerPlusGiftWrap, r.conversationKey,
        r.msgId, r.senderPubkey, r.createdAt.toString(), r.rumorId, r.replyToId, r.protocol
    )).toByteArray()

    fun seal(r: DmMessageEntity): DmMessageEntity {
        val bytes = Json.encodeToString(listOf(r.content, r.participantsJson, r.relayUrlsJson,
            r.reactionsJson, r.zapsJson, r.emojiMapJson, r.encryptedFileMetadataJson,
            r.debugGiftWrapJson, r.debugRumorJson)).toByteArray()
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(r.ownerPubkey, true))
            check(cipher.iv.size == 12)
            cipher.updateAAD(aad(r))
            val envelope = Base64.encodeToString(cipher.iv + cipher.doFinal(bytes), Base64.NO_WRAP)
            return r.copy(content = envelope, participantsJson = MARKER, relayUrlsJson = "[]",
                reactionsJson = "[]", zapsJson = "[]", emojiMapJson = "{}",
                encryptedFileMetadataJson = null, debugGiftWrapJson = null, debugRumorJson = null)
        } finally { bytes.fill(0) }
    }

    fun open(r: DmMessageEntity): DmMessageEntity {
        if (!isSealed(r)) return r
        val data = Base64.decode(r.content, Base64.NO_WRAP)
        require(data.size >= 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(r.ownerPubkey, false), GCMParameterSpec(128, data, 0, 12))
        cipher.updateAAD(aad(r))
        val bytes = cipher.doFinal(data, 12, data.size - 12)
        try {
            val a = Json.decodeFromString<List<String?>>(bytes.toString(Charsets.UTF_8))
            require(a.size == 9)
            return r.copy(content = a[0]!!, participantsJson = a[1]!!, relayUrlsJson = a[2]!!,
                reactionsJson = a[3]!!, zapsJson = a[4]!!, emojiMapJson = a[5]!!,
                encryptedFileMetadataJson = a[6], debugGiftWrapJson = a[7], debugRumorJson = a[8])
        } finally { bytes.fill(0) }
    }
}
