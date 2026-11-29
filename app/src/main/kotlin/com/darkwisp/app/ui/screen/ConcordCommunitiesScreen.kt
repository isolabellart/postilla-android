package com.darkwisp.app.ui.screen

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.darkwisp.app.nostr.Blossom
import com.darkwisp.app.repo.BlossomRepository
import com.darkwisp.app.repo.EventRepository
import com.darkwisp.app.ui.component.ProfilePicture
import com.vitorpamplona.crypto.aes.AESGCM
import com.vitorpamplona.crypto.random.RandomInstance
import com.vitorpamplona.quartz.concord.cord02Community.ImagePointer
import com.vitorpamplona.quartz.nip01Core.core.toHexKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.darkwisp.app.nostr.NostrSigner
import com.darkwisp.app.relay.RelayPool
import com.darkwisp.app.viewmodel.ConcordCommunityViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConcordCommunitiesScreen(
    viewModel: ConcordCommunityViewModel,
    relayPool: RelayPool,
    signer: NostrSigner?,
    blossomRepository: BlossomRepository,
    eventRepository: EventRepository,
    onOpenCommunity: (String) -> Unit,
    onBack: (() -> Unit)? = null,
    embedded: Boolean = false,
) {
    val communities by viewModel.communities.collectAsState()
    val communityIcons by viewModel.communityIcons.collectAsState()
    val creation by viewModel.creation.collectAsState()
    val join by viewModel.join.collectAsState()
    val invite by viewModel.invite.collectAsState()
    val directInvites by viewModel.directInvites.collectAsState()
    val hubDirectory by viewModel.hubDirectory.collectAsState()
    val discoveredIcons by viewModel.discoveredIcons.collectAsState()
    val discoveredBanners by viewModel.discoveredBanners.collectAsState()
    val directInviteIcons by viewModel.directInviteIcons.collectAsState()
    val membersByCommunity by viewModel.membersByCommunity.collectAsState()
    val channelsByCommunity by viewModel.channelsByCommunity.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isLoading by viewModel.isLoading.collectAsState()
    val communityListWarning by viewModel.communityListWarning.collectAsState()
    var showCreateDialog by rememberSaveable { mutableStateOf(false) }
    var showJoinDialog by rememberSaveable { mutableStateOf(false) }
    var showDirectInvitesDialog by rememberSaveable { mutableStateOf(false) }
    var showAddMenu by remember { mutableStateOf(false) }
    var inviteUrl by rememberSaveable { mutableStateOf("") }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var hubQuery by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var iconUri by remember { mutableStateOf<Uri?>(null) }
    var uploadingIcon by remember { mutableStateOf(false) }
    var iconUploadError by remember { mutableStateOf<String?>(null) }
    val iconPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        iconUri = uri
        iconUploadError = null
    }

    LaunchedEffect(signer?.pubkeyHex) {
        viewModel.init(relayPool, signer)
        viewModel.refreshDirectInvites(signer)
        viewModel.refreshHubDirectory()
    }

    LaunchedEffect(communities, signer?.pubkeyHex) {
        communities.forEach { community ->
            viewModel.loadCommunityIcon(community.id)
            viewModel.refreshChannels(community.id)
            viewModel.loadMembers(community.id, signer)
        }
    }

    LaunchedEffect(hubDirectory.entries) {
        hubDirectory.entries.forEach { entry ->
            viewModel.loadDiscoveredCommunityIcon(entry)
            viewModel.loadDiscoveredCommunityBanner(entry)
        }
    }

    LaunchedEffect(directInvites.invites) {
        directInvites.invites.forEach { viewModel.loadDirectInviteIcon(it.invite.communityId, it.invite.icon) }
    }
    LaunchedEffect(join.result?.communityId) {
        if (join.result != null) {
            showJoinDialog = false
            showDirectInvitesDialog = false
            inviteUrl = ""
        }
    }
    LaunchedEffect(creation.result?.communityId) {
        if (creation.result != null) {
            showCreateDialog = false
            name = ""
            description = ""
            iconUri = null
            iconUploadError = null
        }
    }
    LaunchedEffect(invite.url) {
        invite.url?.let { url ->
            try {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, url)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Share Concord invite"))
            } catch (_: Exception) {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("Concord invite link", url))
                Toast.makeText(
                    context,
                    if (clipboard != null) "Invite link copied to clipboard" else "Could not open the share sheet",
                    Toast.LENGTH_LONG,
                ).show()
            } finally {
                viewModel.clearInviteResult()
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (!embedded) {
                TopAppBar(
                    title = { Text("Communities") },
                    navigationIcon = {
                        if (onBack != null) {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            }
        },
        floatingActionButton = {
            Box {
                FloatingActionButton(
                    onClick = { showAddMenu = true },
                    containerColor = MaterialTheme.colorScheme.primary,
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Community actions")
                }
                DropdownMenu(
                    expanded = showAddMenu,
                    onDismissRequest = { showAddMenu = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Crea community") },
                        onClick = { showAddMenu = false; showCreateDialog = true },
                    )
                    DropdownMenuItem(
                        text = { Text("Unisciti a una community") },
                        onClick = { showAddMenu = false; showJoinDialog = true },
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("I miei gruppi", maxLines = 1) })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Scopri", maxLines = 1) })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Inviti", maxLines = 1) })
            }
            when (selectedTab) {
                0 -> {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { signer?.let(viewModel::refreshLocalCommunities) }, enabled = signer != null && !isLoading) {
                            if (isLoading) { CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }
                            Text("Aggiorna")
                        }
                    }
                    communityListWarning?.let { Text(it, modifier = Modifier.padding(horizontal = 14.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    when {
                        isLoading && communities.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        communities.isEmpty() -> Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text("I miei gruppi", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(8.dp))
                            Text("Non fai ancora parte di una Community. Puoi crearne una o unirti con un invito.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        else -> LazyColumn(Modifier.fillMaxSize()) {
                            items(communities, key = { it.id }) { community ->
                                val iconBytes = communityIcons[community.id]
                                val memberCount = membersByCommunity[community.id]?.members?.size
                                val channelCount = channelsByCommunity[community.id]?.size
                                Surface(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp).clickable { onOpenCommunity(community.id) }, shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)) {
                                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Surface(Modifier.size(52.dp), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                            Box(contentAlignment = Alignment.Center) {
                                                if (iconBytes != null) AsyncImage(model = iconBytes, contentDescription = community.name + " avatar", modifier = Modifier.fillMaxSize())
                                                else Text(community.name.take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                            }
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(community.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                            Text((memberCount?.let { it.toString() + " membri" } ?: "Membri non disponibili") + " · " + (channelCount?.let { it.toString() + " canali" } ?: "canali non sincronizzati"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        IconButton(enabled = !invite.isCreating && signer != null, onClick = { viewModel.createInviteLink(community.id, signer) }) {
                                            if (invite.isCreating) CircularProgressIndicator(modifier = Modifier.size(20.dp))
                                            else Icon(Icons.Outlined.Share, contentDescription = "Crea link di invito")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = hubQuery, onValueChange = { hubQuery = it }, modifier = Modifier.weight(1f), singleLine = true, label = { Text("Cerca Communities") })
                        IconButton(onClick = viewModel::refreshHubDirectory, enabled = !hubDirectory.isLoading) {
                            if (hubDirectory.isLoading) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Default.Add, contentDescription = "Aggiorna scoperta")
                        }
                    }
                    hubDirectory.error?.let { Text(it, modifier = Modifier.padding(horizontal = 14.dp, vertical = 3.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
                    val filteredEntries = hubDirectory.entries.filter { entry ->
                        hubQuery.isBlank() || entry.preview.name.contains(hubQuery, ignoreCase = true) || entry.category.contains(hubQuery, ignoreCase = true) || entry.preview.communityId.contains(hubQuery, ignoreCase = true)
                    }
                    when {
                        hubDirectory.isLoading && hubDirectory.entries.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        filteredEntries.isEmpty() -> Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text("Nessuna Community trovata", style = MaterialTheme.typography.titleMedium)
                            Text("La scoperta combina gli annunci Concord pubblicati sui tuoi relay con il catalogo pubblico Vector Hub.", modifier = Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        else -> LazyColumn(Modifier.fillMaxSize()) {
                            items(filteredEntries, key = { it.preview.communityId }) { entry ->
                                val preview = entry.preview
                                val iconBytes = discoveredIcons[preview.communityId.lowercase()]
                                val bannerBytes = discoveredBanners[preview.communityId.lowercase()]
                                val joined = communities.any { it.id.equals(preview.communityId, ignoreCase = true) }
                                Surface(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)) {
                                    Column {
                                        if (bannerBytes != null) {
                                            AsyncImage(
                                                model = bannerBytes,
                                                contentDescription = preview.name + " banner",
                                                modifier = Modifier.fillMaxWidth().height(104.dp),
                                                contentScale = ContentScale.Crop,
                                            )
                                        }
                                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Surface(Modifier.size(52.dp), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    if (iconBytes != null) AsyncImage(model = iconBytes, contentDescription = preview.name + " avatar", modifier = Modifier.fillMaxSize())
                                                    else Text(preview.name.take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                                }
                                            }
                                            Spacer(Modifier.width(12.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(preview.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                                preview.description?.takeIf { it.isNotBlank() }?.let {
                                                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                }
                                                val details = buildString {
                                                    if (entry.category.isNotBlank()) append(entry.category)
                                                    if (entry.memberCount != null) { if (isNotEmpty()) append(" · "); append(entry.memberCount.toString() + " membri") }
                                                    if (preview.channelCount > 0) { if (isNotEmpty()) append(" · "); append(preview.channelCount.toString() + " canali") }
                                                }
                                                Text(details.ifBlank { "Community Concord" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                                                val origins = listOfNotNull(
                                                    if (entry.listedOnNostr) "Nostr" else null,
                                                    if (entry.listedOnHub) "Vector Hub" else null,
                                                )
                                                if (origins.isNotEmpty()) Text(origins.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                if (entry.official) Text("Ufficiale Vector", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                            }
                                            TextButton(onClick = {
                                                if (joined) onOpenCommunity(preview.communityId)
                                                else { inviteUrl = preview.inviteUrl; showJoinDialog = true }
                                            }, enabled = signer != null) { Text(if (joined) "Apri" else "Unisciti") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    directInvites.error?.let { Text(it, modifier = Modifier.padding(14.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    join.error?.let { Text(it, modifier = Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    when {
                        directInvites.isLoading && directInvites.invites.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        directInvites.invites.isEmpty() -> Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text("Nessun invito in attesa", style = MaterialTheme.typography.titleMedium)
                            Text("Gli inviti accettati sono disponibili in I miei gruppi.", modifier = Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { viewModel.refreshDirectInvites(signer) }, enabled = signer != null) { Text("Aggiorna inviti") }
                        }
                        else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(directInvites.invites, key = { it.wrapId }) { opened ->
                                val inviterProfile = eventRepository.getProfileData(opened.sender)
                                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)) {
                                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            val inviteIcon = directInviteIcons[opened.invite.communityId.lowercase()]
                                            Surface(
                                                modifier = Modifier.size(48.dp),
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    if (inviteIcon != null) AsyncImage(model = inviteIcon, contentDescription = "Avatar " + opened.invite.name, modifier = Modifier.fillMaxSize())
                                                    else Text(opened.invite.name.take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                                }
                                            }
                                            Text(
                                                opened.invite.name.ifBlank { opened.invite.communityId.take(12) },
                                                modifier = Modifier.padding(start = 10.dp),
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            ProfilePicture(url = inviterProfile?.picture, size = 36)
                                            Text(inviterProfile?.displayString ?: "Invito da " + opened.sender.take(12) + "…", modifier = Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodySmall)
                                        }
                                        val channelNames = opened.invite.channels.map { it.name }.filter { it.isNotBlank() }
                                        if (channelNames.isNotEmpty()) Text(channelNames.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (opened.isExpired()) Text("Invito scaduto", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                            TextButton(enabled = !join.isJoining, onClick = { viewModel.declineDirectInvite(opened.wrapId) }) { Text("Rifiuta") }
                                            if (!opened.isExpired()) TextButton(enabled = signer != null && !join.isJoining, onClick = { viewModel.acceptDirectInvite(opened, signer) }) { Text(if (join.isJoining) "Accesso…" else "Accetta") }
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
    if (showJoinDialog) {
        AlertDialog(
            onDismissRequest = { if (!join.isJoining) showJoinDialog = false },
            title = { Text("Join a community") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Paste a Concord invite link from Vector or another member.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = inviteUrl,
                        onValueChange = { inviteUrl = it },
                        label = { Text("Invite link") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val pasted = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                            if (!pasted.isNullOrBlank()) inviteUrl = pasted.trim()
                        }) { Text("Paste from clipboard") }
                    }
                    if (join.error != null) {
                        Text(join.error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = inviteUrl.isNotBlank() && !join.isJoining && signer != null,
                    onClick = {
                        viewModel.clearJoinResult()
                        viewModel.joinCommunityFromInvite(inviteUrl.trim(), signer)
                    },
                ) {
                    if (join.isJoining) CircularProgressIndicator(modifier = Modifier.size(18.dp))
                    else Text("Join")
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!join.isJoining) showJoinDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { if (!creation.isCreating) showCreateDialog = false },
            title = { Text("Create a community") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (!com.darkwisp.app.ui.component.NsecPasteGuard.blockIfNsec(name, it)) name = it },
                        label = { Text("Community name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = description,
                        onValueChange = { if (!com.darkwisp.app.ui.component.NsecPasteGuard.blockIfNsec(description, it)) description = it },
                        label = { Text("Description (optional)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Surface(
                            modifier = Modifier.size(56.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                        ) {
                            if (iconUri != null) {
                                AsyncImage(model = iconUri, contentDescription = "Community icon preview",
                                    modifier = Modifier.fillMaxSize())
                            } else {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Image, contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Community icon", style = MaterialTheme.typography.labelLarge)
                            Text("Encrypted for community members", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = { iconPicker.launch("image/*") }) {
                                Text(if (iconUri == null) "Choose image" else "Change image")
                            }
                        }
                    }
                    iconUploadError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    if (creation.error != null) {
                        Text(creation.error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank() && !creation.isCreating && !uploadingIcon && signer != null,
                    onClick = {
                        viewModel.clearResult()
                        scope.launch {
                            uploadingIcon = true
                            iconUploadError = null
                            try {
                                val pointer = iconUri?.let { uri ->
                                    val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                                    val bytes = withContext(Dispatchers.IO) {
                                        context.contentResolver.openInputStream(uri)?.use { stream ->
                                            com.darkwisp.app.relay.HttpClientFactory.readBoundedBytes(
                                                stream,
                                                8 * 1024 * 1024,
                                                "Community icon must be smaller than 8 MB",
                                            )
                                        } ?: throw IllegalStateException("Could not read the selected icon")
                                    }
                                    require(bytes.isNotEmpty() && bytes.size <= 8 * 1024 * 1024) {
                                        "Community icon must be smaller than 8 MB"
                                    }
                                    val key = RandomInstance.bytes(32)
                                    val nonce = RandomInstance.bytes(16)
                                    val cipher = AESGCM(key, nonce)
                                    val encrypted = cipher.encrypt(bytes)
                                    val url = blossomRepository.uploadEncryptedBlob(encrypted, signer)
                                    ImagePointer(
                                        url = url,
                                        key = key.toHexKey(),
                                        nonce = nonce.toHexKey(),
                                        hash = Blossom.sha256Hex(bytes),
                                    )
                                }
                                viewModel.createCommunity(
                                    signer,
                                    name.trim(),
                                    description.trim().ifBlank { null },
                                    icon = pointer,
                                )
                            } catch (error: Exception) {
                                iconUploadError = error.message ?: "Community icon upload failed"
                            } finally {
                                uploadingIcon = false
                            }
                        }
                    },
                ) {
                    if (creation.isCreating || uploadingIcon) CircularProgressIndicator(modifier = Modifier.size(18.dp))
                    else Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { if (!creation.isCreating) showCreateDialog = false }) { Text("Cancel") }
            },
        )
    if (showDirectInvitesDialog) {
        AlertDialog(
            onDismissRequest = { if (!join.isJoining) showDirectInvitesDialog = false },
            title = { Text("Direct community invites") },
            text = {
                Column(modifier = Modifier.heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    directInvites.error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    if (directInvites.isLoading && directInvites.invites.isEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp))
                            Text("Checking your DM inbox relays…", modifier = Modifier.padding(start = 10.dp))
                        }
                    } else if (directInvites.invites.isEmpty()) {
                        Text("No pending Direct Invites were found on your configured inbox relays.")
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(directInvites.invites, key = { it.wrapId }) { opened ->
                                var inviterProfile by remember(opened.sender) {
                                    mutableStateOf(eventRepository.getProfileData(opened.sender))
                                }
                                LaunchedEffect(opened.sender) {
                                    if (inviterProfile == null) {
                                        eventRepository.requestProfileIfMissing(opened.sender)
                                        repeat(8) {
                                            if (inviterProfile == null) {
                                                kotlinx.coroutines.delay(750)
                                                inviterProfile = eventRepository.getProfileData(opened.sender)
                                            }
                                        }
                                    }
                                }
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text(
                                        opened.invite.name.ifBlank { opened.invite.communityId.take(12) },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        ProfilePicture(url = inviterProfile?.picture, size = 38)
                                        Column(modifier = Modifier.padding(start = 10.dp)) {
                                            Text(
                                                inviterProfile?.displayString ?: "Concord member",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Text(
                                                "Invited by ${opened.sender.take(16)}…",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Text(
                                        "Community ID: ${opened.invite.communityId.take(16)}…",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    val channelNames = opened.invite.channels.map { it.name }.filter { it.isNotBlank() }
                                    if (channelNames.isNotEmpty()) {
                                        Text(
                                            "Channels included: ${channelNames.joinToString(", ")}",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    Text(
                                        "This is a private CORD-05 invitation. Accepting adds the community keys to this account.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (opened.isExpired()) {
                                        Text(
                                            "Expired — this invite can no longer be accepted.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                        TextButton(
                                            enabled = !join.isJoining,
                                            onClick = { viewModel.declineDirectInvite(opened.wrapId) },
                                        ) { Text("Decline") }
                                        if (!opened.isExpired()) {
                                            TextButton(
                                                enabled = signer != null && !join.isJoining,
                                                onClick = { viewModel.acceptDirectInvite(opened, signer) },
                                            ) { Text(if (join.isJoining) "Joining…" else "Accept invite") }
                                        }
                                    }
                                    if (join.error != null) {
                                        Text(join.error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDirectInvitesDialog = false }) { Text("Close") }
            },
        )
    }
    }
}
