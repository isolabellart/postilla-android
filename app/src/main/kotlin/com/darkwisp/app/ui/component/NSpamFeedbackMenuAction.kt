package com.darkwisp.app.ui.component

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Report
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.darkwisp.app.R
import com.darkwisp.app.nostr.Nip22
import com.darkwisp.app.nostr.NostrEvent
import com.darkwisp.app.repo.EventRepository
import com.darkwisp.app.repo.NSpamFeedbackReason
import kotlinx.coroutines.launch

/** Shared note-menu entry used in the feed, threads, gallery and in-app notifications. */
@Composable
internal fun NSpamFeedbackMenuAction(
    event: NostrEvent,
    eventRepo: EventRepository?,
    onDismiss: () -> Unit
) {
    val feedback = eventRepo?.nspamFeedbackRepository ?: return
    if (event.kind != 1 && event.kind != Nip22.KIND_COMMENT) return
    if (eventRepo.isPrivate(event.id) || event.pubkey == eventRepo.currentUserPubkey) return

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var revision by remember(event.id) { mutableIntStateOf(0) }
    val alreadyFlagged = remember(event.id, revision) { feedback.hasMatchingReport(event) }
    var showDialog by remember(event.id) { mutableStateOf(false) }
    var showSavedDialog by remember(event.id) { mutableStateOf(false) }
    var selectedReason by remember(event.id) { mutableStateOf(NSpamFeedbackReason.SPAM) }
    var publishNip56 by remember(event.id) { mutableStateOf(false) }
    var isPublishing by remember(event.id) { mutableStateOf(false) }
    var nip56Confirmed by remember(event.id) { mutableStateOf<Boolean?>(null) }
    val danger = Color(0xFFE05252)

    DropdownMenuItem(
        text = {
            Text(
                text = stringResource(
                    if (alreadyFlagged) R.string.nspam_not_spam else R.string.nspam_report_spam
                ),
                color = if (alreadyFlagged) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    danger
                }
            )
        },
        leadingIcon = {
            Icon(
                imageVector = if (alreadyFlagged) Icons.Outlined.CheckCircle else Icons.Outlined.Report,
                contentDescription = null,
                tint = if (alreadyFlagged) MaterialTheme.colorScheme.onSurfaceVariant else danger
            )
        },
        onClick = {
            if (alreadyFlagged) {
                feedback.markNotSpam(event)
                revision++
                Toast.makeText(context, R.string.nspam_not_spam_saved, Toast.LENGTH_SHORT).show()
                onDismiss()
            } else {
                selectedReason = NSpamFeedbackReason.SPAM
                publishNip56 = false
                nip56Confirmed = null
                showDialog = true
            }
        }
    )

    if (showDialog) {
        AlertDialog(
            onDismissRequest = {
                showDialog = false
                publishNip56 = false
                onDismiss()
            },
            title = { Text(stringResource(R.string.nspam_report_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.nspam_report_explanation))
                    ReportReasonRow(
                        reason = NSpamFeedbackReason.SPAM,
                        selected = selectedReason,
                        label = stringResource(R.string.nspam_reason_spam),
                        onSelect = { selectedReason = it }
                    )
                    ReportReasonRow(
                        reason = NSpamFeedbackReason.SCAM,
                        selected = selectedReason,
                        label = stringResource(R.string.nspam_reason_scam),
                        onSelect = { selectedReason = it }
                    )
                    ReportReasonRow(
                        reason = NSpamFeedbackReason.BOT,
                        selected = selectedReason,
                        label = stringResource(R.string.nspam_reason_bot),
                        onSelect = { selectedReason = it }
                    )
                    ReportReasonRow(
                        reason = NSpamFeedbackReason.IMPERSONATION,
                        selected = selectedReason,
                        label = stringResource(R.string.nspam_reason_impersonation),
                        onSelect = { selectedReason = it }
                    )
                    ReportReasonRow(
                        reason = NSpamFeedbackReason.REPETITIVE,
                        selected = selectedReason,
                        label = stringResource(R.string.nspam_reason_repetitive),
                        onSelect = { selectedReason = it }
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (eventRepo.nspamReportPublisher != null) {
                                    publishNip56 = !publishNip56
                                }
                            }
                            .padding(top = 8.dp)
                    ) {
                        Checkbox(
                            checked = publishNip56,
                            enabled = eventRepo.nspamReportPublisher != null,
                            onCheckedChange = { publishNip56 = it }
                        )
                        Text(
                            text = stringResource(R.string.nspam_publish_nip56),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDialog = false
                        feedback.report(event, selectedReason)
                        revision++
                        showSavedDialog = true
                        if (publishNip56) {
                            isPublishing = true
                            scope.launch {
                                val confirmed = runCatching {
                                    eventRepo.nspamReportPublisher?.invoke(event, selectedReason) == true
                                }.getOrDefault(false)
                                nip56Confirmed = confirmed
                                isPublishing = false
                                Toast.makeText(
                                    context,
                                    if (confirmed) R.string.nspam_nip56_published
                                    else R.string.nspam_nip56_failed,
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.nspam_report_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showDialog = false
                    publishNip56 = false
                }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }

    if (showSavedDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!isPublishing) {
                    showSavedDialog = false
                    eventRepo.purgeNSpamFeedback()
                    onDismiss()
                }
            },
            title = { Text(stringResource(R.string.nspam_feedback_saved_title)) },
            text = { Text(stringResource(R.string.nspam_report_saved)) },
            confirmButton = {
                TextButton(
                    enabled = !isPublishing,
                    onClick = {
                        showSavedDialog = false
                        eventRepo.purgeNSpamFeedback()
                        onDismiss()
                    }
                ) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = if (!publishNip56 || nip56Confirmed == false) {
                {
                    TextButton(
                        enabled = !isPublishing,
                        onClick = {
                            feedback.markNotSpam(event)
                            revision++
                            showSavedDialog = false
                            Toast.makeText(context, R.string.nspam_not_spam_saved, Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }
                    ) {
                        Text(stringResource(R.string.nspam_not_spam))
                    }
                }
            } else null
        )
    }
}

@Composable
private fun ReportReasonRow(
    reason: NSpamFeedbackReason,
    selected: NSpamFeedbackReason,
    label: String,
    onSelect: (NSpamFeedbackReason) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect(reason) }
            .padding(vertical = 1.dp)
    ) {
        RadioButton(
            selected = selected == reason,
            onClick = { onSelect(reason) }
        )
        Text(text = label, modifier = Modifier.weight(1f))
    }
}
