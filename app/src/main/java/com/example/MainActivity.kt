package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ai.LoreChatAiService
import com.example.ai.configureAppCheck
import com.example.auth.signOut
import com.example.data.AppearancePrefs
import com.example.data.AppearanceSettings
import com.example.data.FirestoreProvider
import com.example.data.LoreChatRepository
import com.example.data.UiState
import com.example.ui.components.AppearanceSheet
import com.example.ui.components.CosmicBackdrop
import com.example.ui.components.CreateModeSheet
import com.example.ui.components.LoreBottomBar
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ChatsScreen
import com.example.ui.screens.CreateBotScreen
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.GroupChatBuilderScreen
import com.example.ui.screens.PersonasScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.theme.LoreChatTheme
import com.example.viewmodel.CreateModeTab
import com.example.viewmodel.LoreChatViewModel
import com.example.viewmodel.LoreTab
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before Compose UI, ViewModels, or Firebase calls.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val prefs = remember(context) { AppearancePrefs(context.applicationContext) }
            val appearance by prefs.settings.collectAsStateWithLifecycle(initialValue = AppearanceSettings())

            LoreChatTheme(
                darkTheme = appearance.darkTheme,
                accentHex = appearance.accentHex,
            ) {
                AppContent(
                    appearance = appearance,
                    appearancePrefs = prefs,
                )
            }
        }
    }
}

@Composable
private fun AppContent(
    appearance: AppearanceSettings,
    appearancePrefs: AppearancePrefs,
) {
    var currentUser by remember { mutableStateOf<FirebaseUser?>(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedLoreChat(
                user = user,
                appearance = appearance,
                appearancePrefs = appearancePrefs,
            )
        }
    }
}

@Composable
private fun AuthenticatedLoreChat(
    user: FirebaseUser,
    appearance: AppearanceSettings,
    appearancePrefs: AppearancePrefs,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val vm: LoreChatViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                LoreChatViewModel(
                    userId = user.uid,
                    userDisplayName = user.displayName ?: user.email?.substringBefore("@") ?: "Creator",
                    userPhotoUrl = user.photoUrl?.toString(),
                    repository = LoreChatRepository(FirestoreProvider.getInstance(context)),
                    aiService = LoreChatAiService(),
                    appearancePrefs = appearancePrefs,
                )
            }
        },
    )

    val activeTab by vm.activeTab.collectAsStateWithLifecycle()
    val activeChatId by vm.activeChatId.collectAsStateWithLifecycle()
    val showCreateSheet by vm.showCreateSheet.collectAsStateWithLifecycle()
    val showAppearanceSheet by vm.showAppearanceSheet.collectAsStateWithLifecycle()
    val showCreateScreen by vm.showCreateScreen.collectAsStateWithLifecycle()
    val showGroupBuilder by vm.showGroupBuilder.collectAsStateWithLifecycle()
    val createTab by vm.createTab.collectAsStateWithLifecycle()
    val resolvedAccountName by vm.resolvedAccountName.collectAsStateWithLifecycle()

    val profileState by vm.profileState.collectAsStateWithLifecycle()
    val communityState by vm.communityState.collectAsStateWithLifecycle()
    val myCharactersState by vm.myCharactersState.collectAsStateWithLifecycle()
    val favoritesState by vm.favoritesState.collectAsStateWithLifecycle()
    val personasState by vm.personasState.collectAsStateWithLifecycle()
    val chatsState by vm.chatsState.collectAsStateWithLifecycle()
    val foldersState by vm.foldersState.collectAsStateWithLifecycle()
    val activeMessagesState by vm.activeMessagesState.collectAsStateWithLifecycle()
    val streamingState by vm.streamingState.collectAsStateWithLifecycle()
    val failedReplyByChat by vm.failedReplyByChat.collectAsStateWithLifecycle()
    val welcomeInFlightChatIds by vm.welcomeInFlightChatIds.collectAsStateWithLifecycle()
    val optimisticSessionsById by vm.optimisticSessionsById.collectAsStateWithLifecycle()
    val recentlySavedCharactersById by vm.recentlySavedCharactersById.collectAsStateWithLifecycle()
    val activeWorldbook by vm.activeChatWorldbook.collectAsStateWithLifecycle()
    val activeWorldbookCharIds by vm.activeChatWorldbookCharIds.collectAsStateWithLifecycle()
    val snoozedWorldbookByChat by vm.snoozedWorldbookEntryIdsByChat.collectAsStateWithLifecycle()
    val activeStickyWorldbookByChat by vm.activeStickyWorldbookEntryIdsByChat.collectAsStateWithLifecycle()

    val draft by vm.draft.collectAsStateWithLifecycle()
    val quickDefinition by vm.quickDefinition.collectAsStateWithLifecycle()
    val isQuickGenerating by vm.isQuickGenerating.collectAsStateWithLifecycle()
    val studioFieldLoading by vm.studioFieldLoading.collectAsStateWithLifecycle()
    val isSavingCharacter by vm.isSavingCharacter.collectAsStateWithLifecycle()
    val saveStep by vm.saveStep.collectAsStateWithLifecycle()
    val saveCharacterError by vm.saveCharacterError.collectAsStateWithLifecycle()
    val studioTurns by vm.studioTurns.collectAsStateWithLifecycle()
    val studioSessions by vm.studioSessions.collectAsStateWithLifecycle()
    val activeStudioSessionKey by vm.activeStudioSessionKey.collectAsStateWithLifecycle()
    val replySuggestions by vm.replySuggestions.collectAsStateWithLifecycle()
    val isLoadingSuggestions by vm.isLoadingSuggestions.collectAsStateWithLifecycle()
    val isStudioSending by vm.isStudioSending.collectAsStateWithLifecycle()
    val studioProgress by vm.studioProgress.collectAsStateWithLifecycle()
    val studioMode by vm.studioMode.collectAsStateWithLifecycle()
    val pendingEditorProposal by vm.pendingEditorProposal.collectAsStateWithLifecycle()
    val activeDraft by vm.activeDraft.collectAsStateWithLifecycle()
    val isBantering by vm.isBantering.collectAsStateWithLifecycle()
    val isSummarizing by vm.isSummarizing.collectAsStateWithLifecycle()
    val isExtractingLore by vm.isExtractingLore.collectAsStateWithLifecycle()
    val pendingExtractedLore by vm.pendingExtractedLore.collectAsStateWithLifecycle()
    val globalError by vm.globalError.collectAsStateWithLifecycle()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, vm) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                vm.flushStudioSession()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(Unit) {
        vm.toast.collect { msg ->
            val isErrorLike = msg.contains("error", ignoreCase = true) ||
                msg.contains("failed", ignoreCase = true) ||
                msg.contains("timed out", ignoreCase = true) ||
                msg.contains("couldn't", ignoreCase = true) ||
                msg.contains("could not", ignoreCase = true) ||
                msg.contains("permission", ignoreCase = true) ||
                msg.contains("missing", ignoreCase = true)
            snackbarHostState.showSnackbar(
                message = msg,
                withDismissAction = isErrorLike,
                duration = if (isErrorLike) SnackbarDuration.Long else SnackbarDuration.Short,
            )
        }
    }

    val allChats = (chatsState as? UiState.Success)?.data.orEmpty()
    val activeSession = activeChatId?.let { id ->
        allChats.firstOrNull { it.id == id } ?: optimisticSessionsById[id]
    }
    val allChars = (recentlySavedCharactersById.values +
        (myCharactersState as? UiState.Success)?.data.orEmpty() +
        (communityState as? UiState.Success)?.data.orEmpty()).distinctBy { it.id }
    val personas = (personasState as? UiState.Success)?.data.orEmpty()
    val favoriteIds = (favoritesState as? UiState.Success)?.data ?: emptySet()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { _ ->
        val topRoute = when {
            showGroupBuilder -> "group_builder"
            showCreateScreen -> "create"
            activeSession != null -> "chat_${activeSession.id}"
            else -> "main"
        }
        AnimatedContent(
            targetState = topRoute,
            transitionSpec = {
                when {
                    targetState == "main" -> (fadeIn(tween(240, easing = FastOutSlowInEasing)) + slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 10 }) togetherWith
                        (fadeOut(tween(180)) + slideOutHorizontally(tween(220)) { it / 8 })
                    targetState == "create" || targetState == "group_builder" ->
                        (fadeIn(tween(260, easing = FastOutSlowInEasing)) + scaleIn(tween(260, easing = FastOutSlowInEasing), initialScale = 0.96f) + slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 14 }) togetherWith
                            (fadeOut(tween(180)) + scaleOut(tween(200), targetScale = 0.98f))
                    else -> (fadeIn(tween(250, easing = FastOutSlowInEasing)) + scaleIn(tween(250, easing = FastOutSlowInEasing), initialScale = 0.97f) + slideInHorizontally(tween(270, easing = FastOutSlowInEasing)) { it / 10 }) togetherWith
                        (fadeOut(tween(180)) + slideOutHorizontally(tween(220)) { -it / 12 })
                }
            },
            label = "top_screen_transition",
        ) { route ->
            when {
                route == "group_builder" -> {
                    val myBotsList = (myCharactersState as? UiState.Success)?.data.orEmpty()
                    val commBotsList = (communityState as? UiState.Success)?.data.orEmpty()
                    val favBotsList = remember(myBotsList, commBotsList, favoriteIds) {
                        (myBotsList + commBotsList).distinctBy { it.id }.filter { it.id in favoriteIds }
                    }
                    GroupChatBuilderScreen(
                        myBots = myBotsList,
                        favoriteBots = favBotsList,
                        onBack = vm::closeGroupBuilder,
                        onCreateGroupChat = vm::createGroupChat,
                    )
                }
                route == "create" -> {
                    CreateBotScreen(
                        activeTab = createTab,
                        draft = draft,
                        quickDefinition = quickDefinition,
                        isQuickGenerating = isQuickGenerating,
                        studioFieldLoading = studioFieldLoading,
                        isSaving = isSavingCharacter,
                        saveStep = saveStep,
                        saveError = saveCharacterError,
                        onDismissSaveError = vm::clearSaveCharacterError,
                        studioTurns = studioTurns,
                        myBots = (myCharactersState as? UiState.Success)?.data.orEmpty(),
                        studioSessions = studioSessions,
                        activeStudioSessionKey = activeStudioSessionKey,
                        isStudioSending = isStudioSending,
                        studioProgress = studioProgress,
                        studioMode = studioMode,
                        pendingEditorProposal = pendingEditorProposal,
                        onSelectTab = vm::setCreateTab,
                        onSelectStudioMode = vm::setStudioMode,
                        onBack = vm::closeCreateScreen,
                        onSave = vm::saveCharacterAndOptionallyChat,
                        onUpdateDraft = vm::updateDraft,
                        onUpdateQuickDefinition = vm::updateQuickDefinition,
                        onGenerateQuick = vm::generateFromQuickMode,
                        onAskStudioField = vm::askStudioForField,
                        onAskStudioWorldbook = vm::askStudioForWorldbookEntry,
                        onSendStudioMessage = vm::sendStudioMessage,
                        onRetryStudioMessage = vm::retryStudioMessage,
                        onStopStudioSending = { vm.stopStudioGeneration() },
                        onApplyProposal = vm::applyStudioProposal,
                        onDeclineProposal = vm::declineStudioProposal,
                        onDismissPendingEditorProposal = vm::dismissPendingEditorProposal,
                        onCreateNewStudioBot = vm::createNewStudioBot,
                        onSelectMyBotInStudio = vm::selectMyBotInStudio,
                        onSelectStudioSession = vm::selectStudioSession,
                        onRenameStudioSession = vm::renameStudioSession,
                        onDeleteStudioSession = vm::deleteStudioSession,
                    )
                }
                route.startsWith("chat_") && activeSession != null -> {
                    val members = remember(activeSession.memberIds, allChars) {
                        activeSession.memberIds.mapNotNull { id -> allChars.firstOrNull { it.id == id } }
                    }
                    val myBotsList = (myCharactersState as? UiState.Success)?.data.orEmpty()
                    val commBotsList = (communityState as? UiState.Success)?.data.orEmpty()
                    val groupCandidates = remember(myBotsList, commBotsList, favoriteIds) {
                        val favComm = commBotsList.filter { it.id in favoriteIds && !it.disallowGroupChat }
                        (myBotsList + favComm).distinctBy { it.id }
                    }
                    ChatScreen(
                        session = activeSession,
                        allChats = allChats,
                        members = members,
                        groupCandidates = groupCandidates,
                        messagesState = activeMessagesState,
                        streamingState = streamingState,
                        worldbookEntries = activeWorldbook,
                        worldbookCharacterIds = activeWorldbookCharIds,
                        personas = personas,
                        accountDisplayName = resolvedAccountName,
                        isPrimaryFavorite = activeSession.memberIds.firstOrNull() in favoriteIds,
                        currentUserId = user.uid,
                        immersionMode = appearance.immersionChatMode,
                        initialDraft = activeDraft,
                        replySuggestions = replySuggestions,
                        isLoadingSuggestions = isLoadingSuggestions,
                        isBantering = isBantering,
                        isSummarizing = isSummarizing,
                        isExtractingLore = isExtractingLore,
                        pendingExtractedLore = pendingExtractedLore,
                        formatPlaceholderText = vm::formatPlaceholderText,
                        onToggleImmersionMode = vm::setImmersionChatMode,
                        onSaveDraft = { text -> vm.saveDraft(activeSession.id, text) },
                        onGenerateSuggestions = { vm.generateReplySuggestions(activeSession) },
                        onClearSuggestions = vm::clearSuggestions,
                        onBack = vm::closeChat,
                        onToggleFavorite = vm::toggleFavorite,
                        onSelectModel = { model -> vm.updateChatModel(activeSession.id, model) },
                        onSelectStyle = { style -> vm.updateChatStyle(activeSession.id, style) },
                        onSelectPersona = { pId -> vm.updateChatPersona(activeSession.id, pId) },
                        onSaveAdvanced = { temp, depth, instr -> vm.updateChatAdvancedSettings(activeSession.id, temp, depth, instr) },
                        onToggleWorldbookEntry = { entryId, enabled -> vm.toggleWorldbookForChat(activeSession, entryId, enabled) },
                        onSnoozeWorldbookEntry = { entryId -> vm.snoozeWorldbookUntilNextKeyword(activeSession, entryId) },
                        activeStickyWorldbookEntryIds = activeStickyWorldbookByChat[activeSession.id].orEmpty(),
                        snoozedWorldbookEntryIds = snoozedWorldbookByChat[activeSession.id].orEmpty(),
                        onEditWorldbook = vm::startEditWorldbook,
                        onUpdateSceneCard = { loc, time, mood -> vm.updateSceneCard(activeSession.id, loc, time, mood) },
                        onUpdatePinnedMemories = { mems -> vm.updatePinnedMemories(activeSession.id, mems) },
                        onTogglePinMemory = { msg -> vm.toggleMessagePinnedMemory(activeSession, msg) },
                        onUpdateAutoSummary = { sum -> vm.updateAutoSummaryText(activeSession.id, sum) },
                        onSummarizeNow = { vm.summarizeNow(activeSession) },
                        onUpdateGroupDynamics = { mode, rels -> vm.updateGroupDynamics(activeSession.id, mode, rels) },
                        onInjectPlotTwist = { twist, reactNow -> vm.injectPlotTwist(activeSession, twist, reactNow) },
                        onStartBanter = { vm.startGroupBanter(activeSession) },
                        onStopBanter = vm::stopGroupBanter,
                        onForkFromMessage = { msgId, label -> vm.forkChatFromMessage(activeSession, msgId, label) },
                        onSwitchChat = vm::switchBranch,
                        onUpdateBranch = { chatId, label -> vm.updateBranchMetadata(chatId, label) },
                        onDeleteBranch = { chatId -> vm.deleteChatBranch(chatId, activeSession.id) },
                        onExtractLore = { targetBot -> vm.extractLoreFromChat(activeSession, targetBot) },
                        onConfirmExtractedLore = { vm.confirmExtractedLore(activeSession) },
                        onDeclineExtractedLore = vm::declineExtractedLore,
                        onBuildExportText = { fmt, incOoc, incLore ->
                            val msgs = (activeMessagesState as? UiState.Success)?.data.orEmpty()
                            vm.buildStoryExport(activeSession, msgs, fmt, incOoc, incLore)
                        },
                        onSendMessage = { text, speakerId, isOoc, whisper ->
                            vm.sendMessageAndReply(
                                session = activeSession,
                                userText = text,
                                preferredSpeakerId = speakerId,
                                isOoc = isOoc,
                                whisperTarget = whisper,
                            )
                        },
                        onContinueMessage = { speakerId -> vm.continueBotMessage(activeSession, speakerId) },
                        onEditMessage = { msg, updated -> vm.editMessage(activeSession, msg, updated) },
                        onRegenerateMessage = { msg -> vm.regenerateBotMessage(activeSession, msg) },
                        onSelectVariant = { msg, idx -> vm.selectMessageVariant(activeSession, msg, idx) },
                        onRewindFromMessage = { msgId -> vm.rewindFromMessage(activeSession, msgId) },
                        onTogglePin = { vm.toggleChatPinned(activeSession) },
                        onToggleArchive = { vm.toggleChatArchived(activeSession) },
                        onDuplicateChat = { vm.duplicateChat(activeSession) },
                        onUpdateGroupMembers = { nextMembers, muted, userMuted ->
                            vm.updateGroupMembers(activeSession, nextMembers, muted, userMuted)
                        },
                        onToggleUserMuted = { vm.toggleUserMuted(activeSession) },
                        onStartFreshConversation = { vm.startFreshConversation(activeSession) },
                        onRevertToPastChat = { past -> vm.revertToPastChat(activeSession, past) },
                        onEditBot = { bot -> vm.startEditCharacter(bot) },
                        onDeleteBot = { bot ->
                            vm.deleteCharacter(bot.id)
                            vm.closeChat()
                        },
                        onClearChat = { vm.clearChat(activeSession.id) },
                        onDeleteChat = { vm.deleteChat(activeSession.id) },
                        onDeleteMessage = { msgId -> vm.deleteMessage(activeSession.id, msgId) },
                        onCopiedToast = { vm.emitToast("Copied to clipboard") },
                        failedReplyMessage = failedReplyByChat[activeSession.id],
                        isWelcomeInFlight = activeSession.id in welcomeInFlightChatIds,
                        onRetryReply = { vm.retryFailedReply(activeSession) },
                    )
                }
                else -> {
                    CosmicBackdrop {
                        Box(modifier = Modifier.fillMaxSize()) {
                            val contentModifier = Modifier
                                .fillMaxSize()
                                .windowInsetsPadding(WindowInsets.statusBars)

                            AnimatedContent(
                                targetState = activeTab,
                                transitionSpec = {
                                    (fadeIn(tween(260, easing = FastOutSlowInEasing)) + slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it / 28 }) togetherWith
                                        fadeOut(tween(170))
                                },
                                label = "main_tabs_transition",
                            ) { tab ->
                                when (tab) {
                                    LoreTab.DISCOVER -> DiscoverScreen(
                                        communityState = communityState,
                                        myCharactersState = myCharactersState,
                                        favoritesState = favoritesState,
                                        onOpenChat = vm::openOrCreateSoloChat,
                                        onToggleFavorite = vm::toggleFavorite,
                                        onOpenAppearance = { vm.setShowAppearanceSheet(true) },
                                        onCreateBot = { vm.setShowCreateSheet(true) },
                                        modifier = contentModifier,
                                    )
                                    LoreTab.CHATS -> ChatsScreen(
                                        chatsState = chatsState,
                                        foldersState = foldersState,
                                        characters = allChars,
                                        onOpenChat = vm::openChat,
                                        onTogglePin = vm::toggleChatPinned,
                                        onToggleArchive = vm::toggleChatArchived,
                                        onDuplicateChat = vm::duplicateChat,
                                        onDeleteChat = vm::deleteChat,
                                        onSaveFolder = vm::saveFolder,
                                        onDeleteFolder = vm::deleteFolder,
                                        onAssignFolder = vm::assignChatFolder,
                                        onCreateFirstBot = { vm.setShowCreateSheet(true) },
                                        modifier = contentModifier,
                                    )
                                    LoreTab.PERSONAS -> PersonasScreen(
                                        personasState = personasState,
                                        onSavePersona = vm::savePersona,
                                        onDisableDefaultPersona = vm::disableDefaultPersona,
                                        onDeletePersona = vm::deletePersona,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    LoreTab.PROFILE -> ProfileScreen(
                                        uid = user.uid,
                                        fallbackName = user.displayName ?: user.email?.substringBefore("@") ?: "Creator",
                                        fallbackPhotoUrl = user.photoUrl?.toString(),
                                        darkTheme = appearance.darkTheme,
                                        accentHex = appearance.accentHex,
                                        profileState = profileState,
                                        myCharactersState = myCharactersState,
                                        personasState = personasState,
                                        onToggleDark = { vm.setDarkTheme(!appearance.darkTheme) },
                                        onUpdateProfile = vm::updateUserProfile,
                                        onOpenAppearance = { vm.setShowAppearanceSheet(true) },
                                        onOpenPersonas = { vm.selectTab(LoreTab.PERSONAS) },
                                        onOpenCreate = { vm.setShowCreateSheet(true) },
                                        onSignOut = { signOut(credentialManager, scope) },
                                        onEditBot = vm::startEditCharacter,
                                        onDuplicateBot = vm::duplicateCharacter,
                                        onChatBot = vm::openOrCreateSoloChat,
                                        onDeleteBot = vm::deleteCharacter,
                                        onCopiedUid = { vm.emitToast("Copied UID") },
                                        modifier = contentModifier,
                                    )
                                }
                            }

                            LoreBottomBar(
                                activeTab = activeTab,
                                onSelectTab = vm::selectTab,
                                onCreateClicked = { vm.setShowCreateSheet(true) },
                                modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateSheet) {
        CreateModeSheet(
            onDismiss = { vm.setShowCreateSheet(false) },
            onSelectMode = { mode -> vm.startNewCharacter(mode) },
            onCreateGroupChat = vm::openGroupBuilder,
        )
    }

    if (showAppearanceSheet) {
        AppearanceSheet(
            darkTheme = appearance.darkTheme,
            accentHex = appearance.accentHex,
            onToggleDark = vm::setDarkTheme,
            onSelectAccent = vm::setAccentColor,
            onDismiss = { vm.setShowAppearanceSheet(false) },
        )
    }

    globalError?.let { errMsg ->
        AlertDialog(
            onDismissRequest = vm::dismissGlobalError,
            containerColor = MaterialTheme.colorScheme.surface,
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = "Error",
                    tint = MaterialTheme.colorScheme.error,
                )
            },
            title = {
                Text(
                    text = "Something went wrong",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    SelectionContainer {
                        Text(
                            text = errMsg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = vm::dismissGlobalError,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("dismiss_global_error_button"),
                ) {
                    Text("Dismiss", fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }
}
