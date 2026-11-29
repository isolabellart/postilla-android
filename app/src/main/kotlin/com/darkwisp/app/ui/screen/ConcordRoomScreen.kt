package com.darkwisp.app.ui.screen

import android.content.Intent
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import androidx.core.content.FileProvider
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Poll
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Photo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.painterResource
import coil3.compose.AsyncImage
import com.darkwisp.app.R
import com.darkwisp.app.viewmodel.ConcordCommunityViewModel
import com.darkwisp.app.nostr.Blossom
import com.vitorpamplona.crypto.aes.AESGCM
import com.vitorpamplona.crypto.random.RandomInstance
import com.vitorpamplona.quartz.concord.cord02Community.ImagePointer
import com.vitorpamplona.quartz.nip01Core.core.hexToByteArray
import com.vitorpamplona.quartz.nip01Core.core.toHexKey
import com.vitorpamplona.quartz.concord.cord03Channels.ChannelChat
import com.vitorpamplona.quartz.nip92IMeta.IMetaTagBuilder
import com.vitorpamplona.quartz.nip17Dm.files.tags.EncryptionAlgo
import com.vitorpamplona.quartz.nip17Dm.files.tags.EncryptionKey
import com.vitorpamplona.quartz.nip17Dm.files.tags.EncryptionNonce
import com.vitorpamplona.quartz.nip94FileMetadata.tags.OriginalHashTag
import com.darkwisp.app.repo.EventRepository
import com.darkwisp.app.repo.BlossomRepository
import com.darkwisp.app.repo.TranslationRepository
import com.darkwisp.app.repo.TranslationState
import com.darkwisp.app.repo.TranslationStatus
import com.darkwisp.app.ui.component.EmojiReactionPopup
import com.darkwisp.app.ui.component.ProfilePicture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.MarkChatRead
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.ModeComment
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.darkwisp.app.concord.ConcordChatMessage
import com.darkwisp.app.concord.ConcordFileAttachment
import com.darkwisp.app.concord.CommunityChannelPlacement
import com.darkwisp.app.concord.ConcordCommunityRepository
import com.darkwisp.app.nostr.NostrSigner
import com.darkwisp.app.nostr.NostrEvent
import com.darkwisp.app.nostr.Nip88
import com.darkwisp.app.nostr.Nip19
import com.darkwisp.app.ui.theme.WispThemeColors
import com.vitorpamplona.quartz.concord.cord04Roles.ConcordPermissions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConcordRoomScreen(
    communityId: String,
    viewModel: ConcordCommunityViewModel,
    signer: NostrSigner?,
    eventRepository: EventRepository,
    translationRepository: TranslationRepository,
    blossomRepository: BlossomRepository,
    onBack: () -> Unit,
    onZapMessage: (String, String, String, String, Int) -> Unit = { _, _, _, _, _ -> },
    resolvedEmojis: Map<String, String> = emptyMap(),
    unicodeEmojis: List<String> = emptyList(),
    onOpenEmojiLibrary: (() -> Unit)? = null,
    onOpenProfile: (String) -> Unit = {},
    onBlockAuthor: (String) -> Unit = {},
    onReportMessage: (String, String, String, Int) -> Unit = { _, _, _, _ -> },
) {
    val communities by viewModel.communities.collectAsState()
    val channelsByCommunity by viewModel.channelsByCommunity.collectAsState()
    val channels = channelsByCommunity[communityId].orEmpty()
    val channelLayoutByCommunity by viewModel.channelLayoutByCommunity.collectAsState()
    val channelLayout = channelLayoutByCommunity[communityId].orEmpty()
    val visibleChannels = channels.filter { it.canViewChannel }.sortedWith(
        compareBy<ConcordCommunityRepository.CommunityChannel> { channelLayout[it.id]?.section.orEmpty().lowercase() }
            .thenBy { channelLayout[it.id]?.order ?: Int.MAX_VALUE }
            .thenBy { it.name.lowercase() },
    )
    val channelSyncByCommunity by viewModel.channelSyncByCommunity.collectAsState()
    val channelSync = channelSyncByCommunity[communityId] ?: ConcordCommunityViewModel.ChannelSyncState()
    val membersByCommunity by viewModel.membersByCommunity.collectAsState()
    val membersState = membersByCommunity[communityId] ?: ConcordCommunityViewModel.MembersState(communityId = communityId)
    val ownerMember = membersState.members.firstOrNull { it.isOwner }
    val ownerProfile = ownerMember?.let { eventRepository.getProfileData(it.pubkey) }
    val rolesByCommunity by viewModel.rolesByCommunity.collectAsState()
    val rolesState = rolesByCommunity[communityId] ?: ConcordCommunityViewModel.RolesState()
    val inviteState by viewModel.invite.collectAsState()
    val inviteLinksByCommunity by viewModel.inviteLinksByCommunity.collectAsState()
    val inviteLinksState = inviteLinksByCommunity[communityId] ?: ConcordCommunityViewModel.InviteLinksState(communityId = communityId)
    val communityIcons by viewModel.communityIcons.collectAsState()
    val communityBanners by viewModel.communityBanners.collectAsState()
    val hubDirectory by viewModel.hubDirectory.collectAsState()
    val communityIcon = communityIcons[communityId]
    val community = communities.firstOrNull { it.id == communityId }
    val isCommunityAdmin = rolesState.canManageRoles || membersState.members.any { it.pubkey == signer?.pubkeyHex && it.isOwner }
    var selectedChannelId by rememberSaveable(communityId) { mutableStateOf("") }
    val selectedChannel = visibleChannels.firstOrNull { it.id == selectedChannelId }
    val selectedChannelAccessible = selectedChannel?.let {
        it.canViewChannel && (!it.isPrivate || !it.privateKeyHex.isNullOrBlank())
    } ?: false
    // A partial authenticated snapshot may render readable group data, but it does
    // not authorize outbound actions. Sending and reactions require a verified relay
    // quorum plus the channel permission, private key and any restricted writer credential.
    val communityPausedByCommunity by viewModel.communityPausedByCommunity.collectAsState()
    val communityPaused = communityPausedByCommunity[communityId] == true
    val selectedChannelCanSend = selectedChannel?.let {
        !channelSync.isLoading &&
            channelSync.controlReady &&
            channelSync.controlComplete &&
            it.canSendMessages &&
            (!it.writeRestricted || it.writerCredential?.canSendMessages == true) &&
            (!it.isPrivate || !it.privateKeyHex.isNullOrBlank()) &&
            !communityPaused
    } ?: false
    val selectedChannelCanAttach = selectedChannelCanSend && selectedChannel?.canAttachFiles == true
    val selectedChannelCanReact = selectedChannel?.let {
        !channelSync.isLoading &&
            channelSync.controlReady &&
            channelSync.controlComplete &&
            it.canViewChannel &&
            it.canAddReactions &&
            !communityPaused &&
            (!it.isPrivate || !it.privateKeyHex.isNullOrBlank()) &&
            (!it.isLocked || it.writerCredential?.canAddReactions == true)
    } ?: false
    val restoringCommunityId by viewModel.restoringGeneralChannel.collectAsState()
    val generalChannelError by viewModel.generalChannelError.collectAsState()
    val messages = remember(communityId) { mutableStateListOf<ConcordChatMessage>() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val channelLatestActivity by viewModel.channelLatestActivity.collectAsState()
    val channelReadAt by viewModel.channelReadAt.collectAsState()
    val messageExpirationByCommunity by viewModel.messageExpirationByCommunity.collectAsState()
    val integrationSettingsByCommunity by viewModel.integrationSettingsByCommunity.collectAsState()
    val visibilityByCommunity by viewModel.visibilityByCommunity.collectAsState()
    val adminStateByCommunity by viewModel.adminStateByCommunity.collectAsState()
    val reportsByCommunity by viewModel.reportsByCommunity.collectAsState()
    val communityReports = reportsByCommunity[communityId]
    val adminState = adminStateByCommunity[communityId]
    var text by rememberSaveable(communityId) { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var sendError by remember { mutableStateOf<String?>(null) }
    var replyToMessage by remember(communityId) { mutableStateOf<ConcordChatMessage?>(null) }
    var inlineReplyMode by remember(communityId) { mutableStateOf(false) }
    var selectedThreadRoot by remember(communityId) { mutableStateOf<ConcordChatMessage?>(null) }
    var showThreadDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var loadingOlder by remember { mutableStateOf(false) }
    var suppressAutoScroll by remember { mutableStateOf(false) }
    var hiddenMessageIds by remember(communityId) { mutableStateOf<Set<String>>(emptySet()) }
    var selectedMessageForActions by remember(communityId) { mutableStateOf<ConcordChatMessage?>(null) }
    var showMessageJson by remember(communityId) { mutableStateOf(false) }
    var jsonTargetMessage by remember(communityId) { mutableStateOf<ConcordChatMessage?>(null) }
    var showReportMessageConfirm by remember(communityId) { mutableStateOf(false) }
    var showBlockAuthorConfirm by remember(communityId) { mutableStateOf(false) }
    var showModerationActions by remember(communityId) { mutableStateOf(false) }
    var showCommunityMenu by rememberSaveable(communityId) { mutableStateOf(false) }
    var showManageCommunityDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showCommunityInfoDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showSettingsDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var selectedSettingsTab by rememberSaveable(communityId) { mutableIntStateOf(0) }
    var showSyncDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showMentionsDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showThreadsDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showLeaveDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showEphemeralDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var selectedMessageExpiration by rememberSaveable(communityId) { mutableStateOf(0L) }
    var showIntegrationsDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showPauseDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showVisibilityDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var selectedVisibility by rememberSaveable(communityId) { mutableStateOf("private") }
    var showBannedDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showActivityDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showPendingApprovalsDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showSuspiciousDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showReportsDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showChannelLayoutDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var channelSectionDrafts by remember(communityId) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var channelOrderDrafts by remember(communityId) { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var integrationDraftRepo by rememberSaveable(communityId) { mutableStateOf("") }
    var integrationDraftRelease by rememberSaveable(communityId) { mutableStateOf("") }
    var reportTargetMessage by remember(communityId) { mutableStateOf<ConcordChatMessage?>(null) }
    var blockTargetMessage by remember(communityId) { mutableStateOf<ConcordChatMessage?>(null) }
    var messageReactionPickerExpanded by remember(communityId) { mutableStateOf(false) }
    var showAttachmentMenu by remember(communityId) { mutableStateOf(false) }
    var composerEmojiExpanded by remember(communityId) { mutableStateOf(false) }
    var showPollComposer by rememberSaveable(communityId) { mutableStateOf(false) }
    var pollQuestion by rememberSaveable(communityId) { mutableStateOf("") }
    var pollOptions by remember(communityId) { mutableStateOf(listOf("", "")) }
    var filePickerError by remember(communityId) { mutableStateOf<String?>(null) }
    val timelineMessages = messages.filter { (it.kind == 9 || it.kind == Nip88.KIND_POLL || it.kind == 1740) && it.id !in hiddenMessageIds }
    val selectedThreadReplies = messages.filter {
        it.kind == 1111 && selectedThreadRoot != null &&
            (it.rootId == selectedThreadRoot?.id || it.replyToId == selectedThreadRoot?.id)
    }.sortedBy { it.orderingAtMs }
    var showChannelMenu by rememberSaveable(communityId) { mutableStateOf(false) }
    var showMembersDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var memberSearchQuery by rememberSaveable(communityId) { mutableStateOf("") }
    var memberRoleFilter by rememberSaveable(communityId) { mutableStateOf("") }
    var showRolesDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showRoleEditorDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showMemberRolesDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var editingRoleId by rememberSaveable(communityId) { mutableStateOf<String?>(null) }
    var roleDraftName by rememberSaveable(communityId) { mutableStateOf("") }
    var roleDraftPosition by rememberSaveable(communityId) { mutableStateOf("1") }
    var roleDraftPermissions by remember(communityId) { mutableStateOf(ConcordPermissions.NONE) }
    var roleDialogError by remember { mutableStateOf<String?>(null) }
    var memberRolesTarget by remember(communityId) { mutableStateOf<ConcordCommunityRepository.CommunityMember?>(null) }
    var memberRoleSelection by remember(communityId) { mutableStateOf<Set<String>>(emptySet()) }
    var showDirectInviteDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showCreateChannelDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showManageChannelDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showRenameChannelDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showDeleteChannelDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var directInviteRecipient by rememberSaveable(communityId) { mutableStateOf("") }
    var newChannelName by rememberSaveable(communityId) { mutableStateOf("") }
    var newChannelPrivate by rememberSaveable(communityId) { mutableStateOf(false) }
    var renamedChannelName by rememberSaveable(communityId) { mutableStateOf("") }
    var managementError by remember { mutableStateOf<String?>(null) }
    var managementBusy by remember { mutableStateOf(false) }
    var showEditMetadataDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var showInviteLinksDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var pendingInviteRevocationToken by rememberSaveable(communityId) { mutableStateOf<String?>(null) }
    var metadataDraftName by rememberSaveable(communityId) { mutableStateOf("") }
    var metadataDraftDescription by rememberSaveable(communityId) { mutableStateOf("") }
    var metadataDraftRelays by rememberSaveable(communityId) { mutableStateOf("") }
    var metadataIconUri by remember(communityId) { mutableStateOf<Uri?>(null) }
    var metadataBannerUri by remember(communityId) { mutableStateOf<Uri?>(null) }
    val metadataIconPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { metadataIconUri = it }
    val metadataBannerPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { metadataBannerUri = it }
    val memberRoleOptions = remember(membersState.members) {
        buildList {
            if (membersState.members.any { it.isOwner }) add("Owner")
            addAll(membersState.members.flatMap { it.roleNames }.filter(String::isNotBlank))
        }.distinct().sorted()
    }
    val filteredMembers = remember(membersState.members, memberSearchQuery, memberRoleFilter) {
        membersState.members.filter { member ->
            val query = memberSearchQuery.trim()
            val profileName = eventRepository.getProfileData(member.pubkey)?.displayString.orEmpty()
            val matchesQuery = query.isBlank() ||
                member.pubkey.contains(query, ignoreCase = true) ||
                profileName.contains(query, ignoreCase = true)
            val matchesRole = memberRoleFilter.isBlank() ||
                (memberRoleFilter.equals("Owner", ignoreCase = true) && member.isOwner) ||
                member.roleNames.any { it.equals(memberRoleFilter, ignoreCase = true) }
            matchesQuery && matchesRole
        }
    }
    fun submitTextMessage() {
        val outgoing = text.trim()
        if (
            outgoing.isBlank() || sending || signer == null ||
            selectedChannelId.isBlank() || !selectedChannelAccessible || !selectedChannelCanSend
        ) return

        sending = true
        sendError = null
        scope.launch {
            try {
                val sent = viewModel.sendChannelMessage(
                    communityId = communityId,
                    channelId = selectedChannelId,
                    text = outgoing,
                    signer = signer,
                    replyTo = replyToMessage,
                    inlineReply = inlineReplyMode,
                )
                if (sent == null) {
                    sendError = "The relay did not confirm this message. Your draft has been kept."
                } else {
                    if (messages.none { it.id == sent.id }) messages.add(sent)
                    messages.sortBy { it.orderingAtMs }
                    text = ""
                    replyToMessage = null
                    inlineReplyMode = false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                sendError = error.message ?: "Message could not be sent. Your draft has been kept."
            } finally {
                sending = false
            }
        }
    }

    var showModerationDialog by rememberSaveable(communityId) { mutableStateOf(false) }
    var moderationTargetPubkey by rememberSaveable(communityId) { mutableStateOf<String?>(null) }
    var moderationAction by rememberSaveable(communityId) { mutableStateOf("") }
    var moderationRequiresRefounding by rememberSaveable(communityId) { mutableStateOf(false) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (
            uri != null && !sending && signer != null &&
            selectedChannelAccessible && selectedChannelCanAttach
        ) {
            scope.launch {
                sending = true
                sendError = null
                try {
                    val mimeType = context.contentResolver.getType(uri) ?: "image/jpeg"
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw IllegalStateException("Could not read the selected image")
                    }
                    require(bytes.isNotEmpty() && bytes.size <= 12 * 1024 * 1024) {
                        "Image must be smaller than 12 MB"
                    }
                    val key = RandomInstance.bytes(32)
                    val nonce = RandomInstance.bytes(16)
                    val cipher = AESGCM(key, nonce)
                    val encryptedBytes = cipher.encrypt(bytes)
                    val url = blossomRepository.uploadMedia(encryptedBytes, "application/octet-stream", "bin", signer)
                    val imeta = ChannelChat.encryptedImageImeta(
                        url = url,
                        mimeType = mimeType,
                        dim = null,
                        blurhash = null,
                        cipher = cipher,
                        originalHash = Blossom.sha256Hex(bytes),
                    )
                    val sent = viewModel.sendChannelMessage(
                        communityId,
                        selectedChannelId,
                        text.trim(),
                        signer,
                        imetas = listOf(imeta),
                        replyTo = replyToMessage,
                        inlineReply = inlineReplyMode,
                    )
                    if (sent == null) throw IllegalStateException("Image message was not confirmed by a relay")
                    if (messages.none { it.id == sent.id }) messages.add(sent)
                    messages.sortBy { it.orderingAtMs }
                    text = ""
                    replyToMessage = null
                } catch (error: Exception) {
                    sendError = error.message ?: "Image upload failed"
                } finally {
                    sending = false
                }
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && !sending && signer != null && selectedChannelAccessible && selectedChannelCanAttach) {
            scope.launch {
                sending = true
                sendError = null
                filePickerError = null
                try {
                    val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    val fileName = withContext(Dispatchers.IO) {
                        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        } ?: "allegato"
                    }
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readLimited(20 * 1024 * 1024) }
                            ?: throw IllegalStateException("Impossibile leggere il file selezionato")
                    }
                    require(bytes.isNotEmpty()) { "Il file selezionato è vuoto" }
                    val key = RandomInstance.bytes(32)
                    val nonce = RandomInstance.bytes(16)
                    val cipher = AESGCM(key, nonce)
                    val encryptedBytes = cipher.encrypt(bytes)
                    val url = blossomRepository.uploadMedia(encryptedBytes, "application/octet-stream", "bin", signer)
                    val imeta = IMetaTagBuilder(url).apply {
                        add("m", mimeType)
                        add("name", fileName.take(180))
                        add("size", bytes.size.toString())
                        add(EncryptionAlgo.TAG_NAME, cipher.name())
                        add(EncryptionKey.TAG_NAME, cipher.keyBytes.toHexKey())
                        add(EncryptionNonce.TAG_NAME, cipher.nonce.toHexKey())
                        add(OriginalHashTag.TAG_NAME, Blossom.sha256Hex(bytes))
                    }.build()
                    val sent = viewModel.sendChannelMessage(
                        communityId, selectedChannelId, text.trim(), signer,
                        imetas = listOf(imeta), replyTo = replyToMessage, inlineReply = inlineReplyMode,
                    )
                    if (sent == null) throw IllegalStateException("Il file non è stato confermato da un relay")
                    if (messages.none { it.id == sent.id }) messages.add(sent)
                    messages.sortBy { it.orderingAtMs }
                    text = ""
                    replyToMessage = null
                } catch (error: Exception) {
                    sendError = error.message ?: "Caricamento file non riuscito"
                } finally {
                    sending = false
                }
            }
        }
    }

    val cameraPicker = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bitmap ->
        if (bitmap != null && !sending && signer != null && selectedChannelAccessible && selectedChannelCanAttach) {
            val output = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output)
            val bytes = output.toByteArray()
            scope.launch {
                sending = true
                sendError = null
                try {
                    require(bytes.isNotEmpty() && bytes.size <= 12 * 1024 * 1024) { "Image must be smaller than 12 MB" }
                    val key = RandomInstance.bytes(32)
                    val nonce = RandomInstance.bytes(16)
                    val cipher = AESGCM(key, nonce)
                    val encryptedBytes = cipher.encrypt(bytes)
                    val url = blossomRepository.uploadMedia(encryptedBytes, "application/octet-stream", "bin", signer)
                    val imeta = ChannelChat.encryptedImageImeta(
                        url = url,
                        mimeType = "image/jpeg",
                        dim = null,
                        blurhash = null,
                        cipher = cipher,
                        originalHash = Blossom.sha256Hex(bytes),
                    )
                    val sent = viewModel.sendChannelMessage(
                        communityId, selectedChannelId, text.trim(), signer,
                        imetas = listOf(imeta), replyTo = replyToMessage, inlineReply = inlineReplyMode,
                    )
                    if (sent == null) throw IllegalStateException("Camera image was not confirmed by a relay")
                    if (messages.none { it.id == sent.id }) messages.add(sent)
                    messages.sortBy { it.orderingAtMs }
                    text = ""
                    replyToMessage = null
                } catch (error: Exception) {
                    sendError = error.message ?: "Camera image upload failed"
                } finally {
                    sending = false
                }
            }
        }
    }

    DisposableEffect(communityId) {
        onDispose { viewModel.stopChannelActivityWatchers(communityId) }
    }

    LaunchedEffect(communityId, channels) {
        viewModel.startChannelActivityWatchers(communityId)
    }

    LaunchedEffect(communityId, selectedChannelId) {
        if (selectedChannelId.isNotBlank()) viewModel.markChannelRead(communityId, selectedChannelId)
    }

    LaunchedEffect(communityId) {
        viewModel.loadCommunityBanner(communityId)
    }

    LaunchedEffect(communityId, community) {
        if (community != null) {
            viewModel.refreshChannels(communityId)
            viewModel.loadCommunityIcon(communityId)
        }
    }

    LaunchedEffect(communityId, visibleChannels, community?.generalChannelId) {
        if (selectedChannelId.isBlank() || visibleChannels.none { it.id == selectedChannelId }) {
            selectedChannelId = visibleChannels.firstOrNull { it.name.equals("general", ignoreCase = true) }?.id
                ?: visibleChannels.firstOrNull()?.id.orEmpty()
        }
    }

    LaunchedEffect(communityId, selectedChannelId) {
        messages.clear()
        if (selectedChannelId.isNotBlank()) {
            viewModel.observeChannel(communityId, selectedChannelId).collect { message ->
                if (messages.none { it.id == message.id }) {
                    messages.add(message)
                    messages.sortBy { it.orderingAtMs }
                }
            }
        }
    }

    LaunchedEffect(inviteState.url) {
        inviteState.url?.let { url ->
            try {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, url)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Share Concord invite link"))
            } catch (_: Exception) {
                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                    as? android.content.ClipboardManager
                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Concord invite link", url))
                android.widget.Toast.makeText(
                    context,
                    if (clipboard != null) "Invite link copied to clipboard" else "Could not open the share sheet",
                    android.widget.Toast.LENGTH_LONG,
                ).show()
            } finally {
                viewModel.clearInviteResult()
            }
        }
    }

    LaunchedEffect(communityId, community?.generalChannelId) {
        if (community != null && community.generalChannelId.isNullOrBlank()) {
            viewModel.restoreGeneralChannel(communityId)
        }
    }

    LaunchedEffect(selectedChannelId) {
        replyToMessage = null
        inlineReplyMode = false
        selectedThreadRoot = null
        showThreadDialog = false
    }

    // Keep the roster converged with the Guestbook and observed channel activity
    // while the management panel is open. The effect is cancelled on close, room
    // change or account switch; the ViewModel prevents overlapping reads.
    LaunchedEffect(showMembersDialog, communityId, signer?.pubkeyHex) {
        val activeSigner = signer
        if (showMembersDialog && activeSigner != null) {
            viewModel.refreshRoles(communityId, activeSigner)
            viewModel.loadMembers(communityId, activeSigner)
            while (true) {
                kotlinx.coroutines.delay(60_000L)
                viewModel.refreshRoles(communityId, activeSigner)
                viewModel.loadMembers(communityId, activeSigner)
            }
        }
    }

    LaunchedEffect(timelineMessages.size) {
        if (timelineMessages.isNotEmpty() && !suppressAutoScroll) {
            listState.animateScrollToItem((timelineMessages.size - 1).coerceAtLeast(0))
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = true,
        drawerContent = {
            ModalDrawerSheet {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    item {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 16.dp)) {
                            Text(
                                community?.name ?: "Concord community",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "${visibleChannels.size} channels · encrypted community",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    item { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
                    item {
                        Text(
                            "CHANNELS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 22.dp, top = 10.dp, bottom = 4.dp),
                        )
                    }
                    if (visibleChannels.isEmpty()) {
                        item {
                            Text(
                                "No channels loaded yet",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
                            )
                        }
                    }
                    visibleChannels.groupBy { channelLayout[it.id]?.section.orEmpty().trim() }
                        .forEach { (sectionName, sectionChannels) ->
                            if (sectionName.isNotBlank()) {
                                item(key = "drawer-section-$sectionName") {
                                    Text(
                                        sectionName.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(start = 22.dp, top = 10.dp, bottom = 4.dp),
                                    )
                                }
                            }
                            items(sectionChannels, key = { "drawer-${it.id}" }) { channel ->
                        NavigationDrawerItem(
                            label = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(channel.name, maxLines = 1, modifier = Modifier.weight(1f))
                                    val key = "${communityId.lowercase()}:${channel.id.lowercase()}"
                                    val unread = (channelLatestActivity[key] ?: 0L) > (channelReadAt[key] ?: 0L)
                                    if (unread) Box(Modifier.size(7.dp).background(Color(0xFFF08A32), CircleShape))
                                }
                            },
                            icon = {
                                Icon(
                                    if (channel.isPrivate) Icons.Default.Lock else Icons.Default.Tag,
                                    contentDescription = if (channel.isPrivate) "Private channel" else "Public channel",
                                )
                            },
                            selected = selectedChannelId == channel.id,
                            onClick = {
                                if (!channel.isPrivate || !channel.privateKeyHex.isNullOrBlank()) {
                                    selectedChannelId = channel.id
                                    scope.launch { drawerState.close() }
                                } else {
                                    android.widget.Toast.makeText(context, "This private channel key is not available on this account", android.widget.Toast.LENGTH_LONG).show()
                                }
                            },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                            }
                        }
                    item { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
                    item {
                        Text(
                            "COMMUNITY",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 22.dp, top = 10.dp, bottom = 4.dp),
                        )
                    }
                    if (signer != null) {
                        item {
                            NavigationDrawerItem(
                                label = { Text("Edit group details") },
                                icon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                selected = false,
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    metadataDraftName = community?.name.orEmpty()
                                    metadataDraftDescription = community?.description.orEmpty()
                                    metadataDraftRelays = community?.relays.orEmpty().joinToString("\n")
                                    metadataIconUri = null
                                    metadataBannerUri = null
                                    managementError = null
                                    showEditMetadataDialog = true
                                },
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                        }
                    }
                    item {
                        NavigationDrawerItem(
                            label = { Text("Manage roles") },
                            icon = { Icon(Icons.Default.Security, contentDescription = null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                showRolesDialog = true
                                roleDialogError = null
                                viewModel.refreshRoles(communityId, signer)
                            },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                    if (signer != null) {
                        item {
                            NavigationDrawerItem(
                                label = { Text("Manage public invite links") },
                                icon = { Icon(Icons.Default.Link, contentDescription = null) },
                                selected = false,
                                onClick = {
                                    scope.launch { drawerState.close() }
                                    showInviteLinksDialog = true
                                    viewModel.refreshInviteLinks(communityId, signer)
                                },
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                        }
                    }
                    item {
                        NavigationDrawerItem(
                            label = { Text("Members") },
                            icon = { Icon(Icons.Default.Group, contentDescription = null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                showMembersDialog = true
                                viewModel.loadMembers(communityId, signer)
                            },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                    item {
                        NavigationDrawerItem(
                            label = { Text("Invite by npub") },
                            icon = { Icon(Icons.Default.PersonAdd, contentDescription = null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                showDirectInviteDialog = true
                            },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                    item {
                        NavigationDrawerItem(
                            label = { Text(if (inviteState.isCreating) "Preparing invite link…" else "Share public invite link") },
                            icon = { Icon(Icons.Default.Link, contentDescription = null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                if (signer != null && !inviteState.isCreating) {
                                    viewModel.createInviteLink(communityId, signer)
                                } else if (signer == null) {
                                    android.widget.Toast.makeText(context, "A writable Nostr signer is required", android.widget.Toast.LENGTH_LONG).show()
                                }
                            },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                    item {
                        NavigationDrawerItem(
                            label = { Text("Create channel") },
                            icon = { Icon(Icons.Default.Add, contentDescription = null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                if (signer != null) {
                                    newChannelPrivate = false
                                    newChannelName = ""
                                    managementError = null
                                    showCreateChannelDialog = true
                                }
                                else android.widget.Toast.makeText(context, "A writable Nostr signer is required", android.widget.Toast.LENGTH_LONG).show()
                            },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                    item {
                        NavigationDrawerItem(
                            label = { Text("Manage selected channel") },
                            icon = { Icon(Icons.Default.Edit, contentDescription = null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                selectedChannel?.let {
                                    if (signer != null) {
                                        renamedChannelName = it.name
                                        showManageChannelDialog = true
                                        managementError = null
                                    } else {
                                        android.widget.Toast.makeText(context, "A writable Nostr signer is required", android.widget.Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                    item {
                        NavigationDrawerItem(
                            label = { Text("Refresh channels") },
                            icon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                            selected = false,
                            onClick = {
                                scope.launch { drawerState.close() }
                                viewModel.refreshChannels(communityId)
                            },
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                }
            }
        },
    ) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (communityIcon != null) {
                            AsyncImage(
                                model = communityIcon,
                                contentDescription = "Community icon",
                                modifier = Modifier.size(40.dp),
                            )
                        }
                        Column {
                            Text(community?.name ?: communityId.take(12), style = MaterialTheme.typography.titleMedium)
                            Text("#" + (selectedChannel?.name ?: "general") + " · Concord", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { scope.launch { drawerState.open() } }) {
                        Icon(Icons.Default.Menu, contentDescription = "Open channels and community navigation")
                    }
                    Box {
                        IconButton(onClick = { showCommunityMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Community actions")
                        }
                        DropdownMenu(
                            expanded = showCommunityMenu,
                            onDismissRequest = { showCommunityMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("Gestisci Community") },
                                leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                onClick = { showCommunityMenu = false; if (isCommunityAdmin) showManageCommunityDialog = true else showCommunityInfoDialog = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Segna tutto come letto") },
                                leadingIcon = { Icon(Icons.Default.MarkChatRead, contentDescription = null) },
                                onClick = { showCommunityMenu = false; viewModel.markAllChannelsRead(communityId) },
                            )
                            DropdownMenuItem(
                                text = { Text("Menzioni") },
                                leadingIcon = { Icon(Icons.Default.AlternateEmail, contentDescription = null) },
                                onClick = { showCommunityMenu = false; showMentionsDialog = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Thread") },
                                leadingIcon = { Icon(Icons.Outlined.ModeComment, contentDescription = null) },
                                onClick = { showCommunityMenu = false; showThreadsDialog = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Membri") },
                                leadingIcon = { Icon(Icons.Default.Group, contentDescription = null) },
                                onClick = { showCommunityMenu = false; showMembersDialog = true; viewModel.loadMembers(communityId, signer) },
                            )
                            DropdownMenuItem(
                                text = { Text("Invita persone") },
                                leadingIcon = { Icon(Icons.Default.PersonAdd, contentDescription = null) },
                                enabled = signer != null,
                                onClick = { showCommunityMenu = false; showDirectInviteDialog = true },
                            )
                            DropdownMenuItem(
                                text = { Text("Sincronizzazione e relay") },
                                leadingIcon = { Icon(Icons.Default.Sync, contentDescription = null) },
                                onClick = { showCommunityMenu = false; showSyncDialog = true; viewModel.refreshChannels(communityId) },
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Abbandona Community") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null) },
                                onClick = { showCommunityMenu = false; showLeaveDialog = true },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .imePadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    if (selectedChannel != null && !selectedChannelCanSend) {
                        val accessMessage = when {
                            !selectedChannel.canSendMessages ->
                                "This account does not have SEND_MESSAGES permission in this channel."
                            selectedChannel.writeRestricted &&
                                selectedChannel.writerCredential?.canSendMessages != true ->
                                "Writer access is not ready for this account yet."
                            selectedChannel.isPrivate && selectedChannel.privateKeyHex.isNullOrBlank() ->
                                "The private channel key is not available on this account."
                            channelSync.isLoading ->
                                "Concord is still synchronizing this channel."
                            !channelSync.controlReady ->
                                "A verified Control Plane snapshot is not available yet."
                            !channelSync.controlComplete ->
                                "The Control Plane relay quorum is not verified. Sending is paused."
                            else -> "Channel access is not ready for this account."
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 3.dp, bottom = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    accessMessage,
                                    modifier = Modifier.weight(1f),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 2,
                                )
                                TextButton(
                                    enabled = !channelSync.isLoading,
                                    onClick = { viewModel.refreshChannels(communityId) },
                                ) { Text("Retry") }
                            }
                        }
                    }
                    sendError?.let {
                        Text(
                            it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            replyToMessage?.let { parent ->
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                if (inlineReplyMode) "Quoting a message" else "Replying to a message",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                            Text(
                                                parent.authorPubkey.take(16) + "…",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                        }
                                        TextButton(onClick = {
                                            replyToMessage = null
                                            inlineReplyMode = false
                                        }) { Text("Cancel") }
                                    }
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box {
                                    IconButton(
                                        enabled = !sending && signer != null && selectedChannelAccessible && selectedChannelCanSend,
                                        onClick = { showAttachmentMenu = true },
                                    ) { Icon(Icons.Default.Add, contentDescription = "Aggiungi contenuto") }
                                    DropdownMenu(expanded = showAttachmentMenu, onDismissRequest = { showAttachmentMenu = false }) {
                                        DropdownMenuItem(
                                            text = { Text("Foto dalla galleria") },
                                            leadingIcon = { Icon(Icons.Default.Image, contentDescription = null) },
                                            enabled = !sending && selectedChannelCanAttach,
                                            onClick = { showAttachmentMenu = false; imagePicker.launch("image/*") },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Foto dalla fotocamera") },
                                            leadingIcon = { Icon(Icons.Default.CameraAlt, contentDescription = null) },
                                            enabled = !sending && selectedChannelCanAttach,
                                            onClick = { showAttachmentMenu = false; cameraPicker.launch(null) },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("File") },
                                            leadingIcon = { Icon(Icons.Default.AttachFile, contentDescription = null) },
                                            enabled = !sending && selectedChannelCanAttach,
                                            onClick = { showAttachmentMenu = false; filePicker.launch("*/*") },
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Sondaggio") },
                                            leadingIcon = { Icon(Icons.Default.Poll, contentDescription = null) },
                                            enabled = !sending && selectedChannelCanSend,
                                            onClick = { showAttachmentMenu = false; showPollComposer = true },
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier.weight(1f)
                                        .heightIn(min = 42.dp, max = 112.dp)
                                        .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp))
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    BasicTextField(
                                        value = text,
                                        onValueChange = { text = it; sendError = null },
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = signer != null && selectedChannelAccessible,
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                                        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                                        maxLines = 6,
                                        decorationBox = { innerTextField ->
                                            Box {
                                                if (text.isBlank()) {
                                                    Text(
                                                        "Scrivi in #" + (selectedChannel?.name ?: "general"),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        maxLines = 1,
                                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                                    )
                                                }
                                                innerTextField()
                                            }
                                        },
                                    )
                                }
                                Box {
                                    IconButton(
                                        enabled = signer != null && selectedChannelAccessible,
                                        onClick = { composerEmojiExpanded = true },
                                    ) { Icon(Icons.Default.EmojiEmotions, contentDescription = "Inserisci emoji", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                                    if (composerEmojiExpanded) {
                                        EmojiReactionPopup(
                                            onSelect = { emoji -> text += emoji; composerEmojiExpanded = false },
                                            onDismiss = { composerEmojiExpanded = false },
                                            resolvedEmojis = resolvedEmojis,
                                            unicodeEmojis = unicodeEmojis,
                                            onOpenEmojiLibrary = onOpenEmojiLibrary,
                                        )
                                    }
                                }
                                if (text.isNotBlank()) {
                                    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.primary) {
                                        IconButton(
                                            enabled = !sending && signer != null && selectedChannelAccessible && selectedChannelCanSend,
                                            onClick = { submitTextMessage() },
                                        ) {
                                            if (sending) CircularProgressIndicator(modifier = Modifier.size(20.dp))
                                            else Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Invia messaggio", tint = MaterialTheme.colorScheme.onPrimary)
                                        }
                                    }
                                } else {
                                    Spacer(Modifier.size(44.dp))
                                }
                            }
                        }
                    }
                }
            }
        },

    ) { padding ->
        if (community == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(
                    "This community is not in the current membership list. Refresh the Concord list and reopen it.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        } else if (community.generalChannelId.isNullOrBlank()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (restoringCommunityId == communityId) {
                    CircularProgressIndicator()
                    Text(
                        "Restoring the #general channel from the Concord Control Plane…",
                        modifier = Modifier.padding(top = 12.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text(
                        generalChannelError
                            ?: "The #general channel key is not cached on this device.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(
                        onClick = {
                            viewModel.clearGeneralChannelError()
                            viewModel.restoreGeneralChannel(communityId)
                        },
                    ) { Text("Retry channel recovery") }
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                val syncMessage = when {
                    channelSync.isLoading -> "Synchronizing Concord channels…"
                    channelSync.error != null -> "Channel synchronization warning: ${channelSync.error}"
                    channelSync.controlRequested == 0 ->
                        "The channel catalogue has not yet been synchronized for this account."
                    !channelSync.controlReady ->
                        "No authenticated Control Plane snapshot is available yet. Refresh the channel list and check the community relays."
                    !channelSync.controlComplete ->
                        "The Control Plane snapshot is readable, but its relay quorum is not verified (${channelSync.controlResponded}/${channelSync.controlRequested}). Channels remain read-only until permissions are confirmed."
                    selectedChannel?.writeRestricted == true &&
                        selectedChannel.writerCredential?.canSendMessages != true ->
                        "This channel requires a current CORD-03 writer delivery for this account. Refresh channel access."
                    else -> null
                }
                syncMessage?.let { message ->
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                message,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(
                                enabled = !channelSync.isLoading,
                                onClick = { viewModel.refreshChannels(communityId) },
                            ) { Text("Retry") }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            memberSearchQuery = ""
                            memberRoleFilter = ""
                            showMembersDialog = true
                            viewModel.loadMembers(communityId, signer)
                        },
                        label = { Text("Members") },
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            showRolesDialog = true
                            roleDialogError = null
                            viewModel.refreshRoles(communityId, signer)
                        },
                        label = { Text("Roles") },
                    )
                    FilterChip(
                        selected = false,
                        onClick = { showDirectInviteDialog = true },
                        label = { Text("Invite") },
                    )
                    FilterChip(
                        selected = false,
                        enabled = signer != null,
                        onClick = {
                            newChannelPrivate = false
                            newChannelName = ""
                            managementError = null
                            showCreateChannelDialog = true
                        },
                        label = { Text("Create channel") },
                    )
                }
                if (channels.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        visibleChannels.forEach { channel ->
                            FilterChip(
                                selected = selectedChannelId == channel.id,
                                enabled = channel.canViewChannel &&
                                    (!channel.isPrivate || !channel.privateKeyHex.isNullOrBlank()),
                                onClick = { selectedChannelId = channel.id },
                                label = {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text((if (channel.isPrivate) "🔒 " else "# ") + channel.name, maxLines = 1)
                                        val key = "${communityId.lowercase()}:${channel.id.lowercase()}"
                                        val unread = (channelLatestActivity[key] ?: 0L) > (channelReadAt[key] ?: 0L)
                                        if (unread) Box(Modifier.size(7.dp).background(Color(0xFFF08A32), CircleShape))
                                    }
                                },
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                inviteState.error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }
                managementError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }
                if (selectedChannel != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            (if (selectedChannel.isPrivate) "🔒 " else "# ") + selectedChannel.name,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Box {
                            IconButton(onClick = { showChannelMenu = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "Channel actions")
                            }
                            DropdownMenu(
                                expanded = showChannelMenu,
                                onDismissRequest = { showChannelMenu = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Rename channel") },
                                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                    enabled = signer != null,
                                    onClick = {
                                        showChannelMenu = false
                                        renamedChannelName = selectedChannel.name
                                        showManageChannelDialog = true
                                        managementError = null
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Delete channel") },
                                    leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                                    enabled = signer != null && !selectedChannel.name.equals("general", ignoreCase = true),
                                    onClick = {
                                        showChannelMenu = false
                                        showDeleteChannelDialog = true
                                        managementError = null
                                    },
                                )
                            }
                        }
                    }
                }
                if (communityPaused) {
                    Text(
                        "Community in pausa su Postilla · la scrittura è sospesa",
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (selectedChannel?.isPrivate == true && selectedChannel.privateKeyHex.isNullOrBlank()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "This private channel is listed, but its access key is not present in this membership.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else if (timelineMessages.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(
                            if (loadingOlder) "Loading Concord history…" else "No messages in this channel yet. Waiting for relay history…",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(
                                enabled = !loadingOlder,
                                onClick = {
                                    scope.launch {
                                        loadingOlder = true
                                        suppressAutoScroll = true
                                        try {
                                            val older = viewModel.loadOlderChannelMessages(communityId, selectedChannelId)
                                            older.forEach { if (messages.none { existing -> existing.id == it.id }) messages.add(it) }
                                            messages.sortBy { it.orderingAtMs }
                                        } catch (error: Exception) {
                                            sendError = error.message ?: "Could not load older messages"
                                        } finally {
                                            loadingOlder = false
                                            suppressAutoScroll = false
                                        }
                                    }
                                },
                            ) {
                                if (loadingOlder) CircularProgressIndicator(modifier = Modifier.size(16.dp))
                                else Text("Load older messages")
                            }
                        }
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                items(timelineMessages, key = { it.id }) { message ->
                    val ownMessage = message.authorPubkey == signer?.pubkeyHex
                    var profile by remember(message.authorPubkey) {
                        mutableStateOf(eventRepository.getProfileData(message.authorPubkey))
                    }
                    var showTranslated by remember(message.id) { mutableStateOf(false) }
                    val translation by translationRepository.stateFor(message.id)
                        .collectAsState(initial = TranslationState())
                    var decryptedImage by remember(message.id) { mutableStateOf<ByteArray?>(null) }
                    var imageLoadFailed by remember(message.id) { mutableStateOf(false) }
                    var downloadingFile by remember(message.id) { mutableStateOf(false) }
                    var fileOpenError by remember(message.id) { mutableStateOf<String?>(null) }
                    LaunchedEffect(message.id, message.imageAttachments) {
                        val attachment = message.imageAttachments.firstOrNull()
                        if (attachment != null && decryptedImage == null && !imageLoadFailed) {
                            runCatching {
                                require(attachment.algo.equals("aes-gcm", ignoreCase = true)) {
                                    "Unsupported Concord image encryption algorithm"
                                }
                                require(attachment.url.startsWith("https://", ignoreCase = true)) {
                                    "Concord image URL must use HTTPS"
                                }
                                val ciphertext = withContext(Dispatchers.IO) {
                                    val connection = java.net.URL(attachment.url).openConnection()
                                    connection.connectTimeout = 8_000
                                    connection.readTimeout = 15_000
                                    require(connection.contentLengthLong <= 16L * 1024 * 1024 || connection.contentLengthLong < 0) {
                                        "Concord image exceeds the 16 MB download limit"
                                    }
                                    connection.getInputStream().use { it.readBytes() }.also {
                                        require(it.size <= 16 * 1024 * 1024) { "Concord image exceeds the 16 MB download limit" }
                                    }
                                }
                                val plain = AESGCM(attachment.key, attachment.nonce).decryptOrNull(ciphertext)
                                    ?: throw IllegalStateException("Image decryption failed")
                                val expectedHash = attachment.originalHash
                                if (!expectedHash.isNullOrBlank() &&
                                    !Blossom.sha256Hex(plain).equals(expectedHash, ignoreCase = true)
                                ) throw IllegalStateException("Image integrity check failed")
                                decryptedImage = plain
                            }.onFailure { imageLoadFailed = true }
                        }
                    }
                    LaunchedEffect(message.authorPubkey) {
                        if (profile == null) {
                            eventRepository.requestProfileIfMissing(message.authorPubkey)
                            repeat(12) {
                                if (profile == null) {
                                    kotlinx.coroutines.delay(750)
                                    profile = eventRepository.getProfileData(message.authorPubkey)
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        horizontalArrangement = if (ownMessage) Arrangement.End else Arrangement.Start,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (ownMessage) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(0.88f).combinedClickable(
                                onClick = {},
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    selectedMessageForActions = message
                                    messageReactionPickerExpanded = false
                                    showModerationActions = false
                                },
                            ),
                        ) {
                            Column(Modifier.padding(horizontal = 13.dp, vertical = 9.dp)) {
                                val visibleText = message.imageAttachments.fold(message.content) { content, attachment ->
                                    content.replace(attachment.url, "").trim()
                                }
                                val isTranslating = translation.status == TranslationStatus.IDENTIFYING_LANGUAGE ||
                                    translation.status == TranslationStatus.DOWNLOADING_MODEL ||
                                    translation.status == TranslationStatus.TRANSLATING
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    ProfilePicture(url = profile?.picture, size = 30)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            profile?.displayString ?: message.authorPubkey.take(12),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                        )
                                        val authorMember = membersState.members.firstOrNull { it.pubkey.equals(message.authorPubkey, ignoreCase = true) }
                                        val roleLabel = when {
                                            authorMember?.isOwner == true -> "Proprietario"
                                            !authorMember?.roleNames.isNullOrEmpty() -> authorMember!!.roleNames.joinToString(" · ")
                                            else -> "Membro"
                                        }
                                        val clientLabel = concordMessageClientLabel(message.rawRumorJson)
                                        Text(
                                            "$roleLabel · ${concordMessageTimeLabel(message.createdAt)} · $clientLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                    if (visibleText.isNotBlank()) {
                                        IconButton(
                                            enabled = !isTranslating && translation.status != TranslationStatus.SAME_LANGUAGE,
                                            modifier = Modifier.size(28.dp),
                                            onClick = {
                                                if (translation.status == TranslationStatus.DONE) {
                                                    showTranslated = !showTranslated
                                                } else {
                                                    translationRepository.translateWithDeepL(message.id, visibleText)
                                                }
                                            },
                                        ) {
                                            if (isTranslating) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(15.dp),
                                                    strokeWidth = 1.5.dp,
                                                )
                                            } else {
                                                Icon(
                                                    Icons.Outlined.Translate,
                                                    contentDescription = when {
                                                        translation.status == TranslationStatus.ERROR -> "Retry DeepL translation"
                                                        translation.status == TranslationStatus.DONE && showTranslated -> "Show original message"
                                                        translation.status == TranslationStatus.DONE -> "Show translated message"
                                                        translation.status == TranslationStatus.SAME_LANGUAGE -> "Message already in this language"
                                                        else -> "Translate with DeepL"
                                                    },
                                                    tint = when {
                                                        translation.status == TranslationStatus.ERROR -> MaterialTheme.colorScheme.error
                                                        showTranslated -> MaterialTheme.colorScheme.primary
                                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                    },
                                                    modifier = Modifier.size(17.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                                if (message.kind == 1740) {
                                    val timerSeconds = remember(message.id) {
                                        runCatching {
                                            NostrEvent.fromJson(message.rawRumorJson).tags
                                                .firstOrNull { it.size >= 2 && it[0] == "timer" }?.get(1)?.toLongOrNull() ?: 0L
                                        }.getOrDefault(0L)
                                    }
                                    val timerLabel = when (timerSeconds) { 0L -> "disattivato"; 86_400L -> "1 giorno"; 604_800L -> "7 giorni"; 2_592_000L -> "30 giorni"; else -> "aggiornato" }
                                    Text(
                                        (profile?.displayString ?: "Un amministratore") + " ha impostato i messaggi effimeri: $timerLabel",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else if (message.kind == Nip88.KIND_POLL) {
                                    val pollEvent = remember(message.id) { runCatching { NostrEvent.fromJson(message.rawRumorJson) }.getOrNull() }
                                    val options = pollEvent?.let(Nip88::parsePollOptions).orEmpty()
                                    val pollResponses = messages.filter { it.kind == Nip88.KIND_POLL_RESPONSE && it.replyToId == message.id }
                                    val hasVoted = pollResponses.any { it.authorPubkey.equals(signer?.pubkeyHex, ignoreCase = true) }
                                    val ended = pollEvent?.let(Nip88::isPollEnded) ?: false
                                    if (visibleText.isNotBlank()) Text(visibleText, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    if (options.isEmpty()) {
                                        Text("Sondaggio non leggibile in questa versione.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else {
                                        options.forEach { option ->
                                            val voters = pollResponses.filter { response ->
                                                runCatching {
                                                    Nip88.getResponseOptionIds(NostrEvent.fromJson(response.rawRumorJson)).contains(option.id)
                                                }.getOrDefault(false)
                                            }.map { it.authorPubkey }.distinct()
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(option.label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                                Text(voters.size.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                if (!hasVoted && !ended && signer != null) {
                                                    TextButton(
                                                        enabled = !sending && selectedChannelCanSend,
                                                        onClick = {
                                                            val tags = Nip88.buildResponseTags(message.id, listOf(option.id))
                                                                .map { it.toTypedArray() }.toTypedArray()
                                                            scope.launch {
                                                                sending = true
                                                                sendError = null
                                                                try {
                                                                    val vote = viewModel.sendChannelMessage(
                                                                        communityId = communityId,
                                                                        channelId = selectedChannelId,
                                                                        text = "",
                                                                        signer = signer,
                                                                        extraTags = tags,
                                                                        kind = Nip88.KIND_POLL_RESPONSE,
                                                                    ) ?: throw IllegalStateException("Il voto non è stato confermato da un relay")
                                                                    if (messages.none { it.id == vote.id }) messages.add(vote)
                                                                    messages.sortBy { it.orderingAtMs }
                                                                } catch (error: Exception) {
                                                                    sendError = error.message ?: "Invio del voto non riuscito"
                                                                } finally {
                                                                    sending = false
                                                                }
                                                            }
                                                        },
                                                    ) { Text("Vota") }
                                                }
                                            }
                                        }
                                        Text(
                                            when { ended -> "Sondaggio concluso"; hasVoted -> "Hai già votato"; else -> "Sondaggio · scelta singola" },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                } else if (visibleText.isNotBlank()) {
                                    Text(
                                        if (showTranslated && translation.status == TranslationStatus.DONE) translation.translatedText else visibleText,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                                if (message.imageAttachments.isNotEmpty()) {
                                    when {
                                        decryptedImage != null -> AsyncImage(
                                            model = decryptedImage,
                                            contentDescription = "Encrypted Concord image",
                                            modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp).padding(top = 8.dp),
                                        )
                                        imageLoadFailed -> Text(
                                            "Image unavailable or failed its integrity check",
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                        else -> Row(verticalAlignment = Alignment.CenterVertically) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp))
                                            Text("Decrypting image…", modifier = Modifier.padding(start = 8.dp),
                                                style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                if (message.fileAttachments.isNotEmpty()) {
                                    message.fileAttachments.forEach { attachment ->
                                        Surface(
                                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(Icons.Default.AttachFile, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
                                                    Text(attachment.fileName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 2)
                                                    Text(
                                                        attachment.sizeBytes?.let { String.format(java.util.Locale.getDefault(), "%.1f KB", it / 1024.0) } ?: attachment.mimeType,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                                TextButton(
                                                    enabled = !downloadingFile,
                                                    onClick = {
                                                        scope.launch {
                                                            downloadingFile = true
                                                            fileOpenError = null
                                                            try {
                                                                require(attachment.url.startsWith("https://", ignoreCase = true)) { "Il file deve essere scaricato da HTTPS" }
                                                                require(attachment.algo.equals("aes-gcm", ignoreCase = true)) { "Algoritmo di cifratura non supportato" }
                                                                val ciphertext = withContext(Dispatchers.IO) {
                                                                    val connection = java.net.URL(attachment.url).openConnection()
                                                                    connection.connectTimeout = 8_000
                                                                    connection.readTimeout = 20_000
                                                                    connection.getInputStream().use { it.readLimited(20 * 1024 * 1024) }
                                                                }
                                                                val plain = AESGCM(attachment.key, attachment.nonce).decryptOrNull(ciphertext)
                                                                    ?: throw IllegalStateException("Decifratura del file non riuscita")
                                                                if (!attachment.originalHash.isNullOrBlank() &&
                                                                    !Blossom.sha256Hex(plain).equals(attachment.originalHash, ignoreCase = true)
                                                                ) throw IllegalStateException("Verifica d'integrità del file non riuscita")
                                                                val directory = File(context.filesDir, "concord-attachments").apply { mkdirs() }
                                                                val safeName = attachment.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100).ifBlank { "allegato" }
                                                                val output = File(directory, "${message.id.take(12)}-$safeName")
                                                                withContext(Dispatchers.IO) { output.writeBytes(plain) }
                                                                val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", output)
                                                                val openIntent = Intent(Intent.ACTION_VIEW).apply {
                                                                    setDataAndType(contentUri, attachment.mimeType)
                                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                                }
                                                                context.startActivity(Intent.createChooser(openIntent, "Apri allegato"))
                                                            } catch (error: Exception) {
                                                                fileOpenError = error.message ?: "Impossibile aprire il file"
                                                            } finally {
                                                                downloadingFile = false
                                                            }
                                                        }
                                                    },
                                                ) {
                                                    if (downloadingFile) CircularProgressIndicator(modifier = Modifier.size(16.dp))
                                                    else Text("Apri")
                                                }
                                            }
                                        }
                                        fileOpenError?.let {
                                            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                                if (translation.status == TranslationStatus.ERROR) {
                                    Text(
                                        translation.errorMessage,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                if (message.kind == 1111) {
                                    Text(
                                        "↳ Thread reply",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                // One visible reaction per author and emoji; repeated relay copies
                                // or duplicate kind-7 events must not inflate the displayed total.
                                val reactions = messages.filter { it.kind == 7 && it.replyToId == message.id }
                                    .groupBy { it.content }
                                    .mapValues { (_, events) -> events.map { it.authorPubkey }.distinct().size }
                                val threadReplyCount = messages.count {
                                    it.kind == 1111 && (it.rootId == message.id || it.replyToId == message.id)
                                }
                                val zapReceipts = messages.filter {
                                    it.kind == 9735 &&
                                        it.zapTargetEventId == message.id &&
                                        it.zapRecipientPubkey.equals(message.authorPubkey, ignoreCase = true) &&
                                        it.zapTargetKind == message.kind &&
                                        it.zapPaymentHash != null
                                }.distinctBy { it.zapPaymentHash }
                                val zapCount = zapReceipts.size
                                val zapTotalSats = zapReceipts.sumOf { (it.zapAmountMsats ?: 0L) / 1000L }
                                var reactionPickerExpanded by remember(message.id) { mutableStateOf(false) }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(1.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    IconButton(
                                        onClick = {
                                            replyToMessage = message
                                            inlineReplyMode = false
                                        },
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Outlined.Reply,
                                            contentDescription = "Reply",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                    Box {
                                        IconButton(
                                            onClick = { reactionPickerExpanded = true },
                                            enabled = selectedChannelCanReact && signer != null,
                                            modifier = Modifier.size(30.dp),
                                        ) {
                                            Icon(
                                                Icons.Outlined.FavoriteBorder,
                                                contentDescription = "Choose reaction",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(17.dp),
                                            )
                                        }
                                        if (reactionPickerExpanded) {
                                            EmojiReactionPopup(
                                                onSelect = { emoji ->
                                                    scope.launch {
                                                        val ok = viewModel.sendChannelReaction(
                                                            communityId, selectedChannelId, message, emoji, signer,
                                                        )
                                                        if (!ok) sendError = "Reaction was not confirmed by a relay"
                                                    }
                                                },
                                                onDismiss = { reactionPickerExpanded = false },
                                                resolvedEmojis = resolvedEmojis,
                                                unicodeEmojis = unicodeEmojis,
                                                onOpenEmojiLibrary = onOpenEmojiLibrary,
                                            )
                                        }
                                    }
                                    if (reactions.isNotEmpty()) {
                                        Text(
                                            reactions.values.sum().toString(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (zapCount > 0) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_bolt),
                                                contentDescription = "Zap ricevuti",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Text(
                                                "$zapCount · $zapTotalSats sats",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            selectedThreadRoot = message
                                            showThreadDialog = true
                                        },
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Icon(
                                            Icons.Outlined.ModeComment,
                                            contentDescription = "Open comments and thread",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                    if (threadReplyCount > 0) {
                                        Text(
                                            threadReplyCount.toString(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            replyToMessage = message
                                            inlineReplyMode = true
                                        },
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Icon(
                                            Icons.Outlined.FormatQuote,
                                            contentDescription = "Quote",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Box(modifier = Modifier.weight(1f))
                                    IconButton(
                                        onClick = { onZapMessage(communityId, selectedChannelId, message.authorPubkey, message.id, message.kind) },
                                        enabled = signer != null && !ownMessage && selectedChannelCanSend,
                                        modifier = Modifier.size(30.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_bolt),
                                            contentDescription = "Invia zap privato al messaggio",
                                            // A zap action being available is not proof that a zap was received.
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(17.dp),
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
    }
    if (selectedMessageForActions != null) {
        val target = selectedMessageForActions!!
        ModalBottomSheet(
            onDismissRequest = {
                selectedMessageForActions = null
                messageReactionPickerExpanded = false
                showModerationActions = false
            },
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp)
                    .padding(horizontal = 12.dp).padding(bottom = 18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    "Azioni messaggio",
                    modifier = Modifier.padding(start = 14.dp, top = 2.dp, bottom = 8.dp),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Box {
                    DropdownMenuItem(
                        text = { Text("Emoji") },
                        leadingIcon = { Icon(Icons.Outlined.FavoriteBorder, contentDescription = null) },
                        enabled = selectedChannelCanReact && signer != null,
                        onClick = { messageReactionPickerExpanded = true },
                    )
                    if (messageReactionPickerExpanded) {
                        EmojiReactionPopup(
                            onSelect = { emoji ->
                                scope.launch {
                                    val ok = viewModel.sendChannelReaction(communityId, selectedChannelId, target, emoji, signer)
                                    if (!ok) sendError = "La reazione non è stata confermata da un relay"
                                }
                                selectedMessageForActions = null
                                messageReactionPickerExpanded = false
                            },
                            onDismiss = { messageReactionPickerExpanded = false },
                            resolvedEmojis = resolvedEmojis,
                            unicodeEmojis = unicodeEmojis,
                            onOpenEmojiLibrary = onOpenEmojiLibrary,
                        )
                    }
                }
                DropdownMenuItem(
                    text = { Text("Rispondi") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Reply, contentDescription = null) },
                    onClick = { replyToMessage = target; inlineReplyMode = false; selectedMessageForActions = null },
                )
                DropdownMenuItem(
                    text = { Text("Rispondi nel thread") },
                    leadingIcon = { Icon(Icons.Outlined.ModeComment, contentDescription = null) },
                    onClick = { selectedThreadRoot = target; showThreadDialog = true; selectedMessageForActions = null },
                )
                DropdownMenuItem(
                    text = { Text("Invia zap all'autore") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_bolt), contentDescription = null) },
                    enabled = signer != null && target.authorPubkey != signer.pubkeyHex,
                    onClick = { onZapMessage(communityId, selectedChannelId, target.authorPubkey, target.id, target.kind); selectedMessageForActions = null },
                )
                DropdownMenuItem(
                    text = { Text("Copia testo") },
                    leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                    enabled = target.content.isNotBlank(),
                    onClick = {
                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Concord message", target.content))
                        selectedMessageForActions = null
                    },
                )
                DropdownMenuItem(
                    text = { Text("Copia link messaggio") },
                    leadingIcon = { Icon(Icons.Default.Link, contentDescription = null) },
                    onClick = {
                        val encoded = Nip19.neventEncode(
                            target.id.hexToByteArray(),
                            author = target.authorPubkey.hexToByteArray(),
                        )
                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Nostr message", "nostr:$encoded"))
                        selectedMessageForActions = null
                    },
                )
                DropdownMenuItem(
                    text = { Text("Visualizza JSON") },
                    leadingIcon = { Icon(Icons.Default.Code, contentDescription = null) },
                    onClick = { jsonTargetMessage = target; selectedMessageForActions = null; showMessageJson = true },
                )
                DropdownMenuItem(
                    text = { Text("Visualizza profilo") },
                    leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                    onClick = { selectedMessageForActions = null; onOpenProfile(target.authorPubkey) },
                )
                DropdownMenuItem(
                    text = { Text("Copia npub") },
                    leadingIcon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                    onClick = {
                        val npub = Nip19.npubEncode(target.authorPubkey.hexToByteArray())
                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("npub", npub))
                        selectedMessageForActions = null
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                Box {
                    DropdownMenuItem(
                        text = { Text("Moderazione") },
                        leadingIcon = { Icon(Icons.Default.Security, contentDescription = null) },
                        trailingIcon = { Icon(Icons.Default.MoreVert, contentDescription = null) },
                        onClick = { showModerationActions = true },
                    )
                    DropdownMenu(
                        expanded = showModerationActions,
                        onDismissRequest = { showModerationActions = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Nascondi messaggio") },
                            leadingIcon = { Icon(Icons.Default.VisibilityOff, contentDescription = null) },
                            onClick = {
                                hiddenMessageIds = hiddenMessageIds + target.id
                                selectedMessageForActions = null
                                showModerationActions = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Segnala messaggio", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Default.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            enabled = signer != null,
                            onClick = {
                                reportTargetMessage = target
                                showReportMessageConfirm = true
                                selectedMessageForActions = null
                                showModerationActions = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Blocca persona", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Default.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            enabled = signer != null && target.authorPubkey != signer.pubkeyHex,
                            onClick = {
                                blockTargetMessage = target
                                showBlockAuthorConfirm = true
                                selectedMessageForActions = null
                                showModerationActions = false
                            },
                        )
                    }
                }
            }
        }
    }

    if (showMessageJson) {
        val jsonMessage = jsonTargetMessage
        AlertDialog(
            onDismissRequest = { showMessageJson = false },
            title = { Text("JSON del messaggio") },
            text = {
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(
                        selectedMessageForActions?.rawRumorJson
                            ?: jsonMessage?.rawRumorJson
                            ?: "Il messaggio selezionato non è più disponibile nella schermata.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showMessageJson = false; jsonTargetMessage = null }) { Text("Chiudi") } },
        )
    }

    if (showReportMessageConfirm && reportTargetMessage != null) {
        AlertDialog(
            onDismissRequest = { showReportMessageConfirm = false; reportTargetMessage = null },
            title = { Text("Segnalare questo messaggio?") },
            text = {
                Text(
                    "La segnalazione NIP-56 sarà pubblicata sui relay Nostr generali e renderà visibili l'identità dell'autore e l'identificativo del messaggio privato. Non verrà pubblicato il testo del messaggio. Procedere solo se lo desideri.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    reportTargetMessage?.let { onReportMessage(communityId, it.authorPubkey, it.id, it.kind) }
                    showReportMessageConfirm = false
                    reportTargetMessage = null
                }) { Text("Invia segnalazione", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showReportMessageConfirm = false; reportTargetMessage = null }) { Text("Annulla") } },
        )
    }

    if (showBlockAuthorConfirm && blockTargetMessage != null) {
        AlertDialog(
            onDismissRequest = { showBlockAuthorConfirm = false; blockTargetMessage = null },
            title = { Text("Bloccare questa persona?") },
            text = { Text("L'account verrà aggiunto alla tua lista Nostr di utenti bloccati. Potrai gestirlo successivamente dalle impostazioni di sicurezza.") },
            confirmButton = {
                TextButton(onClick = {
                    blockTargetMessage?.let { onBlockAuthor(it.authorPubkey) }
                    showBlockAuthorConfirm = false
                    blockTargetMessage = null
                }) { Text("Blocca", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showBlockAuthorConfirm = false; blockTargetMessage = null }) { Text("Annulla") } },
        )
    }

    if (showManageCommunityDialog) {
        AlertDialog(
            onDismissRequest = { showManageCommunityDialog = false },
            title = { Text("Gestisci Community") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (isCommunityAdmin) "Panoramica amministratore" else "Informazioni per i membri",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { showManageCommunityDialog = false; showCommunityInfoDialog = true }) { Text("Informazioni Community") }
                    TextButton(onClick = { showManageCommunityDialog = false; scope.launch { drawerState.open() } }) { Text("Canali") }
                    TextButton(onClick = { showManageCommunityDialog = false; showSyncDialog = true }) { Text("Relay e sincronizzazione") }
                    if (isCommunityAdmin) {
                        HorizontalDivider()
                        TextButton(onClick = {
                            showManageCommunityDialog = false
                            metadataDraftName = community?.name.orEmpty()
                            metadataDraftDescription = community?.description.orEmpty()
                            metadataDraftRelays = community?.relays.orEmpty().joinToString("\n")
                            metadataIconUri = null
                            metadataBannerUri = null
                            managementError = null
                            showEditMetadataDialog = true
                        }) { Text("Impostazioni e aspetto") }
                        TextButton(onClick = { showManageCommunityDialog = false; showMembersDialog = true; viewModel.loadMembers(communityId, signer) }) { Text("Gestione membri") }
                        TextButton(onClick = { showManageCommunityDialog = false; showBannedDialog = true; viewModel.refreshCommunityAdminSnapshot(communityId, signer) }) { Text("Bannati") }
                        TextButton(onClick = { showManageCommunityDialog = false; showReportsDialog = true; viewModel.refreshCommunityReports(communityId, signer) }) { Text("Segnalazioni") }
                        TextButton(onClick = { showManageCommunityDialog = false; showPendingApprovalsDialog = true }) { Text("Nuovi membri da approvare") }
                        TextButton(onClick = { showManageCommunityDialog = false; showSuspiciousDialog = true; viewModel.refreshCommunityAdminSnapshot(communityId, signer) }) { Text("Attività sospetta") }
                        TextButton(onClick = { showManageCommunityDialog = false; showActivityDialog = true; viewModel.refreshCommunityAdminSnapshot(communityId, signer) }) { Text("Registro attività") }
                        TextButton(onClick = { showManageCommunityDialog = false; showRolesDialog = true; viewModel.refreshRoles(communityId, signer) }) { Text("Ruoli e permessi") }
                        TextButton(onClick = { showManageCommunityDialog = false; showInviteLinksDialog = true; viewModel.refreshInviteLinks(communityId, signer) }) { Text("Link di invito") }
                        TextButton(onClick = { showManageCommunityDialog = false; selectedSettingsTab = 0; showSettingsDialog = true }) { Text("Impostazioni") }
                        TextButton(onClick = { showManageCommunityDialog = false; newChannelName = ""; newChannelPrivate = false; showCreateChannelDialog = true }) { Text("Crea canale") }
                        TextButton(onClick = { channelSectionDrafts = visibleChannels.associate { it.id to channelLayout[it.id]?.section.orEmpty() }; channelOrderDrafts = visibleChannels.mapIndexed { index, channel -> channel.id to (channelLayout[channel.id]?.order ?: index) }.toMap(); showManageCommunityDialog = false; showChannelLayoutDialog = true }) { Text("Organizza canali") }
                        TextButton(onClick = { selectedMessageExpiration = messageExpirationByCommunity[communityId] ?: 0L; showManageCommunityDialog = false; showEphemeralDialog = true }) { Text("Messaggi effimeri") }
                        TextButton(onClick = { val saved = integrationSettingsByCommunity[communityId]; integrationDraftRepo = saved?.githubRepo.orEmpty(); integrationDraftRelease = saved?.releaseUrl.orEmpty(); showManageCommunityDialog = false; showIntegrationsDialog = true }) { Text("Integrazioni GitHub e release") }
                        TextButton(onClick = { selectedVisibility = visibilityByCommunity[communityId] ?: "private"; showManageCommunityDialog = false; showVisibilityDialog = true }) { Text("Visibilità pubblica / privata") }
                        TextButton(onClick = { showManageCommunityDialog = false; showPauseDialog = true }) { Text(if (communityPaused) "Riprendi Community" else "Metti in pausa Community") }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showManageCommunityDialog = false }) { Text("Chiudi") } },
        )
    }

    if (showSettingsDialog) {
        Dialog(
            onDismissRequest = { showSettingsDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(0.96f).fillMaxHeight(0.88f),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Impostazioni Community", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                            Text(community?.name ?: communityId.take(16), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { showSettingsDialog = false }) { Icon(Icons.Default.Close, contentDescription = "Chiudi") }
                    }
                    TabRow(selectedTabIndex = selectedSettingsTab) {
                        Tab(selected = selectedSettingsTab == 0, onClick = { selectedSettingsTab = 0 }, text = { Text("Info") })
                        Tab(selected = selectedSettingsTab == 1, onClick = { selectedSettingsTab = 1 }, text = { Text("Canali") })
                        Tab(selected = selectedSettingsTab == 2, onClick = { selectedSettingsTab = 2 }, text = { Text("Integrazioni") })
                        Tab(selected = selectedSettingsTab == 3, onClick = { selectedSettingsTab = 3 }, text = { Text("Relay") })
                    }
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        when (selectedSettingsTab) {
                            0 -> {
                                communityBanners[communityId]?.let {
                                    AsyncImage(model = it, contentDescription = "Banner Community", modifier = Modifier.fillMaxWidth().height(132.dp), contentScale = ContentScale.Crop)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    communityIcon?.let { AsyncImage(model = it, contentDescription = "Avatar Community", modifier = Modifier.size(64.dp)) }
                                    Column(Modifier.padding(start = 12.dp)) {
                                        Text(community?.name ?: "Community", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        Text("Proprietario: " + (ownerProfile?.displayString ?: ownerMember?.pubkey?.take(16)?.plus("…") ?: "Non sincronizzato"), style = MaterialTheme.typography.bodySmall)
                                        Text("Membri: " + membersState.members.size, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                Text(community?.description?.takeIf { it.isNotBlank() } ?: "Nessuna descrizione disponibile")
                                Text("Visibilità: " + (visibilityByCommunity[communityId] ?: "private").replaceFirstChar { it.uppercase() })
                                Text("Messaggi effimeri: " + when (messageExpirationByCommunity[communityId] ?: 0L) { 86_400L -> "1 giorno"; 604_800L -> "7 giorni"; 2_592_000L -> "30 giorni"; else -> "Disattivati" })
                                TextButton(onClick = {
                                    metadataDraftName = community?.name.orEmpty()
                                    metadataDraftDescription = community?.description.orEmpty()
                                    metadataDraftRelays = community?.relays.orEmpty().joinToString("\n")
                                    metadataIconUri = null
                                    metadataBannerUri = null
                                    managementError = null
                                    showSettingsDialog = false
                                    showEditMetadataDialog = true
                                }) { Text("Modifica informazioni, avatar e banner") }
                                TextButton(onClick = { selectedVisibility = visibilityByCommunity[communityId] ?: "private"; showSettingsDialog = false; showVisibilityDialog = true }) { Text("Gestisci visibilità") }
                                TextButton(onClick = { selectedMessageExpiration = messageExpirationByCommunity[communityId] ?: 0L; showSettingsDialog = false; showEphemeralDialog = true }) { Text("Gestisci messaggi effimeri") }
                            }
                            1 -> {
                                Text("Canali e organizzazione", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                visibleChannels.forEach { channel ->
                                    val section = channelLayout[channel.id]?.section.orEmpty()
                                    Text((if (section.isBlank()) "" else "$section / ") + "# " + channel.name, style = MaterialTheme.typography.bodyMedium)
                                }
                                TextButton(onClick = { channelSectionDrafts = visibleChannels.associate { it.id to channelLayout[it.id]?.section.orEmpty() }; channelOrderDrafts = visibleChannels.mapIndexed { index, channel -> channel.id to (channelLayout[channel.id]?.order ?: index) }.toMap(); showSettingsDialog = false; showChannelLayoutDialog = true }) { Text("Organizza e riordina canali") }
                                TextButton(onClick = { showSettingsDialog = false; newChannelName = ""; newChannelPrivate = false; showCreateChannelDialog = true }) { Text("Crea canale") }
                                TextButton(onClick = { showSettingsDialog = false; showManageChannelDialog = true }) { Text("Gestisci canali") }
                            }
                            2 -> {
                                val integrations = integrationSettingsByCommunity[communityId]
                                Text("Integrazioni GitHub", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text("Repository: " + (integrations?.githubRepo?.takeIf { it.isNotBlank() } ?: "Non configurato"))
                                Text("Release: " + (integrations?.releaseUrl?.takeIf { it.isNotBlank() } ?: "Non configurate"))
                                Text("Le informazioni sono un'estensione Postilla nei metadati Concord; gli altri client le ignorano e le preservano.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                TextButton(onClick = { integrationDraftRepo = integrations?.githubRepo.orEmpty(); integrationDraftRelease = integrations?.releaseUrl.orEmpty(); showSettingsDialog = false; showIntegrationsDialog = true }) { Text("Modifica integrazioni") }
                            }
                            else -> {
                                Text("Relay della Community", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text("Control Plane: ${channelSync.controlResponded}/${channelSync.controlRequested} relay hanno risposto")
                                Text("Quorum verificato: " + if (channelSync.controlReady && channelSync.controlComplete) "Sì" else "Non completo")
                                community?.relays.orEmpty().forEach { relay -> Text(relay, style = MaterialTheme.typography.bodySmall) }
                                channelSync.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                                TextButton(onClick = { viewModel.refreshChannels(communityId) }) { Text("Sincronizza relay") }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = { showSettingsDialog = false }) { Text("Chiudi") }
                    }
                }
            }
        }
    }

    if (showCommunityInfoDialog) {
        val owner = membersState.members.firstOrNull { it.isOwner }
        val ownerProfile = owner?.let { eventRepository.getProfileData(it.pubkey) }
        val publiclyDiscovered = hubDirectory.entries.any { it.preview.communityId.equals(communityId, ignoreCase = true) }
        AlertDialog(
            onDismissRequest = { showCommunityInfoDialog = false },
            title = { Text(community?.name ?: "Community") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(max = 520.dp)) {
                    communityBanners[communityId]?.let {
                        AsyncImage(model = it, contentDescription = "Banner Community", modifier = Modifier.fillMaxWidth().height(116.dp), contentScale = ContentScale.Crop)
                    }
                    communityIcon?.let {
                        AsyncImage(model = it, contentDescription = "Avatar Community", modifier = Modifier.size(72.dp))
                    }
                    Text(community?.description?.takeIf { it.isNotBlank() } ?: "Nessuna descrizione disponibile")
                    Text("Proprietario: " + (ownerProfile?.displayString ?: owner?.pubkey?.take(16)?.plus("…") ?: "Non ancora sincronizzato"))
                    Text("Visibilità Postilla: " + (visibilityByCommunity[communityId] ?: if (publiclyDiscovered) "public" else "private").replaceFirstChar { it.uppercase() })
                    Text("Directory pubblica: " + if (publiclyDiscovered) "Presente" else "Non presente nei relay consultati")
                    Text("Membri: " + if (membersState.members.isNotEmpty()) membersState.members.size.toString() else "Non disponibili")
                    Text("Canali: " + visibleChannels.joinToString(" · ") { it.name }.ifBlank { "Non disponibili" })
                    Text("Messaggi effimeri: " + when (messageExpirationByCommunity[communityId] ?: 0L) { 86_400L -> "1 giorno"; 604_800L -> "7 giorni"; 2_592_000L -> "30 giorni"; else -> "Disattivati" })
                    if (communityPaused) Text("Stato: in pausa su Postilla", color = MaterialTheme.colorScheme.error)
                    integrationSettingsByCommunity[communityId]?.githubRepo?.takeIf { it.isNotBlank() }?.let { Text("GitHub: $it", style = MaterialTheme.typography.bodySmall) }
                    Text("Relay: " + (community?.relays?.joinToString("\n") ?: "Non disponibili"), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { showCommunityInfoDialog = false; viewModel.loadMembers(communityId, signer) }) { Text("Aggiorna") }
            },
            dismissButton = { TextButton(onClick = { showCommunityInfoDialog = false }) { Text("Chiudi") } },
        )
    }

    if (showSyncDialog) {
        AlertDialog(
            onDismissRequest = { showSyncDialog = false },
            title = { Text("Sincronizzazione e relay") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("Control Plane: ${channelSync.controlResponded}/${channelSync.controlRequested} relay hanno risposto")
                    Text("Quorum verificato: " + if (channelSync.controlComplete) "Sì" else "No")
                    channelSync.writerAccessRequested?.let { requested ->
                        Text("Writer access: ${channelSync.writerAccessResponded ?: 0}/$requested relay")
                    }
                    Text("Ultima sincronizzazione: " + (channelSync.lastSyncAtMs?.let { java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(it)) } ?: "Mai"))
                    HorizontalDivider()
                    Text("Relay Community", style = MaterialTheme.typography.labelMedium)
                    community?.relays.orEmpty().forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                    channelSync.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.refreshChannels(communityId); showSyncDialog = false }) { Text("Risincronizza") }
            },
            dismissButton = { TextButton(onClick = { showSyncDialog = false }) { Text("Chiudi") } },
        )
    }

    if (showChannelLayoutDialog) {
        val sortedForEdit = visibleChannels.sortedBy { channelOrderDrafts[it.id] ?: Int.MAX_VALUE }
        AlertDialog(
            onDismissRequest = { showChannelLayoutDialog = false },
            title = { Text("Organizza canali") },
            text = {
                Column(modifier = Modifier.heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Assegna una sezione e usa le frecce per riordinare i canali. Le sezioni sono un'estensione di visualizzazione Postilla; i canali Concord restano invariati.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    LazyColumn {
                        items(sortedForEdit, key = { "layout-${it.id}" }) { channel ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(channel.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    OutlinedTextField(
                                        value = channelSectionDrafts[channel.id].orEmpty(),
                                        onValueChange = { value -> channelSectionDrafts = channelSectionDrafts + (channel.id to value.take(48)) },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        label = { Text("Sezione (facoltativa)") },
                                    )
                                }
                                Column {
                                    IconButton(
                                        enabled = sortedForEdit.indexOf(channel) > 0,
                                        onClick = {
                                            val index = sortedForEdit.indexOf(channel)
                                            if (index > 0) {
                                                val previous = sortedForEdit[index - 1]
                                                val currentOrder = channelOrderDrafts[channel.id] ?: index
                                                val previousOrder = channelOrderDrafts[previous.id] ?: (index - 1)
                                                channelOrderDrafts = channelOrderDrafts + (channel.id to previousOrder) + (previous.id to currentOrder)
                                            }
                                        },
                                    ) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Sposta canale su") }
                                    IconButton(
                                        enabled = sortedForEdit.indexOf(channel) < sortedForEdit.lastIndex,
                                        onClick = {
                                            val index = sortedForEdit.indexOf(channel)
                                            if (index < sortedForEdit.lastIndex) {
                                                val next = sortedForEdit[index + 1]
                                                val currentOrder = channelOrderDrafts[channel.id] ?: index
                                                val nextOrder = channelOrderDrafts[next.id] ?: (index + 1)
                                                channelOrderDrafts = channelOrderDrafts + (channel.id to nextOrder) + (next.id to currentOrder)
                                            }
                                        },
                                    ) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Sposta canale giù") }
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !managementBusy && signer != null,
                    onClick = {
                        val placements = visibleChannels.mapIndexed { index, channel ->
                            channel.id to CommunityChannelPlacement(
                                section = channelSectionDrafts[channel.id].orEmpty().trim(),
                                order = channelOrderDrafts[channel.id] ?: index,
                            )
                        }.toMap()
                        scope.launch {
                            managementBusy = true
                            managementError = null
                            try {
                                viewModel.updateCommunityChannelLayout(communityId, placements, signer)
                                showChannelLayoutDialog = false
                                viewModel.refreshChannels(communityId)
                            } catch (error: Exception) {
                                managementError = error.message ?: "Salvataggio ordine canali non riuscito"
                            } finally {
                                managementBusy = false
                            }
                        }
                    },
                ) { Text(if (managementBusy) "Salvataggio…" else "Salva ordine") }
            },
            dismissButton = { TextButton(onClick = { showChannelLayoutDialog = false }) { Text("Annulla") } },
        )
    }

    if (showReportsDialog) {
        val reports = communityReports?.reports.orEmpty()
        AlertDialog(
            onDismissRequest = { showReportsDialog = false },
            title = { Text("Segnalazioni · ${reports.size}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.heightIn(max = 480.dp)) {
                    Text("Segnalazioni NIP-56 pubbliche associate a questa Community.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    communityReports?.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    if (communityReports?.isLoading == true) CircularProgressIndicator()
                    if (reports.isEmpty() && communityReports?.isLoading != true) Text("Nessuna segnalazione trovata sui relay consultati.")
                    else LazyColumn {
                        items(reports, key = { it.reportEventId }) { report ->
                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                                Text(report.category.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text("Segnalato: ${report.reportedPubkey.take(18)}…", style = MaterialTheme.typography.bodySmall)
                                Text("Da: ${report.reporterPubkey.take(18)}…", style = MaterialTheme.typography.bodySmall)
                                Text("Messaggio: ${report.targetEventId.take(18)}…", style = MaterialTheme.typography.labelSmall)
                                Text(
                                    java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", java.util.Locale.getDefault()).format(java.util.Date(report.createdAt * 1000L)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                HorizontalDivider()
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.refreshCommunityReports(communityId, signer) }) { Text("Aggiorna") } },
            dismissButton = { TextButton(onClick = { showReportsDialog = false }) { Text("Chiudi") } },
        )
    }

    if (showBannedDialog) {
        val banned = adminState?.snapshot?.bannedMembers.orEmpty()
        AlertDialog(
            onDismissRequest = { showBannedDialog = false },
            title = { Text("Bannati · ${banned.size}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.heightIn(max = 440.dp)) {
                    if (adminState?.isLoading == true) CircularProgressIndicator()
                    adminState?.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    if (banned.isEmpty() && adminState?.isLoading != true) Text("Nessun account bannato nel Banlist autenticato della Community.")
                    else LazyColumn {
                        items(banned, key = { it }) { pubkey ->
                            Text(pubkey.take(20) + "…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.refreshCommunityAdminSnapshot(communityId, signer) }) { Text("Aggiorna") } },
            dismissButton = { TextButton(onClick = { showBannedDialog = false }) { Text("Chiudi") } },
        )
    }

    if (showActivityDialog) {
        val activity = adminState?.snapshot?.guestbookActivity.orEmpty()
        AlertDialog(
            onDismissRequest = { showActivityDialog = false },
            title = { Text("Registro attività") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.heightIn(max = 480.dp)) {
                    adminState?.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    if (adminState?.isLoading == true) CircularProgressIndicator()
                    if (activity.isEmpty() && adminState?.isLoading != true) Text("Nessun movimento Guestbook verificato disponibile.")
                    else LazyColumn {
                        items(activity, key = { it.rumorId }) { entry ->
                            val action = when (entry.action) {
                                com.vitorpamplona.quartz.concord.cord02Community.GuestbookAction.JOIN -> "Ingresso"
                                com.vitorpamplona.quartz.concord.cord02Community.GuestbookAction.LEAVE -> "Uscita"
                                com.vitorpamplona.quartz.concord.cord02Community.GuestbookAction.KICK -> "Espulsione"
                            }
                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Text(action + " · " + entry.member.take(16) + "…", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Autore: " + entry.author.take(16) + "… · " +
                                        java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.getDefault()).format(java.util.Date(entry.createdAt * 1000L)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                entry.inviteLabel?.let { Text("Invito: $it", style = MaterialTheme.typography.labelSmall) }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { viewModel.refreshCommunityAdminSnapshot(communityId, signer) }) { Text("Aggiorna") } },
            dismissButton = { TextButton(onClick = { showActivityDialog = false }) { Text("Chiudi") } },
        )
    }

    if (showPendingApprovalsDialog) {
        AlertDialog(
            onDismissRequest = { showPendingApprovalsDialog = false },
            title = { Text("Nuovi membri da approvare") },
            text = {
                Text(
                    "Concord non definisce una coda standard di approvazione dei nuovi membri: l'accesso è regolato da inviti e chiavi. Postilla non mostrerà una lista fittizia. Per limitare gli ingressi, usa link d'invito privati, scadenze e revoca degli inviti.",
                )
            },
            confirmButton = { TextButton(onClick = { showPendingApprovalsDialog = false }) { Text("Ho capito") } },
        )
    }

    if (showSuspiciousDialog) {
        AlertDialog(
            onDismissRequest = { showSuspiciousDialog = false },
            title = { Text("Attività sospetta") },
            text = {
                Text(
                    "Concord non pubblica un registro standard dei tentativi invalidi o sospetti. Postilla verifica firme, autorizzazioni, citazioni e quorum e scarta gli eventi non validi; il registro visibile contiene soltanto movimenti Guestbook autenticati. Non verranno inventati allarmi non dimostrabili.",
                )
            },
            confirmButton = { TextButton(onClick = { showSuspiciousDialog = false; showActivityDialog = true }) { Text("Apri registro verificato") } },
            dismissButton = { TextButton(onClick = { showSuspiciousDialog = false }) { Text("Chiudi") } },
        )
    }

    if (showVisibilityDialog) {
        AlertDialog(
            onDismissRequest = { showVisibilityDialog = false },
            title = { Text("Visibilità Community") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Pubblica crea un annuncio kind 3314 compatibile con Armada e pubblica il link d'invito: chiunque lo trovi può tentare di entrare finché il link resta valido. Privata rimuove gli annunci kind 3314 pubblicati da questo account.", style = MaterialTheme.typography.bodySmall)
                    Text("La visibilità è una scelta di directory Postilla, non sostituisce le chiavi e i permessi Concord. Un'eventuale scheda già presente su Vector Hub va rimossa direttamente da quel servizio.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    listOf("public" to "Pubblica", "private" to "Privata").forEach { (value, label) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { selectedVisibility = value },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selectedVisibility == value, onClick = { selectedVisibility = value })
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !managementBusy && signer != null,
                    onClick = {
                        scope.launch {
                            managementBusy = true
                            managementError = null
                            try {
                                viewModel.updateCommunityVisibility(communityId, selectedVisibility, signer)
                                showVisibilityDialog = false
                            } catch (error: Exception) {
                                managementError = error.message ?: "Modifica visibilità non riuscita"
                            } finally {
                                managementBusy = false
                            }
                        }
                    },
                ) { Text(if (managementBusy) "Aggiornamento…" else "Salva") }
            },
            dismissButton = { TextButton(onClick = { showVisibilityDialog = false }) { Text("Annulla") } },
        )
    }

    if (showPauseDialog) {
        AlertDialog(
            onDismissRequest = { showPauseDialog = false },
            title = { Text(if (communityPaused) "Riprendere la Community?" else "Mettere in pausa la Community?") },
            text = {
                Text(
                    if (communityPaused)
                        "La pausa verrà rimossa dai metadati Postilla e i membri potranno tornare a scrivere."
                    else
                        "Postilla impedirà l'invio di nuovi messaggi e reazioni in questa Community su questo client. È un'estensione Postilla, non un comando standard Concord: gli altri client potrebbero non applicare la pausa.",
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !managementBusy && signer != null,
                    onClick = {
                        scope.launch {
                            managementBusy = true
                            managementError = null
                            try {
                                viewModel.updateCommunityPaused(communityId, !communityPaused, signer)
                                showPauseDialog = false
                            } catch (error: Exception) {
                                managementError = error.message ?: "Aggiornamento stato Community non riuscito"
                            } finally {
                                managementBusy = false
                            }
                        }
                    },
                ) { Text(if (managementBusy) "Aggiornamento…" else if (communityPaused) "Riprendi" else "Metti in pausa") }
            },
            dismissButton = { TextButton(onClick = { showPauseDialog = false }) { Text("Annulla") } },
        )
    }

    if (showIntegrationsDialog) {
        AlertDialog(
            onDismissRequest = { showIntegrationsDialog = false },
            title = { Text("Integrazioni Community") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Queste informazioni sono salvate come estensione Postilla nei metadati Concord. I client che non la conoscono le ignorano e le preservano.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = integrationDraftRepo,
                        onValueChange = { integrationDraftRepo = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Repository GitHub") },
                        placeholder = { Text("https://github.com/owner/repository") },
                    )
                    OutlinedTextField(
                        value = integrationDraftRelease,
                        onValueChange = { integrationDraftRelease = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Pagina release") },
                        placeholder = { Text("https://github.com/owner/repository/releases") },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !managementBusy && signer != null,
                    onClick = {
                        scope.launch {
                            managementBusy = true
                            managementError = null
                            try {
                                viewModel.updateCommunityIntegrations(
                                    communityId,
                                    integrationDraftRepo,
                                    integrationDraftRelease,
                                    signer,
                                )
                                showIntegrationsDialog = false
                            } catch (error: Exception) {
                                managementError = error.message ?: "Salvataggio integrazioni non riuscito"
                            } finally {
                                managementBusy = false
                            }
                        }
                    },
                ) { Text(if (managementBusy) "Salvataggio…" else "Salva") }
            },
            dismissButton = { TextButton(onClick = { showIntegrationsDialog = false }) { Text("Annulla") } },
        )
    }

    if (showEphemeralDialog) {
        val currentExpiration = messageExpirationByCommunity[communityId] ?: 0L
        val choices = listOf(
            0L to "Disattivati",
            86_400L to "1 giorno",
            604_800L to "7 giorni",
            2_592_000L to "30 giorni",
        )
        AlertDialog(
            onDismissRequest = { showEphemeralDialog = false },
            title = { Text("Messaggi effimeri") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("La regola vale per tutti i canali della Community. I messaggi scaduti vengono nascosti da Postilla e i relay che supportano NIP-40 possono eliminarne gli involucri cifrati. Non impedisce ai destinatari di conservarne una copia.", style = MaterialTheme.typography.bodySmall)
                    choices.forEach { (seconds, label) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { selectedMessageExpiration = seconds },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selectedMessageExpiration == seconds, onClick = { selectedMessageExpiration = seconds })
                            Text(label)
                        }
                    }
                    if (currentExpiration != selectedMessageExpiration) {
                        Text("La modifica si applicherà ai nuovi messaggi; quelli già inviati manterranno la loro scadenza.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !managementBusy && signer != null,
                    onClick = {
                        scope.launch {
                            managementBusy = true
                            managementError = null
                            try {
                                viewModel.updateCommunityMessageExpiration(communityId, selectedMessageExpiration, signer)
                                showEphemeralDialog = false
                            } catch (error: Exception) {
                                managementError = error.message ?: "Impostazione messaggi effimeri non riuscita"
                            } finally {
                                managementBusy = false
                            }
                        }
                    },
                ) { Text(if (managementBusy) "Salvataggio…" else "Salva") }
            },
            dismissButton = { TextButton(onClick = { showEphemeralDialog = false }) { Text("Annulla") } },
        )
    }

    if (showMentionsDialog) {
        val myPubkey = signer?.pubkeyHex.orEmpty()
        val mentions = timelineMessages.filter { message ->
            myPubkey.isNotBlank() && message.rawRumorJson.contains("""["p","$myPubkey""")
        }
        AlertDialog(
            onDismissRequest = { showMentionsDialog = false },
            title = { Text("Menzioni") },
            text = {
                if (mentions.isEmpty()) Text("Nessuna menzione trovata nei messaggi sincronizzati.")
                else LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(mentions, key = { it.id }) { message ->
                        TextButton(onClick = { showMentionsDialog = false; selectedThreadRoot = message; showThreadDialog = true }) {
                            Text(message.content.take(100).ifBlank { "Messaggio con menzione" }, maxLines = 2)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showMentionsDialog = false }) { Text("Chiudi") } },
        )
    }

    if (showThreadsDialog) {
        val roots = timelineMessages.filter { root ->
            messages.any { it.kind == 1111 && (it.rootId == root.id || it.replyToId == root.id) }
        }
        AlertDialog(
            onDismissRequest = { showThreadsDialog = false },
            title = { Text("Thread") },
            text = {
                if (roots.isEmpty()) Text("Nessun thread disponibile nella cronologia sincronizzata.")
                else LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(roots, key = { it.id }) { root ->
                        val count = messages.count { it.kind == 1111 && (it.rootId == root.id || it.replyToId == root.id) }
                        TextButton(onClick = { selectedThreadRoot = root; showThreadsDialog = false; showThreadDialog = true }) {
                            Text("${root.content.take(72)} · $count risposte", maxLines = 2)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showThreadsDialog = false }) { Text("Chiudi") } },
        )
    }

    if (showLeaveDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text("Abbandonare la Community?") },
            text = { Text("Postilla pubblicherà la tua uscita nel Guestbook Concord e rimuoverà la Community dalla tua lista personale. Non è un ban e potrai rientrare con un nuovo invito.") },
            confirmButton = {
                TextButton(
                    enabled = signer != null && !managementBusy,
                    onClick = {
                        scope.launch {
                            managementBusy = true
                            managementError = null
                            try {
                                viewModel.leaveCommunity(communityId, signer)
                                showLeaveDialog = false
                                onBack()
                            } catch (error: Exception) {
                                managementError = error.message ?: "Non è stato possibile abbandonare la Community"
                            } finally {
                                managementBusy = false
                            }
                        }
                    },
                ) { Text(if (managementBusy) "Uscita…" else "Abbandona", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showLeaveDialog = false }) { Text("Annulla") } },
        )
    }

    if (showPollComposer) {
        val validOptions = pollOptions.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        AlertDialog(
            onDismissRequest = { showPollComposer = false },
            title = { Text("Crea sondaggio") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = pollQuestion,
                        onValueChange = { pollQuestion = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Domanda") },
                        minLines = 2,
                    )
                    pollOptions.forEachIndexed { index, option ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = option,
                                onValueChange = { value -> pollOptions = pollOptions.toMutableList().also { it[index] = value } },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                label = { Text("Opzione ${index + 1}") },
                            )
                            IconButton(
                                enabled = pollOptions.size > 2,
                                onClick = { pollOptions = pollOptions.toMutableList().also { it.removeAt(index) } },
                            ) { Icon(Icons.Default.Delete, contentDescription = "Rimuovi opzione") }
                        }
                    }
                    TextButton(
                        enabled = pollOptions.size < 8,
                        onClick = { pollOptions = pollOptions + "" },
                    ) { Text("Aggiungi opzione") }
                    Text("Il sondaggio sarà a scelta singola e terminerà dopo 24 ore.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !sending && signer != null && selectedChannelCanSend &&
                        pollQuestion.isNotBlank() && validOptions.size >= 2,
                    onClick = {
                        val options = validOptions.map { Nip88.PollOption(Nip88.generateOptionId(), it) }
                        val tags = Nip88.buildPollTags(
                            options = options,
                            pollType = Nip88.PollType.SINGLECHOICE,
                            endsAt = System.currentTimeMillis() / 1000 + 86_400,
                            relayUrls = community?.relays.orEmpty(),
                        ).map { it.toTypedArray() }.toTypedArray()
                        scope.launch {
                            sending = true
                            sendError = null
                            try {
                                val sent = viewModel.sendChannelMessage(
                                    communityId = communityId,
                                    channelId = selectedChannelId,
                                    text = pollQuestion.trim(),
                                    signer = signer,
                                    extraTags = tags,
                                    kind = Nip88.KIND_POLL,
                                ) ?: throw IllegalStateException("Il sondaggio non è stato confermato da un relay")
                                if (messages.none { it.id == sent.id }) messages.add(sent)
                                messages.sortBy { it.orderingAtMs }
                                pollQuestion = ""
                                pollOptions = listOf("", "")
                                showPollComposer = false
                            } catch (error: Exception) {
                                sendError = error.message ?: "Invio del sondaggio non riuscito"
                            } finally {
                                sending = false
                            }
                        }
                    },
                ) { Text("Pubblica") }
            },
            dismissButton = { TextButton(onClick = { showPollComposer = false }) { Text("Annulla") } },
        )
    }

    if (showThreadDialog && selectedThreadRoot != null) {
        AlertDialog(
            onDismissRequest = { showThreadDialog = false },
            title = { Text("Thread") },
            text = {
                Column(modifier = Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            selectedThreadRoot!!.authorPubkey.take(16) + "…",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(selectedThreadRoot!!.content, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${selectedThreadReplies.size} replies",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(
                            onClick = {
                                replyToMessage = selectedThreadRoot
                                inlineReplyMode = false
                                showThreadDialog = false
                            },
                        ) { Text("Reply to thread") }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    if (selectedThreadReplies.isEmpty()) {
                        Text(
                            "No replies yet. Start the thread.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 260.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(selectedThreadReplies, key = { it.id }) { reply ->
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        reply.authorPubkey.take(16) + "…",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(reply.content, style = MaterialTheme.typography.bodyMedium)
                                    TextButton(
                                        onClick = {
                                            replyToMessage = reply
                                            inlineReplyMode = false
                                            showThreadDialog = false
                                        },
                                    ) { Text("Reply to this message") }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showThreadDialog = false }) { Text("Close") }
            },
        )
    }

    if (showMembersDialog) {
        AlertDialog(
            onDismissRequest = { if (!membersState.isLoading) showMembersDialog = false },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Community members", modifier = Modifier.weight(1f))
                    TextButton(
                        enabled = signer != null && !membersState.isLoading,
                        onClick = {
                            viewModel.refreshRoles(communityId, signer)
                            viewModel.loadMembers(communityId, signer)
                        },
                    ) { Text(if (membersState.isLoading) "Refreshing…" else "Refresh") }
                }
            },
            text = {
                Column(modifier = Modifier.heightIn(max = 520.dp)) {
                    Text(
                        "${membersState.members.size} members · Concord Guestbook and verified channel activity",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    OutlinedTextField(
                        value = memberSearchQuery,
                        onValueChange = { memberSearchQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("Search members") },
                        placeholder = { Text("Name or npub / public key") },
                    )
                    if (memberRoleOptions.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = memberRoleFilter.isBlank(),
                                onClick = { memberRoleFilter = "" },
                                label = { Text("All roles") },
                            )
                            memberRoleOptions.forEach { roleName ->
                                FilterChip(
                                    selected = memberRoleFilter == roleName,
                                    onClick = { memberRoleFilter = if (memberRoleFilter == roleName) "" else roleName },
                                    label = { Text(roleName) },
                                )
                            }
                        }
                    }
                    Text(
                        "Kick and Ban are rechecked against the full Control Plane before any write.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (membersState.isLoading && membersState.members.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp))
                            Text("Refreshing members…", modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    if (membersState.error != null && membersState.members.isNotEmpty()) {
                        Text(
                            "Refresh failed: ${membersState.error}",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    when {
                        membersState.isLoading && membersState.members.isEmpty() -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp))
                            Text("Loading members…", modifier = Modifier.padding(start = 10.dp))
                        }
                        membersState.error != null && membersState.members.isEmpty() -> Text(
                            membersState.error!!,
                            color = MaterialTheme.colorScheme.error,
                        )
                        membersState.members.isEmpty() -> Text("No Guestbook members were returned by the responding relays.")
                        filteredMembers.isEmpty() -> Text("No members match this search or role filter.")
                        else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(filteredMembers, key = { it.pubkey }) { member ->
                                var profile by remember(member.pubkey) {
                                    mutableStateOf(eventRepository.getProfileData(member.pubkey))
                                }
                                LaunchedEffect(member.pubkey) {
                                    if (profile == null) {
                                        eventRepository.requestProfileIfMissing(member.pubkey)
                                        repeat(8) {
                                            if (profile == null) {
                                                kotlinx.coroutines.delay(750)
                                                profile = eventRepository.getProfileData(member.pubkey)
                                            }
                                        }
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        ProfilePicture(url = profile?.picture, size = 34)
                                        Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                                            Text(
                                                profile?.displayString ?: member.pubkey.take(16) + "…",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Text(
                                                member.pubkey,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                (if (member.isOwner) listOf("Owner") else emptyList())
                                                    .plus(member.roleNames)
                                                    .distinct()
                                                    .let { labels -> if (labels.isEmpty()) "No assigned roles" else labels.joinToString(" · ") },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                    if (rolesState.canManageRoles && !member.isOwner) {
                                        Row(
                                            horizontalArrangement = Arrangement.End,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            TextButton(
                                                enabled = !rolesState.isLoading && !managementBusy,
                                                onClick = {
                                                    memberRolesTarget = member
                                                    memberRoleSelection = member.roleIds.toSet()
                                                    roleDialogError = null
                                                    showMemberRolesDialog = true
                                                    viewModel.refreshRoles(communityId, signer)
                                                },
                                            ) { Text("Manage roles") }
                                        }
                                    }
                                    if (member.canKick || member.canBan) {
                                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                            if (member.canKick) {
                                                TextButton(onClick = {
                                                    moderationTargetPubkey = member.pubkey
                                                    moderationAction = "kick"
                                                    moderationRequiresRefounding = member.requiresRefounding
                                                    showMembersDialog = false
                                                    showModerationDialog = true
                                                }) { Text("Kick") }
                                            }
                                            if (member.canBan) {
                                                TextButton(onClick = {
                                                    moderationTargetPubkey = member.pubkey
                                                    moderationAction = "ban"
                                                    moderationRequiresRefounding = true
                                                    showMembersDialog = false
                                                    showModerationDialog = true
                                                }) { Text("Ban") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showMembersDialog = false }) { Text("Close") }
            },
        )
    }

    if (showRolesDialog) {
        AlertDialog(
            onDismissRequest = { if (!rolesState.isLoading && !managementBusy) showRolesDialog = false },
            title = { Text("Community roles") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 480.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when {
                        rolesState.isLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp))
                            Text("Verifying the Control Plane relay quorum…", modifier = Modifier.padding(start = 10.dp))
                        }
                        rolesState.error != null -> Text(rolesState.error!!, color = MaterialTheme.colorScheme.error)
                        else -> {
                            Text(
                                if (rolesState.rolesV2) {
                                    "Concord Roles v2 · ranked authority. Changes are written as marked Control Plane editions."
                                } else {
                                    "Roles are ordered by authority. You can edit only roles below your rank and delegate only permissions you hold."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (rolesState.canManageRoles) {
                                TextButton(
                                    enabled = signer != null,
                                    onClick = {
                                        editingRoleId = null
                                        roleDraftName = ""
                                        roleDraftPosition = ((rolesState.roles.maxOfOrNull { it.position } ?: 0L) + 1L).toString()
                                        roleDraftPermissions = ConcordPermissions.NONE
                                        roleDialogError = null
                                        showRoleEditorDialog = true
                                    },
                                ) { Text("Create role") }
                            }
                            if (rolesState.roles.isEmpty()) {
                                Text("No roles are defined yet.", style = MaterialTheme.typography.bodySmall)
                            }
                            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(rolesState.roles, key = { it.id }) { role ->
                                    val permissionSummary = listOf(
                                        ConcordPermissions.MANAGE_ROLES,
                                        ConcordPermissions.MANAGE_CHANNELS,
                                        ConcordPermissions.MANAGE_METADATA,
                                        ConcordPermissions.KICK,
                                        ConcordPermissions.BAN,
                                        ConcordPermissions.MANAGE_MESSAGES,
                                        ConcordPermissions.CREATE_INVITE,
                                        ConcordPermissions.VIEW_AUDIT_LOG,
                                        ConcordPermissions.MENTION_EVERYONE,
                                        ConcordPermissions.PIN_MESSAGES,
                                    ).filter { role.permissions.has(it) }
                                        .map(::concordRolePermissionLabel)
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    role.name.ifBlank { role.id.take(10) },
                                                    modifier = Modifier.weight(1f),
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                                Text(
                                                    if (rolesState.rolesV2) "Roles v2" else "Legacy",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.secondary,
                                                )
                                            }
                                            Text(
                                                "Authority position ${role.position}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                if (permissionSummary.isEmpty()) {
                                                    "No explicit permissions"
                                                } else {
                                                    permissionSummary.joinToString(" · ")
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                                TextButton(
                                                    enabled = role.canEdit && signer != null,
                                                    onClick = {
                                                        editingRoleId = role.id
                                                        roleDraftName = role.name
                                                        roleDraftPosition = role.position.toString()
                                                        roleDraftPermissions = role.permissions
                                                        roleDialogError = null
                                                        showRoleEditorDialog = true
                                                    },
                                                ) { Text("Edit") }
                                                TextButton(
                                                    enabled = role.canEdit && signer != null && !managementBusy,
                                                    onClick = {
                                                        scope.launch {
                                                            managementBusy = true
                                                            roleDialogError = null
                                                            try {
                                                                viewModel.deleteRole(communityId, role.id, signer)
                                                            } catch (error: Exception) {
                                                                roleDialogError = error.message ?: "Role deletion failed"
                                                            } finally {
                                                                managementBusy = false
                                                            }
                                                        }
                                                    },
                                                ) { Text("Delete") }
                                            }
                                        }
                                    }
                                }
                            }
                            roleDialogError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !rolesState.isLoading && !managementBusy,
                    onClick = { showRolesDialog = false },
                ) { Text("Close") }
            },
            dismissButton = {
                TextButton(
                    enabled = !rolesState.isLoading && !managementBusy,
                    onClick = { viewModel.refreshRoles(communityId, signer) },
                ) { Text("Refresh") }
            },
        )
    }

    if (showRoleEditorDialog) {
        AlertDialog(
            onDismissRequest = { if (!managementBusy) showRoleEditorDialog = false },
            title = { Text(if (editingRoleId == null) "Create role" else "Edit role") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 480.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = roleDraftName,
                        onValueChange = { roleDraftName = it; roleDialogError = null },
                        label = { Text("Role name") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = roleDraftPosition,
                        onValueChange = { value -> roleDraftPosition = value.filter(Char::isDigit); roleDialogError = null },
                        label = { Text("Authority position") },
                        supportingText = { Text("0 belongs to the owner; assignable roles start at 1.") },
                        singleLine = true,
                    )
                    Text("Delegable permissions", style = MaterialTheme.typography.titleSmall)
                    if (rolesState.delegablePermissionBits.isEmpty()) {
                        Text(
                            "This account holds no delegable role permissions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        rolesState.delegablePermissionBits.forEach { bit ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = roleDraftPermissions.has(bit),
                                    onCheckedChange = { checked ->
                                        roleDraftPermissions = if (checked) {
                                            roleDraftPermissions.with(bit)
                                        } else {
                                            roleDraftPermissions.without(bit)
                                        }
                                    },
                                )
                                Text(concordRolePermissionLabel(bit), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    roleDialogError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !managementBusy && signer != null &&
                        roleDraftName.isNotBlank() && (roleDraftPosition.toLongOrNull() ?: 0L) > 0L,
                    onClick = {
                        scope.launch {
                            managementBusy = true
                            roleDialogError = null
                            try {
                                val position = roleDraftPosition.toLong()
                                val id = editingRoleId
                                if (id == null) {
                                    viewModel.createRole(communityId, roleDraftName, position, roleDraftPermissions, signer)
                                } else {
                                    viewModel.updateRole(communityId, id, roleDraftName, position, roleDraftPermissions, signer)
                                }
                                showRoleEditorDialog = false
                            } catch (error: Exception) {
                                roleDialogError = error.message ?: "Role save failed"
                            } finally {
                                managementBusy = false
                            }
                        }
                    },
                ) { Text(if (managementBusy) "Saving…" else "Save role") }
            },
            dismissButton = {
                TextButton(enabled = !managementBusy, onClick = { showRoleEditorDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showMemberRolesDialog && memberRolesTarget != null) {
        val target = memberRolesTarget!!
        AlertDialog(
            onDismissRequest = { if (!managementBusy) showMemberRolesDialog = false },
            title = { Text("Roles for ${target.pubkey.take(12)}…") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 450.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    when {
                        rolesState.isLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp))
                            Text("Loading roles…", modifier = Modifier.padding(start = 10.dp))
                        }
                        rolesState.error != null -> Text(rolesState.error!!, color = MaterialTheme.colorScheme.error)
                        else -> {
                            Text(
                                "Select the complete set of roles this member should hold. Changes are published as one Grant edition.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            LazyColumn {
                                items(rolesState.roles, key = { it.id }) { role ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Checkbox(
                                            checked = role.id in memberRoleSelection,
                                            enabled = role.canEdit,
                                            onCheckedChange = { checked ->
                                                memberRoleSelection = if (checked) memberRoleSelection + role.id
                                                else memberRoleSelection - role.id
                                            },
                                        )
                                        Column {
                                            Text(role.name.ifBlank { role.id.take(10) })
                                            Text(
                                                "Position ${role.position}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            val permissionSummary = listOf(
                                                ConcordPermissions.MANAGE_ROLES,
                                                ConcordPermissions.MANAGE_CHANNELS,
                                                ConcordPermissions.MANAGE_METADATA,
                                                ConcordPermissions.KICK,
                                                ConcordPermissions.BAN,
                                                ConcordPermissions.MANAGE_MESSAGES,
                                                ConcordPermissions.CREATE_INVITE,
                                                ConcordPermissions.VIEW_AUDIT_LOG,
                                                ConcordPermissions.MENTION_EVERYONE,
                                                ConcordPermissions.PIN_MESSAGES,
                                            ).filter { role.permissions.has(it) }
                                                .map(::concordRolePermissionLabel)
                                            Text(
                                                if (permissionSummary.isEmpty()) "No explicit permissions"
                                                else permissionSummary.joinToString(" · "),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    roleDialogError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !managementBusy && !rolesState.isLoading &&
                        rolesState.error == null && signer != null,
                    onClick = {
                        scope.launch {
                            managementBusy = true
                            roleDialogError = null
                            try {
                                viewModel.setMemberRoles(communityId, target.pubkey, memberRoleSelection, signer)
                                showMemberRolesDialog = false
                            } catch (error: Exception) {
                                roleDialogError = error.message ?: "Role assignment failed"
                            } finally {
                                managementBusy = false
                            }
                        }
                    },
                ) { Text(if (managementBusy) "Saving…" else "Save assignment") }
            },
            dismissButton = {
                TextButton(enabled = !managementBusy, onClick = { showMemberRolesDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showEditMetadataDialog) {
        AlertDialog(
            onDismissRequest = { if (!managementBusy) showEditMetadataDialog = false },
            title = { Text("Group details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = metadataDraftName,
                        onValueChange = { metadataDraftName = it; managementError = null },
                        label = { Text("Group name") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = metadataDraftDescription,
                        onValueChange = { metadataDraftDescription = it; managementError = null },
                        label = { Text("Description") },
                        minLines = 2,
                        maxLines = 4,
                    )
                    OutlinedTextField(
                        value = metadataDraftRelays,
                        onValueChange = { metadataDraftRelays = it; managementError = null },
                        label = { Text("Community relays") },
                        minLines = 2,
                        maxLines = 5,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { metadataIconPicker.launch("image/*") }) {
                            Icon(Icons.Default.Image, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (metadataIconUri == null) "Replace icon" else "Icon selected")
                        }
                        TextButton(onClick = { metadataBannerPicker.launch("image/*") }) {
                            Icon(Icons.Default.Photo, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (metadataBannerUri == null) "Replace banner" else "Banner selected")
                        }
                    }
                    Text(
                        "Images are encrypted before upload. Leave either image unchanged by not selecting a replacement.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    managementError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !managementBusy && signer != null &&
                        metadataDraftName.isNotBlank() &&
                        metadataDraftRelays.lines().any { it.trim().isNotBlank() },
                    onClick = {
                        scope.launch {
                            managementBusy = true
                            managementError = null
                            try {
                                val relays = metadataDraftRelays.lines()
                                    .map { it.trim() }
                                    .filter { it.isNotBlank() }
                                    .distinct()
                                suspend fun uploadEncryptedMetadataImage(uri: Uri): ImagePointer {
                                    val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                                    val bytes = withContext(Dispatchers.IO) {
                                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                            ?: throw IllegalStateException("Could not read the selected image")
                                    }
                                    require(bytes.isNotEmpty() && bytes.size <= 8 * 1024 * 1024) {
                                        "Community image must be smaller than 8 MB"
                                    }
                                    val key = RandomInstance.bytes(32)
                                    val nonce = RandomInstance.bytes(16)
                                    val encrypted = AESGCM(key, nonce).encrypt(bytes)
                                    val url = blossomRepository.uploadMedia(encrypted, "application/octet-stream", "bin", signer!!)
                                    return ImagePointer(
                                        url = url,
                                        key = key.toHexKey(),
                                        nonce = nonce.toHexKey(),
                                        hash = Blossom.sha256Hex(bytes),
                                    )
                                }
                                val icon = metadataIconUri?.let { uploadEncryptedMetadataImage(it) }
                                val banner = metadataBannerUri?.let { uploadEncryptedMetadataImage(it) }
                                viewModel.updateCommunityMetadata(
                                    communityId = communityId,
                                    name = metadataDraftName,
                                    description = metadataDraftDescription,
                                    relays = relays,
                                    icon = icon,
                                    banner = banner,
                                    signer = signer,
                                )
                                showEditMetadataDialog = false
                            } catch (error: Exception) {
                                managementError = error.message ?: "Community details could not be saved"
                            } finally {
                                managementBusy = false
                            }
                        }
                    },
                ) { Text(if (managementBusy) "Saving…" else "Save details") }
            },
            dismissButton = {
                TextButton(
                    enabled = !managementBusy,
                    onClick = { showEditMetadataDialog = false },
                ) { Text("Cancel") }
            },
        )
    }

    if (showInviteLinksDialog) {
        AlertDialog(
            onDismissRequest = {
                if (inviteLinksState.revokingToken == null) showInviteLinksDialog = false
            },
            title = { Text("Public invite links") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "These links were created by this account. Revoking one publishes its Concord tombstone and removes it from the creator registry.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (inviteLinksState.isLoading) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp))
                        }
                    }
                    inviteLinksState.error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error)
                    }
                    if (!inviteLinksState.isLoading && inviteLinksState.links.isEmpty()) {
                        Text("No public invite links were found for this account.")
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(inviteLinksState.links, key = { it.token }) { link ->
                            Column(
                                modifier = Modifier.fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    link.label?.takeIf { it.isNotBlank() } ?: "Public invite",
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    link.url,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                val expired = link.isExpired(System.currentTimeMillis() / 1000)
                                Text(
                                    if (expired) "Expired" else "Active",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(
                                        onClick = {
                                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                                as? android.content.ClipboardManager
                                            clipboard?.setPrimaryClip(
                                                android.content.ClipData.newPlainText("Concord invite link", link.url),
                                            )
                                            android.widget.Toast.makeText(context, "Invite link copied", android.widget.Toast.LENGTH_SHORT).show()
                                        },
                                    ) { Text("Copy") }
                                    TextButton(
                                        enabled = signer != null && inviteLinksState.revokingToken == null,
                                        onClick = { pendingInviteRevocationToken = link.token },
                                    ) {
                                        Text(if (inviteLinksState.revokingToken == link.token) "Revoking…" else "Revoke")
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = inviteLinksState.revokingToken == null,
                    onClick = {
                        showInviteLinksDialog = false
                        viewModel.refreshInviteLinks(communityId, signer)
                    },
                ) { Text("Close") }
            },
        )
    }

    pendingInviteRevocationToken?.let { token ->
        AlertDialog(
            onDismissRequest = { if (inviteLinksState.revokingToken == null) pendingInviteRevocationToken = null },
            title = { Text("Revoke invite link?") },
            text = {
                Text("Anyone who has this link will no longer be able to use it after the revocation reaches the community relays.")
            },
            confirmButton = {
                TextButton(
                    enabled = signer != null && inviteLinksState.revokingToken == null,
                    onClick = {
                        scope.launch {
                            viewModel.revokeInviteLink(communityId, token, signer)
                            pendingInviteRevocationToken = null
                            showInviteLinksDialog = true
                        }
                    },
                ) { Text(if (inviteLinksState.revokingToken == token) "Revoking…" else "Revoke link") }
            },
            dismissButton = {
                TextButton(
                    enabled = inviteLinksState.revokingToken == null,
                    onClick = { pendingInviteRevocationToken = null },
                ) { Text("Cancel") }
            },
        )
    }

    if (showDirectInviteDialog) {
        AlertDialog(
            onDismissRequest = { if (!managementBusy) showDirectInviteDialog = false },
            title = { Text("Invite by npub") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Send a private CORD-05 Direct Invite. The recipient receives the community keys in a NIP-59 giftwrap.")
                    OutlinedTextField(
                        value = directInviteRecipient,
                        onValueChange = { directInviteRecipient = it; managementError = null },
                        label = { Text("Recipient npub") },
                        singleLine = true,
                    )
                    Text(
                        "A Direct Invite cannot be revoked after delivery.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    managementError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !managementBusy && signer != null && directInviteRecipient.isNotBlank(),
                    onClick = {
                        scope.launch {
                            managementBusy = true
                            managementError = null
                            try {
                                viewModel.sendDirectInvite(communityId, directInviteRecipient, signer)
                                directInviteRecipient = ""
                                showDirectInviteDialog = false
                                managementError = null
                            } catch (error: Exception) {
                                managementError = error.message ?: "Direct Invite failed"
                            } finally {
                                managementBusy = false
                            }
                        }
                    },
                ) { Text(if (managementBusy) "Sending…" else "Send invite") }
            },
            dismissButton = {
                TextButton(enabled = !managementBusy, onClick = { showDirectInviteDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showCreateChannelDialog) {
        AlertDialog(
            onDismissRequest = { if (!managementBusy) showCreateChannelDialog = false },
            title = { Text(if (newChannelPrivate) "Create private channel" else "Create public channel") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newChannelName,
                        onValueChange = { newChannelName = it; managementError = null },
                        label = { Text("Channel name") },
                        singleLine = true,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = newChannelPrivate,
                            onCheckedChange = { newChannelPrivate = it; managementError = null },
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Private channel", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Only members holding its access role receive the channel key. Creating one also requires role-management authority.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Text(
                        if (newChannelPrivate) {
                            "Postilla stores and confirms a separate private key before publishing the private channel and its access role."
                        } else {
                            "This creates a public CORD-03 channel visible to community members."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    managementError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !managementBusy && signer != null && newChannelName.isNotBlank(),
                    onClick = {
                        scope.launch {
                            managementBusy = true
                            managementError = null
                            try {
                                if (newChannelPrivate) {
                                    viewModel.createPrivateChannel(communityId, newChannelName, signer)
                                } else {
                                    viewModel.createPublicChannel(communityId, newChannelName, signer)
                                }
                                newChannelName = ""
                                newChannelPrivate = false
                                showCreateChannelDialog = false
                            } catch (error: Exception) {
                                managementError = error.message ?: "Channel creation failed"
                            } finally {
                                managementBusy = false
                            }
                        }
                    },
                ) { Text(if (managementBusy) "Creating…" else "Create") }
            },
            dismissButton = {
                TextButton(enabled = !managementBusy, onClick = { showCreateChannelDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showManageChannelDialog && selectedChannel != null) {
        AlertDialog(
            onDismissRequest = { if (!managementBusy) showManageChannelDialog = false },
            title = { Text("Manage #${selectedChannel.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = renamedChannelName,
                        onValueChange = { renamedChannelName = it; managementError = null },
                        label = { Text("Channel name") },
                        singleLine = true,
                    )
                    if (selectedChannel.name.equals("general", ignoreCase = true)) {
                        Text(
                            "The general channel is protected from deletion in Postilla.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    managementError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !managementBusy && signer != null && renamedChannelName.isNotBlank() && renamedChannelName != selectedChannel.name,
                    onClick = {
                        scope.launch {
                            managementBusy = true
                            managementError = null
                            try {
                                viewModel.renameChannel(communityId, selectedChannel.id, renamedChannelName, signer)
                                showManageChannelDialog = false
                            } catch (error: Exception) {
                                managementError = error.message ?: "Channel rename failed"
                            } finally {
                                managementBusy = false
                            }
                        }
                    },
                ) { Text(if (managementBusy) "Saving…" else "Rename") }
            },
            dismissButton = {
                Row {
                    TextButton(
                        enabled = !managementBusy && signer != null && !selectedChannel.name.equals("general", ignoreCase = true),
                        onClick = { showManageChannelDialog = false; showDeleteChannelDialog = true },
                    ) { Text("Delete") }
                    TextButton(enabled = !managementBusy, onClick = { showManageChannelDialog = false }) { Text("Close") }
                }
            },
        )
    }

    if (showDeleteChannelDialog && selectedChannel != null) {
        AlertDialog(
            onDismissRequest = { if (!managementBusy) showDeleteChannelDialog = false },
            title = { Text("Delete channel?") },
            text = { Text("This is a terminal Concord channel deletion. The channel id cannot be reused. Continue only if you are certain.") },
            confirmButton = {
                TextButton(
                    enabled = !managementBusy && signer != null,
                    onClick = {
                        scope.launch {
                            managementBusy = true
                            managementError = null
                            try {
                                viewModel.deleteChannel(communityId, selectedChannel.id, signer)
                                showDeleteChannelDialog = false
                            } catch (error: Exception) {
                                managementError = error.message ?: "Channel deletion failed"
                            } finally {
                                managementBusy = false
                            }
                        }
                    },
                ) { Text(if (managementBusy) "Deleting…" else "Delete permanently") }
            },
            dismissButton = {
                TextButton(enabled = !managementBusy, onClick = { showDeleteChannelDialog = false }) { Text("Cancel") }
            },
        )
    }
    if (showModerationDialog && moderationTargetPubkey != null) {
        val isBan = moderationAction == "ban"
        AlertDialog(
            onDismissRequest = { if (!managementBusy) showModerationDialog = false },
            title = { Text(if (isBan) "Ban member?" else "Kick member?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(moderationTargetPubkey!!)
                    Text(
                        if (moderationRequiresRefounding) {
                            "This operation refounds the community and rotates its root keys. It is irreversible for the removed member and requires the remaining members to refresh."
                        } else {
                            "The member will be removed from the public community Guestbook."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    managementError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !managementBusy && signer != null,
                    onClick = {
                        scope.launch {
                            managementBusy = true
                            managementError = null
                            try {
                                if (isBan) {
                                    viewModel.banMember(communityId, moderationTargetPubkey!!, signer)
                                } else {
                                    viewModel.kickMember(communityId, moderationTargetPubkey!!, signer)
                                }
                                showModerationDialog = false
                                moderationTargetPubkey = null
                                moderationAction = ""
                            } catch (error: Exception) {
                                managementError = error.message ?: "Member moderation failed"
                            } finally {
                                managementBusy = false
                            }
                        }
                    },
                ) { Text(if (managementBusy) "Applying…" else if (isBan) "Ban permanently" else "Kick member") }
            },
            dismissButton = {
                TextButton(enabled = !managementBusy, onClick = { showModerationDialog = false }) { Text("Cancel") }
            },
        )
    }
    }
}
}


private fun java.io.InputStream.readLimited(maxBytes: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    var total = 0
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        total += count
        require(total <= maxBytes) { "Il file supera il limite di ${maxBytes / (1024 * 1024)} MB" }
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}

private fun concordMessageTimeLabel(createdAt: Long): String =
    runCatching {
        java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(createdAt * 1000L))
    }.getOrDefault("")

/** The NIP-89/Nostr client tag is signed inside the rumor; absent tags stay honestly unknown. */
private fun concordMessageClientLabel(rawRumorJson: String): String =
    Regex("""\["client","([^"]+)""")
        .find(rawRumorJson)
        ?.groupValues
        ?.getOrNull(1)
        ?.takeIf { it.isNotBlank() }
        ?: "Client non indicato"

private fun concordRolePermissionLabel(bit: Int): String = when (bit) {
    ConcordPermissions.MANAGE_ROLES -> "Manage roles"
    ConcordPermissions.MANAGE_CHANNELS -> "Manage channels"
    ConcordPermissions.MANAGE_METADATA -> "Manage community details"
    ConcordPermissions.KICK -> "Kick members"
    ConcordPermissions.BAN -> "Ban members"
    ConcordPermissions.MANAGE_MESSAGES -> "Manage messages"
    ConcordPermissions.CREATE_INVITE -> "Create invite links"
    ConcordPermissions.VIEW_AUDIT_LOG -> "View audit log"
    ConcordPermissions.MENTION_EVERYONE -> "Mention everyone"
    ConcordPermissions.PIN_MESSAGES -> "Pin messages"
    else -> "Permission $bit"
}
