package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.BotRelationship
import com.example.data.CharacterCard
import com.example.data.CharacterDraft
import com.example.data.ChatMessage
import com.example.data.ChatModelOption
import com.example.data.ChatSession
import com.example.data.ChatStyleOption
import com.example.data.GenderOption
import com.example.data.MAX_PINNED_MEMORIES
import com.example.data.Persona
import com.example.data.TriggeredLoreDetail
import com.example.data.UiState
import com.example.data.WorldbookEntry
import com.example.data.autoCapitalizeName
import com.example.data.formatMessageAsPinnedMemory
import com.example.ui.components.AdaptiveChatTextPalette
import com.example.ui.components.BotProfileModal
import com.example.ui.components.BranchTreeOverlay
import com.example.ui.components.ChatVersionHistorySheet
import com.example.ui.components.CosmicCard
import com.example.ui.components.FadeInEntrance
import com.example.ui.components.ForkBranchDialog
import com.example.ui.components.GlowPillButton
import com.example.ui.components.GroupCastManagerSheet
import com.example.ui.components.GroupDynamicsSheet
import com.example.ui.components.LoreInspectorDialog
import com.example.ui.components.MessageActionsSheet
import com.example.ui.components.OutlinePillChip
import com.example.ui.components.PortraitArt
import com.example.ui.components.RoleplayFormattedText
import com.example.ui.components.SceneCardHud
import com.example.ui.components.StoryMemorySheet
import com.example.ui.components.StudioDiffDialog
import com.example.ui.components.WhisperTargetSheet
import com.example.ui.components.WorldbookViewerSheet
import com.example.ui.components.rememberAdaptiveChatTextPalette
import com.example.ui.components.solidBubbleTextPalette
import androidx.compose.material3.AlertDialog
import com.example.ui.theme.LocalLoreColors
import com.example.viewmodel.ExtractedLoreProposal
import com.example.viewmodel.StoryExportFormat
import com.example.viewmodel.StreamingState
import kotlinx.coroutines.delay

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatScreen(
    session: ChatSession,
    allChats: List<ChatSession>,
    members: List<CharacterCard>,
    groupCandidates: List<CharacterCard>,
    messagesState: UiState<List<ChatMessage>>,
    streamingState: StreamingState,
    worldbookEntries: List<WorldbookEntry>,
    worldbookCharacterIds: Map<String, String>,
    personas: List<Persona>,
    accountDisplayName: String,
    isPrimaryFavorite: Boolean,
    currentUserId: String,
    immersionMode: Boolean,
    initialDraft: String,
    replySuggestions: List<String>,
    isLoadingSuggestions: Boolean,
    isBantering: Boolean,
    isSummarizing: Boolean,
    isExtractingLore: Boolean,
    pendingExtractedLore: ExtractedLoreProposal?,
    formatPlaceholderText: (text: String, charName: String, activePersona: Persona?) -> String,
    onToggleImmersionMode: (Boolean) -> Unit,
    onSaveDraft: (String) -> Unit,
    onGenerateSuggestions: () -> Unit,
    onClearSuggestions: () -> Unit,
    onBack: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSelectModel: (ChatModelOption) -> Unit,
    onSelectStyle: (ChatStyleOption) -> Unit,
    onSelectPersona: (String?) -> Unit,
    onSaveAdvanced: (Double, Long, String) -> Unit,
    onToggleWorldbookEntry: (String, Boolean) -> Unit,
    onSnoozeWorldbookEntry: (String) -> Unit = {},
    activeStickyWorldbookEntryIds: Set<String> = emptySet(),
    snoozedWorldbookEntryIds: Set<String> = emptySet(),
    onEditWorldbook: (CharacterCard) -> Unit,
    onUpdateSceneCard: (location: String, time: String, mood: String) -> Unit,
    onUpdatePinnedMemories: (List<String>) -> Unit,
    onTogglePinMemory: (ChatMessage) -> Unit,
    onUpdateAutoSummary: (String) -> Unit,
    onSummarizeNow: () -> Unit,
    onUpdateGroupDynamics: (directorMode: String, relationships: List<BotRelationship>) -> Unit,
    onInjectPlotTwist: (twistText: String, reactNow: Boolean) -> Unit,
    onStartBanter: () -> Unit,
    onStopBanter: () -> Unit,
    onForkFromMessage: (messageId: String, branchLabel: String) -> Unit,
    onSwitchChat: (String) -> Unit,
    onUpdateBranch: (String, String) -> Unit,
    onDeleteBranch: (String) -> Unit,
    onExtractLore: (CharacterCard) -> Unit,
    onConfirmExtractedLore: () -> Unit,
    onDeclineExtractedLore: () -> Unit,
    onBuildExportText: (StoryExportFormat, Boolean, Boolean) -> String,
    onSendMessage: (text: String, speakerId: String?, isOoc: Boolean, whisperTarget: CharacterCard?) -> Unit,
    onContinueMessage: (String?) -> Unit,
    onEditMessage: (ChatMessage, String) -> Unit,
    onRegenerateMessage: (ChatMessage) -> Unit,
    onSelectVariant: (ChatMessage, Int) -> Unit,
    onRewindFromMessage: (String) -> Unit,
    onTogglePin: () -> Unit,
    onToggleArchive: () -> Unit,
    onDuplicateChat: () -> Unit,
    onUpdateGroupMembers: (List<CharacterCard>, List<String>, Boolean) -> Unit,
    onToggleUserMuted: () -> Unit = {},
    onStartFreshConversation: () -> Unit = {},
    onRevertToPastChat: (ChatSession) -> Unit = {},
    onEditBot: (CharacterCard) -> Unit = {},
    onDeleteBot: (CharacterCard) -> Unit = {},
    onClearChat: () -> Unit,
    onDeleteChat: () -> Unit,
    onDeleteMessage: (String) -> Unit,
    onCopiedToast: () -> Unit,
    failedReplyMessage: String? = null,
    isWelcomeInFlight: Boolean = false,
    onRetryReply: () -> Unit = {},
) {
    BackHandler(onBack = onBack)

    val extra = LocalLoreColors.current
    val context = LocalContext.current
    val listState = rememberLazyListState()

    var composerText by remember(session.id) { mutableStateOf(initialDraft) }
    var hydratedDraft by remember(session.id) { mutableStateOf(initialDraft.isNotEmpty()) }
    LaunchedEffect(session.id, initialDraft) {
        if (!hydratedDraft && composerText.isEmpty() && initialDraft.isNotEmpty()) {
            composerText = initialDraft
            hydratedDraft = true
        }
    }

    var showModelMenu by remember { mutableStateOf(false) }
    var showStyleMenu by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    var showPersonaSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showCastSheet by remember { mutableStateOf(false) }
    var showFullIntroModal by remember { mutableStateOf(false) }
    var showBotProfileModal by remember { mutableStateOf(false) }
    var showMemorySheet by remember { mutableStateOf(false) }
    var showDynamicsSheet by remember { mutableStateOf(false) }
    var showWhisperSheet by remember { mutableStateOf(false) }
    var showBranchesSheet by remember { mutableStateOf(false) }
    var showVersionHistorySheet by remember { mutableStateOf(false) }
    var showFreshConfirmDialog by remember { mutableStateOf(false) }
    var showWorldbookViewer by remember { mutableStateOf(false) }
    var worldbookFocusEntryId by remember { mutableStateOf<String?>(null) }
    var forkTargetMessageId by remember { mutableStateOf<String?>(null) }
    var loreInspectorDetails by remember { mutableStateOf<List<TriggeredLoreDetail>?>(null) }
    var actionTargetMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var editTargetMessage by remember(session.id) { mutableStateOf<ChatMessage?>(null) }
    var editExpanded by remember(session.id) { mutableStateOf(false) }
    var savedDraftBeforeEdit by remember(session.id) { mutableStateOf("") }
    var nextSpeakerId by remember { mutableStateOf<String?>(null) }
    var whisperTarget by remember(session.id) { mutableStateOf<CharacterCard?>(null) }

    val beginInlineEdit: (ChatMessage) -> Unit = { msg ->
        if (editTargetMessage == null) {
            savedDraftBeforeEdit = composerText
        }
        editTargetMessage = msg
        composerText = msg.resolvedContent()
        editExpanded = false
    }
    val cancelInlineEdit: () -> Unit = {
        editTargetMessage = null
        editExpanded = false
        composerText = savedDraftBeforeEdit
    }

    val modelOption = ChatModelOption.fromKey(session.selectedModel)
    val styleOption = ChatStyleOption.fromKey(session.chatStyle)
    val activePersona = personas.firstOrNull { it.id == session.activePersonaId }
    val primaryChar = members.firstOrNull()
    val messages = (messagesState as? UiState.Success)?.data.orEmpty()
    val isGenerating = streamingState is StreamingState.Generating && streamingState.chatId == session.id
    val isGroup = session.chatType == "GROUP"
    val pinnedMemorySet = remember(session.pinnedMemories) { session.pinnedMemories.toSet() }
    val memoryFactForMessage: (ChatMessage) -> String = { msg ->
        val resolved = msg.resolvedContent()
        val body = if (msg.senderType == "BOT" && resolved.contains("{{")) {
            formatPlaceholderText(resolved, msg.senderName, activePersona)
        } else {
            resolved
        }
        formatMessageAsPinnedMemory(
            senderType = msg.senderType,
            senderName = msg.senderName,
            resolvedContent = body,
            isTwist = msg.isTwist,
        )
    }
    val visibleWorldbookCount = remember(worldbookEntries, currentUserId) {
        worldbookEntries.count { it.enabled || it.ownerId == currentUserId }
    }
    val hasOwnedMember = remember(members, currentUserId) {
        members.any { it.ownerId == currentUserId }
    }
    val showWorldbookAccess = visibleWorldbookCount > 0 || hasOwnedMember

    val rootBranchId = session.parentChatId?.ifBlank { null } ?: session.id
    val branches = remember(allChats, rootBranchId, session) {
        allChats.filter { (it.id == rootBranchId || it.parentChatId == rootBranchId) && !it.archived }
            .ifEmpty { listOf(session) }
    }
    val pastChats = remember(allChats, rootBranchId) {
        allChats.filter { it.parentChatId == rootBranchId && it.archived }
            .sortedByDescending { it.updatedAt?.seconds ?: 0L }
    }

    val membersById = remember(members) { members.associateBy { it.id } }
    val personasById = remember(personas) { personas.associateBy { it.id } }
    val latestBotMessageId = remember(messages) {
        messages.lastOrNull { it.senderType == "BOT" && !it.isTwist }?.id
    }

    LaunchedEffect(messages) {
        val currentIds = messages.map { it.id }.toSet()
        actionTargetMessage?.let { target ->
            if (target.id !in currentIds) actionTargetMessage = null
        }
        editTargetMessage?.let { target ->
            if (target.id !in currentIds) cancelInlineEdit()
        }
    }

    var lastMsgCount by remember(session.id) { mutableIntStateOf(messages.size) }
    var wasGenerating by remember(session.id) { mutableStateOf(false) }
    var lastSuggestionCount by remember(session.id) { mutableIntStateOf(replySuggestions.size) }
    LaunchedEffect(messages.size, isGenerating, replySuggestions.size) {
        val total = messages.size + 1 + (if (isGenerating) 1 else 0)
        val grew = messages.size > lastMsgCount
        val startedGenerating = isGenerating && !wasGenerating
        val gotSuggestions = replySuggestions.size > lastSuggestionCount
        if (total > 0 && (grew || startedGenerating || gotSuggestions)) {
            listState.animateScrollToItem(total - 1)
        } else if (total > 0 && messages.size < lastMsgCount) {
            val maxValidIndex = (total - 1).coerceAtLeast(0)
            if (listState.firstVisibleItemIndex > maxValidIndex) {
                listState.scrollToItem(maxValidIndex)
            }
        }
        lastMsgCount = messages.size
        wasGenerating = isGenerating
        lastSuggestionCount = replySuggestions.size
    }

    var hudHidden by remember(session.id) { mutableStateOf(false) }
    var showImmersionBanner by remember { mutableStateOf(false) }
    var hudBannerText by remember { mutableStateOf("") }

    LaunchedEffect(immersionMode) {
        if (!immersionMode) {
            hudHidden = false
            showImmersionBanner = false
        }
    }

    LaunchedEffect(showImmersionBanner, hudBannerText) {
        if (showImmersionBanner) {
            delay(2400L)
            showImmersionBanner = false
        }
    }

    val toggleImmersion: () -> Unit = {
        val next = !immersionMode
        onToggleImmersionMode(next)
        if (next) {
            hudBannerText = "Immersion Mode · Double-tap anywhere to hide header"
            showImmersionBanner = true
        } else {
            hudHidden = false
            showImmersionBanner = false
        }
    }

    val toggleHudIfImmersion: () -> Unit = {
        if (immersionMode) {
            val nextHidden = !hudHidden
            hudHidden = nextHidden
            if (nextHidden) {
                hudBannerText = "Header hidden · Double-tap anywhere to restore"
                showImmersionBanner = true
            } else {
                showImmersionBanner = false
            }
        }
    }

    val hudVisible = !(immersionMode && hudHidden)
    val adaptiveChatPalette = rememberAdaptiveChatTextPalette(
        portraitData = primaryChar?.portraitData ?: primaryChar?.avatarData,
        portraitStyle = primaryChar?.portraitStyle ?: session.memberStyles.firstOrNull() ?: "PLUM",
        immersionMode = immersionMode,
        hudHidden = hudHidden,
        accent = extra.accent,
    )

    val introText = if (isGroup) {
        "Group chat with ${session.memberNames.joinToString(", ")}. Tap any character icon below to make them speak!"
    } else {
        val raw = primaryChar?.intro?.ifBlank { primaryChar.description.take(400) }.orEmpty()
        formatPlaceholderText(raw, primaryChar?.name ?: session.title, activePersona)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0912))
            .pointerInput(immersionMode) {
                detectTapGestures(onDoubleTap = { toggleHudIfImmersion() })
            },
    ) {
        // Full-bleed character portrait background (vivid & luminous in Immersion, softer in Solid)
        if (primaryChar != null) {
            PortraitArt(
                name = primaryChar.name,
                portraitStyle = primaryChar.portraitStyle,
                portraitData = primaryChar.portraitData ?: primaryChar.avatarData,
                letterSize = 180.sp,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        when {
                            immersionMode && hudHidden -> Brush.verticalGradient(
                                0.0f to Color(0xFF090812).copy(alpha = 0.22f),
                                0.38f to Color(0xFF0E0A1C).copy(alpha = 0.14f),
                                0.75f to Color(0xFF090812).copy(alpha = 0.44f),
                                1.0f to Color(0xFF07060D).copy(alpha = 0.72f),
                            )
                            immersionMode -> Brush.verticalGradient(
                                0.0f to Color(0xFF140E26).copy(alpha = 0.42f),
                                0.38f to Color(0xFF1A1030).copy(alpha = 0.30f),
                                0.75f to Color(0xFF0D0A1A).copy(alpha = 0.58f),
                                1.0f to Color(0xFF090812).copy(alpha = 0.84f),
                            )
                            else -> Brush.verticalGradient(
                                0.0f to Color(0xFF0C0B16).copy(alpha = 0.82f),
                                0.5f to Color(0xFF0C0B16).copy(alpha = 0.86f),
                                1.0f to Color(0xFF0A0912).copy(alpha = 0.94f),
                            )
                        }
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
        ) {
            AnimatedVisibility(
                visible = hudVisible,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Top bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF0E0C1A).copy(alpha = 0.40f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                            modifier = Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack).testTag("chat_back_button"),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
                            }
                        }

                        // Compact character pill using full remaining width before ellipsis
                        Box(modifier = Modifier.weight(1f)) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xFF0E0C1A).copy(alpha = 0.40f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(999.dp))
                                    .testTag("chat_header_profile_pill")
                                    .clickable {
                                        if (primaryChar != null) showBotProfileModal = true
                                        else showFullIntroModal = true
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    PortraitArt(
                                        name = session.title,
                                        portraitStyle = primaryChar?.portraitStyle ?: "PLUM",
                                        portraitData = primaryChar?.avatarData ?: primaryChar?.portraitData,
                                        letterSize = 15.sp,
                                        modifier = Modifier.size(34.dp).clip(CircleShape),
                                    )
                                    Column {
                                        Text(
                                            text = session.title,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (isGroup) "${members.size} bots" else "@${primaryChar?.creatorName?.ifBlank { "Creator" } ?: "Creator"}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.72f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        // Solid vs Immersion Mode toggle button
                        Surface(
                            shape = CircleShape,
                            color = if (immersionMode) extra.accent.copy(alpha = 0.36f) else Color(0xFF0E0C1A).copy(alpha = 0.40f),
                            border = BorderStroke(1.dp, if (immersionMode) extra.accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.16f)),
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .testTag("chat_mode_toggle_button")
                                .clickable { toggleImmersion() },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (immersionMode) Icons.Rounded.ChatBubbleOutline else Icons.Rounded.Wallpaper,
                                    contentDescription = if (immersionMode) "Switch to Solid mode" else "Switch to Immersion mode",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        // Overflow menu button (opens frosted aesthetic sheet)
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF0E0C1A).copy(alpha = 0.40f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .testTag("chat_overflow_button")
                                .clickable { showOverflow = true },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.MoreVert, "More options", tint = Color.White)
                            }
                        }
                    }

                    SceneCardHud(
                        session = session,
                        isSummarizing = isSummarizing,
                        branchCount = branches.size,
                        worldbookCount = visibleWorldbookCount,
                        versionHistoryCount = pastChats.size,
                        showWorldbookChip = showWorldbookAccess,
                        onOpenWorldbook = {
                            worldbookFocusEntryId = null
                            showWorldbookViewer = true
                        },
                        onOpenMemory = { showMemorySheet = true },
                        onOpenBranches = { showBranchesSheet = true },
                        onOpenVersionHistory = { showVersionHistorySheet = true },
                    )
                }
            }

            // Messages + Compact expandable Intro Card at top
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(
                    horizontal = 14.dp,
                    vertical = if (immersionMode && hudHidden) 14.dp else 8.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(if (immersionMode) 16.dp else 12.dp),
                modifier = Modifier.weight(1f),
            ) {
                item(key = "intro_card") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (immersionMode) Color(0xFF0C0A16).copy(alpha = 0.42f) else Color.Black.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, if (immersionMode) extra.accent.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.14f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .testTag("chat_intro_card")
                            .combinedClickable(
                                onClick = { showFullIntroModal = true },
                                onDoubleClick = toggleHudIfImmersion,
                            ),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = session.title,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White,
                                    )
                                    Text(
                                        text = if (isGroup) "Group · ${members.size} characters" else "@${primaryChar?.creatorName?.ifBlank { "Creator" } ?: "Creator"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.72f),
                                    )
                                }
                                if (!isGroup && primaryChar != null) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (isPrimaryFavorite) extra.accent.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, if (isPrimaryFavorite) extra.accent else Color.White.copy(alpha = 0.2f)),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable { onToggleFavorite(primaryChar.id) },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (isPrimaryFavorite) Icons.Rounded.Check else Icons.Rounded.Add,
                                                contentDescription = "Collect favorite",
                                                tint = Color.White,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Text(
                                                text = if (isPrimaryFavorite) "Collected" else "Collect",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White,
                                            )
                                        }
                                    }
                                }
                            }
                            if (introText.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Text(
                                        text = buildAnnotatedString {
                                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.White)) {
                                                append("Intro. ")
                                            }
                                            withStyle(SpanStyle(color = Color.White.copy(alpha = 0.85f))) {
                                                append(introText)
                                            }
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Icon(
                                        Icons.Rounded.OpenInFull,
                                        contentDescription = "Expand intro",
                                        tint = Color.White.copy(alpha = 0.72f),
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            if (showWorldbookAccess) {
                                Spacer(Modifier.height(10.dp))
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = extra.accent.copy(alpha = 0.18f),
                                    border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.50f)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(999.dp))
                                        .testTag("chat_intro_worldbook_button")
                                        .clickable {
                                            worldbookFocusEntryId = null
                                            showWorldbookViewer = true
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                            contentDescription = null,
                                            tint = extra.accent,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = if (visibleWorldbookCount > 0) "Worldbook ($visibleWorldbookCount)" else "Worldbook",
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = Color.White,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (messagesState is UiState.Error) {
                    item(key = "messages_error_card") {
                        FadeInEntrance(durationMillis = 220) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = extra.danger.copy(alpha = 0.22f),
                                border = BorderStroke(1.dp, extra.danger.copy(alpha = 0.72f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("chat_messages_error_card"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Warning,
                                        contentDescription = "Chat error",
                                        tint = extra.danger,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = messagesState.message,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }

                if (messages.isEmpty() && !isGenerating && messagesState !is UiState.Error) {
                    val isLoadingMessages = messagesState is UiState.Loading
                    val awaitingWelcome = isLoadingMessages || (isWelcomeInFlight && !isGroup && !primaryChar?.welcomeMessage.isNullOrBlank())
                    item(key = "starter_prompt") {
                        FadeInEntrance(durationMillis = 280) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = Color.Black.copy(alpha = 0.42f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .combinedClickable(
                                        onClick = {},
                                        onDoubleClick = toggleHudIfImmersion,
                                    ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    if (awaitingWelcome) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = extra.accent,
                                        )
                                    }
                                    Text(
                                        text = when {
                                            awaitingWelcome -> "Starting the scene with ${session.title}…"
                                            isGroup -> "Tap a character's icon below to make them speak, or send a message to kick things off!"
                                            else -> "Send a message below to begin the scene with ${session.title}."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.84f),
                                    )
                                }
                            }
                        }
                    }
                }

                items(messages, key = { it.id.ifBlank { "msg_${it.hashCode()}" } }) { msg ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                fadeInSpec = tween(240, easing = FastOutSlowInEasing),
                                fadeOutSpec = tween(160),
                            ),
                    ) {
                        val avatarUri = when (msg.senderType) {
                            "USER" -> personasById[msg.senderId]?.let { it.avatarData ?: it.portraitData }
                            else -> membersById[msg.senderId]?.let { it.avatarData ?: it.portraitData }
                        }
                        val regeneratingMatch = (streamingState as? StreamingState.Generating)
                            ?.takeIf { isGenerating && it.regeneratingMessageId == msg.id }
                        if (regeneratingMatch != null) {
                            StreamingMessageItem(
                                speakerName = regeneratingMatch.speakerName,
                                speakerStyle = regeneratingMatch.speakerStyle,
                                avatarData = avatarUri,
                                partialText = regeneratingMatch.partialText,
                                triggeredLore = regeneratingMatch.triggeredLore,
                                immersionMode = immersionMode,
                                adaptivePalette = adaptiveChatPalette,
                                isRegenerating = true,
                                onDoubleTap = toggleHudIfImmersion,
                            )
                        } else {
                            val resolvedContent = msg.resolvedContent()
                            val displayMsg = when {
                                msg.senderType == "BOT" && resolvedContent.contains("{{") -> {
                                    msg.copy(content = formatPlaceholderText(resolvedContent, msg.senderName, activePersona))
                                }
                                resolvedContent != msg.content -> msg.copy(content = resolvedContent)
                                else -> msg
                            }
                            val isLatestBot = msg.id == latestBotMessageId
                            val isPinnedMemory = memoryFactForMessage(msg) in pinnedMemorySet
                            ChatMessageItem(
                                message = displayMsg,
                                avatarData = avatarUri,
                                immersionMode = immersionMode,
                                hudVisible = hudVisible,
                                adaptivePalette = adaptiveChatPalette,
                                showBottomActions = isLatestBot && !isGenerating && !isBantering,
                                isPinnedMemory = isPinnedMemory,
                                isLoadingSuggestions = isLatestBot && isLoadingSuggestions,
                                replySuggestions = if (isLatestBot) replySuggestions else emptyList(),
                                onOpenActions = { actionTargetMessage = msg },
                                onDoubleTap = toggleHudIfImmersion,
                                onInspectLore = { details -> loreInspectorDetails = details },
                                onSelectVariant = { nextIdx -> onSelectVariant(msg, nextIdx) },
                                onEditQuick = { beginInlineEdit(msg) },
                                onRegenerateQuick = {
                                    onClearSuggestions()
                                    onRegenerateMessage(msg)
                                },
                                onSuggestionsQuick = onGenerateSuggestions,
                                onPickSuggestion = { suggestion ->
                                    composerText = suggestion
                                    hydratedDraft = true
                                    hudHidden = false
                                    onSaveDraft(suggestion)
                                    onClearSuggestions()
                                },
                                onDismissSuggestions = onClearSuggestions,
                                onCopy = {
                                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cb.setPrimaryClip(ClipData.newPlainText("LoreChat Message", displayMsg.content))
                                    onCopiedToast()
                                },
                                onDelete = { onDeleteMessage(msg.id) },
                            )
                        }
                    }
                }

                if (isGenerating && streamingState is StreamingState.Generating && streamingState.regeneratingMessageId == null) {
                    item(key = "streaming_bubble") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = tween(220, easing = FastOutSlowInEasing),
                                    fadeOutSpec = tween(140),
                                ),
                        ) {
                            val spk = members.firstOrNull { it.name == streamingState.speakerName }
                            StreamingMessageItem(
                                speakerName = streamingState.speakerName,
                                speakerStyle = streamingState.speakerStyle,
                                avatarData = spk?.avatarData ?: spk?.portraitData,
                                partialText = streamingState.partialText,
                                triggeredLore = streamingState.triggeredLore,
                                immersionMode = immersionMode,
                                adaptivePalette = adaptiveChatPalette,
                                isRegenerating = false,
                                onDoubleTap = toggleHudIfImmersion,
                            )
                        }
                    }
                }
            }

            Column(modifier = Modifier.fillMaxWidth()) {

            AnimatedVisibility(
                visible = !failedReplyMessage.isNullOrBlank() && !isGenerating && !isBantering,
                enter = fadeIn(tween(200)) + expandVertically(tween(200)),
                exit = fadeOut(tween(150)) + shrinkVertically(tween(150)),
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = extra.danger.copy(alpha = 0.24f),
                    border = BorderStroke(1.dp, extra.danger.copy(alpha = 0.72f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("chat_failed_reply_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = "Reply error",
                            tint = extra.danger,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = failedReplyMessage.orEmpty(),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = extra.accent.copy(alpha = 0.92f),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .testTag("chat_retry_reply_button")
                                .clickable(onClick = onRetryReply),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Retry bot reply",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Retry reply",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }

            if (isBantering) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = extra.accent.copy(alpha = 0.24f),
                    border = BorderStroke(1.dp, extra.accent),
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 2.dp, color = extra.accent)
                        Text("Bots are bantering…", style = MaterialTheme.typography.labelMedium, color = Color.White)
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = extra.danger.copy(alpha = 0.9f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .testTag("stop_banter_button")
                                .clickable(onClick = onStopBanter),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(Icons.Rounded.Stop, null, tint = Color.White, modifier = Modifier.size(13.dp))
                                Text("Stop", style = MaterialTheme.typography.labelSmall, color = Color.White)
                            }
                        }
                    }
                }
            }

            if (isGroup && members.isNotEmpty()) {
                val hasDraftText = composerText.isNotBlank()
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // Prominent circular bot portrait speaker triggers
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        members.forEach { m ->
                            val picked = nextSpeakerId == m.id
                            val isMuted = m.id in session.mutedMemberIds
                            val ringColor = when {
                                picked -> extra.accent
                                isMuted -> Color.White.copy(alpha = 0.22f)
                                else -> Color.White.copy(alpha = 0.40f)
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(14.dp))
                                    .alpha(if (isMuted && !picked) 0.5f else 1f)
                                    .testTag("group_speaker_icon_${m.id}")
                                    .clickable(enabled = !isGenerating) {
                                        if (hasDraftText) {
                                            nextSpeakerId = if (picked) null else m.id
                                        } else {
                                            // Empty composer: tap immediately makes this character speak & react!
                                            onClearSuggestions()
                                            onSendMessage("", m.id, false, null)
                                        }
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            ) {
                                Box {
                                    PortraitArt(
                                        name = m.name,
                                        portraitStyle = m.portraitStyle,
                                        portraitData = m.avatarData ?: m.portraitData,
                                        letterSize = 18.sp,
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(CircleShape)
                                            .border(if (picked) 2.5.dp else 1.5.dp, ringColor, CircleShape),
                                    )
                                    if (isMuted) {
                                        Surface(
                                            shape = CircleShape,
                                            color = Color(0xFF1A1728),
                                            modifier = Modifier.size(16.dp).align(Alignment.BottomEnd),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Rounded.VolumeOff, "Muted", tint = extra.textSecondary, modifier = Modifier.size(10.dp))
                                            }
                                        }
                                    } else if (picked) {
                                        Surface(
                                            shape = CircleShape,
                                            color = extra.accent,
                                            modifier = Modifier.size(16.dp).align(Alignment.BottomEnd),
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Rounded.Check, "Next speaker", tint = Color.White, modifier = Modifier.size(10.dp))
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = m.name.substringBefore(" ").take(10),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (picked) extra.accent else Color.White.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        // Compact group controls right beside speakers
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinePillChip(
                                    onClick = onStartBanter,
                                    enabled = !isGenerating && !isBantering && members.size >= 2,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("start_banter_chip"),
                                ) {
                                    Icon(Icons.Rounded.Forum, null, tint = extra.accent, modifier = Modifier.size(14.dp))
                                    Text("Banter", style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinePillChip(
                                    selected = whisperTarget != null,
                                    onClick = { showWhisperSheet = true },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("open_whisper_chip"),
                                ) {
                                    Icon(Icons.Rounded.VisibilityOff, null, tint = extra.accent, modifier = Modifier.size(14.dp))
                                    Text(whisperTarget?.name?.let { "Whisper: $it" } ?: "Whisper", style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinePillChip(
                                    selected = session.userMuted,
                                    onClick = onToggleUserMuted,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("toggle_mute_self_chip"),
                                ) {
                                    Icon(
                                        imageVector = if (session.userMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                        contentDescription = null,
                                        tint = if (session.userMuted) extra.danger else extra.accent,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = if (session.userMuted) "You: Muted" else "Mute Me",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                OutlinePillChip(
                                    selected = false,
                                    onClick = { showCastSheet = true },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("manage_cast_chip"),
                                ) {
                                    Icon(Icons.Rounded.Groups, null, tint = extra.accent, modifier = Modifier.size(15.dp))
                                    Text("Cast", style = MaterialTheme.typography.labelSmall)
                                }
                                if (nextSpeakerId != null) {
                                    OutlinePillChip(
                                        selected = false,
                                        onClick = { nextSpeakerId = null },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Text(if (session.directorMode == "SMART") "Auto" else "Cycle", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom frosted translucent composer card (doubles as Inline Message Editor!)
            val activeEditMsg = editTargetMessage
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF100E1C).copy(alpha = if (activeEditMsg != null) 0.90f else if (immersionMode) 0.48f else 0.68f),
                border = BorderStroke(
                    width = if (activeEditMsg != null) 1.4.dp else 1.dp,
                    color = when {
                        activeEditMsg != null -> extra.accent.copy(alpha = 0.85f)
                        whisperTarget != null -> extra.accent.copy(alpha = 0.75f)
                        else -> Color.White.copy(alpha = 0.18f)
                    },
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Column(modifier = Modifier.padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 8.dp)) {
                    if (activeEditMsg != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                tint = extra.accent,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Editing ${activeEditMsg.senderName}'s message",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = extra.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { editExpanded = !editExpanded },
                                modifier = Modifier.testTag("inline_edit_expand_button"),
                            ) {
                                Icon(
                                    imageVector = if (editExpanded) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                                    contentDescription = if (editExpanded) "Collapse editor" else "Expand editor",
                                    tint = Color.White.copy(alpha = 0.78f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            IconButton(
                                onClick = cancelInlineEdit,
                                modifier = Modifier.testTag("inline_edit_cancel_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Cancel edit",
                                    tint = Color.White.copy(alpha = 0.78f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    } else if (whisperTarget != null) {
                        Row(
                            modifier = Modifier.padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            whisperTarget?.let { target ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = extra.accent.copy(alpha = 0.22f),
                                    modifier = Modifier.clip(RoundedCornerShape(999.dp)).clickable { whisperTarget = null },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(Icons.Rounded.VisibilityOff, null, tint = extra.accent, modifier = Modifier.size(12.dp))
                                        Text("Whisper → ${target.name}", style = MaterialTheme.typography.labelSmall, color = extra.accent)
                                        Icon(Icons.Rounded.Close, "Clear whisper", tint = extra.accent, modifier = Modifier.size(12.dp))
                                    }
                                }
                            }
                        }
                    }

                    BasicTextField(
                        value = composerText,
                        onValueChange = {
                            composerText = it
                            if (activeEditMsg == null) {
                                hydratedDraft = true
                                onSaveDraft(it)
                            }
                        },
                        cursorBrush = SolidColor(extra.accent),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
                        maxLines = if (activeEditMsg != null && editExpanded) 12 else if (activeEditMsg != null) 7 else 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 6.dp)
                            .testTag("chat_composer_input"),
                        decorationBox = { inner ->
                            Box {
                                if (composerText.isEmpty()) {
                                    Text(
                                        text = when {
                                            activeEditMsg != null -> "Edit message text…"
                                            whisperTarget != null -> "Whisper privately to ${whisperTarget!!.name}…"
                                            else -> "Send a message"
                                        },
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = Color.White.copy(alpha = 0.5f),
                                    )
                                }
                                inner()
                            }
                        },
                    )

                    Spacer(Modifier.height(8.dp))

                    if (activeEditMsg != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // * Text * shortcut pill
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.40f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(999.dp))
                                    .testTag("inline_edit_action_shortcut")
                                    .clickable {
                                        composerText = if (composerText.isEmpty() || composerText.endsWith(" ") || composerText.endsWith("\n")) {
                                            "$composerText*action*"
                                        } else {
                                            "$composerText *action*"
                                        }
                                    },
                            ) {
                                Text(
                                    text = "* Text *",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = extra.accent,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }

                            Spacer(Modifier.weight(1f))

                            TextButton(onClick = cancelInlineEdit) {
                                Text("Cancel", color = Color.White.copy(alpha = 0.72f))
                            }

                            val canSave = composerText.isNotBlank()
                            Surface(
                                shape = CircleShape,
                                color = if (canSave) extra.accent else extra.accent.copy(alpha = 0.25f),
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .testTag("inline_edit_save_button")
                                    .clickable(enabled = canSave) {
                                        val updated = composerText.trim()
                                        val target = activeEditMsg
                                        editTargetMessage = null
                                        editExpanded = false
                                        composerText = savedDraftBeforeEdit
                                        onEditMessage(target, updated)
                                    },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Save edited message",
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // Active Persona chip with circular cropped avatar & gender cue
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (activePersona != null) extra.accent.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, if (activePersona != null) extra.accent.copy(alpha = 0.62f) else Color.White.copy(alpha = 0.16f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .testTag("chat_persona_pill")
                                    .clickable { showPersonaSheet = true },
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    val activeLabel = activePersona?.name?.trim()?.takeIf { it.isNotEmpty() }?.autoCapitalizeName() ?: accountDisplayName
                                    PortraitArt(
                                        name = activeLabel,
                                        portraitStyle = activePersona?.portraitStyle ?: "INDIGO",
                                        portraitData = activePersona?.avatarData ?: activePersona?.portraitData,
                                        letterSize = 11.sp,
                                        modifier = Modifier.size(22.dp).clip(CircleShape),
                                    )
                                    val genderSymbol = activePersona?.gender?.let { GenderOption.fromKey(it)?.symbol }
                                    Text(
                                        text = buildString {
                                            append(activeLabel)
                                            if (!genderSymbol.isNullOrBlank()) append(" $genderSymbol")
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            // Model selector pill (opens aesthetic frosted popup)
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color.White.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.34f)),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(999.dp))
                                    .testTag("chat_model_pill")
                                    .clickable { showModelMenu = true },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(extra.accent))
                                    Text(modelOption.label, style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1)
                                    Icon(Icons.Rounded.KeyboardArrowDown, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(14.dp))
                                }
                            }

                            // Writing Style button (opens aesthetic frosted popup)
                            Surface(
                                shape = CircleShape,
                                color = Color.White.copy(alpha = 0.08f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .testTag("chat_style_pill")
                                    .clickable { showStyleMenu = true },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.AutoAwesome, "Writing style", tint = extra.accent, modifier = Modifier.size(19.dp))
                                }
                            }

                            Spacer(Modifier.weight(1f))

                            // Options drawer button
                            IconButton(
                                onClick = { showSettingsSheet = true },
                                modifier = Modifier.testTag("chat_settings_button"),
                            ) {
                                Icon(Icons.Rounded.Menu, "Chat Options & Worldbook", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(20.dp))
                            }

                            // Send / Continue circular button
                            val hasText = composerText.isNotBlank()
                            Surface(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .testTag("chat_send_button")
                                    .clickable(enabled = !isGenerating) {
                                        val txt = composerText
                                        composerText = ""
                                        onSaveDraft("")
                                        onClearSuggestions()
                                        if (txt.isBlank() && messages.any { it.senderType == "BOT" }) {
                                            onContinueMessage(nextSpeakerId)
                                        } else {
                                            onSendMessage(txt, nextSpeakerId, false, whisperTarget)
                                        }
                                    },
                                shape = CircleShape,
                                color = if (hasText) extra.accent else extra.accent.copy(alpha = 0.25f),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (isGenerating) {
                                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                                    } else {
                                        Icon(
                                            imageVector = if (hasText) Icons.AutoMirrored.Rounded.Send else Icons.Rounded.FastForward,
                                            contentDescription = if (hasText) "Send" else "Continue scene",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp),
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

        // Subtle auto-fading Immersion / HUD toggle guide pill
        AnimatedVisibility(
            visible = showImmersionBanner && hudBannerText.isNotBlank(),
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(start = 20.dp, end = 20.dp, top = 12.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xFF0E0C1A).copy(alpha = 0.84f),
                border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.6f)),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(999.dp))
                    .clickable {
                        if (hudHidden) hudHidden = false
                        showImmersionBanner = false
                    },
            ) {
                Text(
                    text = hudBannerText,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }

    if (showFullIntroModal) {
        FullIntroDialog(
            title = session.title,
            portraitStyle = primaryChar?.portraitStyle ?: "PLUM",
            avatarData = primaryChar?.avatarData ?: primaryChar?.portraitData,
            introText = introText,
            worldbookCount = visibleWorldbookCount,
            showWorldbookButton = showWorldbookAccess,
            onOpenWorldbook = {
                showFullIntroModal = false
                worldbookFocusEntryId = null
                showWorldbookViewer = true
            },
            onDismiss = { showFullIntroModal = false },
        )
    }

    if (showModelMenu) {
        ModelPickerSheet(
            selected = modelOption,
            onDismiss = { showModelMenu = false },
            onSelect = { opt ->
                showModelMenu = false
                onSelectModel(opt)
            },
        )
    }

    if (showStyleMenu) {
        StylePickerSheet(
            selected = styleOption,
            onDismiss = { showStyleMenu = false },
            onSelect = { st ->
                showStyleMenu = false
                onSelectStyle(st)
            },
        )
    }

    if (showOverflow) {
        ChatOverflowSheet(
            session = session,
            isGroup = isGroup,
            branchCount = branches.size,
            worldbookCount = visibleWorldbookCount,
            showWorldbookItem = showWorldbookAccess,
            immersionMode = immersionMode,
            onDismiss = { showOverflow = false },
            onOpenWorldbook = {
                showOverflow = false
                worldbookFocusEntryId = null
                showWorldbookViewer = true
            },
            onOpenMemory = { showOverflow = false; showMemorySheet = true },
            onOpenDynamics = { showOverflow = false; showDynamicsSheet = true },
            onOpenCast = { showOverflow = false; showCastSheet = true },
            onOpenBranches = { showOverflow = false; showBranchesSheet = true },
            onToggleImmersion = { showOverflow = false; toggleImmersion() },
            onTogglePin = { showOverflow = false; onTogglePin() },
            onOpenSettings = { showOverflow = false; showSettingsSheet = true },
            onClearChat = { showOverflow = false; onClearChat() },
            onFreshConversation = { showOverflow = false; showFreshConfirmDialog = true },
            onDeleteChat = { showOverflow = false; onDeleteChat() },
        )
    }

    if (showPersonaSheet) {
        PersonaPickerSheet(
            accountDisplayName = accountDisplayName,
            personas = personas,
            selectedId = session.activePersonaId,
            onDismiss = { showPersonaSheet = false },
            onSelect = { id ->
                showPersonaSheet = false
                onSelectPersona(id)
            },
        )
    }

    if (showSettingsSheet) {
        ChatSettingsSheet(
            session = session,
            worldbookEntries = worldbookEntries,
            worldbookCharacterIds = worldbookCharacterIds,
            members = members,
            currentUserId = currentUserId,
            onDismiss = { showSettingsSheet = false },
            onSave = { temp, depth, instr ->
                showSettingsSheet = false
                onSaveAdvanced(temp, depth, instr)
            },
            onToggleLore = onToggleWorldbookEntry,
            onOpenWorldbookViewer = { focusId ->
                showSettingsSheet = false
                worldbookFocusEntryId = focusId
                showWorldbookViewer = true
            },
            onEditWorldbook = { ownedBot ->
                if (ownedBot.ownerId == currentUserId) {
                    showSettingsSheet = false
                    onEditWorldbook(ownedBot)
                }
            },
            onOpenMemory = { showSettingsSheet = false; showMemorySheet = true },
        )
    }

    if (showWorldbookViewer) {
        WorldbookViewerSheet(
            sessionTitle = session.title,
            isGroup = isGroup,
            members = members,
            entries = worldbookEntries,
            worldbookCharacterIds = worldbookCharacterIds,
            disabledEntryIds = session.disabledWorldbookEntryIds.toSet(),
            activePersistentEntryIds = session.activePersistentWorldbookEntryIds.toSet(),
            activeStickyEntryIds = activeStickyWorldbookEntryIds,
            snoozedEntryIds = snoozedWorldbookEntryIds,
            currentUserId = currentUserId,
            initialFocusEntryId = worldbookFocusEntryId,
            onDismiss = {
                showWorldbookViewer = false
                worldbookFocusEntryId = null
            },
            onCopied = onCopiedToast,
            onToggleEntryForChat = onToggleWorldbookEntry,
            onSnoozeUntilNextKeyword = onSnoozeWorldbookEntry,
            onEditOwnerWorldbook = { ownedBot ->
                if (ownedBot.ownerId == currentUserId) {
                    showWorldbookViewer = false
                    worldbookFocusEntryId = null
                    onEditWorldbook(ownedBot)
                }
            },
        )
    }

    if (showCastSheet && isGroup) {
        GroupCastManagerSheet(
            currentMembers = members,
            candidates = groupCandidates,
            initialMutedIds = session.mutedMemberIds,
            initialUserMuted = session.userMuted,
            onDismiss = { showCastSheet = false },
            onSave = { updatedMembers, updatedMuted, updatedUserMuted ->
                showCastSheet = false
                onUpdateGroupMembers(updatedMembers, updatedMuted, updatedUserMuted)
            },
        )
    }

    if (showMemorySheet) {
        StoryMemorySheet(
            session = session,
            isSummarizing = isSummarizing,
            onDismiss = { showMemorySheet = false },
            onSaveSummary = onUpdateAutoSummary,
            onSummarizeNow = onSummarizeNow,
            onSavePinnedMemories = onUpdatePinnedMemories,
        )
    }

    if (showDynamicsSheet && isGroup) {
        GroupDynamicsSheet(
            session = session,
            members = members,
            onDismiss = { showDynamicsSheet = false },
            onSave = { mode, rels ->
                showDynamicsSheet = false
                onUpdateGroupDynamics(mode, rels)
            },
        )
    }

    if (showWhisperSheet && isGroup) {
        WhisperTargetSheet(
            members = members,
            activeTargetId = whisperTarget?.id,
            onDismiss = { showWhisperSheet = false },
            onSelect = { chosen ->
                whisperTarget = chosen
                showWhisperSheet = false
            },
        )
    }

    if (showBranchesSheet) {
        BranchTreeOverlay(
            currentChatId = session.id,
            branches = branches,
            onDismiss = { showBranchesSheet = false },
            onSelectChat = onSwitchChat,
            onUpdateBranch = onUpdateBranch,
            onDeleteBranch = onDeleteBranch,
        )
    }

    if (showVersionHistorySheet) {
        ChatVersionHistorySheet(
            activeSession = session,
            pastChats = pastChats,
            onDismiss = { showVersionHistorySheet = false },
            onStartFresh = onStartFreshConversation,
            onRevert = onRevertToPastChat,
            onDelete = onDeleteBranch,
        )
    }

    if (showBotProfileModal && primaryChar != null) {
        BotProfileModal(
            character = primaryChar,
            isOwner = primaryChar.ownerId == currentUserId,
            isFavorite = isPrimaryFavorite,
            worldbookCount = visibleWorldbookCount,
            formattedIntro = introText,
            onDismiss = { showBotProfileModal = false },
            onStartChat = { showBotProfileModal = false },
            onToggleFavorite = { onToggleFavorite(primaryChar.id) },
            onOpenWorldbook = {
                worldbookFocusEntryId = null
                showWorldbookViewer = true
            },
            onEditBot = if (primaryChar.ownerId == currentUserId) ({ onEditBot(primaryChar) }) else null,
            onDeleteBot = if (primaryChar.ownerId == currentUserId) ({ onDeleteBot(primaryChar) }) else null,
        )
    }

    if (showFreshConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showFreshConfirmDialog = false },
            icon = { Icon(Icons.Rounded.RestartAlt, null, tint = extra.accent) },
            title = { Text("Start Fresh Conversation?") },
            text = {
                Text("This saves your current chat to Version History and wipes bot memories, auto-summary, and messages without deleting the chat.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showFreshConfirmDialog = false
                        onStartFreshConversation()
                    },
                    modifier = Modifier.testTag("confirm_overflow_fresh_button"),
                ) {
                    Text("Start Fresh", color = extra.accent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showFreshConfirmDialog = false }) {
                    Text("Cancel", color = extra.textSecondary)
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    forkTargetMessageId?.let { msgId ->
        ForkBranchDialog(
            onDismiss = { forkTargetMessageId = null },
            onConfirmFork = { label ->
                forkTargetMessageId = null
                onForkFromMessage(msgId, label)
            },
        )
    }

    loreInspectorDetails?.let { details ->
        LoreInspectorDialog(
            details = details,
            onDismiss = { loreInspectorDetails = null },
        )
    }

    pendingExtractedLore?.let { pending ->
        StudioDiffDialog(
            proposal = pending.proposal,
            currentDraft = CharacterDraft(name = pending.targetBotName),
            contextLabel = "Lore Extractor (${pending.targetBotName})",
            onDismiss = onDeclineExtractedLore,
            onApply = onConfirmExtractedLore,
            onDecline = onDeclineExtractedLore,
        )
    }

    actionTargetMessage?.let { msg ->
        val ownedTarget = members.firstOrNull { it.ownerId == currentUserId }
        val isPinnedMemory = memoryFactForMessage(msg) in pinnedMemorySet
        val isMemoryFull = session.pinnedMemories.size >= MAX_PINNED_MEMORIES
        MessageActionsSheet(
            message = msg,
            isGenerating = isGenerating || isExtractingLore,
            canExtractLore = ownedTarget != null,
            isPinnedMemory = isPinnedMemory,
            isMemoryFull = isMemoryFull,
            onDismiss = { actionTargetMessage = null },
            onEdit = { beginInlineEdit(msg) },
            onRegenerate = { onRegenerateMessage(msg) },
            onContinue = { onContinueMessage(msg.senderId) },
            onTogglePinMemory = { onTogglePinMemory(msg) },
            onCopy = {
                val resolved = if (msg.senderType == "BOT" && msg.content.contains("{{")) {
                    formatPlaceholderText(msg.content, msg.senderName, activePersona)
                } else {
                    msg.content
                }
                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cb.setPrimaryClip(ClipData.newPlainText("LoreChat Message", resolved))
                onCopiedToast()
            },
            onForkFromHere = { forkTargetMessageId = msg.id },
            onExtractLore = { ownedTarget?.let(onExtractLore) },
            onRewindFromHere = { onRewindFromMessage(msg.id) },
            onDelete = { onDeleteMessage(msg.id) },
        )
    }
}

@Composable
private fun FullIntroDialog(
    title: String,
    portraitStyle: String,
    avatarData: String?,
    introText: String,
    worldbookCount: Int,
    showWorldbookButton: Boolean,
    onOpenWorldbook: () -> Unit,
    onDismiss: () -> Unit,
) {
    val extra = LocalLoreColors.current
    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(top = 36.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF12101D).copy(alpha = 0.86f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, top = 48.dp, bottom = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.White)) {
                                append("Intro.  ")
                            }
                            withStyle(SpanStyle(color = Color.White.copy(alpha = 0.88f))) {
                                append(introText.ifBlank { "No intro written for this character yet." })
                            }
                        },
                        style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 25.sp),
                    )
                    if (showWorldbookButton) {
                        OutlinePillChip(
                            selected = true,
                            onClick = onOpenWorldbook,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("intro_dialog_worldbook_button"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = extra.accent, modifier = Modifier.size(16.dp))
                            Text(
                                text = if (worldbookCount > 0) "View Worldbook ($worldbookCount)" else "View Worldbook",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                            )
                        }
                    }
                }
            }
            PortraitArt(
                name = title,
                portraitStyle = portraitStyle,
                portraitData = avatarData,
                letterSize = 30.sp,
                modifier = Modifier
                    .offset(y = (-36).dp)
                    .size(72.dp)
                    .clip(CircleShape)
                    .border(2.5.dp, Color(0xFF14131E), CircleShape),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatMessageItem(
    message: ChatMessage,
    avatarData: String?,
    immersionMode: Boolean,
    hudVisible: Boolean,
    adaptivePalette: AdaptiveChatTextPalette,
    showBottomActions: Boolean = false,
    isPinnedMemory: Boolean = false,
    isLoadingSuggestions: Boolean = false,
    replySuggestions: List<String> = emptyList(),
    onOpenActions: () -> Unit,
    onDoubleTap: () -> Unit,
    onInspectLore: (List<TriggeredLoreDetail>) -> Unit,
    onSelectVariant: (Int) -> Unit,
    onEditQuick: () -> Unit = {},
    onRegenerateQuick: () -> Unit = {},
    onSuggestionsQuick: () -> Unit = {},
    onPickSuggestion: (String) -> Unit = {},
    onDismissSuggestions: () -> Unit = {},
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    val extra = LocalLoreColors.current
    val isUser = message.senderType == "USER"
    val isTwist = message.isTwist || message.senderType == "SYSTEM"
    val hasVariants = !isUser && !isTwist && message.variants.size > 1
    val activeIdx = message.activeVariantIdx.coerceIn(0, (message.variants.size - 1).coerceAtLeast(0))
    val immersionShadow = remember {
        Shadow(
            color = Color.Black.copy(alpha = 0.88f),
            offset = Offset(0f, 1.5f),
            blurRadius = 6f,
        )
    }

    val loreDetailsForMessage = remember(message.triggeredLore, message.triggeredLoreDetails) {
        if (message.triggeredLoreDetails.isNotEmpty()) {
            message.triggeredLoreDetails.map { TriggeredLoreDetail.decode(it) }
        } else {
            message.triggeredLore.map { TriggeredLoreDetail(it, "Triggered during this turn", "") }
        }
    }

    if (isTwist) {
        val gold = Color(0xFFFBBF24)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0xFF281D0A).copy(alpha = if (immersionMode) 0.72f else 0.88f),
            border = BorderStroke(1.2.dp, gold.copy(alpha = 0.7f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .clip(RoundedCornerShape(18.dp))
                .combinedClickable(onClick = {}, onDoubleClick = onDoubleTap, onLongClick = onOpenActions),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Rounded.Bolt, null, tint = gold, modifier = Modifier.size(16.dp))
                    Text("PLOT TWIST", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = gold)
                    if (isPinnedMemory) {
                        Spacer(Modifier.weight(1f))
                        Icon(
                            imageVector = Icons.Rounded.Bookmark,
                            contentDescription = "Pinned to memory",
                            tint = extra.accent,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                RoleplayFormattedText(
                    text = message.content,
                    baseColor = Color.White.copy(alpha = 0.94f),
                    actionColor = gold.copy(alpha = 0.85f),
                    dialogueColor = Color.White,
                    textShadow = if (immersionMode) immersionShadow else null,
                )
            }
        }
        return
    }

    val swipeModifier = if (hasVariants) {
        Modifier.pointerInput(message.id, activeIdx, message.variants.size) {
            var accum = 0f
            detectHorizontalDragGestures(
                onDragStart = { accum = 0f },
                onHorizontalDrag = { _, dragAmount -> accum += dragAmount },
                onDragEnd = {
                    if (accum < -70f && activeIdx < message.variants.lastIndex) {
                        onSelectVariant(activeIdx + 1)
                    } else if (accum > 70f && activeIdx > 0) {
                        onSelectVariant(activeIdx - 1)
                    }
                },
            )
        }
    } else {
        Modifier
    }

    if (immersionMode) {
        // Pure transparent Immersion Mode (NO background box/border) — both bot & user share the crisp novel layout
        val isWhisper = !message.whisperTargetName.isNullOrBlank()
        val imShadow = adaptivePalette.textShadow
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(swipeModifier)
                .combinedClickable(
                    onClick = {},
                    onDoubleClick = onDoubleTap,
                    onLongClick = onOpenActions,
                )
                .padding(horizontal = 4.dp, vertical = 6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PortraitArt(
                    name = message.senderName,
                    portraitStyle = message.senderStyle,
                    portraitData = avatarData,
                    letterSize = 16.sp,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, adaptivePalette.avatarRingColor, CircleShape),
                )
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = message.senderName,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                shadow = imShadow,
                            ),
                            color = adaptivePalette.headerNameColor,
                        )
                        if (isUser && message.isOoc) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (adaptivePalette.isLightBackground) {
                                    Color.White.copy(alpha = 0.65f)
                                } else {
                                    extra.accent.copy(alpha = 0.25f)
                                },
                            ) {
                                Text("OOC", style = MaterialTheme.typography.labelSmall, color = adaptivePalette.accentOnSurface, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                            }
                        } else if (isWhisper) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (adaptivePalette.isLightBackground) {
                                    Color.White.copy(alpha = 0.65f)
                                } else {
                                    extra.accent.copy(alpha = 0.25f)
                                },
                            ) {
                                Text(
                                    text = "Whisper → ${message.whisperTargetName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = adaptivePalette.accentOnSurface,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }
                    val subtitle = when {
                        isUser -> "You"
                        message.modelUsed.isNotBlank() -> message.modelUsed
                        else -> ""
                    }
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall.copy(shadow = imShadow),
                            color = adaptivePalette.headerSubColor,
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (isPinnedMemory) {
                    Icon(
                        imageVector = Icons.Rounded.Bookmark,
                        contentDescription = "Pinned to memory",
                        tint = adaptivePalette.accentOnSurface,
                        modifier = Modifier.size(15.dp),
                    )
                }
                if (hasVariants) {
                    VariantSwitcherPill(
                        activeIdx = activeIdx,
                        total = message.variants.size,
                        onPrev = { onSelectVariant(activeIdx - 1) },
                        onNext = { onSelectVariant(activeIdx + 1) },
                    )
                }
                IconButton(onClick = onOpenActions) {
                    Icon(Icons.Rounded.MoreHoriz, "Message actions", tint = adaptivePalette.iconTint, modifier = Modifier.size(18.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            RoleplayFormattedText(
                text = message.content,
                baseColor = adaptivePalette.actionAndPlainColor,
                actionColor = adaptivePalette.actionAndPlainColor,
                dialogueColor = adaptivePalette.dialogueColor,
                textShadow = imShadow,
                modifier = Modifier.padding(start = 4.dp, end = 4.dp),
            )
            if (!isUser && showBottomActions) {
                LatestBotActionBar(
                    immersionMode = true,
                    isLoadingSuggestions = isLoadingSuggestions,
                    replySuggestions = replySuggestions,
                    onEdit = onEditQuick,
                    onRegenerate = onRegenerateQuick,
                    onGenerateSuggestions = onSuggestionsQuick,
                    onPickSuggestion = onPickSuggestion,
                    onDismissSuggestions = onDismissSuggestions,
                )
            }
        }
    } else {
        // Solid Mode Bubble Card with long-press actions + variant switcher!
        val isWhisper = !message.whisperTargetName.isNullOrBlank()
        val bubbleBg = when {
            message.isOoc -> Color(0xFF1A2234).copy(alpha = 0.92f)
            isUser -> extra.accent.copy(alpha = 0.28f)
            else -> Color(0xFF131318).copy(alpha = 0.94f)
        }
        val bubbleTextPalette = remember(bubbleBg, extra.accent) {
            solidBubbleTextPalette(bubbleColor = bubbleBg, accent = extra.accent)
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = bubbleBg,
                border = BorderStroke(
                    width = if (isWhisper || message.isOoc) 1.3.dp else 1.dp,
                    color = when {
                        isWhisper || message.isOoc -> extra.accent.copy(alpha = 0.72f)
                        isUser -> extra.accent.copy(alpha = 0.55f)
                        else -> Color.White.copy(alpha = 0.10f)
                    },
                ),
                modifier = Modifier
                    .widthIn(max = 336.dp)
                    .then(swipeModifier)
                    .clip(RoundedCornerShape(20.dp))
                    .combinedClickable(
                        onClick = {},
                        onDoubleClick = onDoubleTap,
                        onLongClick = onOpenActions,
                    ),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PortraitArt(
                            name = message.senderName,
                            portraitStyle = message.senderStyle,
                            portraitData = avatarData,
                            letterSize = 13.sp,
                            modifier = Modifier.size(26.dp).clip(CircleShape),
                        )
                        Text(
                            text = message.senderName,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (isUser) bubbleTextPalette.headerNameColor else bubbleTextPalette.accentOnSurface,
                        )
                        if (message.isOoc) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = extra.accent.copy(alpha = 0.22f),
                            ) {
                                Text("OOC", style = MaterialTheme.typography.labelSmall, color = bubbleTextPalette.accentOnSurface, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                            }
                        } else if (isWhisper) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = extra.accent.copy(alpha = 0.22f),
                            ) {
                                Text("Whisper → ${message.whisperTargetName}", style = MaterialTheme.typography.labelSmall, color = bubbleTextPalette.accentOnSurface, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                            }
                        } else if (!isUser && message.modelUsed.isNotBlank()) {
                            Text(
                                text = "· ${message.modelUsed}",
                                style = MaterialTheme.typography.labelSmall,
                                color = bubbleTextPalette.headerSubColor,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (isPinnedMemory) {
                            Icon(
                                imageVector = Icons.Rounded.Bookmark,
                                contentDescription = "Pinned to memory",
                                tint = bubbleTextPalette.accentOnSurface,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        IconButton(onClick = onOpenActions) {
                            Icon(Icons.Rounded.MoreHoriz, "Message actions", tint = bubbleTextPalette.iconTint, modifier = Modifier.size(18.dp))
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    RoleplayFormattedText(
                        text = message.content,
                        baseColor = bubbleTextPalette.actionAndPlainColor,
                        actionColor = bubbleTextPalette.actionAndPlainColor,
                        dialogueColor = bubbleTextPalette.dialogueColor,
                    )

                    if (hasVariants) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            VariantSwitcherPill(
                                activeIdx = activeIdx,
                                total = message.variants.size,
                                onPrev = { onSelectVariant(activeIdx - 1) },
                                onNext = { onSelectVariant(activeIdx + 1) },
                            )
                        }
                    }
                }
            }
            if (!isUser && showBottomActions) {
                LatestBotActionBar(
                    immersionMode = false,
                    isLoadingSuggestions = isLoadingSuggestions,
                    replySuggestions = replySuggestions,
                    onEdit = onEditQuick,
                    onRegenerate = onRegenerateQuick,
                    onGenerateSuggestions = onSuggestionsQuick,
                    onPickSuggestion = onPickSuggestion,
                    onDismissSuggestions = onDismissSuggestions,
                )
            }
        }
    }
}

@Composable
private fun LatestBotActionBar(
    immersionMode: Boolean,
    isLoadingSuggestions: Boolean,
    replySuggestions: List<String>,
    onEdit: () -> Unit,
    onRegenerate: () -> Unit,
    onGenerateSuggestions: () -> Unit,
    onPickSuggestion: (String) -> Unit,
    onDismissSuggestions: () -> Unit,
) {
    val extra = LocalLoreColors.current
    val pillFill = Color(0xFF141320).copy(alpha = if (immersionMode) 0.56f else 0.84f)
    val pillBorder = Color.White.copy(alpha = if (immersionMode) 0.16f else 0.13f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LatestMessageActionPill(
                icon = Icons.Rounded.Edit,
                label = "Edit",
                fillColor = pillFill,
                borderColor = pillBorder,
                iconTint = Color.White.copy(alpha = 0.88f),
                onClick = onEdit,
                modifier = Modifier.testTag("latest_bot_edit_button"),
            )
            LatestMessageActionPill(
                icon = Icons.Rounded.Refresh,
                label = "Regenerate",
                fillColor = pillFill,
                borderColor = pillBorder,
                iconTint = extra.accent,
                onClick = onRegenerate,
                modifier = Modifier.testTag("latest_bot_regenerate_button"),
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (replySuggestions.isNotEmpty() || isLoadingSuggestions) {
                    extra.accent.copy(alpha = 0.22f)
                } else {
                    pillFill
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (replySuggestions.isNotEmpty() || isLoadingSuggestions) {
                        extra.accent.copy(alpha = 0.72f)
                    } else {
                        pillBorder
                    },
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(999.dp))
                    .testTag("latest_bot_suggestions_button")
                    .clickable(enabled = !isLoadingSuggestions, onClick = onGenerateSuggestions),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (isLoadingSuggestions) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 2.dp,
                            color = extra.accent,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "Response suggestions",
                            tint = extra.accent,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Text(
                        text = if (isLoadingSuggestions) "Drafting…" else "Suggestions",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.94f),
                        maxLines = 1,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = replySuggestions.isNotEmpty(),
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF131120).copy(alpha = if (immersionMode) 0.74f else 0.92f),
                border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.42f)),
                modifier = Modifier.widthIn(max = 360.dp),
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = extra.accent,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "Suggested responses",
                                style = MaterialTheme.typography.labelMedium,
                                color = extra.accent,
                            )
                        }
                        IconButton(
                            onClick = onDismissSuggestions,
                            modifier = Modifier.testTag("dismiss_suggestions_button"),
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Dismiss suggestions",
                                tint = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    replySuggestions.forEachIndexed { idx, suggestion ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White.copy(alpha = 0.06f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(14.dp))
                                .testTag("reply_suggestion_$idx")
                                .clickable { onPickSuggestion(suggestion) },
                        ) {
                            Text(
                                text = suggestion,
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                                color = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LatestMessageActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    fillColor: Color,
    borderColor: Color,
    iconTint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = fillColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.94f),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun VariantSwitcherPill(
    activeIdx: Int,
    total: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    val extra = LocalLoreColors.current
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color.White.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.4f)),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .testTag("variant_prev_button")
                    .clickable(enabled = activeIdx > 0, onClick = onPrev)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Icon(
                    Icons.Rounded.KeyboardArrowLeft,
                    contentDescription = "Previous take",
                    tint = if (activeIdx > 0) Color.White else Color.White.copy(alpha = 0.3f),
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = "${activeIdx + 1}/$total",
                style = MaterialTheme.typography.labelSmall,
                color = extra.accent,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .testTag("variant_next_button")
                    .clickable(enabled = activeIdx < total - 1, onClick = onNext)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Icon(
                    Icons.Rounded.KeyboardArrowRight,
                    contentDescription = "Next take",
                    tint = if (activeIdx < total - 1) Color.White else Color.White.copy(alpha = 0.3f),
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StreamingMessageItem(
    speakerName: String,
    speakerStyle: String,
    avatarData: String?,
    partialText: String,
    triggeredLore: List<String>,
    immersionMode: Boolean,
    adaptivePalette: AdaptiveChatTextPalette,
    isRegenerating: Boolean = false,
    onDoubleTap: () -> Unit,
) {
    val extra = LocalLoreColors.current
    val effectiveShadow = if (immersionMode) adaptivePalette.textShadow else null
    val effectiveHeaderName = if (immersionMode) adaptivePalette.headerNameColor else extra.accent
    val effectiveAccent = if (immersionMode) adaptivePalette.accentOnSurface else extra.accent
    val effectiveDialogue = if (immersionMode) adaptivePalette.dialogueColor else Color.White
    val effectiveAction = if (immersionMode) adaptivePalette.actionAndPlainColor else Color(0xFFD8D2F2).copy(alpha = 0.78f)
    val effectiveStatusColor = if (immersionMode) adaptivePalette.headerSubColor else Color.White.copy(alpha = 0.78f)
    val pulseTransition = rememberInfiniteTransition(label = "stream_dot_pulse")
    val dotAlpha by pulseTransition.animateFloat(
        initialValue = 0.28f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "stream_dot_alpha",
    )
    val content: @Composable () -> Unit = {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PortraitArt(
                    name = speakerName,
                    portraitStyle = speakerStyle,
                    portraitData = avatarData,
                    letterSize = 14.sp,
                    modifier = Modifier
                        .size(if (immersionMode) 40.dp else 28.dp)
                        .clip(CircleShape)
                        .then(
                            if (immersionMode) Modifier.border(1.5.dp, adaptivePalette.avatarRingColor, CircleShape) else Modifier
                        ),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            speakerName,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (immersionMode) FontWeight.SemiBold else FontWeight.Medium,
                                shadow = effectiveShadow,
                            ),
                            color = effectiveHeaderName,
                        )
                        if (isRegenerating) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (immersionMode && adaptivePalette.isLightBackground) {
                                    Color.White.copy(alpha = 0.65f)
                                } else {
                                    Color.White.copy(alpha = 0.12f)
                                },
                            ) {
                                Text(
                                    text = "Character",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (immersionMode) adaptivePalette.headerSubColor else Color.White.copy(alpha = 0.72f),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                )
                            }
                        } else {
                            CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 2.dp, color = effectiveAccent)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (partialText.isBlank()) {
                if (isRegenerating) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("regenerating_placeholder_row"),
                    ) {
                        Text(
                            text = "Regenerating...",
                            style = MaterialTheme.typography.bodyLarge.copy(
                                shadow = effectiveShadow,
                            ),
                            color = effectiveDialogue.copy(alpha = 0.88f),
                        )
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(effectiveDialogue.copy(alpha = dotAlpha)),
                        )
                    }
                } else {
                    Text(
                        "Thinking…",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            shadow = effectiveShadow,
                        ),
                        color = effectiveStatusColor,
                    )
                }
            } else {
                RoleplayFormattedText(
                    text = partialText,
                    baseColor = effectiveAction,
                    actionColor = effectiveAction,
                    dialogueColor = effectiveDialogue,
                    textShadow = effectiveShadow,
                )
            }
        }
    }
    if (immersionMode) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = {}, onDoubleClick = onDoubleTap)
                .padding(horizontal = 4.dp, vertical = 6.dp),
        ) {
            content()
        }
    } else {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF14131E).copy(alpha = 0.88f),
            border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .combinedClickable(onClick = {}, onDoubleClick = onDoubleTap),
        ) {
            Box(modifier = Modifier.padding(14.dp)) { content() }
        }
    }
}

@Composable
private fun LoreTriggeredRow(
    titles: List<String>,
    onClick: (() -> Unit)? = null,
) {
    val extra = LocalLoreColors.current
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        titles.forEach { title ->
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = extra.accent.copy(alpha = 0.16f),
                border = BorderStroke(0.8.dp, extra.accent.copy(alpha = 0.45f)),
                modifier = if (onClick != null) {
                    Modifier.clip(RoundedCornerShape(999.dp)).clickable(onClick = onClick)
                } else {
                    Modifier
                },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = extra.accent, modifier = Modifier.size(12.dp))
                    Text(title, style = MaterialTheme.typography.labelSmall, color = extra.accent)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PersonaPickerSheet(
    accountDisplayName: String,
    personas: List<Persona>,
    selectedId: String?,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit,
) {
    val extra = LocalLoreColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Active Persona", style = MaterialTheme.typography.headlineSmall)
            Text(
                text = "Bots in this chat will use your chosen persona's name, pronouns, and description.",
                style = MaterialTheme.typography.bodySmall,
                color = extra.textSecondary,
            )
            CosmicCard(
                borderColor = if (selectedId == null) extra.accent else null,
                onClick = { onSelect(null) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PortraitArt(
                        name = accountDisplayName,
                        portraitStyle = "INDIGO",
                        portraitData = null,
                        letterSize = 18.sp,
                        modifier = Modifier.size(44.dp).clip(CircleShape),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(accountDisplayName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Account display name (no persona backstory)",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.textSecondary,
                        )
                    }
                    if (selectedId == null) {
                        Icon(Icons.Rounded.Check, "Selected", tint = extra.accent, modifier = Modifier.size(18.dp))
                    }
                }
            }
            personas.forEach { p ->
                val isSelected = p.id == selectedId
                val genderOpt = GenderOption.fromKey(p.gender)
                CosmicCard(
                    borderColor = if (isSelected) extra.accent else null,
                    onClick = { onSelect(p.id) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val personaDisplayName = p.name.autoCapitalizeName()
                        PortraitArt(
                            name = personaDisplayName,
                            portraitStyle = p.portraitStyle,
                            portraitData = p.avatarData ?: p.portraitData,
                            letterSize = 18.sp,
                            modifier = Modifier.size(48.dp).clip(CircleShape),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(personaDisplayName, style = MaterialTheme.typography.titleSmall)
                                if (genderOpt != null) {
                                    Text(genderOpt.symbol, style = MaterialTheme.typography.labelLarge, color = extra.accent)
                                    Text(genderOpt.label, style = MaterialTheme.typography.labelSmall, color = extra.textSecondary)
                                }
                            }
                            Text(
                                text = p.description.ifBlank { "No bio added" },
                                style = MaterialTheme.typography.bodySmall,
                                color = extra.textSecondary,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (isSelected) {
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.Rounded.Check, "Active persona", tint = extra.accent, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatSettingsSheet(
    session: ChatSession,
    worldbookEntries: List<WorldbookEntry>,
    worldbookCharacterIds: Map<String, String>,
    members: List<CharacterCard>,
    currentUserId: String,
    onDismiss: () -> Unit,
    onSave: (Double, Long, String) -> Unit,
    onToggleLore: (String, Boolean) -> Unit,
    onOpenWorldbookViewer: (focusEntryId: String?) -> Unit,
    onEditWorldbook: (CharacterCard) -> Unit,
    onOpenMemory: () -> Unit,
) {
    val extra = LocalLoreColors.current
    var temp by remember(session) { mutableDoubleStateOf(session.temperature) }
    var depth by remember(session) { mutableLongStateOf(session.memoryDepth) }
    var instr by remember(session) { mutableStateOf(session.customInstructions) }
    val disabledSet = remember(session.disabledWorldbookEntryIds) { session.disabledWorldbookEntryIds.toSet() }
    val visibleEntries = remember(worldbookEntries, currentUserId) {
        worldbookEntries.filter { it.enabled || it.ownerId == currentUserId }
    }
    val ownedMembers = remember(members, currentUserId) {
        members.filter { it.ownerId == currentUserId }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("AI Options & Worldbook", style = MaterialTheme.typography.headlineSmall)

            OutlinePillChip(
                onClick = onOpenMemory,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Psychology, null, tint = extra.accent, modifier = Modifier.size(16.dp))
                Text("Memory & Summary", style = MaterialTheme.typography.labelMedium)
            }

            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Creativity (Temperature)", style = MaterialTheme.typography.titleSmall)
                    Text("%.2f".format(temp), color = extra.accent, style = MaterialTheme.typography.labelLarge)
                }
                Slider(
                    value = temp.toFloat(),
                    onValueChange = { temp = it.toDouble() },
                    valueRange = 0.2f..1.3f,
                    colors = SliderDefaults.colors(thumbColor = extra.accent, activeTrackColor = extra.accent),
                )
            }

            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Memory Window", style = MaterialTheme.typography.titleSmall)
                    Text("$depth messages", color = extra.accent, style = MaterialTheme.typography.labelLarge)
                }
                Slider(
                    value = depth.toFloat(),
                    onValueChange = { depth = it.toLong() },
                    valueRange = 4f..150f,
                    colors = SliderDefaults.colors(thumbColor = extra.accent, activeTrackColor = extra.accent),
                )
            }

            OutlinedTextField(
                value = instr,
                onValueChange = { instr = it.take(1000) },
                label = { Text("Custom Story Instructions") },
                placeholder = { Text("e.g. Keep tension high, focus on mystery clues") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = extra.accent,
                    unfocusedBorderColor = extra.cardBorder,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider(color = extra.cardBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = extra.accent, modifier = Modifier.size(18.dp))
                    Text("Worldbook (${visibleEntries.size})", style = MaterialTheme.typography.titleMedium)
                }
                if (visibleEntries.isNotEmpty()) {
                    TextButton(
                        onClick = { onOpenWorldbookViewer(null) },
                        modifier = Modifier.testTag("settings_view_worldbook_button"),
                    ) {
                        Icon(Icons.Rounded.Visibility, null, tint = extra.accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Read Lore", color = extra.accent)
                    }
                }
            }

            if (visibleEntries.isEmpty()) {
                Text("No worldbook entries attached to this chat yet.", style = MaterialTheme.typography.bodySmall, color = extra.textSecondary)
            } else {
                visibleEntries.forEach { entry ->
                    val isEnabledInChat = entry.enabled && entry.id !in disabledSet
                    CosmicCard(
                        cornerRadius = 14.dp,
                        onClick = { onOpenWorldbookViewer(entry.id) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                val isLockedActive = isEnabledInChat && entry.id in session.activePersistentWorldbookEntryIds
                                Text(entry.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = if (!isEnabledInChat) {
                                        "Off in this chat"
                                    } else if (isLockedActive) {
                                        "Active (until disabled)"
                                    } else if (entry.everyTurn) {
                                        "Every turn"
                                    } else {
                                        "Keywords: ${entry.keywords.take(5).joinToString(", ")}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isEnabledInChat) extra.accent else extra.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (entry.content.isNotBlank()) {
                                    Text(
                                        text = entry.content,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extra.textSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (entry.enabled && entry.id.isNotBlank()) {
                                Spacer(Modifier.width(8.dp))
                                Switch(
                                    checked = isEnabledInChat,
                                    onCheckedChange = { onToggleLore(entry.id, it) },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = extra.accent),
                                )
                            }
                        }
                    }
                }
            }

            if (ownedMembers.size == 1) {
                OutlinePillChip(
                    selected = true,
                    onClick = { onEditWorldbook(ownedMembers.first()) },
                    modifier = Modifier.fillMaxWidth().testTag("settings_edit_worldbook_button"),
                ) {
                    Icon(Icons.Rounded.Edit, null, tint = extra.accent, modifier = Modifier.size(16.dp))
                    Text("Edit Worldbook (Owner)", style = MaterialTheme.typography.labelMedium)
                }
            } else if (ownedMembers.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ownedMembers.forEach { ownedBot ->
                        OutlinePillChip(
                            selected = true,
                            onClick = { onEditWorldbook(ownedBot) },
                        ) {
                            Icon(Icons.Rounded.Edit, null, tint = extra.accent, modifier = Modifier.size(15.dp))
                            Text("Edit ${ownedBot.name}", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            GlowPillButton(
                text = "Save Options",
                modifier = Modifier.fillMaxWidth(),
                onClick = { onSave(temp, depth, instr) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelPickerSheet(
    selected: ChatModelOption,
    onDismiss: () -> Unit,
    onSelect: (ChatModelOption) -> Unit,
) {
    val extra = LocalLoreColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = extra.accent.copy(alpha = 0.16f),
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Speed, null, tint = extra.accent, modifier = Modifier.size(20.dp))
                    }
                }
                Column {
                    Text("AI Model", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Pick speed vs depth for this conversation",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            ChatModelOption.entries.forEach { opt ->
                val isSelected = opt == selected
                CosmicCard(
                    cornerRadius = 18.dp,
                    borderColor = if (isSelected) extra.accent else null,
                    onClick = { onSelect(opt) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("model_option_${opt.key.lowercase()}"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (isSelected) extra.accent.copy(alpha = 0.14f) else Color.Transparent)
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) extra.accent.copy(alpha = 0.24f) else extra.accentSecondary.copy(alpha = 0.12f)
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = when (opt) {
                                    ChatModelOption.BOLT_LITE, ChatModelOption.SPARK_RP -> Icons.Rounded.Bolt
                                    ChatModelOption.HYDROGEN, ChatModelOption.HYDROGEN_STORY -> Icons.Rounded.AutoFixHigh
                                    ChatModelOption.FLASH_PRO, ChatModelOption.FLASH_NOVEL -> Icons.Rounded.AutoAwesome
                                },
                                contentDescription = null,
                                tint = if (isSelected) extra.accent else extra.accentSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = opt.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isSelected) extra.accent else MaterialTheme.colorScheme.onSurface,
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (isSelected) extra.accent.copy(alpha = 0.22f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                ) {
                                    Text(
                                        text = opt.badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSelected) extra.accent else extra.textSecondary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Text(
                                text = opt.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = extra.textSecondary,
                            )
                        }
                        if (isSelected) {
                            Icon(Icons.Rounded.Check, "Selected", tint = extra.accent, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StylePickerSheet(
    selected: ChatStyleOption,
    onDismiss: () -> Unit,
    onSelect: (ChatStyleOption) -> Unit,
) {
    val extra = LocalLoreColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = extra.accent.copy(alpha = 0.16f),
                    modifier = Modifier.size(38.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = extra.accent, modifier = Modifier.size(20.dp))
                    }
                }
                Column {
                    Text("Writing Style", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Shape tone, pacing & paragraph length",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            ChatStyleOption.entries.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    pair.forEach { st ->
                        val isSelected = st == selected
                        CosmicCard(
                            cornerRadius = 18.dp,
                            borderColor = if (isSelected) extra.accent else null,
                            onClick = { onSelect(st) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("style_option_${st.key.lowercase()}"),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (isSelected) extra.accent.copy(alpha = 0.15f) else Color.Transparent)
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = st.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isSelected) extra.accent else MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (isSelected) {
                                        Icon(Icons.Rounded.Check, "Selected", tint = extra.accent, modifier = Modifier.size(16.dp))
                                    }
                                }
                                Text(
                                    text = st.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extra.textSecondary,
                                    minLines = 2,
                                    maxLines = 3,
                                )
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatOverflowSheet(
    session: ChatSession,
    isGroup: Boolean,
    branchCount: Int,
    worldbookCount: Int,
    showWorldbookItem: Boolean,
    immersionMode: Boolean,
    onDismiss: () -> Unit,
    onOpenWorldbook: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenDynamics: () -> Unit,
    onOpenCast: () -> Unit,
    onOpenBranches: () -> Unit,
    onToggleImmersion: () -> Unit,
    onTogglePin: () -> Unit,
    onOpenSettings: () -> Unit,
    onClearChat: () -> Unit,
    onFreshConversation: () -> Unit,
    onDeleteChat: () -> Unit,
) {
    val extra = LocalLoreColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(session.title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (showWorldbookItem) {
                OverflowTile(
                    icon = Icons.AutoMirrored.Rounded.MenuBook,
                    title = if (worldbookCount > 0) "View Worldbook ($worldbookCount)" else "View Worldbook",
                    subtitle = "Read world lore & entries (view only)",
                    onClick = onOpenWorldbook,
                )
            }
            OverflowTile(Icons.Rounded.Psychology, "Story Memory & Summary", "Pinned facts and auto-summary", onOpenMemory)
            if (isGroup) {
                OverflowTile(Icons.Rounded.Tune, "Group Dynamics & Director", "Relationships & turn pacing", onOpenDynamics)
                OverflowTile(Icons.Rounded.Groups, "Manage Group Cast", "Add, remove, or mute characters", onOpenCast)
            }
            OverflowTile(
                icon = Icons.AutoMirrored.Rounded.CallSplit,
                title = if (branchCount > 1) "Story Branches ($branchCount)" else "Story Branches & Timelines",
                subtitle = "Switch between alternate timelines & branch tree",
                onClick = onOpenBranches,
            )
            OverflowTile(
                icon = if (immersionMode) Icons.Rounded.ChatBubbleOutline else Icons.Rounded.Wallpaper,
                title = if (immersionMode) "Switch to Solid Mode" else "Switch to Immersion Mode",
                subtitle = if (immersionMode) "Return to high-contrast chat bubbles" else "Full-bleed portrait & double-tap HUD hide",
                onClick = onToggleImmersion,
            )
            OverflowTile(
                icon = Icons.Rounded.PushPin,
                title = if (session.pinned) "Unpin Chat" else "Pin Chat to Top",
                subtitle = "Keep this story anchored in Chats",
                onClick = onTogglePin,
            )
            OverflowTile(Icons.Rounded.Menu, "Chat Options & Lore", "Temperature, memory depth & worldbook", onOpenSettings)
            HorizontalDivider(color = extra.cardBorder, modifier = Modifier.padding(vertical = 2.dp))
            OverflowTile(Icons.Rounded.DeleteSweep, "Clear Conversation", "Restart fresh with the opening scene", onClearChat)
            OverflowTile(Icons.Rounded.RestartAlt, "Fresh Conversation", "Wipe bot memory & save chat to history", onFreshConversation)
            OverflowTile(Icons.Rounded.DeleteOutline, "Delete Chat", "Permanently remove this conversation", onDeleteChat, isDanger = true)
        }
    }
}

@Composable
private fun OverflowTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    isDanger: Boolean = false,
) {
    val extra = LocalLoreColors.current
    val tint = if (isDanger) extra.danger else extra.accent
    CosmicCard(
        cornerRadius = 16.dp,
        borderColor = if (isDanger) extra.danger.copy(alpha = 0.35f) else null,
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isDanger) extra.danger else MaterialTheme.colorScheme.onSurface,
                )
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = extra.textSecondary)
            }
        }
    }
}

