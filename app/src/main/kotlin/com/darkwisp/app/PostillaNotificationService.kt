package com.darkwisp.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.darkwisp.app.repo.NotificationServiceController
import com.darkwisp.app.repo.KeyRepository
import com.darkwisp.app.repo.SigningMode
import com.darkwisp.app.nostr.NostrEvent
import com.darkwisp.app.nostr.Nip19
import com.darkwisp.app.nostr.hexToByteArray
import com.darkwisp.app.nostr.toHex
import com.darkwisp.app.nostr.validateRemoteSignedEvent
import com.darkwisp.app.relay.HttpClientFactory
import com.darkwisp.app.relay.RelayPayloadGuard
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.darkwisp.app.repo.PostillaNotificationConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.LinkedHashSet
import java.util.concurrent.TimeUnit
import kotlin.math.min

/**
 * Native Postilla notification relay. No FCM, server gateway, external push app,
 * or private-message decryption. Group subscriptions are exclusively NIP-29.
 */
class PostillaNotificationService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var client: OkHttpClient? = null
    private val sockets = linkedMapOf<String, WebSocket>()
    private val reconnectAttempts = mutableMapOf<String, Int>()
    private val reconnectCallbacks = mutableMapOf<String, Runnable>()
    private var config = PostillaNotificationConfig()
    private var stopped = false
    private var foregroundReady = false
    @Volatile private var connectionGeneration = 0L
    private val relayAuthStates = mutableMapOf<String, Nip42RelayAuthState>()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceCompat.startForeground(
                    this, SERVICE_NOTIFICATION_ID, buildServiceNotification(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(SERVICE_NOTIFICATION_ID, buildServiceNotification())
            }
            foregroundReady = true
            serviceScope.launch {
                HttpClientFactory.torSocksFlow.drop(1).collect {
                    handler.post {
                        if (config.enabled && foregroundReady) {
                            Log.i(TAG, "Tor proxy mode changed; rebuilding notification relay sockets")
                            reconnectAll()
                        }
                    }
                }
            }
        } catch (error: Exception) {
            Log.e(TAG, "Unable to enter foreground state", error)
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!foregroundReady) {
            stopSelf()
            return START_NOT_STICKY
        }
        stopped = false
        config = NotificationServiceController.load(this)
        if (!config.enabled || config.userPubkey.isBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }
        reconnectAll()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopped = true
        connectionGeneration++
        serviceScope.cancel()
        reconnectCallbacks.values.forEach(handler::removeCallbacks)
        reconnectCallbacks.clear()
        sockets.values.forEach { runCatching { it.close(1000, "service stopped") } }
        sockets.clear()
        client?.let { shutdownClientInBackground(it, "service lifecycle") }
        client = null
        super.onDestroy()
    }

    /**
     * Connection-pool eviction can perform TLS socket I/O; keep it off the main thread.
     */
    private fun shutdownClientInBackground(target: okhttp3.OkHttpClient, reason: String) {
        kotlin.concurrent.thread(name = "postilla-notification-client-shutdown", isDaemon = true) {
            runCatching { HttpClientFactory.safeShutdownClient(target) }
                .onFailure { Log.w(TAG, "Unable to shut down notification client ($reason)", it) }
        }
    }

    private fun reconnectAll() {
        stopped = true
        connectionGeneration++
        val generation = connectionGeneration
        closeConnections()
        client?.let { shutdownClientInBackground(it, "service lifecycle") }
        client = null
        relayAuthStates.clear()
        if (!config.enabled || config.userPubkey.isBlank()) return
        client = HttpClientFactory.createRelayClient()
        val groupsByRelay = config.notifiedNip29Groups.groupBy({ it.first }, { it.second })
        val relayUrls = buildSet {
            if (config.mentions || config.replies || config.reactions || config.reposts || config.zaps || config.directMessages) addAll(config.readRelays)
            if (config.directMessages) addAll(config.dmRelays)
            addAll(groupsByRelay.keys)
        }.filter { it.startsWith("wss://") || it.startsWith("ws://") }.distinct()
        stopped = false
        relayUrls.forEach { connectRelay(it, groupsByRelay[it].orEmpty().distinct(), generation) }
        Log.i(TAG, "Background notifications connected to \${relayUrls.size} relay(s)")
    }

    private fun closeConnections() {
        reconnectCallbacks.values.forEach(handler::removeCallbacks)
        reconnectCallbacks.clear()
        sockets.values.forEach { runCatching { it.close(1000, "configuration changed") } }
        sockets.clear()
    }

    private fun connectRelay(relayUrl: String, groupIds: List<String>, generation: Long) {
        if (stopped || generation != connectionGeneration || sockets.containsKey(relayUrl)) return
        relayAuthStates[relayUrl] = Nip42RelayAuthState()
        val request = runCatching { Request.Builder().url(relayUrl).build() }.getOrNull() ?: return
        val relayClient = client ?: HttpClientFactory.createRelayClient().also { client = it }
        val socket = relayClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                handler.post {
                    if (stopped || generation != connectionGeneration) {
                        webSocket.close(1000, "service reconfigured")
                        return@post
                    }
                    reconnectAttempts[relayUrl] = 0
                    sockets[relayUrl] = webSocket
                    sendSubscriptions(webSocket, relayUrl, groupIds)
                    Log.d(TAG, "Notification relay connected: $relayUrl")
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (!RelayPayloadGuard.accepts(text.length)) {
                    Log.w(TAG, "Dropping oversized notification relay message from $relayUrl: ${text.length} chars")
                    return
                }
                if (generation == connectionGeneration) handleRelayMessage(relayUrl, text)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                handler.post {
                    if (generation != connectionGeneration) return@post
                    if (sockets[relayUrl] === webSocket) sockets.remove(relayUrl)
                    scheduleReconnect(relayUrl, groupIds, generation)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                handler.post {
                    if (generation != connectionGeneration) return@post
                    if (sockets[relayUrl] === webSocket) sockets.remove(relayUrl)
                    Log.w(TAG, "Notification relay failed: $relayUrl", t)
                    scheduleReconnect(relayUrl, groupIds, generation)
                }
            }
        })
        sockets[relayUrl] = socket
    }

    private fun scheduleReconnect(relayUrl: String, groupIds: List<String>, generation: Long) {
        if (stopped || generation != connectionGeneration || !config.enabled || reconnectCallbacks.containsKey(relayUrl)) return
        val attempt = (reconnectAttempts[relayUrl] ?: 0) + 1
        reconnectAttempts[relayUrl] = attempt
        val delayMs = min(300_000L, 1_000L * (1 shl min(attempt, 8)).toLong())
        val retry = Runnable {
            reconnectCallbacks.remove(relayUrl)
            connectRelay(relayUrl, groupIds, generation)
        }
        reconnectCallbacks[relayUrl] = retry
        handler.postDelayed(retry, delayMs)
    }

    private fun sendSubscriptions(
        webSocket: WebSocket,
        relayUrl: String,
        groupIds: List<String>,
        includeNip17: Boolean = true
    ) {
        val sinceSocial = (System.currentTimeMillis() / 1000L - 90L).coerceAtLeast(0L)
        val filters = JSONArray()
        if (config.mentions || config.replies) {
            filters.put(JSONObject().put("kinds", JSONArray().put(1).put(1111))
                .put("#p", JSONArray().put(config.userPubkey)).put("since", sinceSocial))
        }
        if (config.reactions) {
            filters.put(JSONObject().put("kinds", JSONArray().put(7))
                .put("#p", JSONArray().put(config.userPubkey)).put("since", sinceSocial))
        }
        if (config.reposts) {
            filters.put(JSONObject().put("kinds", JSONArray().put(6))
                .put("#p", JSONArray().put(config.userPubkey)).put("since", sinceSocial))
        }
        if (config.zaps) {
            filters.put(JSONObject().put("kinds", JSONArray().put(9735))
                .put("#p", JSONArray().put(config.userPubkey)).put("since", sinceSocial))
        }
        if (config.directMessages && config.readRelays.contains(relayUrl)) {
            // NIP-04 stays on the ordinary read-relay subscription, separate from NIP-17.
            filters.put(JSONObject().put("kinds", JSONArray().put(4))
                .put("#p", JSONArray().put(config.userPubkey)).put("since", sinceSocial))
        }
        if (groupIds.isNotEmpty()) {
            filters.put(JSONObject().put("kinds", JSONArray().put(9))
                .put("#h", JSONArray(groupIds)).put("since", sinceSocial))
            if (config.reactions) {
                filters.put(JSONObject().put("kinds", JSONArray().put(7))
                    .put("#h", JSONArray(groupIds)).put("since", sinceSocial))
            }
        }
        if (filters.length() > 0) {
            val request = JSONArray().put("REQ").put(SUBSCRIPTION_ID)
            for (index in 0 until filters.length()) request.put(filters.get(index))
            webSocket.send(request.toString())
        }

        // Kind-1059 Gift Wraps use their own subscription ID so an auth-required
        // response cannot close the ordinary read subscription (including NIP-04).
        if (includeNip17) sendNip17Subscription(webSocket, relayUrl)
    }

    private fun sendNip17Subscription(webSocket: WebSocket, relayUrl: String) {
        if (!config.directMessages || !config.dmRelays.contains(relayUrl)) return
        val sinceDm = (System.currentTimeMillis() / 1000L - 2L * 24L * 60L * 60L).coerceAtLeast(0L)
        val request = JSONArray()
            .put("REQ")
            .put(SUBSCRIPTION_ID_NIP17)
            .put(JSONObject().put("kinds", JSONArray().put(1059))
                .put("#p", JSONArray().put(config.userPubkey))
                .put("since", sinceDm))
        webSocket.send(request.toString())
    }

    private fun handleRelayMessage(relayUrl: String, raw: String) {
        try {
            val frame = JSONArray(raw)
            when (frame.optString(0)) {
                "AUTH" -> {
                    val challenge = frame.optString(1)
                    if (challenge.isNotBlank()) requestRelayAuthentication(relayUrl, challenge)
                    return
                }
                "CLOSED" -> {
                    if (frame.length() >= 3) {
                        val subscriptionId = frame.optString(1)
                        val reason = frame.optString(2)
                        handler.post {
                            val authState = relayAuthStates[relayUrl] ?: return@post
                            when (authState.onSubscriptionClosed(
                                subscriptionId,
                                setOf(SUBSCRIPTION_ID, SUBSCRIPTION_ID_NIP17),
                                reason
                            )) {
                                Nip42RelayAuthState.SubscriptionAction.WAIT_FOR_AUTH -> {
                                    Log.i(TAG, "Relay requires NIP-42 authentication before reopening notification subscription")
                                }
                                Nip42RelayAuthState.SubscriptionAction.RESUBSCRIBE -> {
                                    Log.i(TAG, "Relay rejected REQ after authentication OK; reopening subscription $subscriptionId")
                                    retryNotificationSubscriptions(relayUrl, listOf(subscriptionId))
                                }
                                null -> Unit
                            }
                        }
                    }
                    return
                }
                "EOSE" -> {
                    if (frame.length() >= 3) {
                        val subscriptionId = frame.optString(1)
                        val hints = frame.optJSONArray(2)
                        val authHint = hints != null && (0 until hints.length())
                            .any { index -> hints.optString(index) == "auth" }
                        if (authHint) {
                            handler.post {
                                val authState = relayAuthStates[relayUrl] ?: return@post
                                when (authState.onEoseAuthHint(
                                    subscriptionId,
                                    setOf(SUBSCRIPTION_ID, SUBSCRIPTION_ID_NIP17)
                                )) {
                                    Nip42RelayAuthState.SubscriptionAction.WAIT_FOR_AUTH -> {
                                        Log.i(TAG, "Relay indicates additional stored results are available after NIP-42 authentication")
                                    }
                                    Nip42RelayAuthState.SubscriptionAction.RESUBSCRIBE -> {
                                        Log.i(TAG, "Authenticated relay reports more results; reopening subscription $subscriptionId")
                                        retryNotificationSubscriptions(relayUrl, listOf(subscriptionId))
                                    }
                                    null -> Unit
                                }
                            }
                        }
                    }
                    return
                }
                "OK" -> {
                    if (frame.length() >= 4) {
                        val eventId = frame.optString(1)
                        val accepted = frame.optBoolean(2, false)
                        handler.post {
                            val authState = relayAuthStates[relayUrl] ?: return@post
                            when (authState.onAuthOk(eventId, accepted)) {
                                Nip42RelayAuthState.AuthResult.ACCEPTED_AND_RETRY_SUBSCRIPTION -> {
                                    Log.i(TAG, "NIP-42 authentication accepted; reopening notification subscription")
                                    retryNotificationSubscriptions(relayUrl, authState.takePendingSubscriptionRetries())
                                }
                                Nip42RelayAuthState.AuthResult.ACCEPTED -> {
                                    Log.i(TAG, "NIP-42 authentication accepted by relay")
                                }
                                Nip42RelayAuthState.AuthResult.REJECTED -> {
                                    Log.w(TAG, "NIP-42 authentication rejected by relay")
                                }
                                null -> Unit
                            }
                        }
                    }
                    return
                }
                "EVENT" -> Unit
                else -> return
            }
            if (frame.length() < 3) return
            val event = frame.optJSONObject(2) ?: return
            // Direct relay sockets bypass RelayPool, so verify the event ID and
            // Schnorr signature here before trusting any tag or notifying.
            val verifiedEvent = runCatching { NostrEvent.fromJson(event.toString()) }.getOrNull()
                ?: return
            if (!verifiedEvent.verifySignature()) return
            val eventId = verifiedEvent.id
            val author = verifiedEvent.pubkey
            val kind = verifiedEvent.kind
            val timestamp = verifiedEvent.created_at
            if (eventId.isBlank() || author == config.userPubkey || !rememberEventId(eventId)) return
            val tags = event.optJSONArray("tags") ?: JSONArray()
            val pTagged = tags.anyTag("p", config.userPubkey)
            val groupId = tags.firstTagValue("h")

            val message = when (kind) {
                1, 1111 -> when {
                    !pTagged -> null
                    tags.hasReplyReference() && config.replies -> "Qualcuno ha risposto a un tuo messaggio."
                    tags.hasReplyReference() -> null
                    config.mentions -> "Qualcuno ti ha menzionato."
                    else -> null
                }
                6 -> if (config.reposts && pTagged) "Qualcuno ha ripubblicato un tuo contenuto." else null
                7 -> {
                    val configuredGroupReaction = config.notifiedNip29Groups.any {
                        it.first == relayUrl && it.second == groupId
                    }
                    if (config.reactions && (pTagged || configuredGroupReaction)) {
                        "Qualcuno ha reagito a un tuo contenuto."
                    } else null
                }
                9735 -> if (config.zaps && pTagged) "Hai ricevuto uno zap." else null
                4, 1059 -> if (config.directMessages && pTagged) "Hai ricevuto un messaggio diretto." else null
                9 -> {
                    val configuredGroup = config.notifiedNip29Groups.any {
                        it.first == relayUrl && it.second == groupId
                    }
                    if (configuredGroup && groupId.isNotBlank()) "Nuovo messaggio in un gruppo NIP-29." else null
                }
                else -> null
            }
            if (message != null) postNotification(eventId, kind, message, timestamp)
        } catch (error: Exception) {
            Log.d(TAG, "Ignoring malformed notification relay frame", error)
        }
    }

    private fun requestRelayAuthentication(relayUrl: String, challenge: String) {
        handler.post {
            if (stopped) return@post
            val authState = relayAuthStates.getOrPut(relayUrl) { Nip42RelayAuthState() }
            if (!authState.onChallengeReceived(challenge)) return@post

            serviceScope.launch(Dispatchers.IO) {
                val signedEvent = runCatching { createBackgroundAuthEvent(relayUrl, challenge) }
                    .onFailure {
                        Log.w(TAG, "NIP-42 authentication could not be signed for relay", it)
                    }
                    .getOrNull()

                if (signedEvent == null) {
                    handler.post {
                        if (relayAuthStates[relayUrl] === authState) {
                            authState.onAuthSigningFailed(challenge)
                            Log.w(TAG, "NIP-42 authentication unavailable; background subscription remains closed")
                        }
                    }
                    return@launch
                }

                handler.post {
                    if (relayAuthStates[relayUrl] !== authState) return@post
                    val socket = sockets[relayUrl]
                    if (socket == null || !authState.onAuthEventSigned(challenge, signedEvent.id)) {
                        authState.onAuthSigningFailed(challenge)
                        return@post
                    }

                    // A subscription closed with auth-required is reopened only after
                    // the relay confirms this exact kind-22242 event through an OK frame.
                    val sent = socket.send(JSONArray().put("AUTH").put(signedEvent.toJson()).toString())
                    if (!sent) {
                        authState.onAuthEventSendFailed(challenge, signedEvent.id)
                        Log.w(TAG, "NIP-42 authentication event could not be sent to relay")
                    } else {
                        Log.d(TAG, "NIP-42 authentication event sent; waiting for relay OK")
                    }
                }
            }
        }
    }

    private fun retryNotificationSubscriptions(relayUrl: String, subscriptionIds: List<String>) {
        if (subscriptionIds.isEmpty()) return
        val socket = sockets[relayUrl] ?: return
        val groupIds = config.notifiedNip29Groups
            .filter { it.first == relayUrl }
            .map { it.second }
            .distinct()
        if (SUBSCRIPTION_ID in subscriptionIds) {
            sendSubscriptions(socket, relayUrl, groupIds, includeNip17 = false)
        }
        if (SUBSCRIPTION_ID_NIP17 in subscriptionIds) {
            sendNip17Subscription(socket, relayUrl)
        }
    }

    private suspend fun createBackgroundAuthEvent(
        relayUrl: String,
        challenge: String
    ): NostrEvent? {
        val keyRepository = KeyRepository(applicationContext)
        if (keyRepository.getPubkeyHex() != config.userPubkey) return null
        val tags = listOf(
            listOf("relay", relayUrl),
            listOf("challenge", challenge)
        )
        val now = System.currentTimeMillis() / 1000L
        return when (keyRepository.getSigningMode()) {
            SigningMode.LOCAL -> {
                val keypair = keyRepository.getKeypair() ?: return null
                try {
                    if (keypair.pubkey.toHex() != config.userPubkey) return null
                    NostrEvent.create(
                        privkey = keypair.privkey,
                        pubkey = keypair.pubkey,
                        kind = 22242,
                        content = "",
                        tags = tags,
                        createdAt = now
                    )
                } finally {
                    keypair.wipe()
                }
            }
            SigningMode.REMOTE -> {
                val signerPackage = keyRepository.getSignerPackage() ?: return null
                val unsigned = NostrEvent.createUnsigned(
                    pubkeyHex = config.userPubkey,
                    kind = 22242,
                    content = "",
                    tags = tags,
                    createdAt = now
                )
                signWithRemoteContentResolver(signerPackage, unsigned)
            }
            SigningMode.READ_ONLY -> null
        }
    }

    /**
     * NIP-55 silent signing only. The intent fallback is intentionally excluded:
     * background notification delivery must never open a signer UI unexpectedly.
     */
    private suspend fun signWithRemoteContentResolver(
        signerPackage: String,
        unsigned: NostrEvent
    ): NostrEvent? = withContext(Dispatchers.IO) {
        val uri = Uri.parse("content://$signerPackage.SIGN_EVENT")
        val npub = Nip19.npubEncode(unsigned.pubkey.hexToByteArray())
        val cursor = contentResolver.query(
            uri,
            arrayOf(unsigned.toJson(), "", npub),
            null,
            null,
            null
        ) ?: return@withContext null

        cursor.use {
            if (!it.moveToFirst()) return@withContext null
            if (it.getColumnIndex("rejected") >= 0) return@withContext null
            val eventColumn = it.getColumnIndex("event")
            if (eventColumn >= 0) {
                val signedJson = it.getString(eventColumn)
                if (!signedJson.isNullOrBlank()) {
                    return@withContext validateRemoteSignedEvent(
                        unsigned,
                        NostrEvent.fromJson(signedJson)
                    )
                }
            }
            val signatureColumn = it.getColumnIndex("signature")
                .takeIf { index -> index >= 0 }
                ?: it.getColumnIndex("result").takeIf { index -> index >= 0 }
                ?: return@withContext null
            val signature = it.getString(signatureColumn)
                ?.takeIf { value -> value.isNotBlank() }
                ?: return@withContext null
            validateRemoteSignedEvent(unsigned, unsigned.withSignature(signature))
        }
    }

    @Synchronized
    private fun rememberEventId(eventId: String): Boolean {
        val prefs = getSharedPreferences(DEDUP_PREFS + "_" + config.userPubkey, MODE_PRIVATE)
        val saved = prefs.getStringSet(DEDUP_IDS, emptySet()).orEmpty()
        if (eventId in saved) return false
        val next = LinkedHashSet(saved)
        next.add(eventId)
        while (next.size > MAX_DEDUP_IDS) next.remove(next.first())
        prefs.edit().putStringSet(DEDUP_IDS, next).apply()
        return true
    }

    private fun postNotification(eventId: String, kind: Int, message: String, timestamp: Long) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val pendingIntent = PendingIntent.getActivity(
            this, eventId.hashCode(),
            Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = when (kind) {
            6 -> "Postilla · Repost"
            7 -> "Postilla · Reazione"
            9735 -> "Postilla · Zap"
            4, 1059 -> "Postilla · Messaggio diretto"
            9 -> "Postilla · Gruppo NIP-29"
            else -> "Postilla · Attività"
        }
        val notification = NotificationCompat.Builder(this, MESSAGE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setShowWhen(timestamp > 0L)
            .setWhen(timestamp * 1000L)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        manager.notify(eventId.hashCode(), notification)
    }

    private fun buildServiceNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this, 1,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, SERVICE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(getString(R.string.notification_service_active))
            .setContentText(getString(R.string.notification_service_active_description))
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(
            SERVICE_CHANNEL_ID, getString(R.string.notification_service_channel),
            NotificationManager.IMPORTANCE_LOW
        ).apply { description = getString(R.string.notification_service_channel_description) })
        manager.createNotificationChannel(NotificationChannel(
            MESSAGE_CHANNEL_ID, getString(R.string.notification_messages_channel),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = getString(R.string.notification_messages_channel_description) })
    }

    private fun JSONArray.anyTag(name: String, value: String): Boolean {
        for (index in 0 until length()) {
            val tag = optJSONArray(index) ?: continue
            if (tag.optString(0) == name && tag.optString(1) == value) return true
        }
        return false
    }

    private fun JSONArray.firstTagValue(name: String): String {
        for (index in 0 until length()) {
            val tag = optJSONArray(index) ?: continue
            if (tag.optString(0) == name) return tag.optString(1)
        }
        return ""
    }

    private fun JSONArray.hasReplyReference(): Boolean {
        for (index in 0 until length()) {
            val tag = optJSONArray(index) ?: continue
            if (tag.optString(0) == "e" || tag.optString(0) == "q") return true
        }
        return false
    }

    companion object {
        private const val TAG = "PostillaNotifService"
        private const val SERVICE_NOTIFICATION_ID = 7001
        private const val SERVICE_CHANNEL_ID = "postilla_background_service"
        private const val MESSAGE_CHANNEL_ID = "postilla_background_messages"
        private const val SUBSCRIPTION_ID = "postilla_background"
        private const val SUBSCRIPTION_ID_NIP17 = "postilla_background_nip17"
        private const val DEDUP_PREFS = "postilla_notification_dedup"
        private const val DEDUP_IDS = "seen_event_ids"
        private const val MAX_DEDUP_IDS = 1200
    }
}
