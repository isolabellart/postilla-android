package com.darkwisp.app.ui.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.darkwisp.app.R
import com.darkwisp.app.nostr.Blossom
import com.darkwisp.app.nostr.NostrEvent
import com.darkwisp.app.repo.BlossomAvailability
import com.darkwisp.app.repo.BlossomAvailabilityRepository
import com.darkwisp.app.repo.BlossomAvailabilityResult
import com.darkwisp.app.repo.EventRepository
import kotlinx.coroutines.flow.flowOf

/**
 * Resolves the author's kind:10063 list and checks a Blossom SHA before the
 * media renderer is allowed to request the blob. Non-Blossom URLs pass through.
 */
@Composable
internal fun BlossomMediaAvailabilityGate(
    meta: MediaMeta,
    eventRepo: EventRepository?,
    authorPubkey: String?,
    content: @Composable (MediaMeta) -> Unit
) {
    val hash = remember(meta.url) { Blossom.extractSha256FromUrl(meta.url) }
    if (hash == null) {
        content(meta)
        return
    }

    val initialServerEvent = remember(eventRepo, authorPubkey) {
        if (eventRepo != null && !authorPubkey.isNullOrBlank()) {
            eventRepo.findAddressableEvent(Blossom.KIND_SERVER_LIST, authorPubkey, "")
        } else null
    }
    val serverListFlow = remember(eventRepo, authorPubkey) {
        if (eventRepo != null && !authorPubkey.isNullOrBlank()) {
            eventRepo.observeAddressableEvent(Blossom.KIND_SERVER_LIST, authorPubkey, "")
        } else {
            flowOf<NostrEvent?>(null)
        }
    }
    val serverListEvent by serverListFlow.collectAsState(initial = initialServerEvent)
    LaunchedEffect(eventRepo, authorPubkey) {
        if (eventRepo != null && !authorPubkey.isNullOrBlank()) {
            eventRepo.requestAddressableEvent(Blossom.KIND_SERVER_LIST, authorPubkey, "")
        }
    }
    val authorServers = remember(serverListEvent) {
        serverListEvent?.let(Blossom::parseServerList).orEmpty()
    }

    val context = LocalContext.current
    val repository = remember(context.applicationContext) {
        BlossomAvailabilityRepository.getInstance(context.applicationContext)
    }
    var result by remember(hash, authorServers) {
        mutableStateOf(BlossomAvailabilityResult(BlossomAvailability.UNKNOWN))
    }
    var checking by remember(hash, authorServers) { mutableStateOf(true) }
    var retry by remember(hash, authorServers) { mutableIntStateOf(0) }

    LaunchedEffect(hash, meta.url, authorServers, retry) {
        checking = true
        result = repository.check(meta.url, authorServers, forceRefresh = retry > 0)
        checking = false
    }

    when (result.availability) {
        BlossomAvailability.AVAILABLE -> {
            content(meta.copy(url = result.resolvedUrl ?: meta.url))
        }
        BlossomAvailability.UNAVAILABLE -> {
            BlossomUnavailableMedia(
                meta = meta,
                message = stringResource(R.string.media_unavailable),
                isChecking = false
            ) {
                retry += 1
            }
        }
        BlossomAvailability.UNKNOWN -> {
            BlossomUnavailableMedia(
                meta = meta,
                message = stringResource(
                    if (checking) R.string.media_availability_checking
                    else R.string.media_availability_unknown
                ),
                isChecking = checking
            ) {
                retry += 1
            }
        }
    }
}

@Composable
private fun BlossomUnavailableMedia(
    meta: MediaMeta,
    message: String,
    isChecking: Boolean,
    onRetry: () -> Unit
) {
    val placeholder = rememberMediaPlaceholderPainter(meta.thumbhash, meta.blurhash, meta.dimension)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onRetry),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (placeholder != null) {
                Image(
                    painter = placeholder,
                    contentDescription = meta.alt,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(176.dp)
                )
            }
            Column(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.88f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (message.isNotBlank()) {
                    if (isChecking) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        androidx.compose.material3.Icon(
                            imageVector = Icons.Outlined.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.media_availability_retry),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
