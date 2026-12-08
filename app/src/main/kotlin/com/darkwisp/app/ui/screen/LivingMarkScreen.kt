package com.darkwisp.app.ui.screen

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darkwisp.app.R
import com.darkwisp.app.nostr.Bolt11
import com.darkwisp.app.nostr.ClientMessage
import com.darkwisp.app.nostr.Filter
import com.darkwisp.app.nostr.Nip57
import com.darkwisp.app.nostr.NostrEvent
import com.darkwisp.app.relay.HttpClientFactory
import com.darkwisp.app.ui.component.ZapDialog
import com.darkwisp.app.viewmodel.FeedViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private const val LIVING_MARK_CREATOR_PUBKEY = "f4db5270bd991b17bea1e6d035f45dee392919c29474bbac10342d223c74e0d0"
private const val LIVING_MARK_TAG = "postilla_living_mark"
private const val LIVING_MARK_ID_TAG = "postilla_living_mark_id"
private const val LIVING_MARK_VERSION = "v1"
private const val LIVING_MARK_PREFS = "postilla_living_mark_cache"
private const val LIVING_MARK_CACHE_KEY = "verified_receipts"
private const val MAX_CACHED_LIVING_MARK_RECEIPTS = 1000

private data class LivingMark(
    val receipt: NostrEvent,
    val requestId: String?
) {
    val receiptId: String get() = receipt.id
    val createdAt: Long get() = receipt.created_at
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LivingMarkScreen(
    feedViewModel: FeedViewModel,
    onBack: () -> Unit,
    onGoToWallet: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val marks = remember { mutableStateListOf<LivingMark>() }
    val latestMarkAnimation = remember { Animatable(1f) }

    var recipientPubkey by remember { mutableStateOf<String?>(null) }
    var recipientLud16 by remember { mutableStateOf<String?>(null) }
    var recipientProfile by remember { mutableStateOf<com.darkwisp.app.nostr.ProfileData?>(null) }
    var receiptSigningPubkey by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var profileErrorRes by remember { mutableStateOf<Int?>(null) }
    var showZapDialog by remember { mutableStateOf(false) }
    var statusRes by remember { mutableStateOf<Int?>(null) }
    var pendingRequestId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(marks.lastOrNull()?.receiptId) {
        if (marks.isNotEmpty()) {
            latestMarkAnimation.snapTo(0f)
            latestMarkAnimation.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing)
            )
        }
    }

    LaunchedEffect(Unit) {
        // Pin the creator's verified public identity; always read lud16 from fresh Nostr metadata.
        val resolvedPubkey = LIVING_MARK_CREATOR_PUBKEY
        recipientPubkey = resolvedPubkey
        feedViewModel.forceProfileFetch(resolvedPubkey)

        withTimeoutOrNull(8_000L) {
            feedViewModel.eventRepo.profileVersionFor(resolvedPubkey).first {
                !feedViewModel.eventRepo.getProfileData(resolvedPubkey)?.lud16.isNullOrBlank()
            }
        }

        val profile = feedViewModel.eventRepo.getProfileData(resolvedPubkey)
        if (profile == null) {
            profileErrorRes = R.string.living_mark_profile_unavailable
            isLoading = false
            return@LaunchedEffect
        }
        val lud16 = profile.lud16
        if (lud16.isNullOrBlank()) {
            profileErrorRes = R.string.living_mark_lightning_unavailable
            isLoading = false
            return@LaunchedEffect
        }

        recipientLud16 = lud16
        val payInfo = Nip57.resolveLud16(lud16, HttpClientFactory.getGeneralClient())
        val providerKey = payInfo?.nostrPubkey?.lowercase()
        if (payInfo == null || !payInfo.allowsNostr ||
            providerKey.isNullOrBlank() || !providerKey.matches(Regex("^[0-9a-f]{64}$"))
        ) {
            profileErrorRes = R.string.living_mark_lightning_unavailable
            isLoading = false
            return@LaunchedEffect
        }

        recipientProfile = profile
        receiptSigningPubkey = providerKey

        // Restore full signed receipts, not just cached IDs, and run the same
        // cryptographic checks used for live relay events before displaying them.
        val restored = loadLivingMarkReceipts(context)
            .mapNotNull { receipt ->
                withContext(Dispatchers.Default) {
                    verifyLivingMarkReceipt(receipt, resolvedPubkey, lud16, providerKey)
                }
            }
            .distinctBy { it.receiptId }
            .sortedBy { it.createdAt }
        marks.clear()
        marks.addAll(restored)
        isLoading = false
    }

    LaunchedEffect(recipientPubkey, recipientLud16, receiptSigningPubkey) {
        val targetPubkey = recipientPubkey ?: return@LaunchedEffect
        val expectedLud16 = recipientLud16 ?: return@LaunchedEffect
        val serverPubkey = receiptSigningPubkey ?: return@LaunchedEffect
        val subscriptionId = "living-mark-${UUID.randomUUID()}"

        val collector = launch {
            feedViewModel.relayPool.events.collect { event ->
                if (event.kind != 9735) return@collect
                val mark = withContext(Dispatchers.Default) {
                    verifyLivingMarkReceipt(event, targetPubkey, expectedLud16, serverPubkey)
                } ?: return@collect

                if (marks.none { it.receiptId == mark.receiptId }) {
                    marks.add(mark)
                    marks.sortBy { it.createdAt }
                    saveLivingMarkReceipts(context, marks.map { it.receipt })
                }
                if (mark.requestId != null && mark.requestId == pendingRequestId) {
                    statusRes = R.string.living_mark_verified
                }
            }
        }

        val request = ClientMessage.req(
            subscriptionId,
            Filter(
                kinds = listOf(9735),
                pTags = listOf(targetPubkey),
                limit = 1000
            )
        )
        feedViewModel.relayPool.sendToReadRelays(request)

        val ownReadRelays = feedViewModel.relayPool.getReadRelayUrls().toSet()
        val creatorReadRelays = feedViewModel.relayListRepo
            .getReadRelays(targetPubkey).orEmpty()
            .filterNot { it in ownReadRelays }
        creatorReadRelays.take(16).forEach { url ->
            feedViewModel.relayPool.sendToRelayOrEphemeral(url, request, skipBadCheck = true)
        }

        try {
            awaitCancellation()
        } finally {
            collector.cancel()
            feedViewModel.relayPool.closeOnAllRelays(subscriptionId)
        }
    }

    val wallet = feedViewModel.activeWalletProvider
    val walletConnected = wallet.hasConnection() && wallet.isConnected.value
    val canZap = !isLoading &&
        profileErrorRes == null &&
        !recipientPubkey.isNullOrBlank() &&
        !recipientProfile?.lud16.isNullOrBlank() &&
        !receiptSigningPubkey.isNullOrBlank()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.living_mark_title),
                        fontWeight = FontWeight.SemiBold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(2.dp))
            Text(
                stringResource(R.string.living_mark_tagline),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold
            )

            LivingMarkArtwork(marks = marks, latestMarkProgress = latestMarkAnimation.value)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    marks.size.toString(),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(R.string.living_mark_count_label),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Text(
                stringResource(R.string.living_mark_intro),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                stringResource(R.string.living_mark_explanation),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )

            if (isLoading) {
                CircularProgressIndicator()
                Text(
                    stringResource(R.string.living_mark_loading_profile),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            profileErrorRes?.let { errorRes ->
                Text(
                    stringResource(errorRes),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            statusRes?.let { messageRes ->
                Text(
                    stringResource(messageRes),
                    color = if (messageRes == R.string.living_mark_payment_failed) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Button(
                onClick = { showZapDialog = true },
                enabled = canZap,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Outlined.Bolt, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(R.string.living_mark_leave_mark),
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                stringResource(R.string.living_mark_anonymous_note),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                stringResource(R.string.living_mark_free_note),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                stringResource(R.string.living_mark_relay_notice),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }

    if (showZapDialog && canZap && recipientPubkey != null) {
        ZapDialog(
            isWalletConnected = walletConnected,
            onDismiss = { showZapDialog = false },
            onZap = { amountMsats, message, isAnonymous, _ ->
                val target = recipientPubkey
                if (target != null) {
                    val requestId = UUID.randomUUID().toString()
                    pendingRequestId = requestId
                    statusRes = R.string.living_mark_waiting_receipt
                    showZapDialog = false

                    feedViewModel.sendLivingMarkZap(
                        recipientPubkey = target,
                        amountMsats = amountMsats,
                        message = message,
                        isAnonymous = isAnonymous,
                        markRequestId = requestId
                    ) { error ->
                        // A relay receipt may arrive before the wallet callback. Never
                        // downgrade an already-verified mark to a pending/failure state.
                        if (pendingRequestId == requestId) {
                            val alreadyVerified = marks.any { it.requestId == requestId }
                            if (alreadyVerified) {
                                statusRes = R.string.living_mark_verified
                            } else if (error == null) {
                                statusRes = R.string.living_mark_waiting_receipt
                            } else if (error is CancellationException) {
                                statusRes = R.string.living_mark_payment_uncertain
                            } else {
                                statusRes = R.string.living_mark_payment_failed
                            }
                        }
                    }
                }
            },
            onGoToWallet = onGoToWallet,
            zapPrefsRepo = feedViewModel.zapPrefs,
            initialAnonymous = true,
            recipientPubkey = recipientPubkey,
            profileLookup = { feedViewModel.eventRepo.getProfileData(it) },
            recipientHasLud16 = !recipientProfile?.lud16.isNullOrBlank()
        )
    }
}

@Composable
private fun LivingMarkArtwork(marks: List<LivingMark>, latestMarkProgress: Float) {
    val charcoal = Color(0xFF292B2A)
    val ivory = Color(0xFFF5F0E6)
    val copper = Color(0xFFB8734F)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(292.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(charcoal)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(charcoal)
            repeat(34) { index ->
                val random = Random(index * 7919 + 31)
                val start = Offset(
                    random.nextFloat() * size.width,
                    random.nextFloat() * size.height
                )
                val end = Offset(
                    (start.x + random.nextFloat() * 110f - 55f).coerceIn(0f, size.width),
                    (start.y + random.nextFloat() * 110f - 55f).coerceIn(0f, size.height)
                )
                drawLine(
                    color = ivory.copy(alpha = 0.045f),
                    start = start,
                    end = end,
                    strokeWidth = 0.7f
                )
            }

            // Rendering is bounded for smoothness; the visible count remains complete.
            val visibleMarks = marks.takeLast(500)
            visibleMarks.forEachIndexed { index, mark ->
                val progress = if (index == visibleMarks.lastIndex) latestMarkProgress.coerceIn(0f, 1f) else 1f
                val random = Random(mark.receiptId.hashCode())
                val x = random.nextFloat() * size.width
                val y = random.nextFloat() * size.height
                val angle = random.nextFloat() * 6.28318f
                val length = 18f + random.nextFloat() * 72f
                val dx = cos(angle) * length
                val dy = sin(angle) * length
                val start = Offset(x, y)
                val control = Offset(
                    (x + dx * 0.55f + random.nextFloat() * 30f - 15f).coerceIn(0f, size.width),
                    (y + dy * 0.55f + random.nextFloat() * 30f - 15f).coerceIn(0f, size.height)
                )
                val end = Offset(
                    (x + dx).coerceIn(0f, size.width),
                    (y + dy).coerceIn(0f, size.height)
                )
                val path = Path().apply {
                    moveTo(start.x, start.y)
                    quadraticTo(control.x, control.y, end.x, end.y)
                }
                drawPath(
                    path = path,
                    color = copper.copy(alpha = 0.76f * progress),
                    style = Stroke(width = (1.5f + random.nextFloat() * 2.0f) * (0.65f + 0.35f * progress))
                )
                drawCircle(
                    color = ivory.copy(alpha = 0.72f * progress),
                    radius = (1.4f + random.nextFloat() * 1.8f) * (0.35f + 0.65f * progress),
                    center = end
                )
            }
        }
    }
}

private fun verifyLivingMarkReceipt(
    receipt: NostrEvent,
    recipientPubkey: String,
    recipientLud16: String,
    receiptSigningPubkey: String
): LivingMark? {
    if (receipt.kind != 9735 || !receipt.verifySignature()) return null
    if (!receipt.pubkey.equals(receiptSigningPubkey, ignoreCase = true)) return null

    val receiptRecipient = receipt.tags.firstOrNull {
        it.size >= 2 && it[0] == "p"
    }?.get(1) ?: return null
    if (!receiptRecipient.equals(recipientPubkey, ignoreCase = true)) return null

    val zapRequest = Nip57.getZapRequest(receipt) ?: return null
    if (zapRequest.kind != 9734 || !zapRequest.verifySignature()) return null
    if (zapRequest.tags.none {
            it.size >= 2 && it[0] == "p" &&
                it[1].equals(recipientPubkey, ignoreCase = true)
        }
    ) return null
    if (zapRequest.tags.none {
            it.size >= 2 && it[0] == LIVING_MARK_TAG && it[1] == LIVING_MARK_VERSION
        }
    ) return null
    val requestLud16 = zapRequest.tags.firstOrNull {
        it.size >= 2 && it[0] == "lnurl"
    }?.get(1) ?: return null
    if (!requestLud16.equals(recipientLud16, ignoreCase = true)) return null

    val invoice = receipt.tags.firstOrNull {
        it.size >= 2 && it[0] == "bolt11"
    }?.get(1) ?: return null
    val decoded = Bolt11.decode(invoice) ?: return null
    val paymentHash = decoded.paymentHash?.lowercase() ?: return null

    val preimage = receipt.tags.firstOrNull {
        it.size >= 2 && it[0] == "preimage"
    }?.get(1) ?: return null
    if (!preimage.matches(Regex("^[0-9a-fA-F]{64}$"))) return null

    val preimageBytes = runCatching {
        ByteArray(32) { index ->
            preimage.substring(index * 2, index * 2 + 2).toInt(16).toByte()
        }
    }.getOrNull() ?: return null
    val derivedHash = MessageDigest.getInstance("SHA-256")
        .digest(preimageBytes)
        .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    if (!derivedHash.equals(paymentHash, ignoreCase = true)) return null

    val invoiceAmountSats = decoded.amountSats ?: return null
    if (invoiceAmountSats <= 0L) return null

    val requestAmountMsats = zapRequest.tags.firstOrNull {
        it.size >= 2 && it[0] == "amount"
    }?.get(1)?.toLongOrNull()?.takeIf { it > 0L } ?: return null
    if (requestAmountMsats != invoiceAmountSats * 1000L) return null

    val requestId = zapRequest.tags.firstOrNull {
        it.size >= 2 && it[0] == LIVING_MARK_ID_TAG
    }?.get(1)?.takeIf { it.isNotBlank() }

    return LivingMark(
        receipt = receipt,
        requestId = requestId
    )
}

private fun loadLivingMarkReceipts(context: Context): List<NostrEvent> {
    val raw = context.getSharedPreferences(LIVING_MARK_PREFS, Context.MODE_PRIVATE)
        .getString(LIVING_MARK_CACHE_KEY, null) ?: return emptyList()
    return runCatching {
        val json = JSONArray(raw)
        (0 until json.length()).mapNotNull { index ->
            val serialized = json.optString(index).takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            runCatching { NostrEvent.fromJson(serialized) }.getOrNull()
        }
    }.getOrDefault(emptyList())
}

private fun saveLivingMarkReceipts(context: Context, receipts: List<NostrEvent>) {
    val json = JSONArray()
    receipts.distinctBy { it.id }
        .takeLast(MAX_CACHED_LIVING_MARK_RECEIPTS)
        .forEach { receipt -> json.put(receipt.toJson()) }

    context.getSharedPreferences(LIVING_MARK_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putString(LIVING_MARK_CACHE_KEY, json.toString())
        .apply()
}
