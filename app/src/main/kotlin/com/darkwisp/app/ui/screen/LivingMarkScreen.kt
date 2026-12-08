package com.darkwisp.app.ui.screen

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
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
    val artworkGraphicsLayer = rememberGraphicsLayer()
    val screenScope = rememberCoroutineScope()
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

    val saveArtworkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { destination ->
        if (destination != null) {
            screenScope.launch {
                val saved = runCatching {
                    val bitmap = artworkGraphicsLayer.toImageBitmap().asAndroidBitmap()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(destination)?.use { output ->
                            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
                        } ?: error("Could not open the selected destination")
                    }
                }.isSuccess
                statusRes = if (saved) {
                    R.string.living_mark_artwork_saved
                } else {
                    R.string.living_mark_artwork_save_failed
                }
            }
        }
    }

    LaunchedEffect(marks.lastOrNull()?.receiptId) {
        if (marks.isNotEmpty()) {
            latestMarkAnimation.snapTo(0f)
            latestMarkAnimation.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 1100, easing = FastOutSlowInEasing)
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

            LivingMarkArtwork(
                marks = marks,
                latestMarkProgress = latestMarkAnimation.value,
                graphicsLayer = artworkGraphicsLayer
            )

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

            OutlinedButton(
                onClick = { saveArtworkLauncher.launch("The-Living-Mark.png") },
                enabled = marks.isNotEmpty(),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(
                    stringResource(R.string.living_mark_save_artwork),
                    fontWeight = FontWeight.SemiBold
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
                    color = if (messageRes == R.string.living_mark_payment_failed ||
                        messageRes == R.string.living_mark_artwork_save_failed) {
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
private fun LivingMarkArtwork(
    marks: List<LivingMark>,
    latestMarkProgress: Float,
    graphicsLayer: GraphicsLayer
) {
    val charcoal = Color(0xFF292B2A)
    val ivory = Color(0xFFF5F0E6)
    val palette = listOf(
        Color(0xFFF08331),
        Color(0xFFB8734F),
        ivory,
        Color(0xFFD8B363)
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(340.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(charcoal)
    ) {
        Canvas(
            Modifier
                .fillMaxSize()
                .drawWithContent {
                    graphicsLayer.record {
                        this@drawWithContent.drawContent()
                    }
                    drawLayer(graphicsLayer)
                }
        ) {
            drawRect(charcoal)

            // A restrained, canvas-like ground texture behind the painted contributions.
            repeat(48) { index ->
                val random = Random(index * 7919 + 31)
                val start = Offset(
                    random.nextFloat() * size.width,
                    random.nextFloat() * size.height
                )
                val end = Offset(
                    (start.x + random.nextFloat() * 150f - 75f).coerceIn(0f, size.width),
                    (start.y + random.nextFloat() * 150f - 75f).coerceIn(0f, size.height)
                )
                drawLine(
                    color = ivory.copy(alpha = 0.055f),
                    start = start,
                    end = end,
                    strokeWidth = 1.1f
                )
            }

            // Keep rendering bounded while retaining the complete verified contribution count.
            val visibleMarks = marks.takeLast(500)
            visibleMarks.forEachIndexed { index, mark ->
                val progress = if (index == visibleMarks.lastIndex) {
                    latestMarkProgress.coerceIn(0f, 1f)
                } else {
                    1f
                }
                if (progress <= 0f) return@forEachIndexed
                val random = Random(mark.receiptId.hashCode())
                val start = Offset(
                    size.width * (0.10f + random.nextFloat() * 0.80f),
                    size.height * (0.10f + random.nextFloat() * 0.80f)
                )
                val angle = random.nextFloat() * 6.28318f
                val length = size.width * (0.12f + random.nextFloat() * 0.15f)
                val dx = cos(angle) * length
                val dy = sin(angle) * length
                val control = Offset(
                    (start.x + dx * 0.45f + random.nextFloat() * 100f - 50f)
                        .coerceIn(0f, size.width),
                    (start.y + dy * 0.45f + random.nextFloat() * 100f - 50f)
                        .coerceIn(0f, size.height)
                )
                val end = Offset(
                    (start.x + dx).coerceIn(0f, size.width),
                    (start.y + dy).coerceIn(0f, size.height)
                )

                // Reveal the new stroke progressively, instead of simply fading in a thin line.
                val t = progress
                val inverseT = 1f - t
                val controlAtProgress = Offset(
                    start.x + (control.x - start.x) * t,
                    start.y + (control.y - start.y) * t
                )
                val endAtProgress = Offset(
                    inverseT * inverseT * start.x +
                        2f * inverseT * t * control.x +
                        t * t * end.x,
                    inverseT * inverseT * start.y +
                        2f * inverseT * t * control.y +
                        t * t * end.y
                )
                val path = Path().apply {
                    moveTo(start.x, start.y)
                    quadraticTo(
                        controlAtProgress.x,
                        controlAtProgress.y,
                        endAtProgress.x,
                        endAtProgress.y
                    )
                }

                val pigment = palette[random.nextInt(palette.size)]
                val highlight = if (pigment == ivory) Color.White else ivory
                val thickness = size.minDimension * (0.027f + random.nextFloat() * 0.020f)
                val gradientEnd = if (t < 0.015f) {
                    Offset(start.x + 1f, start.y + 1f)
                } else {
                    endAtProgress
                }

                // Soft underpainting gives each contribution weight and depth.
                drawPath(
                    path = path,
                    color = Color(0xFF120E0B).copy(alpha = 0.58f * t),
                    style = Stroke(
                        width = thickness * 1.55f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
                drawPath(
                    path = path,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            pigment.copy(alpha = 0.88f * t),
                            pigment.copy(alpha = 0.98f * t),
                            highlight.copy(alpha = 0.88f * t)
                        ),
                        start = start,
                        end = gradientEnd
                    ),
                    style = Stroke(
                        width = thickness,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )

                // A bright, uneven ridge makes the stroke read like real loaded bristles.
                drawPath(
                    path = path,
                    color = highlight.copy(alpha = 0.52f * t),
                    style = Stroke(
                        width = thickness * 0.16f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )

                val normalX = -sin(angle)
                val normalY = cos(angle)
                repeat(4) {
                    val offset = (random.nextFloat() - 0.5f) * thickness * 0.74f
                    val bristlePath = Path().apply {
                        moveTo(
                            start.x + normalX * offset,
                            start.y + normalY * offset
                        )
                        quadraticTo(
                            controlAtProgress.x + normalX * offset,
                            controlAtProgress.y + normalY * offset,
                            endAtProgress.x + normalX * offset,
                            endAtProgress.y + normalY * offset
                        )
                    }
                    drawPath(
                        path = bristlePath,
                        color = (if (random.nextBoolean()) highlight else pigment)
                            .copy(alpha = (0.25f + random.nextFloat() * 0.30f) * t),
                        style = Stroke(
                            width = (thickness * (0.035f + random.nextFloat() * 0.045f))
                                .coerceAtLeast(1.2f),
                            cap = StrokeCap.Round
                        )
                    )
                }

                // A few small flecks break the edge like paint lifted from a brush.
                repeat(6) {
                    val spotT = random.nextFloat() * t
                    val inverseSpot = 1f - spotT
                    val spot = Offset(
                        inverseSpot * inverseSpot * start.x +
                            2f * inverseSpot * spotT * control.x +
                            spotT * spotT * end.x,
                        inverseSpot * inverseSpot * start.y +
                            2f * inverseSpot * spotT * control.y +
                            spotT * spotT * end.y
                    )
                    drawCircle(
                        color = pigment.copy(alpha = 0.52f * t),
                        radius = thickness * (0.045f + random.nextFloat() * 0.075f),
                        center = spot
                    )
                }

                drawCircle(
                    color = highlight.copy(alpha = 0.72f * t),
                    radius = thickness * 0.10f,
                    center = endAtProgress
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
