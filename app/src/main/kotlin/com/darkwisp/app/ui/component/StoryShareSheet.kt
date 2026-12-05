package com.darkwisp.app.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.darkwisp.app.R
import com.darkwisp.app.nostr.Nip02
import com.darkwisp.app.nostr.Nip19
import com.darkwisp.app.nostr.NostrEvent
import com.darkwisp.app.nostr.Stories
import com.darkwisp.app.nostr.hexToByteArray
import com.darkwisp.app.repo.EventRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryShareSheet(
    event: NostrEvent,
    contacts: List<Nip02.FollowEntry>,
    eventRepo: EventRepository,
    onSendToRecipient: suspend (String, String) -> Result<Unit>,
    onAddToOwnStory: () -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val isStory = remember(event) { Stories.isStoryEvent(event) }
    val dmStoryIntro = stringResource(R.string.story_share_dm_story)
    val dmNoteIntro = stringResource(R.string.story_share_dm_note)
    val relayHints = remember(event.id) { eventRepo.getEventRelays(event.id).take(4) }
    val eventCode = remember(event.id, event.pubkey, relayHints) {
        Nip19.neventEncode(
            eventId = event.id.hexToByteArray(),
            relays = relayHints,
            author = event.pubkey.hexToByteArray()
        )
    }
    val nostrReference = "nostr:$eventCode"
    val publicLink = "https://njump.me/$eventCode"

    var query by remember(event.id) { mutableStateOf("") }
    var message by remember(event.id) { mutableStateOf("") }
    var selectedPubkeys by remember(event.id) { mutableStateOf(emptySet<String>()) }
    var sentPubkeys by remember(event.id) { mutableStateOf(emptySet<String>()) }
    var failedPubkeys by remember(event.id) { mutableStateOf(emptySet<String>()) }
    var failedReasons by remember(event.id) { mutableStateOf(emptyMap<String, String>()) }
    var sending by remember(event.id) { mutableStateOf(false) }

    val uniqueContacts = remember(contacts) { contacts.distinctBy { it.pubkey } }
    val filteredContacts = uniqueContacts.filter { contact ->
        val profile = eventRepo.getProfileData(contact.pubkey)
        val haystack = listOfNotNull(
            contact.petname,
            profile?.displayString,
            profile?.nip05,
            contact.pubkey
        ).joinToString(" ").lowercase()
        query.isBlank() || haystack.contains(query.trim().lowercase())
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = com.darkwisp.app.ui.theme.PostillaPalette.EbonyRaised,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = onAddToOwnStory,
                modifier = Modifier.fillMaxWidth(),
                enabled = !sending,
                shape = CircleShape
            ) {
                Icon(Icons.Outlined.PersonAdd, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.story_share_add_to_own))
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                placeholder = { Text(stringResource(R.string.story_share_search)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = com.darkwisp.app.ui.theme.PostillaPalette.Ebony,
                    unfocusedContainerColor = com.darkwisp.app.ui.theme.PostillaPalette.Ebony
                )
            )

            Text(
                text = stringResource(R.string.story_share_select_first),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (filteredContacts.isEmpty()) {
                Text(
                    text = stringResource(R.string.story_share_empty_contacts),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 22.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(filteredContacts, key = { it.pubkey }) { contact ->
                        val profile = eventRepo.getProfileData(contact.pubkey)
                        val displayName = contact.petname?.takeIf { it.isNotBlank() }
                            ?: profile?.displayString
                            ?: contact.pubkey.take(10)
                        val subtitle = profile?.nip05?.takeIf { it.isNotBlank() }
                            ?: (contact.pubkey.take(12) + "…")
                        val checked = contact.pubkey in selectedPubkeys
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.large)
                                .clickable(enabled = !sending) {
                                    selectedPubkeys = if (checked) {
                                        selectedPubkeys - contact.pubkey
                                    } else {
                                        selectedPubkeys + contact.pubkey
                                    }
                                }
                                .padding(vertical = 6.dp, horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ProfilePicture(url = profile?.picture, size = 44)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Checkbox(
                                checked = checked,
                                enabled = !sending,
                                onCheckedChange = { value ->
                                    selectedPubkeys = if (value) selectedPubkeys + contact.pubkey
                                    else selectedPubkeys - contact.pubkey
                                }
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = message,
                onValueChange = { message = it.take(500) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.story_share_message)) },
                minLines = 1,
                maxLines = 3,
                enabled = !sending,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = com.darkwisp.app.ui.theme.PostillaPalette.Ebony,
                    unfocusedContainerColor = com.darkwisp.app.ui.theme.PostillaPalette.Ebony
                )
            )

            if (sending) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator()
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.story_share_sending))
                }
            }

            if (failedPubkeys.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.story_share_failed_recipients, failedPubkeys.size),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                    failedReasons.values.firstOrNull()?.takeIf { it.isNotBlank() }?.let { reason ->
                        Text(reason, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { clipboard.setText(AnnotatedString(publicLink)) },
                    enabled = !sending
                ) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.story_share_copy_link))
                }
                Spacer(Modifier.weight(1f))
                Button(
                    enabled = selectedPubkeys.isNotEmpty() && !sending,
                    onClick = {
                        scope.launch {
                            sending = true
                            failedPubkeys = emptySet()
                            failedReasons = emptyMap()
                            val recipients = uniqueContacts.filter {
                                it.pubkey in selectedPubkeys && it.pubkey !in sentPubkeys
                            }
                            val failed = mutableSetOf<String>()
                            val reasons = mutableMapOf<String, String>()
                            for (contact in recipients) {
                                val payload = buildString {
                                    if (message.isNotBlank()) {
                                        append(message.trim())
                                        append("\n\n")
                                    }
                                    append(if (isStory) dmStoryIntro else dmNoteIntro)
                                    append("\n")
                                    append(nostrReference)
                                }
                                val result = try {
                                    onSendToRecipient(contact.pubkey, payload)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    Result.failure(error)
                                }
                                if (result.isSuccess) {
                                    sentPubkeys = sentPubkeys + contact.pubkey
                                } else {
                                    failed.add(contact.pubkey)
                                    result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }?.let { reasons[contact.pubkey] = it }
                                }
                            }
                            failedPubkeys = failed
                            failedReasons = reasons
                            sending = false
                            if (failed.isEmpty() && selectedPubkeys.all { it in sentPubkeys }) {
                                onDismiss()
                            }
                        }
                    }
                ) {
                    Text(stringResource(R.string.story_share_send))
                }
            }
        }
    }
}
