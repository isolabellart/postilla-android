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
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.geometry.Size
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
import com.darkwisp.app.ui.component.HapticHelper
import com.darkwisp.app.ui.component.ZapDialog
import com.darkwisp.app.ui.component.ZapSoundFeedback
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
private const val ARCHIVE = "living_mark_proofs_v2"

private data class LivingMark(
    val receipt: NostrEvent,
    val requestId: String?,
    val paymentHash: String,
    val address: String
) {
    val month = java.time.Instant.ofEpochSecond(receipt.created_at)
        .atOffset(java.time.ZoneOffset.UTC).let { java.time.YearMonth.from(it).toString() }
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
    var isZapInProgress by remember { mutableStateOf(false) }
    var statusRes by remember { mutableStateOf<Int?>(null) }
    var pendingRequestId by remember { mutableStateOf<String?>(null) }
    var animatedMarkId by remember { mutableStateOf<String?>(null) }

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

    LaunchedEffect(animatedMarkId) {
        if (animatedMarkId != null) {
            latestMarkAnimation.snapTo(0f)
            latestMarkAnimation.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 1900, easing = FastOutSlowInEasing)
            )
            animatedMarkId = null
        }
    }

    LaunchedEffect(Unit) {
        // Pin the creator's verified public identity; always read lud16 from fresh Nostr metadata.
        val resolvedPubkey = LIVING_MARK_CREATOR_PUBKEY
        recipientPubkey = resolvedPubkey
        marks.addAll(withContext(Dispatchers.IO) { readArchive(context) })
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

        val restored = withContext(Dispatchers.IO) {
            loadLivingMarkReceipts(context).mapNotNull { receipt ->
                verifyLivingMarkReceipt(receipt, resolvedPubkey, lud16, providerKey)
            }.distinctBy { it.paymentHash }.also { saveProofs(context, it) }
        }
        val union = (marks + restored).distinctBy { it.paymentHash }.sortedBy { it.createdAt }
        marks.clear()
        marks.addAll(union)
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

                val isNewReceipt = marks.none { it.paymentHash == mark.paymentHash }
                if (isNewReceipt) {
                    marks.add(mark)
                    marks.sortBy { it.createdAt }
                    withContext(Dispatchers.IO) { saveProofs(context, listOf(mark)) }
                    animatedMarkId = mark.receiptId
                }
                if (isNewReceipt && mark.requestId != null && mark.requestId == pendingRequestId) {
                    statusRes = R.string.living_mark_verified
                    isZapInProgress = false
                    if (isNewReceipt) {
                        HapticHelper.zapBuzz()
                        ZapSoundFeedback.play(context)
                    }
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

    var selectedMonth by remember { mutableStateOf<String?>(null) }
    val months = marks.map { it.month }.distinct().sortedDescending()
    val shown = if (selectedMonth == null) marks.toList() else marks.filter { it.month == selectedMonth }
    val sheets = ((shown.size + 499) / 500).coerceAtLeast(1)
    var pageBack by remember(selectedMonth) { mutableStateOf(0) }
    val sheet = (sheets - 1 - pageBack).coerceIn(0, sheets - 1)
    val canvasMarks = shown.drop(sheet * 500).take(500)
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

            if (months.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = {
                        val index = months.indexOf(selectedMonth.orEmpty())
                        selectedMonth = months.getOrNull(index + 1)
                    }) { Text(selectedMonth ?: stringResource(R.string.secure_month)) }
                    if (sheets > 1) {
                        OutlinedButton(onClick = { pageBack = (pageBack + 1) % sheets }) {
                            Text("${sheet + 1} / $sheets")
                        }
                    }
                }
            }
            LivingMarkArtwork(
                marks = canvasMarks,
                latestMarkProgress = latestMarkAnimation.value,
                animatedMarkId = animatedMarkId,
                graphicsLayer = artworkGraphicsLayer
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    shown.size.toString(),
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
                onClick = { saveArtworkLauncher.launch("The-Living-Mark-" + (selectedMonth ?: "All") + "-" + (sheet + 1) + ".png") },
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
                enabled = canZap && !isZapInProgress,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (isZapInProgress) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.width(16.dp).height(16.dp),
                                strokeWidth = 2.dp,
                                color = com.darkwisp.app.ui.theme.PostillaPalette.Orange,
                                trackColor = com.darkwisp.app.ui.theme.PostillaPalette.Orange.copy(alpha = 0.18f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.living_mark_processing),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                            color = com.darkwisp.app.ui.theme.PostillaPalette.Orange,
                            trackColor = Color(0xFF6B5144).copy(alpha = 0.72f)
                        )
                    }
                } else {
                    Icon(Icons.Outlined.Bolt, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.living_mark_leave_mark),
                        fontWeight = FontWeight.Bold
                    )
                }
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
                    selectedMonth = null
                    pageBack = 0
                    pendingRequestId = requestId
                    isZapInProgress = true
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
                                isZapInProgress = false
                                statusRes = R.string.living_mark_payment_uncertain
                            } else {
                                isZapInProgress = false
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
    animatedMarkId: String?,
    graphicsLayer: GraphicsLayer
) {
    val charcoal = Color(0xFF292B2A)
    val canvasTone = Color(0xFFE8E2D7)
    val ivory = Color(0xFFF5F0E6)
    val orange = Color(0xFFF08331)
    val copper = Color(0xFFB8734F)
    val gold = Color(0xFFD8B363)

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
            drawRect(canvasTone)

            // A very quiet canvas grain; the coloured marks remain the only artwork.
            repeat(30) { index ->
                val grain = Random(index * 7919 + 31)
                val start = Offset(
                    grain.nextFloat() * size.width,
                    grain.nextFloat() * size.height
                )
                val end = Offset(
                    (start.x + grain.nextFloat() * 90f - 45f).coerceIn(0f, size.width),
                    (start.y + grain.nextFloat() * 90f - 45f).coerceIn(0f, size.height)
                )
                drawLine(
                    color = charcoal.copy(alpha = 0.075f),
                    start = start,
                    end = end,
                    strokeWidth = 0.8f
                )
            }

            // Rendering stays bounded for older devices; the full verified count is retained.
            val visibleMarks = marks
            val vortex = Offset(size.width * 0.53f, size.height * 0.51f)
            val minSide = size.minDimension

            visibleMarks.forEachIndexed { visibleIndex, mark ->
                // A mark is deterministic from its own receipt ID; later-arriving history
                // must never move or recolour an existing contribution.
                val random = Random(mark.receiptId.hashCode())
                val progress = if (mark.receiptId == animatedMarkId) {
                    latestMarkProgress.coerceIn(0f, 1f)
                } else {
                    1f
                }
                if (progress <= 0.015f) return@forEachIndexed

                // Each gesture follows a loose vortex/diagonal flow, with enough variation
                // to avoid a repetitive ring or a field of unrelated straight strokes.
                val start = Offset(
                    size.width * (0.025f + random.nextFloat() * 0.95f),
                    size.height * (0.035f + random.nextFloat() * 0.93f)
                )
                val offsetX = start.x - vortex.x
                val offsetY = start.y - vortex.y
                val distance = kotlin.math.sqrt(offsetX * offsetX + offsetY * offsetY)
                    .coerceAtLeast(1f)
                val swirlX = -offsetY / distance
                val swirlY = offsetX / distance
                val flowX = swirlX * 0.74f + 0.62f * 0.26f
                val flowY = swirlY * 0.74f + 0.24f * 0.26f
                val flowLength = kotlin.math.sqrt(flowX * flowX + flowY * flowY)
                    .coerceAtLeast(0.001f)
                val baseX = flowX / flowLength
                val baseY = flowY / flowLength
                val jitter = (random.nextFloat() - 0.5f) * 1.18f
                var directionX = baseX * cos(jitter) - baseY * sin(jitter)
                var directionY = baseX * sin(jitter) + baseY * cos(jitter)
                if (random.nextFloat() < 0.17f) {
                    directionX = -directionX
                    directionY = -directionY
                }
                val normalX = -directionY
                val normalY = directionX

                val length = minSide * (0.50f + random.nextFloat() * 0.42f)
                val bend = length * (0.20f + random.nextFloat() * 0.36f) *
                    if (random.nextBoolean()) 1f else -1f
                val secondBend = bend * if (random.nextFloat() < 0.28f) {
                    -(0.12f + random.nextFloat() * 0.34f)
                } else {
                    0.12f + random.nextFloat() * 0.58f
                }
                val control1 = Offset(
                    start.x + directionX * length * 0.25f + normalX * bend,
                    start.y + directionY * length * 0.25f + normalY * bend
                )
                val control2 = Offset(
                    start.x + directionX * length * 0.72f + normalX * secondBend,
                    start.y + directionY * length * 0.72f + normalY * secondBend
                )
                val end = Offset(
                    start.x + directionX * length + normalX * bend * 0.12f,
                    start.y + directionY * length + normalY * bend * 0.12f
                )

                // Orange and ivory lead; copper and gold act as occasional counterpoints.
                val pigment = when (random.nextInt(100)) {
                    in 0..43 -> orange
                    in 44..66 -> charcoal
                    in 67..88 -> ivory
                    in 89..95 -> copper
                    else -> gold
                }
                val highlight = when (pigment) {
                    charcoal -> Color(0xFF514B45)
                    ivory -> Color.White
                    else -> Color(0xFFFFE4C4)
                }

                // One zap lays down a broad, pressure-varied gesture, not a thin path.
                val strokeWidth = minSide * (0.060f + random.nextFloat() * 0.040f)
                val sampleCount = 38
                val leftEdge = ArrayList<Offset>(sampleCount + 1)
                val rightEdge = ArrayList<Offset>(sampleCount + 1)
                val centres = ArrayList<Offset>(sampleCount + 1)
                val normals = ArrayList<Offset>(sampleCount + 1)
                val halfWidths = ArrayList<Float>(sampleCount + 1)
                val phase = random.nextFloat() * 6.28318f

                for (sample in 0..sampleCount) {
                    val localT = sample.toFloat() / sampleCount
                    val curveT = progress * localT
                    val inverseT = 1f - curveT
                    val point = Offset(
                        inverseT * inverseT * inverseT * start.x +
                            3f * inverseT * inverseT * curveT * control1.x +
                            3f * inverseT * curveT * curveT * control2.x +
                            curveT * curveT * curveT * end.x,
                        inverseT * inverseT * inverseT * start.y +
                            3f * inverseT * inverseT * curveT * control1.y +
                            3f * inverseT * curveT * curveT * control2.y +
                            curveT * curveT * curveT * end.y
                    )
                    val tangent = Offset(
                        3f * inverseT * inverseT * (control1.x - start.x) +
                            6f * inverseT * curveT * (control2.x - control1.x) +
                            3f * curveT * curveT * (end.x - control2.x),
                        3f * inverseT * inverseT * (control1.y - start.y) +
                            6f * inverseT * curveT * (control2.y - control1.y) +
                            3f * curveT * curveT * (end.y - control2.y)
                    )
                    val tangentLength = kotlin.math.sqrt(
                        tangent.x * tangent.x + tangent.y * tangent.y
                    ).coerceAtLeast(0.001f)
                    val normal = Offset(
                        -tangent.y / tangentLength,
                        tangent.x / tangentLength
                    )

                    // A loaded belly, quick entry, and longer frayed release at the tail.
                    val leading = smoothBrushEdge(localT / 0.085f)
                    val trailing = smoothBrushEdge((1f - localT) / 0.23f)
                    val body = 0.78f + 0.22f * kotlin.math.sqrt(
                        sin(kotlin.math.PI.toFloat() * localT).coerceAtLeast(0f)
                    )
                    val surfaceVariation =
                        1f +
                            0.065f * sin(localT * 31f + phase) +
                            0.035f * sin(localT * 79f + phase * 1.7f) +
                            (random.nextFloat() - 0.5f) * 0.035f
                    val halfWidth = strokeWidth * 0.5f *
                        minOf(leading, trailing) * body * surfaceVariation
                    val edgeRoughness = strokeWidth * (
                        0.025f * sin(localT * 59f + phase * 1.3f) +
                            0.012f * sin(localT * 127f + phase * 0.7f) +
                            (random.nextFloat() - 0.5f) * 0.018f
                        )

                    centres.add(point)
                    normals.add(normal)
                    halfWidths.add(halfWidth)
                    leftEdge.add(
                        point + normal * (halfWidth + edgeRoughness)
                    )
                    rightEdge.add(
                        point - normal * (halfWidth - edgeRoughness)
                    )
                }

                val bodyPath = Path().apply {
                    moveTo(leftEdge.first().x, leftEdge.first().y)
                    for (sample in 1..sampleCount) {
                        lineTo(leftEdge[sample].x, leftEdge[sample].y)
                    }
                    for (sample in sampleCount downTo 0) {
                        lineTo(rightEdge[sample].x, rightEdge[sample].y)
                    }
                    close()
                }
                val shadowOffset = Offset(minSide * 0.004f, minSide * 0.006f)
                val shadowPath = Path().apply {
                    moveTo(
                        leftEdge.first().x + shadowOffset.x,
                        leftEdge.first().y + shadowOffset.y
                    )
                    for (sample in 1..sampleCount) {
                        lineTo(
                            leftEdge[sample].x + shadowOffset.x,
                            leftEdge[sample].y + shadowOffset.y
                        )
                    }
                    for (sample in sampleCount downTo 0) {
                        lineTo(
                            rightEdge[sample].x + shadowOffset.x,
                            rightEdge[sample].y + shadowOffset.y
                        )
                    }
                    close()
                }

                val endForGradient = centres.last()
                val gradientEnd = if (
                    (endForGradient - start).let { it.x * it.x + it.y * it.y } < 1f
                ) {
                    Offset(start.x + 1f, start.y + 1f)
                } else {
                    endForGradient
                }

                drawPath(
                    path = shadowPath,
                    color = Color(0xFF100C09).copy(alpha = 0.12f)
                )
                drawPath(
                    path = bodyPath,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            pigment.copy(alpha = 0.88f),
                            pigment,
                            highlight.copy(alpha = 0.84f),
                            pigment.copy(alpha = 0.94f)
                        ),
                        start = start,
                        end = gradientEnd
                    )
                )

                // A broad, translucent pigment ridge gives the stroke a wet, layered centre.
                val glazePath = Path()
                for (sample in 4..(sampleCount - 4)) {
                    val point = centres[sample] -
                        normals[sample] * (halfWidths[sample] * 0.22f)
                    if (sample == 4) glazePath.moveTo(point.x, point.y)
                    else glazePath.lineTo(point.x, point.y)
                }
                drawPath(
                    path = glazePath,
                    color = highlight.copy(alpha = 0.15f),
                    style = Stroke(
                        width = strokeWidth * 0.12f,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )

                // Broken, low-contrast bristle grooves: a mix of light pigment and canvas showing through.
                repeat(3 + random.nextInt(4)) {
                    val across = (random.nextFloat() - 0.5f) * 1.12f
                    val groovePath = Path()
                    var segmentOpen = false
                    for (sample in 2..(sampleCount - 2)) {
                        if (random.nextFloat() < 0.13f) {
                            segmentOpen = false
                            continue
                        }
                        val point = centres[sample] +
                            normals[sample] * (halfWidths[sample] * across)
                        if (!segmentOpen) {
                            groovePath.moveTo(point.x, point.y)
                            segmentOpen = true
                        } else {
                            groovePath.lineTo(point.x, point.y)
                        }
                    }
                    val isLightGroove = random.nextFloat() < 0.68f
                    val grooveColor = if (isLightGroove) {
                        highlight.copy(alpha = 0.13f + random.nextFloat() * 0.12f)
                    } else {
                        Color(0xFF211811).copy(alpha = 0.10f + random.nextFloat() * 0.11f)
                    }
                    drawPath(
                        path = groovePath,
                        color = grooveColor,
                        style = Stroke(
                            width = minSide * (0.0014f + random.nextFloat() * 0.0021f),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                // Dry-brush fibres separate at the release edge, like paint running out on bristles.
                repeat(2 + random.nextInt(3)) {
                    val side = if (random.nextBoolean()) 1f else -1f
                    val from = 25 + random.nextInt(7)
                    val fibrePath = Path()
                    for (sample in from..sampleCount) {
                        val tailProgress = (sample - from).toFloat() /
                            (sampleCount - from).coerceAtLeast(1)
                        val spread = 1.03f + tailProgress * (0.30f + random.nextFloat() * 0.34f)
                        val point = centres[sample] +
                            normals[sample] * (
                                side * (
                                    halfWidths[sample] * spread +
                                        strokeWidth * 0.025f
                                    )
                                )
                        if (sample == from) fibrePath.moveTo(point.x, point.y)
                        else fibrePath.lineTo(point.x, point.y)
                    }
                    drawPath(
                        path = fibrePath,
                        color = highlight.copy(alpha = 0.20f + random.nextFloat() * 0.15f),
                        style = Stroke(
                            width = minSide * (0.0015f + random.nextFloat() * 0.0022f),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                // Splashes and lifted paint droplets echo the energetic texture of the teaser.
                repeat(8 + random.nextInt(11)) {
                    val sample = 2 + random.nextInt(sampleCount - 2)
                    val side = (random.nextFloat() - 0.5f) * 3.1f
                    val point = centres[sample] +
                        normals[sample] * (halfWidths[sample] * side) +
                        Offset(
                            (random.nextFloat() - 0.5f) * minSide * 0.075f,
                            (random.nextFloat() - 0.5f) * minSide * 0.075f
                        )
                    val radius = minSide * (0.0012f + random.nextFloat() * 0.0042f)
                    drawCircle(
                        color = pigment.copy(alpha = 0.34f + random.nextFloat() * 0.34f),
                        radius = radius,
                        center = point
                    )
                }
                repeat(1 + random.nextInt(3)) {
                    val sample = 4 + random.nextInt(sampleCount - 8)
                    val point = centres[sample] +
                        normals[sample] * (
                            halfWidths[sample] * (random.nextFloat() * 2f - 1f)
                        )
                    val radius = minSide * (0.004f + random.nextFloat() * 0.005f)
                    drawCircle(
                        color = pigment.copy(alpha = 0.55f + random.nextFloat() * 0.25f),
                        radius = radius,
                        center = point
                    )
                }

                // Pollock-like fling: long enamel threads break away from the main gesture.
                repeat(5 + random.nextInt(7)) {
                    val sample = 3 + random.nextInt(sampleCount - 7)
                    val origin = centres[sample] +
                        normals[sample] * (
                            (random.nextFloat() - 0.5f) * halfWidths[sample] * 1.8f
                        )
                    val angle = random.nextFloat() * 6.28318f
                    val direction = Offset(cos(angle), sin(angle))
                    val normal = Offset(-direction.y, direction.x)
                    val flingLength = minSide * (0.035f + random.nextFloat() * 0.19f)
                    val flingEnd = origin + direction * flingLength
                    val flingControl = origin + direction * flingLength * 0.48f +
                        normal * ((random.nextFloat() - 0.5f) * flingLength * 0.42f)
                    val thread = Path().apply {
                        moveTo(origin.x, origin.y)
                        quadraticTo(
                            flingControl.x,
                            flingControl.y,
                            flingEnd.x,
                            flingEnd.y
                        )
                    }
                    drawPath(
                        path = thread,
                        color = if (random.nextBoolean()) pigment.copy(alpha = 0.78f)
                        else highlight.copy(alpha = 0.76f),
                        style = Stroke(
                            width = minSide * (0.0015f + random.nextFloat() * 0.0055f),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                    if (random.nextFloat() < 0.42f) {
                        val drop = flingEnd + direction * minSide * 0.012f
                        drawLine(
                            color = pigment.copy(alpha = 0.86f),
                            start = flingEnd,
                            end = drop,
                            strokeWidth = minSide * (0.0025f + random.nextFloat() * 0.004f),
                            cap = StrokeCap.Round
                        )
                    }
                }

                // A dense field of thrown paint: varied droplets, splashes and elongated flicks.
                repeat(34 + random.nextInt(35)) {
                    val sample = 2 + random.nextInt(sampleCount - 3)
                    val origin = centres[sample] +
                        normals[sample] * (
                            (random.nextFloat() - 0.5f) * halfWidths[sample] * 2.8f
                        )
                    val angle = random.nextFloat() * 6.28318f
                    val direction = Offset(cos(angle), sin(angle))
                    val distance = minSide * (0.012f + random.nextFloat() * 0.17f)
                    val point = origin + direction * distance
                    val radius = minSide * (0.0012f + random.nextFloat() * 0.0065f)
                    val splashColor = when (random.nextInt(10)) {
                        in 0..4 -> orange
                        in 5..6 -> charcoal
                        in 7..8 -> ivory
                        else -> copper
                    }
                    if (random.nextFloat() < 0.27f) {
                        val tail = point - direction * radius * (2.5f + random.nextFloat() * 5f)
                        drawLine(
                            color = splashColor.copy(alpha = 0.72f + random.nextFloat() * 0.22f),
                            start = tail,
                            end = point,
                            strokeWidth = radius * (0.35f + random.nextFloat() * 0.75f),
                            cap = StrokeCap.Round
                        )
                    } else {
                        drawOval(
                            color = splashColor.copy(alpha = 0.62f + random.nextFloat() * 0.32f),
                            topLeft = Offset(point.x - radius, point.y - radius * 0.72f),
                            size = Size(
                                radius * (1.1f + random.nextFloat() * 1.8f),
                                radius * (0.8f + random.nextFloat() * 1.5f)
                            )
                        )
                    }
                }

                // A few heavier drops stretch into gravity-pulled paint tears.
                repeat(2 + random.nextInt(5)) {
                    val sample = 7 + random.nextInt(sampleCount - 10)
                    val origin = centres[sample] +
                        normals[sample] * (
                            (random.nextFloat() - 0.5f) * halfWidths[sample] * 2.2f
                        )
                    val dropLength = minSide * (0.025f + random.nextFloat() * 0.075f)
                    val dropWidth = minSide * (0.003f + random.nextFloat() * 0.007f)
                    val drip = Path().apply {
                        moveTo(origin.x, origin.y)
                        cubicTo(
                            origin.x + dropWidth,
                            origin.y + dropLength * 0.28f,
                            origin.x - dropWidth * 0.45f,
                            origin.y + dropLength * 0.72f,
                            origin.x + (random.nextFloat() - 0.5f) * dropWidth,
                            origin.y + dropLength
                        )
                    }
                    drawPath(
                        path = drip,
                        color = pigment.copy(alpha = 0.78f),
                        style = Stroke(
                            width = dropWidth,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                    drawCircle(
                        color = pigment.copy(alpha = 0.86f),
                        radius = dropWidth * 0.72f,
                        center = Offset(origin.x, origin.y + dropLength)
                    )
                }

            }
        }
    }
}

private fun smoothBrushEdge(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun verifyLivingMarkReceipt(
    receipt: NostrEvent,
    recipientPubkey: String,
    recipientLud16: String,
    receiptSigningPubkey: String
): LivingMark? {
    if (receipt.created_at !in 0L..253402300799L) return null
    val proof = com.darkwisp.app.nostr.ZapReceipts.checkReceipt(receipt, recipientPubkey, receiptSigningPubkey)
        ?: return null
    val zapRequest = proof.request
    if (zapRequest.tags.none { it.getOrNull(0) == LIVING_MARK_TAG && it.getOrNull(1) == LIVING_MARK_VERSION }) return null
    if (zapRequest.tags.none { it.getOrNull(0) == "lnurl" && it.getOrNull(1).equals(recipientLud16, true) }) return null
    if (zapRequest.tags.none { it.getOrNull(0) == "amount" && it.getOrNull(1) == proof.msats.toString() }) return null
    if (receipt.tags.none { it.firstOrNull() == "preimage" }) return null

    val requestId = zapRequest.tags.firstOrNull {
        it.size >= 2 && it[0] == LIVING_MARK_ID_TAG
    }?.get(1)?.takeIf { it.isNotBlank() }

    return LivingMark(
        receipt = receipt,
        requestId = requestId,
        paymentHash = proof.hash,
        address = recipientLud16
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

// Keep only proofs that passed validation against a resolved LNURL provider.
// Stable per-payment entries survive provider rotation. Never import trust from a relay.
private fun saveProofs(context: Context, marks: List<LivingMark>) {
    if (marks.isEmpty()) return
    val store = context.getSharedPreferences(ARCHIVE, Context.MODE_PRIVATE)
    val edit = store.edit()
    marks.forEach { mark ->
        if (!store.contains(mark.paymentHash)) {
            edit.putString(mark.paymentHash, JSONObject()
                .put("address", mark.address)
                .put("provider", mark.receipt.pubkey)
                .put("verifiedAt", System.currentTimeMillis())
                .put("receipt", mark.receipt.toJson()).toString())
        }
    }
    edit.apply()
}

private fun readArchive(context: Context): List<LivingMark> =
    context.getSharedPreferences(ARCHIVE, Context.MODE_PRIVATE).all.mapNotNull { (hash, value) ->
        runCatching {
            val obj = JSONObject(value as String)
            verifyLivingMarkReceipt(NostrEvent.fromJson(obj.getString("receipt")), LIVING_MARK_CREATOR_PUBKEY,
                obj.getString("address"), obj.getString("provider"))?.takeIf { it.paymentHash == hash }
        }.getOrNull()
    }.sortedBy { it.createdAt }
