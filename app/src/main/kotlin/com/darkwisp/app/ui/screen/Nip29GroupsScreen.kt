package com.darkwisp.app.ui.screen

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.darkwisp.app.nostr.ClientMessage
import com.darkwisp.app.nostr.Filter
import com.darkwisp.app.nostr.Nip29
import com.darkwisp.app.nostr.Nip51
import com.darkwisp.app.nostr.NostrSigner
import com.darkwisp.app.nostr.SimpleGroupEntry
import com.darkwisp.app.relay.RelayConfig
import com.darkwisp.app.relay.RelayPool
import com.darkwisp.app.repo.ContactRepository
import com.darkwisp.app.repo.EventRepository
import com.darkwisp.app.repo.GroupPreview
import com.darkwisp.app.ui.component.GroupCard
import com.darkwisp.app.viewmodel.GroupListViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch

private data class ContactGroupEntry(val entry: SimpleGroupEntry, val followedBy: Set<String>)
private data class SavedNip29Group(val relayUrl: String, val groupId: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Nip29GroupsScreen(
    viewModel: GroupListViewModel,
    relayPool: RelayPool,
    signer: NostrSigner?,
    contactRepo: ContactRepository,
    eventRepository: EventRepository,
    onOpenGroup: (relayUrl: String, groupId: String, inviteCode: String?) -> Unit
) {
    val context = LocalContext.current
    val joinedGroups by viewModel.groups.collectAsState()
    val discoveredGroups by viewModel.discoveredGroups.collectAsState()
    val discoveryLoading by viewModel.discoveryLoading.collectAsState()
    val followList by contactRepo.followList.collectAsState()
    val followedPubkeys = remember(followList) { followList.map { it.pubkey }.distinct() }
    val followedRelayHints = remember(followList) {
        followList.mapNotNull { it.relayHint }.filter { it.startsWith("wss://") || it.startsWith("ws://") }.distinct().take(12)
    }
    var contactGroups by remember { mutableStateOf<List<ContactGroupEntry>>(emptyList()) }
    var contactLoading by remember { mutableStateOf(false) }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showOpenDialog by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    val savedPrefs = remember(context, signer?.pubkeyHex) {
        context.getSharedPreferences("nip29_saved_groups_" + (signer?.pubkeyHex ?: "anonymous"), Context.MODE_PRIVATE)
    }
    var savedKeys by remember(savedPrefs) { mutableStateOf(savedPrefs.getStringSet("saved_groups", emptySet()).orEmpty().toSet()) }

    fun toggleSaved(key: String) {
        val next = if (key in savedKeys) savedKeys - key else savedKeys + key
        savedKeys = next
        savedPrefs.edit().putStringSet("saved_groups", next.toMutableSet()).apply()
    }

    LaunchedEffect(Unit) { viewModel.discoverGroups() }
    LaunchedEffect(followedPubkeys) {
        if (followedPubkeys.isEmpty()) {
            contactGroups = emptyList()
            contactLoading = false
            return@LaunchedEffect
        }
        contactLoading = true
        val subscriptionId = "nip29-friends-${followedPubkeys.hashCode()}"
        val relays = (RelayConfig.DEFAULT_INDEXER_RELAYS + Nip29.DEFAULT_GROUP_RELAYS + followedRelayHints).distinct()
        val collected = linkedMapOf<String, ContactGroupEntry>()
        val ready = CompletableDeferred<Unit>()
        relayPool.registerDedupBypass(subscriptionId)
        val collector = launch(Dispatchers.IO) {
            relayPool.relayEvents.onSubscription { ready.complete(Unit) }.collect { event ->
                if (event.subscriptionId != subscriptionId ||
                    event.event.kind != Nip51.KIND_SIMPLE_GROUPS ||
                    event.event.pubkey !in followedPubkeys
                ) return@collect
                Nip51.parseSimpleGroups(event.event).forEach { entry ->
                    val key = "${entry.relayUrl}|${entry.groupId}"
                    val old = collected[key]
                    collected[key] = ContactGroupEntry(entry, old?.followedBy.orEmpty() + event.event.pubkey)
                }
            }
        }
        try {
            ready.await()
            val filter = Filter(kinds = listOf(Nip51.KIND_SIMPLE_GROUPS), authors = followedPubkeys.take(500), limit = 500)
            relays.forEach { relay ->
                relayPool.sendToRelayOrEphemeral(relay, ClientMessage.req(subscriptionId, filter), skipBadCheck = true)
            }
            delay(7_000)
            relays.forEach { relay ->
                relayPool.sendToRelayOrEphemeral(relay, ClientMessage.close(subscriptionId), skipBadCheck = true)
            }
        } finally {
            collector.cancel()
            contactGroups = collected.values.sortedByDescending { it.followedBy.size }
            contactLoading = false
        }
    }

    LaunchedEffect(Unit) { viewModel.joinErrors.collect { statusMessage = it.message } }
    LaunchedEffect(Unit) { viewModel.adminErrors.collect { statusMessage = it.message } }

    val joinedKeys = remember(joinedGroups) { joinedGroups.map { "${it.relayUrl}|${it.groupId}" }.toSet() }
    val savedOnly = remember(savedKeys, joinedKeys) {
        savedKeys.filterNot { it in joinedKeys }.mapNotNull { key ->
            val separator = key.lastIndexOf('|')
            if (separator <= 0 || separator == key.lastIndex) null
            else SavedNip29Group(key.substring(0, separator), key.substring(separator + 1))
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Communities — Scopri") },
                actions = {
                    IconButton(onClick = { showCreateDialog = true }, enabled = signer != null) {
                        Icon(Icons.Filled.Add, contentDescription = "Crea gruppo NIP-29")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabRow(selectedTabIndex = selectedTab) {
                listOf("Dai tuoi contatti", "Tutti i gruppi", "I tuoi gruppi").forEachIndexed { index, label ->
                    Tab(selected = selectedTab == index, onClick = { selectedTab = index }, text = { Text(label, maxLines = 1) })
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { showOpenDialog = true }) { Text("Apri tramite link") }
                TextButton(onClick = { viewModel.discoverGroups(); statusMessage = null }, enabled = !discoveryLoading) { Text("Aggiorna") }
            }
            statusMessage?.let {
                Text(it, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            when (selectedTab) {
                0 -> when {
                    followedPubkeys.isEmpty() -> EmptyGroupMessage("Segui alcuni account per scoprire i gruppi presenti nelle loro liste NIP-51.")
                    contactLoading && contactGroups.isEmpty() -> LoadingGroups()
                    contactGroups.isEmpty() -> EmptyGroupMessage("Nessun gruppo kind 10009 trovato nelle liste dei tuoi contatti.")
                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        items(contactGroups, key = { "${it.entry.relayUrl}|${it.entry.groupId}" }) { item ->
                            val key = "${item.entry.relayUrl}|${item.entry.groupId}"
                            val meta = Nip29.GroupMetadata(item.entry.groupId, item.entry.name, null, null, false, false)
                            GroupEntryRow(item.entry.relayUrl, item.entry.groupId, meta, emptyList(), key in savedKeys,
                                { toggleSaved(key) }, { onOpenGroup(item.entry.relayUrl, item.entry.groupId, null) },
                                { relay, id -> viewModel.fetchGroupPreview(relay, id) }, eventRepository)
                        }
                    }
                }
                1 -> when {
                    discoveryLoading && discoveredGroups.isEmpty() -> LoadingGroups()
                    discoveredGroups.isEmpty() -> EmptyGroupMessage("Nessun gruppo trovato sui relay NIP-29 configurati.")
                    else -> LazyColumn(Modifier.fillMaxSize()) {
                        items(discoveredGroups, key = { "${it.relayUrl}|${it.metadata.groupId}" }) { group ->
                            val key = "${group.relayUrl}|${group.metadata.groupId}"
                            GroupEntryRow(group.relayUrl, group.metadata.groupId, group.metadata, group.members, key in savedKeys,
                                { toggleSaved(key) }, { onOpenGroup(group.relayUrl, group.metadata.groupId, null) },
                                { relay, id -> viewModel.fetchGroupPreview(relay, id) }, eventRepository)
                        }
                    }
                }
                else -> {
                    if (joinedGroups.isEmpty() && savedOnly.isEmpty()) {
                        EmptyGroupMessage("Non partecipi ancora a gruppi e non hai salvato gruppi.")
                    } else {
                        LazyColumn(Modifier.fillMaxSize()) {
                            items(joinedGroups, key = { "${it.relayUrl}|${it.groupId}" }) { group ->
                                val key = "${group.relayUrl}|${group.groupId}"
                                GroupEntryRow(group.relayUrl, group.groupId, group.metadata, group.members, key in savedKeys,
                                    { toggleSaved(key) }, { onOpenGroup(group.relayUrl, group.groupId, null) },
                                    { relay, id -> viewModel.fetchGroupPreview(relay, id) }, eventRepository)
                            }
                            items(savedOnly, key = { "${it.relayUrl}|${it.groupId}" }) { saved ->
                                val key = "${saved.relayUrl}|${saved.groupId}"
                                GroupEntryRow(saved.relayUrl, saved.groupId, null, emptyList(), true,
                                    { toggleSaved(key) }, { onOpenGroup(saved.relayUrl, saved.groupId, null) },
                                    { relay, id -> viewModel.fetchGroupPreview(relay, id) }, eventRepository)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateNip29GroupDialog(
            signerAvailable = signer != null,
            onDismiss = { showCreateDialog = false },
            onCreate = { relay, name, isPrivate, isClosed, isRestricted, isHidden ->
                viewModel.createGroup(relay, name, signer, isPrivate, isClosed, isRestricted, isHidden)
                showCreateDialog = false
                statusMessage = "Richiesta di creazione inviata a $relay"
            }
        )
    }
    if (showOpenDialog) {
        OpenNip29GroupDialog(onDismiss = { showOpenDialog = false }, onOpen = { relay, id, inviteCode ->
            showOpenDialog = false
            onOpenGroup(relay, id, inviteCode)
        })
    }
}

@Composable
private fun GroupEntryRow(
    relayUrl: String,
    groupId: String,
    metadata: Nip29.GroupMetadata?,
    members: List<String>,
    saved: Boolean,
    onToggleSaved: () -> Unit,
    onClick: () -> Unit,
    onFetchPreview: suspend (String, String) -> GroupPreview?,
    eventRepository: EventRepository
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.weight(1f)) {
            GroupCard(relayUrl, groupId, metadata, members, onClick, onFetchPreview, eventRepository)
        }
        IconButton(onClick = onToggleSaved) {
            Icon(
                imageVector = if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                contentDescription = if (saved) "Rimuovi dai salvati" else "Salva gruppo",
                tint = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EmptyGroupMessage(message: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LoadingGroups() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun CreateNip29GroupDialog(
    signerAvailable: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String, String, Boolean, Boolean, Boolean, Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var relay by remember { mutableStateOf(Nip29.DEFAULT_GROUP_RELAYS.first()) }
    var relayMenu by remember { mutableStateOf(false) }
    var isPrivate by remember { mutableStateOf(false) }
    var isClosed by remember { mutableStateOf(false) }
    var isRestricted by remember { mutableStateOf(false) }
    var isHidden by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Crea gruppo NIP-29") },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nome del gruppo") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { relayMenu = true }) { Text("Relay: $relay") }
                DropdownMenu(expanded = relayMenu, onDismissRequest = { relayMenu = false }) {
                    Nip29.DEFAULT_GROUP_RELAYS.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option) },
                            leadingIcon = { Icon(Icons.Outlined.Hub, contentDescription = null) },
                            onClick = { relay = option; relayMenu = false }
                        )
                    }
                }
                GroupCreateSwitch("Privato", "Solo i membri possono leggere i messaggi", isPrivate) { isPrivate = it }
                GroupCreateSwitch("Chiuso", "L'accesso richiede un invito", isClosed) { isClosed = it }
                GroupCreateSwitch("Scrittura riservata", "Solo i membri possono scrivere", isRestricted) { isRestricted = it }
                GroupCreateSwitch("Nascosto", "I metadati non sono visibili ai non membri", isHidden) { isHidden = it }
                if (!signerAvailable) Text("Per creare un gruppo serve un account con firma attiva.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = signerAvailable && name.isNotBlank(),
                onClick = { onCreate(relay, name.trim(), isPrivate, isClosed, isRestricted, isHidden) }) { Text("Crea") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } }
    )
}

@Composable
private fun GroupCreateSwitch(title: String, description: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun OpenNip29GroupDialog(onDismiss: () -> Unit, onOpen: (String, String, String?) -> Unit) {
    var identifier by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Apri un gruppo") },
        text = {
            Column {
                OutlinedTextField(value = identifier, onValueChange = { identifier = it; error = null },
                    label = { Text("Link NIP-29, naddr o invito") }, modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parsed = Nip29.parseInviteLink(identifier)
                if (parsed == null) error = "Il link del gruppo non è valido."
                else onOpen(parsed.first, parsed.second, parsed.third)
            }) { Text("Apri") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annulla") } }
    )
}
