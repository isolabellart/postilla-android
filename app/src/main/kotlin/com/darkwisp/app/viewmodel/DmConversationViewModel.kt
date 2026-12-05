package com.darkwisp.app.viewmodel

import android.content.ContentResolver
import android.net.Uri
import android.util.Log
import android.app.Application
import android.webkit.MimeTypeMap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.graphics.BitmapFactory
import com.darkwisp.app.R
import com.darkwisp.app.nostr.ClientMessage
import com.darkwisp.app.nostr.DmMessage
import com.darkwisp.app.nostr.DmProtocol
import com.darkwisp.app.nostr.DmReaction
import com.darkwisp.app.nostr.EncryptedMedia
import com.darkwisp.app.nostr.Filter
import com.darkwisp.app.nostr.Nip13
import com.darkwisp.app.nostr.Nip17
import com.darkwisp.app.nostr.Nip04
import com.darkwisp.app.nostr.NostrEvent
import com.darkwisp.app.nostr.Nip19
import com.darkwisp.app.nostr.Nip51
import com.darkwisp.app.nostr.NostrSigner
import com.darkwisp.app.nostr.SignerCancelledException
import com.darkwisp.app.repo.MuteRepository
import com.darkwisp.app.nostr.hexToByteArray
import com.darkwisp.app.nostr.toHex
import com.darkwisp.app.nostr.wipe
import com.darkwisp.app.relay.RelayConfig
import com.darkwisp.app.relay.RelayEvent
import com.darkwisp.app.relay.RelayPool
import com.darkwisp.app.repo.DmRepository
import com.darkwisp.app.repo.BlossomRepository
import com.darkwisp.app.repo.KeyRepository
import com.darkwisp.app.repo.InterfacePreferences
import com.darkwisp.app.repo.PowPreferences
import com.darkwisp.app.repo.RelayListRepository
import com.darkwisp.app.ui.util.GifToMp4Converter
import com.darkwisp.app.ui.util.MediaCompressor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private val DM_BARE_BECH32_REGEX = Regex("(?<!nostr:)(?<![a-z0-9/.:#])((note1|nevent1|npub1|nprofile1)[a-z0-9]{10,})")

enum class DeliveryRelaySource { DM_RELAYS, READ_RELAYS, WRITE_RELAYS, OWN_RELAYS }

data class PeerDeliveryRelays(
    val urls: List<String> = emptyList(),
    val source: DeliveryRelaySource = DeliveryRelaySource.DM_RELAYS
)

class DmConversationViewModel(app: Application) : AndroidViewModel(app) {
    private val keyRepo = KeyRepository(app)
    private val blossomRepo = BlossomRepository(app, keyRepo.getPubkeyHex())

    private val _messages = MutableStateFlow<List<DmMessage>>(emptyList())
    val messages: StateFlow<List<DmMessage>> = _messages

    private val _messageText = MutableStateFlow("")
    val messageText: StateFlow<String> = _messageText

    private val _sending = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = _sending

    private val _sendError = MutableStateFlow<String?>(null)
    val sendError: StateFlow<String?> = _sendError

    private val _uploadProgress = MutableStateFlow<String?>(null)
    val uploadProgress: StateFlow<String?> = _uploadProgress

    private val _peerDeliveryRelays = MutableStateFlow(PeerDeliveryRelays())
    val peerDeliveryRelays: StateFlow<PeerDeliveryRelays> = _peerDeliveryRelays

    /** Relay info for every participant (pubkey → relays), used by the relay panel in group DMs. */
    private val _allParticipantRelays = MutableStateFlow<Map<String, PeerDeliveryRelays>>(emptyMap())
    val allParticipantRelays: StateFlow<Map<String, PeerDeliveryRelays>> = _allParticipantRelays

    private val _userDmRelays = MutableStateFlow<List<String>>(emptyList())
    val userDmRelays: StateFlow<List<String>> = _userDmRelays

    private val _decrypting = MutableStateFlow(false)
    val decrypting: StateFlow<Boolean> = _decrypting

    private val _pendingDecryptCount = MutableStateFlow(0)
    val pendingDecryptCount: StateFlow<Int> = _pendingDecryptCount

    private val _miningStatus = MutableStateFlow<PowStatus>(PowStatus.Idle)
    val miningStatus: StateFlow<PowStatus> = _miningStatus

    private val _replyingToMessage = MutableStateFlow<DmMessage?>(null)
    val replyingToMessage: StateFlow<DmMessage?> = _replyingToMessage

    private val _selectedMessageId = MutableStateFlow<String?>(null)
    val selectedMessageId: StateFlow<String?> = _selectedMessageId

    private var peerPubkey: String = ""
    private var protocol: DmProtocol = DmProtocol.NIP17
    private var requireRecipientDmRelays: Boolean = false
    private var oneOffStoryShare: Boolean = false
    private var conversationKey: String = ""
    /** All participants in this conversation, excluding the local user. */
    private var participants: List<String> = emptyList()
    val isGroup: Boolean get() = participants.size > 1

    private var dmRepo: DmRepository? = null
    private var relayListRepo: RelayListRepository? = null
    private var powPrefs: PowPreferences? = null

    fun setReplyingTo(message: DmMessage?) {
        _replyingToMessage.value = message
        if (message != null) _selectedMessageId.value = null
    }

    fun clearReply() {
        _replyingToMessage.value = null
    }

    /**
     * DIP-03 private zaps need a local key and NIP-51 DM relays on both sides.
     * Never enable a private-only action when it could only fall back to public delivery.
     */
    fun canSendPrivateZap(relayPool: RelayPool): Boolean {
        val hasLocalKey = keyRepo.getKeypair() != null
        val ownDmRelays = relayPool.getDmRelayUrls()
        val recipientDmRelays = relayListRepo?.getDmRelays(peerPubkey).orEmpty()
        return hasLocalKey && ownDmRelays.isNotEmpty() && recipientDmRelays.isNotEmpty()
    }

    fun selectMessage(id: String?) {
        _selectedMessageId.value = if (_selectedMessageId.value == id) null else id
    }

    fun init(
        peerPubkeyHex: String,
        dmRepository: DmRepository,
        relayListRepository: RelayListRepository? = null,
        relayPool: RelayPool? = null,
        powPreferences: PowPreferences? = null,
        myPubkeyHex: String? = null,
        participantPubkeys: List<String> = emptyList(),
        initialMessage: String? = null,
        requireRecipientDmRelays: Boolean = false,
        protocol: DmProtocol = DmProtocol.NIP17
    ) {
        peerPubkey = peerPubkeyHex
        this.protocol = protocol
        this.requireRecipientDmRelays = requireRecipientDmRelays
        oneOffStoryShare = false
        if (!initialMessage.isNullOrBlank()) _messageText.value = initialMessage
        participants = participantPubkeys.ifEmpty { listOf(peerPubkeyHex) }
        val myKey = myPubkeyHex ?: keyRepo.getPubkeyHex() ?: ""
        conversationKey = DmRepository.conversationKey(participants + myKey)

        dmRepo = dmRepository
        relayListRepo = relayListRepository
        powPrefs = powPreferences
        _messages.value = dmRepository.getConversation(conversationKey, protocol)

        // Expose user's own DM relays
        if (relayPool != null) {
            _userDmRelays.value = relayPool.getDmRelayUrls()
        }

        // Fetch DM relays for all participants; populate allParticipantRelays for the relay panel
        if (relayPool != null) {
            viewModelScope.launch {
                val map = mutableMapOf<String, PeerDeliveryRelays>()

                // Seed from cache for all participants
                for (p in participants) {
                    val cached = dmRepository.getCachedDmRelays(p)
                    if (!cached.isNullOrEmpty()) {
                        map[p] = PeerDeliveryRelays(cached, DeliveryRelaySource.DM_RELAYS)
                    }
                }
                if (map.isNotEmpty()) _allParticipantRelays.value = map.toMap()

                // Fetch fresh for primary peer
                val cached = dmRepository.getCachedDmRelays(peerPubkeyHex)
                if (cached != null) {
                    _peerDeliveryRelays.value = PeerDeliveryRelays(cached, DeliveryRelaySource.DM_RELAYS)
                }
                val fetched = fetchRecipientDmRelays(relayPool, forceRefresh = true)
                val primaryRelays = when {
                    fetched.isNotEmpty() -> PeerDeliveryRelays(fetched, DeliveryRelaySource.DM_RELAYS)
                    requireRecipientDmRelays -> PeerDeliveryRelays(emptyList(), DeliveryRelaySource.DM_RELAYS)
                    cached.isNullOrEmpty() -> resolveRecipientRelaysWithSource(emptyList(), relayPool)
                    else -> _peerDeliveryRelays.value
                }
                _peerDeliveryRelays.value = primaryRelays
                map[peerPubkeyHex] = primaryRelays
                _allParticipantRelays.value = map.toMap()

                // Fetch fresh for additional participants (group DMs)
                for (p in participants.filter { it != peerPubkeyHex }) {
                    val relays = fetchRelaysForParticipant(p, relayPool)
                    if (relays.isNotEmpty()) {
                        map[p] = PeerDeliveryRelays(relays, DeliveryRelaySource.DM_RELAYS)
                    }
                }
                if (participants.size > 1) _allParticipantRelays.value = map.toMap()
            }
        }

        viewModelScope.launch {
            dmRepository.conversationList.collect {
                _messages.value = dmRepository.getConversation(conversationKey, protocol)
            }
        }

        // Mirror the repo's decrypting/pending state for the UI
        viewModelScope.launch {
            dmRepository.decrypting.collect { _decrypting.value = it }
        }
        viewModelScope.launch {
            dmRepository.pendingDecryptCount.collect { _pendingDecryptCount.value = it }
        }

        // Fetch historical zap receipts for messages already in this conversation
        if (relayPool != null && protocol == DmProtocol.NIP17) {
            viewModelScope.launch {
                fetchDmZapReceipts(relayPool)
            }
        }
    }

    /**
     * Query relays for 9735 zap receipts targeting any known rumorId in this conversation.
     * Runs once on open to restore badges from previous sessions.
     */
    private suspend fun fetchDmZapReceipts(relayPool: RelayPool) {
        val rumorIds = _messages.value.mapNotNull { it.rumorId.ifEmpty { null } }
        if (rumorIds.isEmpty()) return
        val subId = "zap-rcpt-dm-${conversationKey.take(16)}"
        val filter = Filter(kinds = listOf(9735), eTags = rumorIds)
        val msg = ClientMessage.req(subId, filter)
        relayPool.sendToReadRelays(msg)
        if (relayPool.hasDmRelays()) relayPool.sendToDmRelays(msg)
        // Close after a short window — results arrive via EventRouter's zap-rcpt-* handler
        delay(8000)
        relayPool.closeOnAllRelays(subId)
    }

    /**
     * Decrypt pending gift wraps using the remote signer.
     * Shares the same pending queue as DmListViewModel — both screens can drive
     * decryption and progress is visible from either.
     */
    fun decryptPending(
        signer: NostrSigner,
        muteRepo: MuteRepository? = null,
        eventRepo: com.darkwisp.app.repo.EventRepository? = null,
        notifRepo: com.darkwisp.app.repo.NotificationRepository? = null,
        storyRepository: com.darkwisp.app.repo.StoryRepository? = null
    ) {
        val repo = dmRepo ?: return
        val myPubkey = signer.pubkeyHex

        viewModelScope.launch(Dispatchers.Default) {
            if (repo.pendingDecryptCount.value == 0) return@launch

            repo.markDecryptingStart()
            try {
                while (true) {
                    val wrap = repo.takeNextPendingGiftWrap() ?: break
                    try {
                        val rumor = Nip17.unwrapGiftWrapRemote(signer, wrap.event) ?: continue
                        if (rumor.kind == com.darkwisp.app.nostr.Stories.KIND_STORY_VIEW_RECEIPT) {
                            storyRepository?.ingestStoryView(rumor)
                            continue
                        }

                        // NIP-17 private reply (kind 1 rumor) or a reaction on one (k=1) —
                        // belongs in threads, not DMs
                        val isPrivateReplyReaction =
                            com.darkwisp.app.repo.PrivateRumorHandler.isPrivateReplyReaction(rumor)
                        if (rumor.kind == 1 || isPrivateReplyReaction) {
                            if (eventRepo != null && notifRepo != null) {
                                if (isPrivateReplyReaction) {
                                    com.darkwisp.app.repo.PrivateRumorHandler.handlePrivateReaction(
                                        rumor, myPubkey, eventRepo, notifRepo, muteRepo
                                    )
                                } else {
                                    com.darkwisp.app.repo.PrivateRumorHandler.handlePrivateReply(
                                        rumor, myPubkey, eventRepo, notifRepo, muteRepo
                                    )
                                }
                            }
                            continue
                        }

                        if (Nip17.isReaction(rumor)) {
                            val targetId = rumor.tags.firstOrNull { it.size >= 2 && it[0] == "e" }?.get(1)
                                ?: continue
                            val pList = Nip17.getConversationParticipants(rumor, myPubkey)
                            val convKey = DmRepository.conversationKey(pList + myPubkey)
                            val emojiContent = rumor.content.trim()
                            val emojiUrl = if (emojiContent.startsWith(":") && emojiContent.endsWith(":")) {
                                com.darkwisp.app.nostr.Nip30.parseEmojiTags(rumor.tags)[emojiContent.removeSurrounding(":")]
                            } else null
                            repo.addReaction(convKey, targetId, DmReaction(rumor.pubkey, emojiContent, rumor.createdAt, emojiUrl))
                            continue
                        }

                        val pList = Nip17.getConversationParticipants(rumor, myPubkey)
                        if (pList.any { muteRepo?.isBlocked(it) == true }) continue

                        val convKey = DmRepository.conversationKey(pList + myPubkey)
                        val replyToId = rumor.tags.firstOrNull { it.size >= 2 && it[0] == "e" && it.any { v -> v == "reply" } }?.get(1)
                        val rumorId = Nip17.computeRumorId(rumor)
                        val emojiMap = com.darkwisp.app.nostr.Nip30.parseEmojiTags(rumor.tags)
                        val fileMetadata = if (Nip17.isFileMessage(rumor)) {
                            com.darkwisp.app.nostr.EncryptedMedia.parseKind15Tags(rumor.tags, rumor.content)
                        } else null
                        val msg = DmMessage(
                            id = "${wrap.event.id}:${rumor.createdAt}",
                            senderPubkey = rumor.pubkey,
                            content = rumor.content,
                            createdAt = rumor.createdAt,
                            giftWrapId = wrap.event.id,
                            relayUrls = if (wrap.relayUrl.isNotEmpty()) setOf(wrap.relayUrl) else emptySet(),
                            rumorId = rumorId,
                            replyToId = replyToId,
                            participants = pList,
                            emojiMap = emojiMap,
                            encryptedFileMetadata = fileMetadata,
                            debugGiftWrapJson = wrap.event.toJson(),
                            debugRumorJson = Nip17.rumorToJson(rumor)
                        )
                        repo.addMessage(msg, convKey)
                    } catch (_: Exception) {
                        // Individual wrap failed, continue with the rest
                    }
                }
                while (InterfacePreferences(getApplication()).isLegacyDmEnabled() && repo.decryptNextPendingLegacyDm(signer, muteRepo)) {
                    // NIP-04 events are decrypted into the same account-scoped conversation repository.
                }
            } finally {
                repo.markDecryptingEnd()
            }
        }
    }

    fun updateMessageText(value: String) {
        val prefixed = DM_BARE_BECH32_REGEX.find(value)?.let { match ->
            val bare = match.groupValues[1]
            val valid = try { Nip19.decodeNostrUri("nostr:$bare") != null } catch (_: Exception) { false }
            if (valid) value.substring(0, match.range.first) + "nostr:" + value.substring(match.range.first)
            else value
        } ?: value
        if (_messageText.value != prefixed) _sendError.value = null
        _messageText.value = prefixed
    }

    fun clearSendError() {
        _sendError.value = null
    }

    fun uploadMedia(uris: List<Uri>, contentResolver: ContentResolver, relayPool: RelayPool, signer: NostrSigner? = null) {
        if (protocol != DmProtocol.NIP17 && protocol != DmProtocol.NIP04) return
        if (protocol == DmProtocol.NIP04 && !InterfacePreferences(getApplication()).isLegacyDmEnabled()) {
            _sendError.value = getApplication<Application>().getString(R.string.dm_legacy_chat_disabled)
            return
        }
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.Default) {
            val selectedUris = if (protocol == DmProtocol.NIP04) uris.take(1) else uris
            val total = selectedUris.size
            val legacyCaption = _messageText.value.trim()
            for ((index, uri) in selectedUris.withIndex()) {
                try {
                    _uploadProgress.value = if (total > 1) "Encrypting & uploading ${index + 1}/$total..." else "Encrypting & uploading..."
                    val rawBytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw Exception("Cannot read file")
                    val srcMime = contentResolver.getType(uri) ?: "application/octet-stream"
                    if (protocol == DmProtocol.NIP04 && !srcMime.startsWith("image/")) {
                        throw IllegalArgumentException("NIP-04 supports image attachments only")
                    }

                    val (bytes, mimeType, _) = when {
                        protocol == DmProtocol.NIP04 && srcMime.startsWith("image/") ->
                            MediaCompressor.compressForContent(rawBytes, srcMime).asTriple()
                        srcMime == "image/gif" -> GifToMp4Converter.convert(rawBytes, getApplication())
                        srcMime.startsWith("image/") -> MediaCompressor.compressForContent(rawBytes, srcMime).asTriple()
                        else -> Triple(rawBytes, srcMime, "")
                    }

                    val dimensions = dimsTagFor(bytes, mimeType)
                    val result = blossomRepo.uploadEncryptedMedia(bytes, mimeType, signer)
                    if (protocol == DmProtocol.NIP04) {
                        val metadata = EncryptedMedia.EncryptedFileMetadata(
                            fileUrl = result.url,
                            mimeType = mimeType,
                            algorithm = EncryptedMedia.ALGORITHM,
                            keyHex = result.keyHex,
                            nonceHex = result.nonceHex,
                            encryptedHash = result.encryptedSha256Hex,
                            originalHash = result.originalSha256Hex,
                            size = bytes.size.toLong(),
                            dimensions = dimensions,
                            thumbhash = null,
                            blurhash = null
                        )
                        sendLegacyMessage(relayPool, signer, legacyCaption, metadata)
                    } else {
                        sendFileMessage(result, mimeType, dimensions, bytes.size.toLong(), relayPool, signer)
                    }
                } catch (e: Exception) {
                    _sendError.value = "Upload failed: ${e.message}"
                    break
                }
            }
            _uploadProgress.value = null
        }
    }

    private fun dimsTagFor(bytes: ByteArray, mime: String): String? {
        return try {
            if (mime.startsWith("image/")) {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                if (opts.outWidth > 0 && opts.outHeight > 0) "${opts.outWidth}x${opts.outHeight}" else null
            } else if (mime.startsWith("video/")) {
                val tmp = java.io.File.createTempFile("dmdims_", ".mp4", getApplication<Application>().cacheDir)
                try {
                    tmp.writeBytes(bytes)
                    val retriever = android.media.MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(tmp.absolutePath)
                        val w = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()
                        val h = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()
                        if (w != null && h != null && w > 0 && h > 0) "${w}x${h}" else null
                    } finally {
                        retriever.release()
                    }
                } finally {
                    tmp.delete()
                }
            } else null
        } catch (_: Exception) { null }
    }

    /**
     * Send a Kind 15 encrypted file message to all conversation participants + self.
     */
    private suspend fun sendFileMessage(
        uploadResult: BlossomRepository.EncryptedUploadResult,
        mimeType: String,
        dimensions: String?,
        originalSize: Long,
        relayPool: RelayPool,
        signer: NostrSigner? = null
    ) {
        val fileTags = EncryptedMedia.buildKind15Tags(
            mimeType = mimeType,
            keyHex = uploadResult.keyHex,
            nonceHex = uploadResult.nonceHex,
            encryptedHash = uploadResult.encryptedSha256Hex,
            originalHash = uploadResult.originalSha256Hex,
            size = originalSize,
            dimensions = dimensions
        )

        val dmPowEnabled = powPrefs?.isDmPowEnabled() == true
        val dmDifficulty = if (dmPowEnabled) powPrefs?.getDmDifficulty() ?: 0 else 0
        val rumorCreatedAt = System.currentTimeMillis() / 1000

        val rumor = Nip17.buildRumor(
            senderPubkeyHex = signer?.pubkeyHex ?: keyRepo.getKeypair()?.pubkey?.toHex() ?: return,
            message = uploadResult.url,
            pTag = peerPubkey,
            replyTags = fileTags,
            kind = 15,
            createdAt = rumorCreatedAt
        )
        val rumorId = Nip17.computeRumorId(rumor)

        if (signer != null) {
            // Remote signer path
            val recipientDmRelays = fetchRecipientDmRelays(relayPool)
            val deliveryRelays = resolveRecipientRelaysWithSource(recipientDmRelays, relayPool).urls

            for (recipient in participants) {
                val wrap = Nip17.createGiftWrapRemote(
                    signer = signer,
                    recipientPubkeyHex = recipient,
                    message = uploadResult.url,
                    replyTags = fileTags,
                    rumorPTag = peerPubkey,
                    rumorKind = 15,
                    targetDifficulty = if (recipient == peerPubkey) dmDifficulty else 0,
                    createdAt = rumorCreatedAt
                )
                val recipientRelays = if (recipient == peerPubkey) {
                    deliveryRelays
                } else {
                    val dmRelays = fetchRelaysForParticipant(recipient, relayPool)
                    dmRelays.ifEmpty { resolveRelaysForParticipant(recipient, relayPool) }
                }
                sendToDeliveryRelays(relayPool, recipientRelays, ClientMessage.event(wrap))
            }

            val selfWrap = Nip17.createGiftWrapRemote(
                signer = signer,
                recipientPubkeyHex = signer.pubkeyHex,
                message = uploadResult.url,
                replyTags = fileTags,
                rumorPTag = peerPubkey,
                rumorKind = 15,
                targetDifficulty = dmDifficulty,
                createdAt = rumorCreatedAt
            )
            val selfMsg = ClientMessage.event(selfWrap)
            if (relayPool.hasDmRelays()) relayPool.sendToDmRelays(selfMsg) else relayPool.sendToWriteRelays(selfMsg)

            val fileMetadata = EncryptedMedia.EncryptedFileMetadata(
                fileUrl = uploadResult.url,
                mimeType = mimeType,
                algorithm = EncryptedMedia.ALGORITHM,
                keyHex = uploadResult.keyHex,
                nonceHex = uploadResult.nonceHex,
                encryptedHash = uploadResult.encryptedSha256Hex,
                originalHash = uploadResult.originalSha256Hex,
                size = originalSize,
                dimensions = dimensions,
                thumbhash = null,
                blurhash = null
            )
            val dmMsg = DmMessage(
                id = "${selfWrap.id}:$rumorCreatedAt",
                senderPubkey = signer.pubkeyHex,
                content = uploadResult.url,
                createdAt = rumorCreatedAt,
                giftWrapId = selfWrap.id,
                rumorId = rumorId,
                participants = participants,
                encryptedFileMetadata = fileMetadata
            )
            dmRepo?.addMessage(dmMsg, conversationKey)
            dmRepo?.markGiftWrapSeen(selfWrap.id, dmMsg.id)
        } else {
            // Local signer path
            val keypair = keyRepo.getKeypair() ?: return
            val recipientDmRelays = fetchRecipientDmRelays(relayPool)
            val deliveryRelays = resolveRecipientRelaysWithSource(recipientDmRelays, relayPool).urls

            for (recipient in participants) {
                val wrap = Nip17.createGiftWrap(
                    senderPrivkey = keypair.privkey,
                    senderPubkey = keypair.pubkey,
                    recipientPubkey = recipient.hexToByteArray(),
                    message = uploadResult.url,
                    replyTags = fileTags,
                    rumorPTag = peerPubkey,
                    rumorKind = 15,
                    targetDifficulty = if (recipient == peerPubkey) dmDifficulty else 0,
                    createdAt = rumorCreatedAt
                )
                val recipientRelays = if (recipient == peerPubkey) {
                    deliveryRelays
                } else {
                    val dmRelays = fetchRelaysForParticipant(recipient, relayPool)
                    dmRelays.ifEmpty { resolveRelaysForParticipant(recipient, relayPool) }
                }
                sendToDeliveryRelays(relayPool, recipientRelays, ClientMessage.event(wrap))
            }

            val selfWrap = Nip17.createGiftWrap(
                senderPrivkey = keypair.privkey,
                senderPubkey = keypair.pubkey,
                recipientPubkey = keypair.pubkey,
                message = uploadResult.url,
                replyTags = fileTags,
                rumorPTag = peerPubkey,
                rumorKind = 15,
                targetDifficulty = dmDifficulty,
                createdAt = rumorCreatedAt
            )
            val selfMsg = ClientMessage.event(selfWrap)
            if (relayPool.hasDmRelays()) relayPool.sendToDmRelays(selfMsg) else relayPool.sendToWriteRelays(selfMsg)

            val senderPubkeyHex = keypair.pubkey.toHex()
            val fileMetadata = EncryptedMedia.EncryptedFileMetadata(
                fileUrl = uploadResult.url,
                mimeType = mimeType,
                algorithm = EncryptedMedia.ALGORITHM,
                keyHex = uploadResult.keyHex,
                nonceHex = uploadResult.nonceHex,
                encryptedHash = uploadResult.encryptedSha256Hex,
                originalHash = uploadResult.originalSha256Hex,
                size = originalSize,
                dimensions = dimensions,
                thumbhash = null,
                blurhash = null
            )
            val dmMsg = DmMessage(
                id = "${selfWrap.id}:$rumorCreatedAt",
                senderPubkey = senderPubkeyHex,
                content = uploadResult.url,
                createdAt = rumorCreatedAt,
                giftWrapId = selfWrap.id,
                rumorId = rumorId,
                participants = participants,
                encryptedFileMetadata = fileMetadata
            )
            dmRepo?.addMessage(dmMsg, conversationKey)
            dmRepo?.markGiftWrapSeen(selfWrap.id, dmMsg.id)
        }
    }

    /**
     * Fetch recipient's kind 10050 DM relays from indexer relays.
     * When [forceRefresh] is false, returns cached relays if available.
     * When true, always queries indexer relays for the freshest relay set.
     */
    private suspend fun fetchRecipientDmRelays(relayPool: RelayPool, forceRefresh: Boolean = false): List<String> {
        val repo = dmRepo ?: return emptyList()
        return com.darkwisp.app.repo.DmRelayLookup.fetch(
            peerPubkey,
            relayPool,
            repo,
            forceRefresh = forceRefresh,
            relayListRepo = relayListRepo
        )
    }

    /**
     * Resolve which relays to send to for the recipient, with fallback chain:
     * 1. Recipient's kind 10050 DM relays
     * 2. Recipient's kind 10002 read/inbox relays
     * 3. Recipient's kind 10002 write relays
     * 4. Sender's own write relays
     *
     * If the peer's relay list (kind 10002) isn't cached, fetches it from indexers first.
     */
    private suspend fun resolveRecipientRelaysWithSource(
        recipientDmRelays: List<String>,
        relayPool: RelayPool
    ): PeerDeliveryRelays {
        if (recipientDmRelays.isNotEmpty())
            return PeerDeliveryRelays(recipientDmRelays, DeliveryRelaySource.DM_RELAYS)

        // Always fetch the freshest kind 10002 relay list — cached version may be stale
        fetchPeerRelayList(peerPubkey, relayPool)

        val readRelays = relayListRepo?.getReadRelays(peerPubkey)
        if (!readRelays.isNullOrEmpty())
            return PeerDeliveryRelays(readRelays, DeliveryRelaySource.READ_RELAYS)

        val writeRelays = relayListRepo?.getWriteRelays(peerPubkey)
        if (!writeRelays.isNullOrEmpty())
            return PeerDeliveryRelays(writeRelays, DeliveryRelaySource.WRITE_RELAYS)

        return PeerDeliveryRelays(relayPool.getWriteRelayUrls(), DeliveryRelaySource.OWN_RELAYS)
    }

    /**
     * Fetch a pubkey's kind 10002 relay list from indexer relays.
     */
    private suspend fun fetchPeerRelayList(pubkeyHex: String, relayPool: RelayPool) {
        val repo = relayListRepo ?: return

        val subId = "rl_${pubkeyHex.take(8)}"
        val filter = Filter(
            kinds = listOf(10002),
            authors = listOf(pubkeyHex),
            limit = 1
        )
        val reqMsg = ClientMessage.req(subId, filter)
        for (url in RelayConfig.DEFAULT_INDEXER_RELAYS) {
            relayPool.sendToRelayOrEphemeral(url, reqMsg, skipBadCheck = true)
        }
        relayPool.sendToAll(reqMsg)

        // Collect all responses within 4s; pick the freshest (highest created_at)
        val results = mutableListOf<RelayEvent>()
        withTimeoutOrNull(4000L) {
            relayPool.relayEvents
                .filter { it.subscriptionId == subId }
                .collect { results.add(it) }
        }

        val closeMsg = ClientMessage.close(subId)
        for (url in RelayConfig.DEFAULT_INDEXER_RELAYS) {
            relayPool.sendToRelay(url, closeMsg)
        }
        relayPool.sendToAll(closeMsg)

        val best = results.maxByOrNull { it.event.created_at }
        if (best != null) {
            repo.updateFromEvent(best.event)
        }
    }

    /**
     * Full fallback relay resolution for any group participant.
     * Used when kind 10050 fetch returns nothing: tries kind 10002 read → write → own write relays.
     */
    private suspend fun resolveRelaysForParticipant(pubkeyHex: String, relayPool: RelayPool): List<String> {
        fetchPeerRelayList(pubkeyHex, relayPool)
        val readRelays = relayListRepo?.getReadRelays(pubkeyHex)
        if (!readRelays.isNullOrEmpty()) return readRelays
        val writeRelays = relayListRepo?.getWriteRelays(pubkeyHex)
        if (!writeRelays.isNullOrEmpty()) return writeRelays
        return relayPool.getWriteRelayUrls()
    }

    /**
     * Sends one direct NIP-17 message outside the currently displayed conversation.
     * The caller awaits the relay-confirmed completion used by the DM composer.
     */
    suspend fun sendOneOffNip17(
        recipientPubkey: String,
        message: String,
        dmRepository: DmRepository,
        relayListRepository: RelayListRepository?,
        relayPool: RelayPool,
        powPreferences: PowPreferences?,
        myPubkeyHex: String?,
        signer: NostrSigner?
    ): Result<Unit> {
        if (_sending.value) return Result.failure(IllegalStateException("A DM is already being sent"))
        val ownPubkey = myPubkeyHex?.takeIf { it.isNotBlank() } ?: keyRepo.getPubkeyHex()
        if (ownPubkey.isNullOrBlank()) {
            return Result.failure(IllegalStateException(getApplication<Application>().getString(R.string.dm_signer_unavailable)))
        }
        if (!com.darkwisp.app.nostr.Stories.HEX_64.matches(recipientPubkey) || message.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid story-share recipient or message"))
        }

        peerPubkey = recipientPubkey
        protocol = DmProtocol.NIP17
        requireRecipientDmRelays = true
        oneOffStoryShare = true
        participants = listOf(recipientPubkey)
        conversationKey = DmRepository.conversationKey(participants + ownPubkey)
        dmRepo = dmRepository
        relayListRepo = relayListRepository
        powPrefs = powPreferences
        _replyingToMessage.value = null
        _messageText.value = message
        _sendError.value = null

        sendMessage(relayPool, signer)
        if (!_sending.value) {
            val error = _sendError.value ?: "NIP-17 message was not started"
            return Result.failure(IllegalStateException(error))
        }
        val completed = withTimeoutOrNull(45_000L) { _sending.first { !it } }
            ?: return Result.failure(IllegalStateException("NIP-17 delivery confirmation timed out"))
        val error = _sendError.value
        return if (error == null) Result.success(Unit) else Result.failure(IllegalStateException(error))
    }

    fun sendMessage(relayPool: RelayPool, signer: NostrSigner? = null, resolvedEmojis: Map<String, String> = emptyMap()) {
        if (protocol == DmProtocol.NIP04 && !InterfacePreferences(getApplication()).isLegacyDmEnabled()) {
            _sendError.value = getApplication<Application>().getString(R.string.dm_legacy_chat_disabled)
            return
        }
        val text = _messageText.value.trim()
        if (text.isBlank() || _sending.value) return
        if (protocol == DmProtocol.NIP04) {
            // NIP-04 kind 4 has no structured reply field. Keep the quote inside
            // the encrypted payload instead of publishing a public e-tag.
            val replyingTo = _replyingToMessage.value
            val quotedText = replyingTo?.let {
                "↪ " + it.content.take(400) + "\n\n" + text
            } ?: text
            sendLegacyMessage(relayPool, signer, quotedText)
            return
        }
        val replyingTo = _replyingToMessage.value

        val replyTags: List<List<String>> = if (replyingTo?.rumorId?.isNotEmpty() == true) {
            listOf(listOf("e", replyingTo.rumorId, "", "reply"))
        } else emptyList()

        // Build the full p-tag list for the rumor (all participants)
        val allParticipantTags: List<List<String>> = if (isGroup) {
            participants.drop(1).map { listOf("p", it) } // extra p-tags beyond the first
        } else emptyList()

        // Remote signer mode: use signer, no keypair needed
        if (signer != null) {
            _messageText.value = ""
            _sendError.value = null
            _sending.value = true
            viewModelScope.launch(Dispatchers.Default) {
                try {
                    val recipientDmRelays = fetchRecipientDmRelays(relayPool, forceRefresh = requireRecipientDmRelays)
                    if (requireRecipientDmRelays && recipientDmRelays.isEmpty()) {
                        _messageText.value = text
                        _sendError.value = getApplication<Application>().getString(if (oneOffStoryShare) R.string.story_share_missing_dm_relays else R.string.marketplace_dm_relay_required)
                        return@launch
                    }
                    val deliveryRelays = if (requireRecipientDmRelays) recipientDmRelays else resolveRecipientRelaysWithSource(recipientDmRelays, relayPool).urls

                    val dmPowEnabled = powPrefs?.isDmPowEnabled() == true
                    val dmDifficulty = if (dmPowEnabled) powPrefs?.getDmDifficulty() ?: 0 else 0
                    if (dmDifficulty > 0) {
                        _miningStatus.value = PowStatus.Mining(1059, 0, dmDifficulty)
                    }

                    val emojiTags = com.darkwisp.app.nostr.Nip30.buildEmojiTagsForContent(text, resolvedEmojis)
                    val combinedTags = replyTags + allParticipantTags + emojiTags

                    // Fix rumorId consistency: compute timestamp before any wraps so all recipients
                    // decrypt the same rumor (identical tags + created_at → identical rumorId).
                    val rumorCreatedAt = System.currentTimeMillis() / 1000
                    val rumor = Nip17.buildRumor(
                        senderPubkeyHex = signer.pubkeyHex,
                        message = text,
                        pTag = peerPubkey,
                        replyTags = combinedTags,
                        createdAt = rumorCreatedAt
                    )
                    val rumorId = Nip17.computeRumorId(rumor)

                    var firstSentRelayUrls = emptySet<String>()

                    // Send a separate gift wrap to each participant.
                    // rumorPTag = peerPubkey so all wraps encode the same rumor (same ID).
                    for (recipient in participants) {
                        val wrap = Nip17.createGiftWrapRemote(
                            signer = signer,
                            recipientPubkeyHex = recipient,
                            message = text,
                            replyTags = combinedTags,
                            rumorPTag = peerPubkey,
                            targetDifficulty = if (recipient == peerPubkey) dmDifficulty else 0,
                            onProgress = if (recipient == peerPubkey) { attempts ->
                                _miningStatus.value = PowStatus.Mining(1059, attempts, dmDifficulty)
                            } else null,
                            createdAt = rumorCreatedAt
                        )
                        val recipientRelays = if (recipient == peerPubkey) {
                            deliveryRelays
                        } else {
                            val dmRelays = fetchRelaysForParticipant(recipient, relayPool)
                            dmRelays.ifEmpty { resolveRelaysForParticipant(recipient, relayPool) }
                        }
                        val sent = sendGiftWrapToDeliveryRelays(relayPool, recipientRelays, wrap.id, ClientMessage.event(wrap))
                        if (recipient == peerPubkey) firstSentRelayUrls = sent
                    }

                    if (firstSentRelayUrls.isEmpty() && participants.size == 1) {
                        _messageText.value = text
                        _sendError.value = getApplication<Application>().getString(if (oneOffStoryShare) R.string.story_share_delivery_unconfirmed else R.string.dm_delivery_unconfirmed)
                        return@launch
                    }

                    val selfWrap = Nip17.createGiftWrapRemote(
                        signer = signer,
                        recipientPubkeyHex = signer.pubkeyHex,
                        message = text,
                        replyTags = combinedTags,
                        rumorPTag = peerPubkey,
                        targetDifficulty = dmDifficulty,
                        createdAt = rumorCreatedAt
                    )
                    val selfMsg = ClientMessage.event(selfWrap)
                    if (relayPool.hasDmRelays()) {
                        relayPool.sendToDmRelays(selfMsg)
                    } else if (!requireRecipientDmRelays) {
                        relayPool.sendToWriteRelays(selfMsg)
                    }

                    val sentEmojiMap = com.darkwisp.app.nostr.Nip30.buildEmojiTagsForContent(text, resolvedEmojis)
                        .associate { it[1] to it[2] }
                    val dmMsg = DmMessage(
                        id = "${selfWrap.id}:$rumorCreatedAt",
                        senderPubkey = signer.pubkeyHex,
                        content = text,
                        createdAt = rumorCreatedAt,
                        giftWrapId = selfWrap.id,
                        relayUrls = firstSentRelayUrls,
                        rumorId = rumorId,
                        replyToId = replyingTo?.rumorId,
                        participants = participants,
                        emojiMap = sentEmojiMap
                    )
                    dmRepo?.addMessage(dmMsg, conversationKey)
                    dmRepo?.markGiftWrapSeen(selfWrap.id, dmMsg.id)
                    clearReply()
                } catch (e: SignerCancelledException) {
                    _messageText.value = text
                    _sendError.value = "Signing cancelled"
                } catch (e: Exception) {
                    _messageText.value = text
                    _sendError.value = "Failed to send message"
                    Log.w("DmConversation", "Send failed (remote signer)", e)
                } finally {
                    _sending.value = false
                    _miningStatus.value = PowStatus.Idle
                }
            }
            return
        }

        // Local signer mode
        val keypair = keyRepo.getKeypair()
        if (keypair == null) {
            _sendError.value = getApplication<Application>().getString(R.string.dm_signer_unavailable)
            return
        }

        _messageText.value = ""
        _sendError.value = null
        _sending.value = true

        viewModelScope.launch(Dispatchers.Default) {
            try {
                val senderPubkeyHex = keypair.pubkey.toHex()
                val emojiTags2 = com.darkwisp.app.nostr.Nip30.buildEmojiTagsForContent(text, resolvedEmojis)
                val combinedTags = replyTags + allParticipantTags + emojiTags2

                val recipientDmRelays = fetchRecipientDmRelays(relayPool, forceRefresh = requireRecipientDmRelays)
                if (requireRecipientDmRelays && recipientDmRelays.isEmpty()) {
                    _messageText.value = text
                    _sendError.value = getApplication<Application>().getString(if (oneOffStoryShare) R.string.story_share_missing_dm_relays else R.string.marketplace_dm_relay_required)
                    return@launch
                }
                val deliveryRelays = if (requireRecipientDmRelays) recipientDmRelays else resolveRecipientRelaysWithSource(recipientDmRelays, relayPool).urls

                val dmPowEnabled = powPrefs?.isDmPowEnabled() == true
                val dmDifficulty = if (dmPowEnabled) powPrefs?.getDmDifficulty() ?: 0 else 0
                if (dmDifficulty > 0) {
                    _miningStatus.value = PowStatus.Mining(1059, 0, dmDifficulty)
                }

                // Fix rumorId consistency: compute timestamp before any wraps so all recipients
                // decrypt the same rumor (identical tags + created_at → identical rumorId).
                val rumorCreatedAt = System.currentTimeMillis() / 1000
                val rumor = Nip17.buildRumor(
                    senderPubkeyHex = senderPubkeyHex,
                    message = text,
                    pTag = peerPubkey,
                    replyTags = combinedTags,
                    createdAt = rumorCreatedAt
                )
                val rumorId = Nip17.computeRumorId(rumor)

                var firstSentRelayUrls = emptySet<String>()

                // Send a separate gift wrap to each participant.
                // rumorPTag = peerPubkey so all wraps encode the same rumor (same ID).
                for (recipient in participants) {
                    val wrap = Nip17.createGiftWrap(
                        senderPrivkey = keypair.privkey,
                        senderPubkey = keypair.pubkey,
                        recipientPubkey = recipient.hexToByteArray(),
                        message = text,
                        replyTags = combinedTags,
                        rumorPTag = peerPubkey,
                        targetDifficulty = if (recipient == peerPubkey) dmDifficulty else 0,
                        onProgress = if (recipient == peerPubkey) { attempts ->
                            _miningStatus.value = PowStatus.Mining(1059, attempts, dmDifficulty)
                        } else null,
                        createdAt = rumorCreatedAt
                    )
                    val recipientRelays = if (recipient == peerPubkey) {
                        deliveryRelays
                    } else {
                        val dmRelays = fetchRelaysForParticipant(recipient, relayPool)
                        dmRelays.ifEmpty { resolveRelaysForParticipant(recipient, relayPool) }
                    }
                    val sent = sendGiftWrapToDeliveryRelays(relayPool, recipientRelays, wrap.id, ClientMessage.event(wrap))
                    if (recipient == peerPubkey) firstSentRelayUrls = sent
                }

                if (firstSentRelayUrls.isEmpty() && participants.size == 1) {
                    _messageText.value = text
                    _sendError.value = getApplication<Application>().getString(if (oneOffStoryShare) R.string.story_share_delivery_unconfirmed else R.string.dm_delivery_unconfirmed)
                    return@launch
                }

                val selfWrap = Nip17.createGiftWrap(
                    senderPrivkey = keypair.privkey,
                    senderPubkey = keypair.pubkey,
                    recipientPubkey = keypair.pubkey,
                    message = text,
                    replyTags = combinedTags,
                    rumorPTag = peerPubkey,
                    targetDifficulty = dmDifficulty,
                    createdAt = rumorCreatedAt
                )
                val selfMsg = ClientMessage.event(selfWrap)
                if (relayPool.hasDmRelays()) {
                    relayPool.sendToDmRelays(selfMsg)
                } else {
                    relayPool.sendToWriteRelays(selfMsg)
                }

                val sentEmojiMap = com.darkwisp.app.nostr.Nip30.buildEmojiTagsForContent(text, resolvedEmojis)
                    .associate { it[1] to it[2] }
                val dmMsg = DmMessage(
                    id = "${selfWrap.id}:$rumorCreatedAt",
                    senderPubkey = senderPubkeyHex,
                    content = text,
                    createdAt = rumorCreatedAt,
                    giftWrapId = selfWrap.id,
                    relayUrls = firstSentRelayUrls,
                    rumorId = rumorId,
                    replyToId = replyingTo?.rumorId,
                    participants = participants,
                    emojiMap = sentEmojiMap
                )
                dmRepo?.addMessage(dmMsg, conversationKey)
                dmRepo?.markGiftWrapSeen(selfWrap.id, dmMsg.id)
                clearReply()
            } catch (e: Exception) {
                _messageText.value = text
                _sendError.value = "Failed to send message"
                Log.w("DmConversation", "Send failed (local signer)", e)
            } finally {
                _sending.value = false
                _miningStatus.value = PowStatus.Idle
            }
        }
    }

    /**
     * Send a private DM reaction (gift-wrapped kind 14) to all conversation participants.
     */
    private fun sendLegacyMessage(relayPool: RelayPool, signer: NostrSigner?, text: String, fileMetadata: EncryptedMedia.EncryptedFileMetadata? = null) {
        if (!InterfacePreferences(getApplication()).isLegacyDmEnabled()) {
            _sendError.value = getApplication<Application>().getString(R.string.dm_legacy_chat_disabled)
            return
        }
        if (text.isBlank() && fileMetadata == null) return
        if (participants.size != 1) {
            _sendError.value = getApplication<Application>().getString(R.string.dm_signer_unavailable)
            return
        }
        _messageText.value = ""
        _sendError.value = null
        _sending.value = true

        viewModelScope.launch(Dispatchers.Default) {
            try {
                val localKeypair = if (signer == null) {
                    val found = keyRepo.getKeypair()
                    if (found == null) {
                        _messageText.value = text
                        _sendError.value = getApplication<Application>().getString(R.string.dm_signer_unavailable)
                        return@launch
                    }
                    found
                } else null
                val deliveryRelays = if (requireRecipientDmRelays) {
                    fetchRecipientDmRelays(relayPool, forceRefresh = true).also { relays ->
                        if (relays.isEmpty()) {
                            _messageText.value = text
                            _sendError.value = getApplication<Application>().getString(R.string.marketplace_dm_relay_required)
                        }
                    }
                } else {
                    // Kind 4 predates NIP-17 DM relays: prefer the standard NIP-65 inbox relay list.
                    fetchPeerRelayList(peerPubkey, relayPool)
                    relayListRepo?.getReadRelays(peerPubkey)?.takeIf { it.isNotEmpty() }
                        ?: relayListRepo?.getWriteRelays(peerPubkey)?.takeIf { it.isNotEmpty() }
                        ?: relayPool.getWriteRelayUrls()
                }
                if (deliveryRelays.isEmpty()) {
                    _messageText.value = text
                    _sendError.value = getApplication<Application>().getString(R.string.dm_legacy_delivery_unconfirmed)
                    return@launch
                }

                val nip04Plaintext = EncryptedMedia.encodeNip04Content(text, fileMetadata)
                val encryptedContent = if (signer != null) {
                    signer.nip04Encrypt(nip04Plaintext, peerPubkey)
                } else {
                    val keypair = localKeypair ?: return@launch
                    val sharedSecret = Nip04.computeSharedSecret(keypair.privkey, peerPubkey.hexToByteArray())
                    try { Nip04.encrypt(nip04Plaintext, sharedSecret) } finally { sharedSecret.wipe() }
                }
                val tags = listOf(listOf("p", peerPubkey))
                val event = if (signer != null) {
                    signer.signEvent(kind = 4, content = encryptedContent, tags = tags)
                } else {
                    val keypair = localKeypair ?: throw IllegalStateException("Local signing key unavailable")
                    NostrEvent.create(
                        privkey = keypair.privkey,
                        pubkey = keypair.pubkey,
                        kind = 4,
                        content = encryptedContent,
                        tags = tags
                    )
                }

                var acknowledgedRelays = emptySet<String>()
                val outcome = relayPool.publishWithConfirmation(event.id, timeoutMs = 12_000L) {
                    acknowledgedRelays = sendToDeliveryRelays(
                        relayPool,
                        deliveryRelays,
                        ClientMessage.event(event)
                    )
                    acknowledgedRelays.size
                }
                if (!outcome.confirmed) {
                    _messageText.value = text
                    _sendError.value = getApplication<Application>().getString(R.string.dm_legacy_delivery_unconfirmed)
                    return@launch
                }

                val senderPubkey = signer?.pubkeyHex ?: localKeypair?.pubkey?.toHex() ?: return@launch
                val message = DmMessage(
                    id = event.id,
                    senderPubkey = senderPubkey,
                    content = text,
                    createdAt = event.created_at,
                    giftWrapId = event.id,
                    relayUrls = acknowledgedRelays,
                    participants = listOf(peerPubkey),
                    encryptedFileMetadata = fileMetadata,
                    protocol = DmProtocol.NIP04
                )
                dmRepo?.addMessage(message, conversationKey)
                clearReply()
            } catch (error: Exception) {
                _messageText.value = text
                _sendError.value = getApplication<Application>().getString(R.string.dm_legacy_delivery_unconfirmed)
                Log.w("DmConversation", "NIP-04 send failed", error)
            } finally {
                _sending.value = false
                _miningStatus.value = PowStatus.Idle
            }
        }
    }

    /**
     * NIP-17 reactions target the private rumor (kind 14); NIP-04 reactions
     * target the real kind-4 event ID. Both are carried only inside Gift Wraps.
     */
    fun sendReaction(targetMessageId: String, emoji: String, relayPool: RelayPool, signer: NostrSigner? = null, resolvedEmojis: Map<String, String> = emptyMap()) {
        if (protocol != DmProtocol.NIP17 && protocol != DmProtocol.NIP04) return
        val target = _messages.value.firstOrNull {
            it.rumorId == targetMessageId || it.id == targetMessageId
        } ?: return
        val targetEventId = if (protocol == DmProtocol.NIP04) target.id else target.rumorId
        if (targetEventId.isBlank()) return
        val targetKind = if (protocol == DmProtocol.NIP04) 4 else 14
        val targetAuthor = target.senderPubkey

        viewModelScope.launch(Dispatchers.Default) {
            try {
                val myPubkey = signer?.pubkeyHex ?: keyRepo.getKeypair()?.pubkey?.toHex() ?: return@launch
                val emojiUrl = if (emoji.startsWith(":") && emoji.endsWith(":")) {
                    resolvedEmojis[emoji.removeSurrounding(":")]
                } else null
                dmRepo?.addReaction(conversationKey, targetEventId, DmReaction(myPubkey, emoji, System.currentTimeMillis() / 1000, emojiUrl))

                if (signer != null) {
                    for (recipient in participants) {
                        val wrap = Nip17.createGiftWrappedReactionRemote(
                            signer = signer,
                            recipientPubkeyHex = recipient,
                            targetRumorId = targetEventId,
                            targetAuthor = targetAuthor,
                            targetKind = targetKind,
                            emoji = emoji,
                            emojiUrl = emojiUrl
                        )
                        val relays = fetchRelaysForParticipant(recipient, relayPool)
                            .ifEmpty { resolveRelaysForParticipant(recipient, relayPool) }
                        sendToDeliveryRelays(relayPool, relays, ClientMessage.event(wrap))
                    }
                    val selfWrap = Nip17.createGiftWrappedReactionRemote(
                        signer = signer,
                        recipientPubkeyHex = signer.pubkeyHex,
                        targetRumorId = targetEventId,
                        targetAuthor = targetAuthor,
                        targetKind = targetKind,
                        emoji = emoji,
                        emojiUrl = emojiUrl
                    )
                    if (relayPool.hasDmRelays()) relayPool.sendToDmRelays(ClientMessage.event(selfWrap))
                    else relayPool.sendToWriteRelays(ClientMessage.event(selfWrap))
                } else {
                    val keypair = keyRepo.getKeypair() ?: return@launch
                    for (recipient in participants) {
                        val wrap = Nip17.createGiftWrappedReaction(
                            senderPrivkey = keypair.privkey,
                            senderPubkey = keypair.pubkey,
                            recipientPubkey = recipient.hexToByteArray(),
                            targetRumorId = targetEventId,
                            targetAuthor = targetAuthor,
                            targetKind = targetKind,
                            emoji = emoji,
                            emojiUrl = emojiUrl
                        )
                        val relays = fetchRelaysForParticipant(recipient, relayPool)
                            .ifEmpty { resolveRelaysForParticipant(recipient, relayPool) }
                        sendToDeliveryRelays(relayPool, relays, ClientMessage.event(wrap))
                    }
                    val selfWrap = Nip17.createGiftWrappedReaction(
                        senderPrivkey = keypair.privkey,
                        senderPubkey = keypair.pubkey,
                        recipientPubkey = keypair.pubkey,
                        targetRumorId = targetEventId,
                        targetAuthor = targetAuthor,
                        targetKind = targetKind,
                        emoji = emoji,
                        emojiUrl = emojiUrl
                    )
                    if (relayPool.hasDmRelays()) relayPool.sendToDmRelays(ClientMessage.event(selfWrap))
                    else relayPool.sendToWriteRelays(ClientMessage.event(selfWrap))
                }
            } catch (e: Exception) {
                Log.w("DmConversation", "sendReaction failed", e)
            }
        }
    }

    /**
     * Fetch kind 10050 DM relays for any participant using the shared race-safe
     * lookup and cache semantics.
     */
    private suspend fun fetchRelaysForParticipant(pubkey: String, relayPool: RelayPool): List<String> {
        val repo = dmRepo ?: return emptyList()
        return com.darkwisp.app.repo.DmRelayLookup.fetch(
            pubkey = pubkey,
            relayPool = relayPool,
            dmRepo = repo,
            forceRefresh = true
        )
    }

    /**
     * Publish a gift wrap and wait for at least one relay OK before treating the DM as sent.
     * A WebSocket enqueue (or an ephemeral relay's pending queue) is not proof of delivery.
     */
    private suspend fun sendGiftWrapToDeliveryRelays(
        relayPool: RelayPool,
        deliveryRelays: List<String>,
        eventId: String,
        message: String
    ): Set<String> {
        var sentRelayUrls = emptySet<String>()
        val outcome = relayPool.publishWithConfirmation(eventId, timeoutMs = 12_000L) {
            sentRelayUrls = sendToDeliveryRelays(relayPool, deliveryRelays, message)
            sentRelayUrls.size
        }
        if (!outcome.confirmed) {
            Log.w(
                "DmConversation",
                "Gift wrap ${eventId.take(12)} was not acknowledged by any recipient DM relay"
            )
            return emptySet()
        }
        return sentRelayUrls
    }

    /**
     * Send a message to delivery relays, awaiting ephemeral connections.
     * Skips health checks since these are the recipient's chosen relays.
     * Tries all relays independently — failure on one doesn't block others.
     */
    private suspend fun sendToDeliveryRelays(
        relayPool: RelayPool,
        deliveryRelays: List<String>,
        message: String
    ): Set<String> {
        // Tag each delivery relay so RelayPool knows it's tier 2 for AUTH
        for (url in deliveryRelays) {
            relayPool.markDmDeliveryTarget(url)
        }
        val sentRelayUrls = mutableSetOf<String>()
        for (url in deliveryRelays) {
            try {
                if (relayPool.sendToRelayOrEphemeral(url, message, skipBadCheck = true)) {
                    sentRelayUrls.add(url)
                }
            } catch (e: Exception) {
                Log.w("DmConversation", "Failed to send to relay $url", e)
            }
        }
        return sentRelayUrls
    }
}
