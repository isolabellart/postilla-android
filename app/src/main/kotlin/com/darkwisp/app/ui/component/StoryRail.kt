package com.darkwisp.app.ui.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.darkwisp.app.repo.EventRepository
import com.darkwisp.app.repo.StoryAuthorGroup
import com.darkwisp.app.repo.StoryCleanupStatus
import com.darkwisp.app.repo.TrackedOwnStory
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import com.darkwisp.app.R

@Composable
fun StoryRingAvatar(
    imageUrl: String?,
    size: Dp = 60.dp,
    hasStories: Boolean = true,
    hasUnseen: Boolean = true,
    showAddBadge: Boolean = false,
    onClick: () -> Unit
) {
    // Postilla identity: one solid orange accent, no gradients and no new hues.
    val unseenColor = com.darkwisp.app.ui.theme.PostillaPalette.Orange
    val seenColor = MaterialTheme.colorScheme.outlineVariant
    val primaryColor = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier
            .size(size + 8.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val strokePx = 2.6.dp.toPx()
            val inset = strokePx / 2f
            val diameter = this.size.minDimension - strokePx
            when {
                hasStories && hasUnseen -> {
                    drawArc(
                        color = unseenColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                        size = androidx.compose.ui.geometry.Size(diameter, diameter),
                        style = Stroke(width = strokePx)
                    )
                }
                hasStories -> {
                    drawArc(
                        color = seenColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                        size = androidx.compose.ui.geometry.Size(diameter, diameter),
                        style = Stroke(width = 1.6.dp.toPx())
                    )
                }
                else -> {
                    drawArc(
                        color = primaryColor.copy(alpha = 0.65f),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                        size = androidx.compose.ui.geometry.Size(diameter, diameter),
                        style = Stroke(
                            width = 1.8.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                        )
                    )
                }
            }
        }

        ProfilePicture(
            url = imageUrl,
            size = (size.value - 2f).toInt().coerceAtLeast(32)
        )

        if (showAddBadge) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(22.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.story_new),
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun StoryRail(
    storyGroups: List<StoryAuthorGroup>,
    trackedOwnStories: List<TrackedOwnStory>,
    currentUserPubkey: String?,
    eventRepo: EventRepository,
    onOpenGroup: (StoryAuthorGroup) -> Unit,
    onAddStory: () -> Unit,
    onOpenManager: () -> Unit
) {
    val myGroup = currentUserPubkey?.let { pk -> storyGroups.firstOrNull { it.pubkey == pk } }
    val otherGroups = storyGroups.filter { it.pubkey != currentUserPubkey }
    val myProfile = remember(currentUserPubkey) {
        currentUserPubkey?.let { eventRepo.getProfileData(it) }
    }

    if (currentUserPubkey == null && otherGroups.isEmpty()) return

    Column(modifier = Modifier.fillMaxWidth()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (currentUserPubkey != null) {
                item(key = "my-story") {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(72.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            StoryRingAvatar(
                                imageUrl = myProfile?.picture,
                                size = 58.dp,
                                hasStories = myGroup != null,
                                hasUnseen = myGroup?.hasUnseen == true,
                                showAddBadge = myGroup == null,
                                onClick = {
                                    if (myGroup != null) onOpenGroup(myGroup) else onAddStory()
                                }
                            )
                            if (myGroup != null) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(21.dp)
                                        .clickable(onClick = onAddStory)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Default.Add,
                                            contentDescription = stringResource(R.string.story_add),
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (myGroup != null) stringResource(R.string.story_rail_yours_count, myGroup.stories.size) else stringResource(R.string.story_rail_yours),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            items(otherGroups, key = { it.pubkey }) { group ->
                val profile = remember(group.pubkey) { eventRepo.getProfileData(group.pubkey) }
                val label = profile?.displayString ?: group.pubkey.take(8)
                val latestIsVideo = group.stories.lastOrNull()?.media?.isVideo == true

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(72.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        StoryRingAvatar(
                            imageUrl = profile?.picture,
                            size = 58.dp,
                            hasStories = true,
                            hasUnseen = group.hasUnseen,
                            onClick = { onOpenGroup(group) }
                        )
                        if (latestIsVideo) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(18.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Outlined.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(12.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (group.hasUnseen) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (group.hasUnseen) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }

            if (trackedOwnStories.isNotEmpty()) {
                item(key = "story-manager") {
                    val dueCount = trackedOwnStories.count { it.status == StoryCleanupStatus.WAITING }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(64.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenManager)
                            .padding(vertical = 4.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(56.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Outlined.History,
                                    contentDescription = stringResource(R.string.story_manage),
                                    tint = if (dueCount > 0) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (dueCount > 0) stringResource(R.string.story_rail_cleanup_count, dueCount) else stringResource(R.string.story_rail_archive),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryManagementSheet(
    trackedStories: List<TrackedOwnStory>,
    autoDeleteDefault: Boolean,
    onToggleAutoDeleteDefault: (Boolean) -> Unit,
    onSetKeepOverride: (storyId: String, keep: Boolean?) -> Unit,
    onDeleteNow: suspend (storyId: String) -> Result<Boolean>,
    onCleanAllExpired: suspend () -> Boolean,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    val cleanupDoneText = stringResource(R.string.story_cleanup_done)
    val cleanupPartialText = stringResource(R.string.story_cleanup_partial)
    val deletedAllText = stringResource(R.string.story_deleted_all)
    val deletedPartialText = stringResource(R.string.story_deleted_partial)
    val deleteFailedText = stringResource(R.string.story_delete_failed)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.story_manager_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        stringResource(R.string.story_manager_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.story_auto_delete_title), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        stringResource(R.string.story_auto_delete_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = autoDeleteDefault,
                    onCheckedChange = onToggleAutoDeleteDefault
                )
            }

            val dueCount = trackedStories.count { it.status == StoryCleanupStatus.WAITING }
            if (dueCount > 0) {
                Button(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            val allCleaned = onCleanAllExpired()
                            busy = false
                            statusBanner = if (allCleaned) cleanupDoneText else cleanupPartialText
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (busy) stringResource(R.string.story_cleanup_running) else pluralStringResource(R.plurals.story_cleanup_now, dueCount, dueCount))
                }
            }

            statusBanner?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }

            HorizontalDivider()

            if (trackedStories.isEmpty()) {
                Text(
                    stringResource(R.string.story_manager_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(320.dp)
                ) {
                    items(trackedStories, key = { it.story.id }) { tracked ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    val label = tracked.story.title
                                        ?: tracked.story.caption.takeIf { it.isNotBlank() }
                                        ?: if (tracked.story.media.isVideo) stringResource(R.string.story_label_video) else stringResource(R.string.story_label_photo)
                                    Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val stateText = when (tracked.status) {
                                        StoryCleanupStatus.LIVE -> stringResource(R.string.story_status_live, formatRemainingShort(tracked.story.remainingSeconds()))
                                        StoryCleanupStatus.WAITING -> stringResource(R.string.story_status_waiting)
                                        StoryCleanupStatus.KEPT -> stringResource(R.string.story_status_kept)
                                        StoryCleanupStatus.DELETED -> stringResource(R.string.story_status_deleted)
                                        StoryCleanupStatus.FAILED -> stringResource(R.string.story_status_failed, tracked.remainingHosts.joinToString())
                                    }
                                    Text(
                                        stateText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (tracked.status == StoryCleanupStatus.FAILED) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (tracked.status != StoryCleanupStatus.DELETED) {
                                    val kept = tracked.status == StoryCleanupStatus.KEPT
                                    IconButton(
                                        enabled = !busy,
                                        onClick = { onSetKeepOverride(tracked.story.id, !kept) }
                                    ) {
                                        Icon(
                                            Icons.Outlined.Bookmark,
                                            contentDescription = if (kept) stringResource(R.string.story_keep_stop) else stringResource(R.string.story_keep),
                                            tint = if (kept) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        enabled = !busy,
                                        onClick = {
                                            scope.launch {
                                                busy = true
                                                onDeleteNow(tracked.story.id)
                                                    .onSuccess { statusBanner = if (it) deletedAllText else deletedPartialText }
                                                    .onFailure { statusBanner = deleteFailedText }
                                                busy = false
                                            }
                                        }
                                    ) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = stringResource(R.string.story_delete),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun formatRemainingShort(seconds: Long): String = when {
    seconds <= 0L -> "0m"
    seconds >= 3600L -> "${seconds / 3600L}h"
    else -> "${(seconds / 60L).coerceAtLeast(1L)}m"
}
