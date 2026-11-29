package com.darkwisp.app.viewmodel

import com.darkwisp.app.nostr.ClientMessage
import com.darkwisp.app.nostr.CustomEmoji
import com.darkwisp.app.nostr.Filter
import com.darkwisp.app.nostr.Nip02
import com.darkwisp.app.nostr.Nip13
import com.darkwisp.app.nostr.Nip25
import com.darkwisp.app.nostr.Nip30
import com.darkwisp.app.nostr.Nip51
import com.darkwisp.app.nostr.NostrEvent
import com.darkwisp.app.nostr.NostrSigner
import com.darkwisp.app.nostr.Nip18
import com.darkwisp.app.nostr.Nip09
import com.darkwisp.app.nostr.Nip99
import com.darkwisp.app.nostr.MarketplaceRelays
import com.darkwisp.app.nostr.Nip57
import com.darkwisp.app.nostr.Nip88
import com.darkwisp.app.nostr.NostrClientTag
import com.darkwisp.app.relay.OutboxRouter
import com.darkwisp.app.relay.RelayPool
import com.darkwisp.app.repo.ContactRepository
import com.darkwisp.app.repo.DmRepository
import com.darkwisp.app.repo.EventRepository
import com.darkwisp.app.repo.MuteRepository
import com.darkwisp.app.repo.NotificationRepository
import com.darkwisp.app.repo.PrivateReactionPublisher
import com.darkwisp.app.repo.RelayListRepository
import com.darkwisp.app.repo.WalletProvider
import com.darkwisp.app.repo.PinRepository
import com.darkwisp.app.repo.CustomEmojiRepository
import com.darkwisp.app.repo.DeletedEventsRepository
import com.darkwisp.app.repo.InterfacePreferences
import com.darkwisp.app.repo.PowPreferences
import com.darkwisp.app.repo.ZapSender
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Handles user-initiated social actions: follow/block, reactions, reposts, zaps, pins, mutes.
 * Extracted from FeedViewModel to reduce its size.
 */
class SocialActionManager(
    private val relayPool: RelayPool,
    private val outboxRouter: OutboxRouter,
    private val eventRepo: EventRepository,
    private val contactRepo: ContactRepository,
    private val muteRepo: MuteRepository,
    private val notifRepo: NotificationRepository,
    private val dmRepo: DmRepository,
    private val pinRepo: PinRepository,
    private val deletedEventsRepo: DeletedEventsRepository,
    private val getWalletProvider: () -> WalletProvider,
    private val customEmojiRepo: CustomEmojiRepository,
    private val zapSender: ZapSender,
    private val powPrefs: PowPreferences,
    private val interfacePrefs: InterfacePreferences,
    private val relayListRepo: RelayListRepository,
    private val scope: CoroutineScope,
    private val getSigner: () -> NostrSigner?,
    private val getUserPubkey: () -> String?
) {
    private val _zapInProgress = MutableStateFlow<Set<String>>(emptySet())
    val zapInProgress: StateFlow<Set<String>> = _zapInProgress

    private val _zapSuccess = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val zapSuccess: SharedFlow<String> = _zapSuccess

    private val _zapError = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val zapError: SharedFlow<String> = _zapError

    // Prevent rapid repeated taps from publishing multiple kind-6 events for one note.
    private val repostActionsInProgress = ConcurrentHashMap.newKeySet<String>()

    private val _reactionSent = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    val reactionSent: SharedFlow<Unit> = _reactionSent

    // Prevent concurrent reaction sends/toggles for the same target and account.
    private val reactionActionsInProgress = ConcurrentHashMap.newKeySet<String>()

    // Non-null while the first-follow confirmation dialog is visible (holds the target pubkey).
    private val _pendingFirstFollow = MutableStateFlow<String?>(null)
    val pendingFirstFollow: StateFlow<String?> = _pendingFirstFollow

    // False while we are still checking relays; true once the check confirms no existing list.
    private val _firstFollowCheckDone = MutableStateFlow(false)
    val firstFollowCheckDone: StateFlow<Boolean> = _firstFollowCheckDone

    private var followCheckJob: Job? = null

    fun toggleFollow(pubkey: String) {
        val s = getSigner() ?: return
        val isCurrentlyFollowing = contactRepo.isFollowing(pubkey)
        val currentList = contactRepo.getFollowList()

        if (!isCurrentlyFollowing && currentList.isEmpty()) {
            // Show the dialog immediately so the follow is blocked, then check relays in background.
            _pendingFirstFollow.value = pubkey
            _firstFollowCheckDone.value = false

            followCheckJob?.cancel()
            followCheckJob = scope.launch {
                val relayList = fetchMyFollowListFromRelays()
                if (_pendingFirstFollow.value == null) return@launch // user already dismissed
                if (!relayList.isNullOrEmpty()) {
                    // Relay returned an existing follow list — add and publish silently.
                    _pendingFirstFollow.value = null
                    _firstFollowCheckDone.value = false
                    val newList = Nip02.addFollow(relayList, pubkey)
                    val tags = Nip02.buildFollowTags(newList)
                    val event = s.signEvent(kind = 3, content = "", tags = tags)
                    relayPool.sendToWriteRelays(ClientMessage.event(event))
                    contactRepo.updateFromEvent(event)
                } else {
                    // Confirmed no existing list — let user decide.
                    _firstFollowCheckDone.value = true
                }
            }
            return
        }

        val newList = if (isCurrentlyFollowing) {
            Nip02.removeFollow(currentList, pubkey)
        } else {
            Nip02.addFollow(currentList, pubkey)
        }
        val tags = Nip02.buildFollowTags(newList)
        scope.launch {
            val event = s.signEvent(kind = 3, content = "", tags = tags)
            relayPool.sendToWriteRelays(ClientMessage.event(event))
            contactRepo.updateFromEvent(event)
        }
    }

    fun confirmFirstFollow() {
        val pubkey = _pendingFirstFollow.value ?: return
        _pendingFirstFollow.value = null
        _firstFollowCheckDone.value = false
        followCheckJob?.cancel()
        followCheckJob = null
        val s = getSigner() ?: return
        val currentList = contactRepo.getFollowList()
        val newList = Nip02.addFollow(currentList, pubkey)
        val tags = Nip02.buildFollowTags(newList)
        scope.launch {
            val event = s.signEvent(kind = 3, content = "", tags = tags)
            relayPool.sendToWriteRelays(ClientMessage.event(event))
            contactRepo.updateFromEvent(event)
        }
    }

    fun dismissFirstFollow() {
        _pendingFirstFollow.value = null
        _firstFollowCheckDone.value = false
        followCheckJob?.cancel()
        followCheckJob = null
    }

    private suspend fun fetchMyFollowListFromRelays(): List<Nip02.FollowEntry>? {
        val myPubkey = getUserPubkey() ?: return null
        val subId = "check-fl-${myPubkey.take(8)}"
        relayPool.sendToReadRelays(ClientMessage.req(subId, Filter(kinds = listOf(3), authors = listOf(myPubkey), limit = 1)))
        val result = withTimeoutOrNull(5_000) {
            contactRepo.followList.first { it.isNotEmpty() }
        }
        relayPool.closeOnAllRelays(subId)
        return result
    }

    fun followAll(pubkeys: Set<String>) {
        val s = getSigner() ?: return
        var currentList = contactRepo.getFollowList()
        for (pk in pubkeys) {
            if (!contactRepo.isFollowing(pk)) {
                currentList = Nip02.addFollow(currentList, pk)
            }
        }
        val tags = Nip02.buildFollowTags(currentList)
        scope.launch {
            val event = s.signEvent(kind = 3, content = "", tags = tags)
            relayPool.sendToWriteRelays(ClientMessage.event(event))
            contactRepo.updateFromEvent(event)
        }
    }

    fun blockUser(pubkey: String) {
        muteRepo.blockUser(pubkey)
        eventRepo.purgeUser(pubkey)
        notifRepo.purgeUser(pubkey)
        dmRepo.purgeUser(pubkey)
        publishMuteList()
    }

    /**
     * Publish a NIP-56 report for a message explicitly selected by the user.
     * Concord message identifiers are private rumor IDs; the caller must obtain
     * confirmation before invoking this because the report itself is public.
     */
    fun reportConcordMessage(communityId: String, authorPubkey: String, rumorId: String, rumorKind: Int = 9, reason: String = "spam") {
        val signer = getSigner() ?: return
        val author = authorPubkey.trim().lowercase()
        val eventId = rumorId.trim().lowercase()
        if (author.isBlank() || eventId.isBlank()) return
        scope.launch {
            val tags = listOf(
                listOf("e", eventId, reason),
                listOf("p", author, reason),
                listOf("k", rumorKind.toString()),
                listOf("d", communityId.trim().lowercase()),
            )
            val report = signer.signEvent(kind = 1984, content = "", tags = tags)
            relayPool.publishWithConfirmation(report.id) {
                relayPool.sendToWriteRelays(ClientMessage.event(report))
            }
        }
    }

    fun unblockUser(pubkey: String) {
        muteRepo.unblockUser(pubkey)
        publishMuteList()
    }

    fun muteThread(rootEventId: String) {
        muteRepo.muteThread(rootEventId)
        notifRepo.purgeThread(rootEventId)
        eventRepo.purgeThread(rootEventId)
    }

    fun updateMutedWords() {
        // Drop now-matching notes from the live feed before re-publishing,
        // since mute filtering otherwise only happens at ingest — without
        // this, already-displayed posts stay until the feed is refetched.
        eventRepo.purgeMutedWords()
        publishMuteList()
    }

    private fun publishMuteList() {
        val s = getSigner() ?: return
        scope.launch {
            val privateJson = Nip51.buildMuteListContent(muteRepo.getBlockedPubkeys(), muteRepo.getMutedWords())
            val encrypted = s.nip44Encrypt(privateJson, s.pubkeyHex)
            val event = s.signEvent(kind = Nip51.KIND_MUTE_LIST, content = encrypted, tags = emptyList())
            relayPool.sendToWriteRelays(ClientMessage.event(event))
        }
    }

    /**
     * Toggle a public repost. The same action becomes "Undo repost" when the user
     * has already reposted the note: publish one NIP-09 deletion covering all of
     * the user's known kind-6 repost events for this target.
     */
    fun sendRepost(event: NostrEvent) {
        val s = getSigner() ?: return
        if (!repostActionsInProgress.add(event.id)) return
        scope.launch {
            try {
                val wasAlreadyMarked = eventRepo.hasUserReposted(event.id)
                val knownRepostIds = eventRepo.getUserRepostEventIds(event.id)
                if (wasAlreadyMarked) {
                    if (knownRepostIds.isEmpty()) return@launch

                    val deletionTags = knownRepostIds.map { listOf("e", it) }.toMutableList()
                    deletionTags.add(listOf("k", "6"))
                    val deletionEvent = s.signEvent(kind = 5, content = "", tags = deletionTags)
                    relayPool.sendToWriteRelays(ClientMessage.event(deletionEvent))

                    // Optimistic local update; later relay copies of the kind-5
                    // event are idempotent and will reconcile the same records.
                    knownRepostIds.forEach { deletedEventsRepo.markDeleted(it) }
                    eventRepo.removeUserRepost(event.id)
                } else if (knownRepostIds.isNotEmpty()) {
                    // A pre-existing repost was found in local persistence. Do not
                    // publish another one: recordRepost() has already updated the
                    // selected state, so the next action will offer Undo repost.
                    return@launch
                } else {
                    val hint = outboxRouter.getRelayHint(event.pubkey)
                    val tags = NostrClientTag.apply(
                        Nip18.buildRepostTags(event, hint),
                        interfacePrefs.isClientTagEnabled()
                    )
                    val repostEvent = s.signEvent(kind = 6, content = event.toJson(), tags = tags)
                    val msg = ClientMessage.event(repostEvent)
                    outboxRouter.publishToInbox(msg, event.pubkey)
                    // addEvent records the signed repost event ID as well as the
                    // target/author relationship used by Undo and exact counts.
                    eventRepo.addEvent(repostEvent)
                }
            } catch (_: Exception) {
            } finally {
                repostActionsInProgress.remove(event.id)
            }
        }
    }

    /**
     * Marketplace reactions must reach both the seller's inbox and the public
     * Marketplace relay set used by other buyers to read listing engagement.
     * Only report success after at least one relay returns an accepted NIP-20 OK.
     */
    private suspend fun publishMarketplaceReaction(event: NostrEvent, targetPubkey: String) {
        val message = ClientMessage.event(event)

        suspend fun prepareRelays(forceReconnect: Boolean) = coroutineScope {
            val personal = async {
                if (forceReconnect) relayPool.cycleWriteRelays(timeoutMs = 2_000)
                else relayPool.ensureWriteRelaysConnected(timeoutMs = 2_000)
            }
            val marketplace = async {
                relayPool.ensureMarketplaceWriteRelaysConnected(
                    MarketplaceRelays.WRITE,
                    timeoutMs = 2_000,
                    forceReconnect = forceReconnect
                )
            }
            personal.await()
            marketplace.await()
        }

        suspend fun publishAndAwaitMarketplaceOk(): Pair<Int, Boolean> = coroutineScope {
            val acceptedByMarketplaceRelay = CompletableDeferred<Unit>()
            val marketplaceUrls = MarketplaceRelays.WRITE.toSet()
            val collector = launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                relayPool.publishResults
                    .filter {
                        it.eventId == event.id &&
                            it.accepted &&
                            it.relayUrl in marketplaceUrls
                    }
                    .collect {
                        if (!acceptedByMarketplaceRelay.isCompleted) {
                            acceptedByMarketplaceRelay.complete(Unit)
                        }
                    }
            }
            val sentCount = try {
                outboxRouter.publishToInbox(message, targetPubkey) +
                    relayPool.sendToMarketplaceWriteRelays(message, MarketplaceRelays.WRITE)
            } catch (error: Exception) {
                collector.cancel()
                throw error
            }
            val confirmed = if (sentCount > 0) {
                withTimeoutOrNull(4_000) {
                    acceptedByMarketplaceRelay.await()
                    true
                } ?: false
            } else {
                false
            }
            collector.cancel()
            sentCount to confirmed
        }

        prepareRelays(forceReconnect = false)
        var outcome = publishAndAwaitMarketplaceOk()
        if (outcome.first == 0 || !outcome.second) {
            prepareRelays(forceReconnect = true)
            outcome = publishAndAwaitMarketplaceOk()
        }
        if (outcome.first == 0 || !outcome.second) {
            throw IllegalStateException("Marketplace reaction was not confirmed by a public Marketplace relay")
        }
    }

    fun sendReaction(event: NostrEvent, content: String = "+") {
        toggleReaction(event, content)
    }

    fun toggleReaction(event: NostrEvent, emoji: String) {
        val s = getSigner() ?: return
        val myPubkey = s.pubkeyHex
        // NIP-25 represents a standard like with content "+", while addReaction
        // indexes it under the canonical heart emoji. Use the same key for Undo.
        val reactionEmoji = if (emoji.isBlank() || emoji == "+") "❤️" else emoji
        val actionTarget = event.takeIf { Nip99.isMarketplaceKind(it.kind) }
            ?.let { Nip99.addressTag(it) }
            ?: event.id
        val actionKey = "$actionTarget:$myPubkey"

        // A tap can arrive again while the signer/PoW/publish path is still running.
        // Treat the action as one in-flight operation per target and account.
        if (!reactionActionsInProgress.add(actionKey)) return

        scope.launch {
            try {
                // NIP-17 private replies are reacted to with a gift-wrapped kind-7 rumor
                // so the target rumor id never lands on a public relay. v1 remains add-only.
                if (eventRepo.isPrivate(event.id)) {
                    val existingEmoji = eventRepo.getUserReactionEmoji(event.id, myPubkey)
                    if (existingEmoji != null) return@launch
                    val shortcodeMatch = Nip30.shortcodeRegex.matchEntire(emoji)
                    val emojiUrl = if (shortcodeMatch != null) {
                        val shortcode = shortcodeMatch.groupValues[1]
                        customEmojiRepo.resolvedEmojis.value[shortcode]
                    } else null
                    PrivateReactionPublisher.send(
                        signer = s,
                        relayPool = relayPool,
                        dmRepo = dmRepo,
                        relayListRepo = relayListRepo,
                        eventRepo = eventRepo,
                        targetEvent = event,
                        emoji = emoji,
                        emojiUrl = emojiUrl
                    )
                    _reactionSent.tryEmit(Unit)
                    customEmojiRepo.recordEmojiUsage(emoji)
                    return@launch
                }

                // If the account already reacted, delete every known matching event,
                // not just the most recent one. This also cleans up duplicates created
                // by earlier repeated taps on older app versions.
                val existingEventIds = (
                    eventRepo.getUserReactionEventIds(event.id, myPubkey, reactionEmoji) +
                        listOfNotNull(eventRepo.getUserReactionEventId(event.id, myPubkey, reactionEmoji))
                    ).toSet()

                if (existingEventIds.isNotEmpty()) {
                    val deletionTags = existingEventIds.map { listOf("e", it) } +
                        listOf(listOf("k", "7"))
                    val deletionEvent = s.signEvent(kind = 5, content = "", tags = deletionTags)
                    // Reactions are routed to both our write relays and the target author's
                    // inbox relays. Publish the NIP-09 deletion through the same route so
                    // relays that stored the original Marketplace like also receive its removal.
                    if (Nip99.isMarketplaceKind(event.kind)) {
                        publishMarketplaceReaction(deletionEvent, event.pubkey)
                    } else {
                        outboxRouter.publishToInbox(ClientMessage.event(deletionEvent), event.pubkey)
                    }
                    // Persist local tombstones too, including duplicate IDs whose
                    // detailed reaction record may already have left the bounded cache.
                    existingEventIds.forEach { deletedEventsRepo.markDeleted(it) }
                    // Route our own confirmed NIP-09 through the same repository path
                    // used for deletions received from other accounts/relays.
                    eventRepo.addEvent(deletionEvent)
                    // Also sweep every locally indexed duplicate, including IDs whose
                    // per-event record may have been evicted from the bounded reaction cache.
                    eventRepo.removeReaction(event.id, myPubkey, reactionEmoji, existingEventIds)
                    return@launch
                }

                val shortcodeMatch = Nip30.shortcodeRegex.matchEntire(emoji)
                var tags: List<List<String>> = if (shortcodeMatch != null) {
                    val shortcode = shortcodeMatch.groupValues[1]
                    val url = customEmojiRepo.resolvedEmojis.value[shortcode]
                    if (url != null) {
                        Nip25.buildReactionTagsWithEmoji(
                            event, CustomEmoji(shortcode, url)
                        )
                    } else {
                        Nip25.buildReactionTags(event)
                    }
                } else {
                    Nip25.buildReactionTags(event)
                }

                tags = NostrClientTag.apply(tags, interfacePrefs.isClientTagEnabled())

                val createdAt: Long
                if (powPrefs.isReactionPowEnabled()) {
                    val pinned = System.currentTimeMillis() / 1000
                    val result = withContext(Dispatchers.Default) {
                        Nip13.mine(
                            pubkeyHex = myPubkey,
                            kind = 7,
                            content = emoji,
                            tags = tags,
                            targetDifficulty = powPrefs.getReactionDifficulty(),
                            createdAt = pinned
                        )
                    }
                    tags = result.tags
                    createdAt = result.createdAt
                } else {
                    createdAt = System.currentTimeMillis() / 1000
                }

                val reactionEvent = s.signEvent(kind = 7, content = emoji, tags = tags, createdAt = createdAt)
                if (Nip99.isMarketplaceKind(event.kind)) {
                    // Keep the local card responsive; revert the optimistic state if no
                    // Marketplace or inbox relay confirms the public reaction.
                    eventRepo.addEvent(reactionEvent)
                    try {
                        publishMarketplaceReaction(reactionEvent, event.pubkey)
                    } catch (error: Exception) {
                        eventRepo.removeReaction(event.id, myPubkey, reactionEmoji, setOf(reactionEvent.id))
                        throw error
                    }
                } else {
                    outboxRouter.publishToInbox(ClientMessage.event(reactionEvent), event.pubkey)
                    eventRepo.addEvent(reactionEvent)
                }
                _reactionSent.tryEmit(Unit)
                customEmojiRepo.recordEmojiUsage(emoji)
            } catch (error: Exception) {
                android.util.Log.w(
                    "SocialActionManager",
                    "Reaction toggle failed for target=${actionTarget.take(24)}",
                    error
                )
            } finally {
                reactionActionsInProgress.remove(actionKey)
            }
        }
    }

    fun togglePin(eventId: String) {
        if (pinRepo.isPinned(eventId)) {
            pinRepo.unpinEvent(eventId)
        } else {
            pinRepo.pinEvent(eventId)
        }
        publishPinList()
    }

    private fun publishPinList() {
        val s = getSigner() ?: return
        val ids = pinRepo.getPinnedIds()
        val hints = eventRepo.getRelayHintsForEvents(ids)
        val tags = Nip51.buildPinListTags(ids, relayHints = hints)
        scope.launch {
            val event = s.signEvent(kind = Nip51.KIND_PIN_LIST, content = "", tags = tags)
            relayPool.sendToWriteRelays(ClientMessage.event(event))
        }
    }

    fun deleteEvent(eventId: String, kind: Int) {
        val s = getSigner() ?: return
        scope.launch {
            try {
                val tags = Nip09.buildDeletionTags(eventId, kind)
                val deletionEvent = s.signEvent(kind = 5, content = "", tags = tags)
                relayPool.sendToWriteRelays(ClientMessage.event(deletionEvent))
                deletedEventsRepo.markDeleted(eventId)
                eventRepo.removeEvent(eventId)
            } catch (_: Exception) {}
        }
    }

    /**
     * Opens a subscription for zap receipts (kind 9735) targeting [eventId].
     * Kept open for 30s to catch the receipt whenever the LNURL provider publishes it.
     * Returns the subscription ID so the caller can close it early on failure.
     */
    fun subscribeZapReceipt(eventId: String): String {
        val subId = "zap-rcpt-${eventId.take(12)}"
        val filter = Filter(kinds = listOf(9735), eTags = listOf(eventId))
        relayPool.sendToReadRelays(ClientMessage.req(subId, filter))
        scope.launch {
            kotlinx.coroutines.delay(30_000)
            relayPool.closeOnAllRelays(subId)
        }
        return subId
    }

    /**
     * @param eventATag For parameterized replaceable events (e.g. kind 30311 live activities),
     *   pass the "a" tag value ("30311:pubkey:dTag"). Per NIP-57 the zap request must use an
     *   "a" tag instead of "e" so the receipt is associated with the addressable event.
     */
    fun sendZap(event: NostrEvent, amountMsats: Long, message: String = "", isAnonymous: Boolean = false, isPrivate: Boolean = false, extraRelayHints: List<String> = emptyList(), recipientOverride: String? = null, eventATag: String? = null) {
        // NIP-17 private reply targets must use DIP-03. The synthetic event's id is the
        // rumor id and its created_at is the rumor timestamp — both feed the existing
        // ephemeral derivation cleanly. Force the flag even if the caller forgot it so a
        // public-zap fallback can never leak the rumor id on public relays.
        @Suppress("NAME_SHADOWING")
        val isPrivate = isPrivate || eventRepo.isPrivate(event.id)
        val recipientPubkey = recipientOverride ?: event.pubkey
        val profileData = eventRepo.getProfileData(recipientPubkey)
        val lud16 = profileData?.lud16
        if (lud16.isNullOrBlank()) {
            _zapError.tryEmit("This user has no lightning address")
            return
        }
        // Reconnect wallet if credentials exist but not connected
        val wallet = getWalletProvider()
        if (wallet.hasConnection() && !wallet.isConnected.value) {
            wallet.connect()
        }
        scope.launch {
            _zapInProgress.value = _zapInProgress.value + event.id
            // Open receipt subscription BEFORE paying so we catch the 9735
            // even if the LNURL provider publishes it before NWC confirms
            val receiptSubId = if (eventATag != null) {
                // Addressable event — receipt will have an "a" tag, not "e"
                val subId = "zap-rcpt-${event.id.take(12)}"
                val filter = Filter(kinds = listOf(9735), aTags = listOf(eventATag))
                relayPool.sendToReadRelays(ClientMessage.req(subId, filter))
                scope.launch {
                    kotlinx.coroutines.delay(30_000)
                    relayPool.closeOnAllRelays(subId)
                }
                subId
            } else {
                subscribeZapReceipt(event.id)
            }
            // For private zaps, also subscribe on our DM relays — that's where
            // the LNURL will publish the receipt (per ZapSender's `relays` tag).
            // Subscriptions over DM relays go through NIP-42 AUTH automatically
            // via the relay's existing auth handshake.
            if (isPrivate && relayPool.hasDmRelays()) {
                val dmFilter = if (eventATag != null) {
                    Filter(kinds = listOf(9735), aTags = listOf(eventATag))
                } else {
                    Filter(kinds = listOf(9735), eTags = listOf(event.id))
                }
                relayPool.sendToDmRelays(ClientMessage.req("zap-rcpt-dm-${event.id.take(12)}", dmFilter))
            }
            // Also subscribe for receipt on extra relay hints (e.g. live stream chat relays)
            if (extraRelayHints.isNotEmpty()) {
                val hintFilter = if (eventATag != null) {
                    Filter(kinds = listOf(9735), aTags = listOf(eventATag))
                } else {
                    Filter(kinds = listOf(9735), eTags = listOf(event.id))
                }
                val hintSubId = "zap-rcpt-hint-${event.id.take(12)}"
                for (url in extraRelayHints) {
                    relayPool.sendToRelayOrEphemeral(url, ClientMessage.req(hintSubId, hintFilter))
                }
                scope.launch {
                    kotlinx.coroutines.delay(30_000)
                    relayPool.closeOnAllRelays(hintSubId)
                }
            }
            // For addressable events (e.g. live streams), use "a" tag instead of "e" tag
            // per NIP-57 so the receipt is properly associated with the event.
            val zapExtraTags = if (eventATag != null) listOf(listOf("a", eventATag)) else emptyList()
            val result = zapSender.sendZap(
                recipientLud16 = lud16,
                recipientPubkey = recipientPubkey,
                eventId = if (eventATag != null) null else event.id,
                amountMsats = amountMsats,
                message = message,
                isAnonymous = isAnonymous,
                isPrivate = isPrivate,
                extraTags = zapExtraTags,
                extraRelayHints = extraRelayHints,
                eventCreatedAt = event.created_at
            )
            _zapInProgress.value = _zapInProgress.value - event.id
            result.fold(
                onSuccess = {
                    val myPubkey = if (isAnonymous) "" else (getUserPubkey() ?: "")
                    eventRepo.addOptimisticZap(event.id, myPubkey, amountMsats / 1000, message, isPrivate)
                    _zapSuccess.tryEmit(event.id)
                },
                onFailure = { e ->
                    if (isPaymentInFlight(e)) {
                        // Payment was sent but we lost the connection before confirmation.
                        // Treat as success to avoid prompting the user to pay again.
                        val myPubkey = if (isAnonymous) "" else (getUserPubkey() ?: "")
                        eventRepo.addOptimisticZap(event.id, myPubkey, amountMsats / 1000, message, isPrivate)
                        _zapSuccess.tryEmit(event.id)
                    } else {
                        _zapError.tryEmit(e.message ?: "Zap failed")
                        // Close receipt subscription on failure
                        relayPool.closeOnAllRelays(receiptSubId)
                        if (isPrivate) relayPool.closeOnAllRelays("zap-rcpt-dm-${event.id.take(12)}")
                    }
                }
            )
        }
    }

    fun sendZapToPubkey(
        pubkey: String,
        amountMsats: Long,
        message: String = "",
        isAnonymous: Boolean = false,
        rumorId: String? = null,
        isPrivate: Boolean = false,
        eventCreatedAt: Long? = null
    ) {
        val lud16 = eventRepo.getProfileData(pubkey)?.lud16
        if (lud16.isNullOrBlank()) {
            _zapError.tryEmit("This user has no lightning address")
            return
        }
        val wallet = getWalletProvider()
        if (wallet.hasConnection() && !wallet.isConnected.value) wallet.connect()
        scope.launch {
            _zapInProgress.value = _zapInProgress.value + pubkey
            val result = zapSender.sendZap(
                recipientLud16 = lud16,
                recipientPubkey = pubkey,
                eventId = rumorId,
                amountMsats = amountMsats,
                message = message,
                isAnonymous = isAnonymous,
                isPrivate = isPrivate,
                eventCreatedAt = eventCreatedAt
            )
            _zapInProgress.value = _zapInProgress.value - pubkey
            result.fold(
                onSuccess = { _zapSuccess.tryEmit(pubkey) },
                onFailure = { e ->
                    if (isPaymentInFlight(e)) {
                        _zapSuccess.tryEmit(pubkey)
                    } else {
                        _zapError.tryEmit(e.message ?: "Zap failed")
                    }
                }
            )
        }
    }

    /**
     * Returns true if the exception indicates the payment request was sent
     * but we lost the wallet response (e.g. connection drop, cancellation).
     * In this case the payment is likely in-flight and we should NOT show
     * an error to avoid prompting the user to pay again.
     */
    private fun isPaymentInFlight(e: Throwable): Boolean {
        // CancellationException means the coroutine/connection was cancelled
        // after the pay request was already dispatched to the wallet.
        if (e is kotlinx.coroutines.CancellationException) return true
        // Wallet-returned errors (INSUFFICIENT_BALANCE, etc.) are plain Exceptions
        // with the error code in the message — those are real failures.
        return false
    }

    fun publishPollVote(pollEventId: String, optionIds: List<String>) {
        val s = getSigner() ?: return
        scope.launch {
            try {
                val tags = Nip88.buildResponseTags(pollEventId, optionIds).toMutableList()
                val event = s.signEvent(
                    kind = Nip88.KIND_POLL_RESPONSE,
                    content = "",
                    tags = NostrClientTag.apply(tags, interfacePrefs.isClientTagEnabled())
                )
                val msg = ClientMessage.event(event)
                // Send to our write relays
                relayPool.sendToWriteRelays(msg)
                // Also send to the poll's specified relays per NIP-88
                val pollEvent = eventRepo.getEvent(pollEventId)
                if (pollEvent != null) {
                    for (url in Nip88.parsePollRelays(pollEvent)) {
                        relayPool.sendToRelayOrEphemeral(url, msg)
                    }
                }
                // Optimistically add to eventRepo so UI updates immediately
                eventRepo.addEvent(event)
            } catch (_: Exception) {}
        }
    }

    fun sendZapPollVote(
        pollEvent: NostrEvent,
        optionIndex: Int,
        amountMsats: Long,
        message: String = "",
        isAnonymous: Boolean = false
    ) {
        val profileData = eventRepo.getProfileData(pollEvent.pubkey)
        val lud16 = profileData?.lud16
        if (lud16.isNullOrBlank()) {
            _zapError.tryEmit("This user has no lightning address")
            return
        }
        val wallet = getWalletProvider()
        if (wallet.hasConnection() && !wallet.isConnected.value) {
            wallet.connect()
        }
        scope.launch {
            _zapInProgress.value = _zapInProgress.value + pollEvent.id
            val receiptSubId = subscribeZapReceipt(pollEvent.id)
            val pollOptionTag = listOf("poll_option", optionIndex.toString())
            val result = zapSender.sendZap(
                recipientLud16 = lud16,
                recipientPubkey = pollEvent.pubkey,
                eventId = pollEvent.id,
                amountMsats = amountMsats,
                message = message,
                isAnonymous = isAnonymous,
                extraTags = listOf(pollOptionTag)
            )
            _zapInProgress.value = _zapInProgress.value - pollEvent.id
            result.fold(
                onSuccess = {
                    _zapSuccess.tryEmit(pollEvent.id)
                },
                onFailure = { e ->
                    if (isPaymentInFlight(e)) {
                        _zapSuccess.tryEmit(pollEvent.id)
                    } else {
                        _zapError.tryEmit(e.message ?: "Zap poll vote failed")
                        relayPool.closeOnAllRelays(receiptSubId)
                    }
                }
            )
        }
    }
}
