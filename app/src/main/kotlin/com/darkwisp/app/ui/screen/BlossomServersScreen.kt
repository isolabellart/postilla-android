package com.darkwisp.app.ui.screen

import com.darkwisp.app.ui.component.PostillaSettingsTitle
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.res.stringResource
import com.darkwisp.app.R
import com.darkwisp.app.nostr.Blossom
import com.darkwisp.app.relay.RelayPool
import com.darkwisp.app.ui.component.NsecPasteGuard
import com.darkwisp.app.viewmodel.BlossomServersViewModel
import coil3.compose.AsyncImage
import kotlin.math.roundToInt

private fun formatBlossomMediaSize(sizeBytes: Long): String = when {
    sizeBytes >= 1024L * 1024L -> String.format("%.1f MB", sizeBytes / (1024.0 * 1024.0))
    sizeBytes >= 1024L -> String.format("%.0f KB", sizeBytes / 1024.0)
    else -> "$sizeBytes B"
}

private fun formatBlossomMediaDate(uploadedAtMillis: Long): String =
    java.text.SimpleDateFormat("dd MMM yyyy", java.util.Locale.getDefault())
        .format(java.util.Date(uploadedAtMillis))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlossomServersScreen(
    viewModel: BlossomServersViewModel,
    relayPool: RelayPool,
    onBack: () -> Unit,
    signer: com.darkwisp.app.nostr.NostrSigner? = null
) {
    val servers by viewModel.servers.collectAsState()
    val newServerUrl by viewModel.newServerUrl.collectAsState()
    val error by viewModel.error.collectAsState()
    val published by viewModel.published.collectAsState()
    val pendingMirrors by viewModel.pendingMirrors.collectAsState()
    val retryingMirrors by viewModel.retryingMirrors.collectAsState()
    val uploadedMedia by viewModel.uploadedMedia.collectAsState()
    val automaticMirroringEnabled by viewModel.automaticMirroringEnabled.collectAsState()
    val mirroringMediaHash by viewModel.mirroringMediaHash.collectAsState()
    val deletingMediaHashes by viewModel.deletingMediaHashes.collectAsState()

    var selectedMediaHashes by remember { mutableStateOf(setOf<String>()) }
    var visibleMediaLimit by remember { mutableIntStateOf(40) }
    var confirmDeleteMedia by remember { mutableStateOf(false) }
    var mediaCenterExpanded by remember { mutableStateOf(false) }
    var draggedIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var itemHeightPx by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current

    if (confirmDeleteMedia) {
        AlertDialog(
            onDismissRequest = { confirmDeleteMedia = false },
            title = { Text(stringResource(R.string.blossom_media_delete_confirm_title)) },
            text = { Text(stringResource(R.string.blossom_media_delete_confirm_message, selectedMediaHashes.size)) },
            confirmButton = {
                TextButton(onClick = {
                    val selected = uploadedMedia.filter { it.sha256Hex in selectedMediaHashes }
                    confirmDeleteMedia = false
                    selectedMediaHashes = emptySet()
                    viewModel.deleteUploadedMedia(selected, signer)
                }) { Text(stringResource(R.string.btn_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteMedia = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { PostillaSettingsTitle(stringResource(R.string.blossom_title), Icons.Outlined.Cloud) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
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
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 112.dp)
        ) {
            Spacer(Modifier.height(16.dp))


            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = newServerUrl,
                    onValueChange = { new -> if (!NsecPasteGuard.blockIfNsec(newServerUrl, new)) viewModel.updateNewServerUrl(new) },
                    label = { Text("https://...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = { viewModel.addServer() }) {
                    Icon(Icons.Default.Add, "Add server")
                }
            }

            error?.let {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Spacer(Modifier.height(8.dp))

            Button(
                onClick = { viewModel.publishServerList(relayPool, signer = signer) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (published) stringResource(R.string.blossom_broadcast_sent) else stringResource(R.string.blossom_broadcast))
            }

            Spacer(Modifier.height(8.dp))

            if (servers.size > 1) {
                Text(
                    text = stringResource(R.string.blossom_drag_reorder),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(8.dp))

            servers.forEachIndexed { index, url ->
                val isDragged = draggedIndex == index
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .then(
                            if (isDragged) Modifier
                                .zIndex(1f)
                                .offset { IntOffset(0, dragOffsetY.roundToInt()) }
                            else Modifier
                        )
                        .onGloballyPositioned { coords ->
                            if (itemHeightPx == 0f) {
                                itemHeightPx = coords.size.height.toFloat()
                            }
                        }
                ) {
                    if (servers.size > 1) {
                        Icon(
                            Icons.Default.DragHandle,
                            contentDescription = stringResource(R.string.postilla_blossom_reorder),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .pointerInput(servers.size) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            draggedIndex = index
                                            dragOffsetY = 0f
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetY += dragAmount

                                            if (itemHeightPx > 0f) {
                                                val steps =
                                                    (dragOffsetY / itemHeightPx).roundToInt()
                                                val targetIndex =
                                                    (draggedIndex + steps).coerceIn(
                                                        0,
                                                        servers.size - 1
                                                    )
                                                if (targetIndex != draggedIndex) {
                                                    viewModel.moveServer(
                                                        draggedIndex,
                                                        targetIndex
                                                    )
                                                    dragOffsetY -= (targetIndex - draggedIndex) * itemHeightPx
                                                    draggedIndex = targetIndex
                                                }
                                            }
                                        },
                                        onDragEnd = {
                                            draggedIndex = -1
                                            dragOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            draggedIndex = -1
                                            dragOffsetY = 0f
                                        }
                                    )
                                }
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = url,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (index == 0) {
                            Text(
                                text = stringResource(R.string.postilla_blossom_primary),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    IconButton(onClick = { viewModel.removeServer(url) }) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = stringResource(R.string.postilla_blossom_remove),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.blossom_recommended_title),
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = stringResource(R.string.blossom_recommended_description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val configuredServerKeys = servers.mapTo(mutableSetOf()) {
                it.trim().trimEnd('/').lowercase()
            }
            val missingRecommendations = Blossom.RECOMMENDED_FREE_SERVERS.filterNot {
                it.url.trim().trimEnd('/').lowercase() in configuredServerKeys
            }

            Blossom.RECOMMENDED_FREE_SERVERS.forEach { server ->
                val alreadyAdded = server.url.trim().trimEnd('/').lowercase() in configuredServerKeys
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(server.name, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        server.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(
                            if (server.url == Blossom.BLOSSOM_BAND_SERVER) {
                                R.string.blossom_band_free_details
                            } else {
                                R.string.blossom_azzamo_free_details
                            }
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = { viewModel.addRecommendedServer(server.url) },
                        enabled = !alreadyAdded
                    ) {
                        Text(
                            stringResource(
                                if (alreadyAdded) R.string.relay_recommended_added
                                else R.string.blossom_add_recommended
                            )
                        )
                    }
                }
            }

            if (missingRecommendations.isNotEmpty()) {
                Button(
                    onClick = { viewModel.addRecommendedServers() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.blossom_add_all_recommended))
                }
            } else {
                Text(
                    text = stringResource(R.string.blossom_recommended_all_added),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = stringResource(R.string.blossom_recommended_broadcast_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
