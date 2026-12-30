package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.LoreChatAiService
import com.example.ai.StudioStage
import com.example.data.AppearancePrefs
import com.example.data.BotRelationship
import com.example.data.CHARACTER_TAGS
import com.example.data.CharacterCard
import com.example.data.CharacterDraft
import com.example.data.ChatFolder
import com.example.data.ChatMessage
import com.example.data.ChatModelOption
import com.example.data.ChatSession
import com.example.data.ChatStyleOption
import com.example.data.ChatTypeOption
import com.example.data.LoreChatRepository
import com.example.data.Persona
import com.example.data.StudioDiffProposal
import com.example.data.StudioMode
import com.example.data.StudioProgressState
import com.example.data.StudioProgressStep
import com.example.data.StudioSession
import com.example.data.StudioTurn
import com.example.data.UiState
import com.example.data.VisibilityOption
import com.example.data.WorldbookDraft
import com.example.data.WorldbookEngine
import com.example.data.MAX_WORLDBOOK_ENTRIES
import com.example.data.STICKY_UNTIL_MANUAL
import com.example.data.STICKY_UNTIL_REPLACED
import com.example.data.WorldbookEntry
import com.example.data.autoCapitalizeName
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.UUID

private const val TAG = "LoreChatViewModel"

enum class LoreTab {
    DISCOVER,
    CHATS,
    PERSONAS,
    PROFILE,
}

enum class CreateModeTab {
    STUDIO,
    QUICK,
    EDITOR,
    WORLDBOOK,
}

enum class StoryExportFormat(val label: String) {
    STORY("Story View"),
    MARKDOWN("Markdown"),
    PLAIN_TEXT("Plain Text"),
}

data class ExtractedLoreProposal(
    val targetBotId: String,
    val targetBotName: String,
    val proposal: StudioDiffProposal,
)

sealed interface StreamingState {
    data object Idle : StreamingState
    data class Generating(
        val chatId: String,
        val speakerName: String,
        val speakerStyle: String,
        val partialText: String,
        val triggeredLore: List<String>,
        val regeneratingMessageId: String? = null,
    ) : StreamingState
}

@OptIn(ExperimentalCoroutinesApi::class)
class LoreChatViewModel(
    private val userId: String,
    private val userDisplayName: String,
    private val userPhotoUrl: String?,
    private val repository: LoreChatRepository,
    private val aiService: LoreChatAiService,
    private val appearancePrefs: AppearancePrefs,
) : ViewModel() {

    private fun <T> Flow<T>.toUiState(
        errorMessage: String,
    ): StateFlow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                emit(UiState.Error(root.message ?: errorMessage))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading,
            )

    private val _toast = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toast: SharedFlow<String> = _toast.asSharedFlow()

    private val _globalError = MutableStateFlow<String?>(null)
    val globalError: StateFlow<String?> = _globalError.asStateFlow()

    fun dismissGlobalError() {
        _globalError.value = null
    }

    private fun reportError(message: String) {
        val clean = message.trim().ifBlank { "Something went wrong. Please try again." }
        _globalError.value = clean
        _toast.tryEmit(clean)
    }

    val profileState: StateFlow<UiState<com.example.data.UserProfile?>> =
        repository.observeProfile().toUiState("Failed to load profile.")

    private val _liveCreatorDisplayName = MutableStateFlow(
        userDisplayName.trim().ifBlank { "Creator" }.autoCapitalizeName()
    )

    private val _recentlySavedCharactersById = MutableStateFlow<Map<String, CharacterCard>>(emptyMap())
    val recentlySavedCharactersById: StateFlow<Map<String, CharacterCard>> = _recentlySavedCharactersById.asStateFlow()
    private val _optimisticSessionsById = MutableStateFlow<Map<String, ChatSession>>(emptyMap())
    val optimisticSessionsById: StateFlow<Map<String, ChatSession>> = _optimisticSessionsById.asStateFlow()

    val communityState: StateFlow<UiState<List<CharacterCard>>> =
        combine(
            repository.observeCommunityCharacters(),
            _liveCreatorDisplayName,
        ) { cards, liveName ->
            cards.map { card ->
                if (card.ownerId == userId && card.creatorName != liveName) {
                    card.copy(creatorName = liveName)
                } else {
                    card
                }
            }
        }.toUiState("Failed to load community bots.")

    val myCharactersState: StateFlow<UiState<List<CharacterCard>>> =
        combine(
            repository.observeMyCharacters(),
            _liveCreatorDisplayName,
        ) { cards, liveName ->
            cards.map { card ->
                if (card.ownerId == userId && card.creatorName != liveName) {
                    card.copy(creatorName = liveName)
                } else {
                    card
                }
            }
        }.toUiState("Failed to load your bots.")

    val favoritesState: StateFlow<UiState<Set<String>>> =
        repository.observeFavoriteIds().toUiState("Failed to load favorites.")

    val personasState: StateFlow<UiState<List<Persona>>> =
        repository.observePersonas().toUiState("Failed to load personas.")

    private val _optimisticDisabledWorldbookByChat = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    private val _optimisticPersistentWorldbookByChat = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    private val _optimisticPinnedMemoriesByChat = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    private val _snoozedWorldbookEntryIdsByChat = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    val snoozedWorldbookEntryIdsByChat: StateFlow<Map<String, Set<String>>> = _snoozedWorldbookEntryIdsByChat.asStateFlow()
    private val _activeStickyWorldbookEntryIdsByChat = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    val activeStickyWorldbookEntryIdsByChat: StateFlow<Map<String, Set<String>>> = _activeStickyWorldbookEntryIdsByChat.asStateFlow()
    private val snoozedWorldbookUntilMsgCount = mutableMapOf<String, Map<String, Int>>()

    val chatsState: StateFlow<UiState<List<ChatSession>>> =
        combine(
            repository.observeChats(),
            _optimisticDisabledWorldbookByChat,
            _optimisticPersistentWorldbookByChat,
            _optimisticPinnedMemoriesByChat,
            _optimisticSessionsById,
        ) { chats, disabledOverrides, persistentOverrides, pinnedOverrides, optimisticSessions ->
            val merged = (chats + optimisticSessions.values).distinctBy { it.id }
            merged.map { chat ->
                val disabledOverride = disabledOverrides[chat.id]
                val persistentOverride = persistentOverrides[chat.id]
                val pinnedOverride = pinnedOverrides[chat.id]
                if ((disabledOverride != null && chat.disabledWorldbookEntryIds != disabledOverride) ||
                    (persistentOverride != null && chat.activePersistentWorldbookEntryIds != persistentOverride) ||
                    (pinnedOverride != null && chat.pinnedMemories != pinnedOverride)
                ) {
                    chat.copy(
                        disabledWorldbookEntryIds = disabledOverride ?: chat.disabledWorldbookEntryIds,
                        activePersistentWorldbookEntryIds = persistentOverride ?: chat.activePersistentWorldbookEntryIds,
                        pinnedMemories = pinnedOverride ?: chat.pinnedMemories,
                    )
                } else {
                    chat
                }
            }
        }.toUiState("Failed to load chats.")

    val foldersState: StateFlow<UiState<List<ChatFolder>>> =
        repository.observeFolders().toUiState("Failed to load folders.")

    // Navigation & active overlays
    private val _activeTab = MutableStateFlow(LoreTab.DISCOVER)
    val activeTab: StateFlow<LoreTab> = _activeTab.asStateFlow()

    private val _activeChatId = MutableStateFlow<String?>(null)
    val activeChatId: StateFlow<String?> = _activeChatId.asStateFlow()

    private val _showCreateSheet = MutableStateFlow(false)
    val showCreateSheet: StateFlow<Boolean> = _showCreateSheet.asStateFlow()

    private val _showAppearanceSheet = MutableStateFlow(false)
    val showAppearanceSheet: StateFlow<Boolean> = _showAppearanceSheet.asStateFlow()

    private val _showCreateScreen = MutableStateFlow(false)
    val showCreateScreen: StateFlow<Boolean> = _showCreateScreen.asStateFlow()

    private val _showGroupBuilder = MutableStateFlow(false)
    val showGroupBuilder: StateFlow<Boolean> = _showGroupBuilder.asStateFlow()

    private val _createTab = MutableStateFlow(CreateModeTab.EDITOR)
    val createTab: StateFlow<CreateModeTab> = _createTab.asStateFlow()

    val resolvedAccountName: StateFlow<String> = profileState
        .map { state ->
            val edited = (state as? UiState.Success)?.data?.displayName?.trim()
            val raw = edited?.takeIf { it.isNotEmpty() }
                ?: userDisplayName.trim().takeIf { it.isNotEmpty() }
                ?: "User"
            raw.autoCapitalizeName()
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = userDisplayName.trim().ifBlank { "User" }.autoCapitalizeName(),
        )

    private val _optimisticVariantSelections = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val _optimisticDeletedIdsByChat = MutableStateFlow<Map<String, Set<String>>>(emptyMap())
    private val _optimisticPendingMessagesByChat = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())
    private val _failedReplyByChat = MutableStateFlow<Map<String, String>>(emptyMap())
    val failedReplyByChat: StateFlow<Map<String, String>> = _failedReplyByChat.asStateFlow()
    private var activeReplyJob: Job? = null

    private fun cancelActiveReply(chatId: String? = null) {
        val currentStreaming = _streamingState.value as? StreamingState.Generating
        val shouldCancel = chatId == null || currentStreaming == null || currentStreaming.chatId == chatId
        if (shouldCancel) {
            activeReplyJob?.cancel()
            activeReplyJob = null
            if (chatId == null || currentStreaming?.chatId == chatId) {
                _streamingState.value = StreamingState.Idle
            }
        }
    }

    private fun addOptimisticPendingMessage(chatId: String, message: ChatMessage) {
        _optimisticPendingMessagesByChat.update { current ->
            val existing = current[chatId].orEmpty().filterNot { it.id == message.id }
            current + (chatId to (existing + message))
        }
    }

    private fun removeOptimisticPendingMessage(chatId: String, messageId: String) {
        _optimisticPendingMessagesByChat.update { current ->
            val remaining = current[chatId].orEmpty().filterNot { it.id == messageId }
            if (remaining.isEmpty()) current - chatId else current + (chatId to remaining)
        }
    }

    // Active chat messages & streaming state
    val activeMessagesState: StateFlow<UiState<List<ChatMessage>>> =
        combine(
            _activeChatId.flatMapLatest { chatId ->
                if (chatId.isNullOrBlank()) flowOf("" to emptyList<ChatMessage>())
                else repository.observeMessages(chatId).map { chatId to it }
            },
            _optimisticVariantSelections,
            _optimisticDeletedIdsByChat,
            _optimisticPendingMessagesByChat,
        ) { (chatId, msgs), overrides, deletedByChat, pendingByChat ->
            val deletedIds = if (chatId.isBlank()) emptySet() else deletedByChat[chatId].orEmpty()
            val pendingMsgs = if (chatId.isBlank()) emptyList() else pendingByChat[chatId].orEmpty()
            (msgs + pendingMsgs)
                .distinctBy { it.id }
                .filterNot { it.id in deletedIds }
                .map { msg ->
                    if (msg.variants.isNotEmpty()) {
                        val targetIdx = (overrides[msg.id] ?: msg.activeVariantIdx)
                            .coerceIn(0, msg.variants.lastIndex)
                        val resolvedText = msg.variants[targetIdx]
                        if (msg.activeVariantIdx != targetIdx || msg.content != resolvedText) {
                            msg.copy(activeVariantIdx = targetIdx, content = resolvedText)
                        } else {
                            msg
                        }
                    } else {
                        msg
                    }
                }
        }.toUiState("Failed to load messages.")

    private val _streamingState = MutableStateFlow<StreamingState>(StreamingState.Idle)
    val streamingState: StateFlow<StreamingState> = _streamingState.asStateFlow()

    private val _activeChatWorldbook = MutableStateFlow<List<WorldbookEntry>>(emptyList())
    val activeChatWorldbook: StateFlow<List<WorldbookEntry>> = _activeChatWorldbook.asStateFlow()

    private val _activeChatWorldbookCharIds = MutableStateFlow<Map<String, String>>(emptyMap())
    val activeChatWorldbookCharIds: StateFlow<Map<String, String>> = _activeChatWorldbookCharIds.asStateFlow()

    val activeDraft: StateFlow<String> = _activeChatId
        .flatMapLatest { chatId ->
            if (chatId.isNullOrBlank()) flowOf("")
            else appearancePrefs.observeDraft(chatId)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = "",
        )

    // Character Editor / Quick / Studio state
    private val _draft = MutableStateFlow(CharacterDraft())
    val draft: StateFlow<CharacterDraft> = _draft.asStateFlow()

    private val _quickDefinition = MutableStateFlow("")
    val quickDefinition: StateFlow<String> = _quickDefinition.asStateFlow()

    private val _isQuickGenerating = MutableStateFlow(false)
    val isQuickGenerating: StateFlow<Boolean> = _isQuickGenerating.asStateFlow()

    private val _studioFieldLoading = MutableStateFlow<String?>(null)
    val studioFieldLoading: StateFlow<String?> = _studioFieldLoading.asStateFlow()

    private val _isSavingCharacter = MutableStateFlow(false)
    val isSavingCharacter: StateFlow<Boolean> = _isSavingCharacter.asStateFlow()

    private val _saveStep = MutableStateFlow<String?>(null)
    val saveStep: StateFlow<String?> = _saveStep.asStateFlow()

    private val _saveCharacterError = MutableStateFlow<String?>(null)
    val saveCharacterError: StateFlow<String?> = _saveCharacterError.asStateFlow()

    fun clearSaveCharacterError() {
        _saveCharacterError.value = null
    }

    private val _studioTurns = MutableStateFlow<List<StudioTurn>>(emptyList())
    val studioTurns: StateFlow<List<StudioTurn>> = _studioTurns.asStateFlow()

    private val _studioSessions = MutableStateFlow<List<StudioSession>>(emptyList())
    val studioSessions: StateFlow<List<StudioSession>> = _studioSessions.asStateFlow()

    private val _activeStudioSessionKey = MutableStateFlow(UUID.randomUUID().toString())
    val activeStudioSessionKey: StateFlow<String> = _activeStudioSessionKey.asStateFlow()

    private val _replySuggestions = MutableStateFlow<List<String>>(emptyList())
    val replySuggestions: StateFlow<List<String>> = _replySuggestions.asStateFlow()

    private val _isLoadingSuggestions = MutableStateFlow(false)
    val isLoadingSuggestions: StateFlow<Boolean> = _isLoadingSuggestions.asStateFlow()

    private val _isStudioSending = MutableStateFlow(false)
    val isStudioSending: StateFlow<Boolean> = _isStudioSending.asStateFlow()

    private val _studioProgress = MutableStateFlow<StudioProgressState?>(null)
    val studioProgress: StateFlow<StudioProgressState?> = _studioProgress.asStateFlow()

    private val _studioMode = MutableStateFlow(StudioMode.BALANCED)
    val studioMode: StateFlow<StudioMode> = _studioMode.asStateFlow()

    fun setStudioMode(mode: StudioMode) {
        _studioMode.value = mode
    }

    private val _pendingEditorProposal = MutableStateFlow<Pair<String, StudioDiffProposal>?>(null)
    val pendingEditorProposal: StateFlow<Pair<String, StudioDiffProposal>?> = _pendingEditorProposal.asStateFlow()

    private val _isBantering = MutableStateFlow(false)
    val isBantering: StateFlow<Boolean> = _isBantering.asStateFlow()

    private val _isSummarizing = MutableStateFlow(false)
    val isSummarizing: StateFlow<Boolean> = _isSummarizing.asStateFlow()

    private val _isExtractingLore = MutableStateFlow(false)
    val isExtractingLore: StateFlow<Boolean> = _isExtractingLore.asStateFlow()

    private val _pendingExtractedLore = MutableStateFlow<ExtractedLoreProposal?>(null)
    val pendingExtractedLore: StateFlow<ExtractedLoreProposal?> = _pendingExtractedLore.asStateFlow()

    private var studioDraftDirty: Boolean = false
    private val deletedStudioSessionKeys = mutableSetOf<String>()
    private val pendingStudioSaveTimestamps = mutableMapOf<String, Long>()
    private var studioJob: Job? = null
    private var studioAutoSaveJob: Job? = null
    private var banterJob: Job? = null
    private val variantSaveJobs = mutableMapOf<String, Job>()
    private val stickyTurnsByChat = mutableMapOf<String, Map<String, Int>>()
    private val pendingWorldbookCallbacks = mutableMapOf<String, (WorldbookDraft) -> Unit>()
    private val _welcomeInFlightChatIds = MutableStateFlow<Set<String>>(emptySet())
    val welcomeInFlightChatIds: StateFlow<Set<String>> = _welcomeInFlightChatIds.asStateFlow()
    private val openingSoloChatIdsByBotId = mutableMapOf<String, String>()
    private val pendingChatCreateJobs = mutableMapOf<String, Job>()
    private var isCreatingGroupChat = false

    init {
        viewModelScope.launch {
            repository.ensureProfile(userDisplayName, userPhotoUrl)
                .onFailure { err ->
                    reportError(err.localizedMessage ?: "Failed to initialize profile.")
                }
            repository.cleanupLegacyStarterCharacters()
        }
        viewModelScope.launch {
            var lastSyncedCreatorName: String? = null
            profileState.collect { state ->
                val savedName = (state as? UiState.Success)?.data?.displayName?.trim()
                if (!savedName.isNullOrBlank()) {
                    _liveCreatorDisplayName.value = savedName
                    if (lastSyncedCreatorName != savedName) {
                        lastSyncedCreatorName = savedName
                        repository.syncOwnedCharacterCreatorNames(savedName)
                    }
                }
            }
        }
        viewModelScope.launch {
            repository.observeStudioSessions().collect { saved ->
                val remoteKeys = saved.mapTo(HashSet()) { it.key }
                deletedStudioSessionKeys.removeAll { it !in remoteKeys }

                val localByKey = _studioSessions.value.associateBy { it.key }
                val merged = mutableListOf<StudioSession>()
                val seenKeys = mutableSetOf<String>()

                for (remote in saved) {
                    if (remote.key in deletedStudioSessionKeys) continue
                    val local = localByKey[remote.key]
                    val pendingTs = pendingStudioSaveTimestamps[remote.key]
                    val winner = if (local != null && (pendingTs != null && local.updatedAtMs >= remote.updatedAtMs)) {
                        local
                    } else {
                        pendingStudioSaveTimestamps.remove(remote.key)
                        remote
                    }
                    merged.add(winner)
                    seenKeys.add(winner.key)
                }

                // Keep any brand-new local sessions whose Firestore write hasn't echoed back yet
                for ((key, local) in localByKey) {
                    if (key !in seenKeys && key !in deletedStudioSessionKeys && pendingStudioSaveTimestamps.containsKey(key)) {
                        merged.add(local)
                    }
                }

                _studioSessions.value = merged
                    .sortedByDescending { it.updatedAtMs }
                    .take(20)
            }
        }
    }

    fun selectTab(tab: LoreTab) {
        _activeTab.value = tab
    }

    fun setShowCreateSheet(show: Boolean) {
        _showCreateSheet.value = show
    }

    fun setShowAppearanceSheet(show: Boolean) {
        _showAppearanceSheet.value = show
    }

    fun setDarkTheme(darkTheme: Boolean) {
        viewModelScope.launch {
            appearancePrefs.updateDarkTheme(darkTheme)
            val currentAccent = (profileState.value as? UiState.Success)?.data?.accentColorHex ?: "#C77DFF"
            repository.updateAppearance(darkTheme, currentAccent)
                .onFailure { err ->
                    reportError(err.localizedMessage ?: "Couldn't save theme preference.")
                }
        }
    }

    fun setAccentColor(hex: String) {
        viewModelScope.launch {
            appearancePrefs.updateAccentHex(hex)
            val currentDark = (profileState.value as? UiState.Success)?.data?.darkTheme ?: true
            repository.updateAppearance(currentDark, hex)
                .onFailure { err ->
                    reportError(err.localizedMessage ?: "Couldn't save accent color.")
                }
        }
    }

    fun setImmersionChatMode(enabled: Boolean) {
        viewModelScope.launch {
            appearancePrefs.updateImmersionChatMode(enabled)
        }
    }

    fun updateUserProfile(
        displayName: String,
        bio: String,
        avatarData: String?,
        clearPhotoUrl: Boolean = false,
    ) {
        viewModelScope.launch {
            repository.updateUserProfile(
                displayName = displayName,
                bio = bio,
                avatarData = avatarData,
                clearPhotoUrl = clearPhotoUrl,
            ).onSuccess {
                val clean = displayName.trim().ifBlank { "Creator" }.take(80)
                _liveCreatorDisplayName.value = clean
                emitToast("Profile updated!")
            }.onFailure { err ->
                reportError(err.localizedMessage ?: "Failed to update profile.")
            }
        }
    }

    fun emitToast(message: String) {
        _toast.tryEmit(message)
    }

    // --- CREATE / EDIT CHARACTER ---

    private fun syncActiveStudioSession(
        overrideKey: String? = null,
        overrideDraft: CharacterDraft? = null,
        overrideTurns: List<StudioTurn>? = null,
        showErrorToast: Boolean = false,
    ): Boolean {
        val key = overrideKey ?: _activeStudioSessionKey.value
        val curDraft = overrideDraft ?: _draft.value
        val curTurns = overrideTurns ?: _studioTurns.value
        val existing = _studioSessions.value.firstOrNull { it.key == key }
        val keepCustom = existing?.customTitle == true && existing.title.isNotBlank()
        val title = if (keepCustom) {
            existing!!.title
        } else {
            curDraft.name.trim().ifBlank {
                curTurns.firstOrNull { it.isUser }?.text?.take(36) ?: "New conversation"
            }
        }
        val nowMs = maxOf(System.currentTimeMillis(), (existing?.updatedAtMs ?: 0L) + 1L)
        val updated = StudioSession(
            key = key,
            botId = curDraft.id?.ifBlank { null } ?: existing?.botId,
            title = title,
            customTitle = keepCustom,
            draft = curDraft,
            turns = curTurns,
            updatedAtMs = nowMs,
        )
        deletedStudioSessionKeys.remove(key)
        pendingStudioSaveTimestamps[key] = nowMs
        val others = _studioSessions.value.filterNot { it.key == key }
        _studioSessions.value = (listOf(updated) + others).take(20)
        if (overrideKey == null || overrideKey == _activeStudioSessionKey.value) {
            studioAutoSaveJob?.cancel()
            studioDraftDirty = false
        }
        viewModelScope.launch {
            val result = repository.saveStudioSession(updated)
            result.onSuccess {
                if (pendingStudioSaveTimestamps[key] == nowMs) {
                    pendingStudioSaveTimestamps.remove(key)
                }
            }.onFailure { err ->
                if (pendingStudioSaveTimestamps[key] == nowMs) {
                    pendingStudioSaveTimestamps.remove(key)
                }
                val msg = err.localizedMessage?.takeIf { it.isNotBlank() } ?: "Could not save Studio progress."
                if (showErrorToast) {
                    reportError(msg)
                } else {
                    emitToast(msg)
                }
            }
        }
        return true
    }

    private fun scheduleStudioAutoSave() {
        studioAutoSaveJob?.cancel()
        if (!hasUnsavedStudioContent()) return
        studioAutoSaveJob = viewModelScope.launch {
            delay(2500L)
            if (hasUnsavedStudioContent()) {
                syncActiveStudioSession()
            }
        }
    }

    private fun hasUnsavedStudioContent(): Boolean {
        val d = _draft.value
        val activeKey = _activeStudioSessionKey.value
        if (studioDraftDirty) return true
        // Don't create phantom 0-message Recents entries just from opening an existing saved bot untouched.
        if (!d.id.isNullOrBlank() && _studioTurns.value.isEmpty() && _studioSessions.value.none { it.key == activeKey }) {
            return false
        }
        return _studioTurns.value.isNotEmpty() ||
            d.name.isNotBlank() ||
            d.gender.isNotBlank() ||
            d.intro.isNotBlank() ||
            d.description.isNotBlank() ||
            d.directives.isNotBlank() ||
            d.limitations.isNotBlank() ||
            d.exampleDialogue.isNotBlank() ||
            d.welcomeMessage.isNotBlank() ||
            d.tags.isNotEmpty() ||
            !d.portraitData.isNullOrBlank() ||
            !d.avatarData.isNullOrBlank() ||
            d.worldbook.isNotEmpty()
    }

    private fun backfillPortraitForDraft(draft: CharacterDraft, botId: String?): CharacterDraft {
        if (!draft.portraitData.isNullOrBlank() && !draft.avatarData.isNullOrBlank()) return draft
        val targetId = draft.id?.takeIf { it.isNotBlank() } ?: botId?.takeIf { it.isNotBlank() } ?: return draft
        val card = (myCharactersState.value as? UiState.Success)?.data?.firstOrNull { it.id == targetId } ?: return draft
        return draft.copy(
            id = draft.id ?: card.id,
            portraitData = draft.portraitData ?: card.portraitData,
            avatarData = draft.avatarData ?: card.avatarData,
        )
    }

    /**
     * Finds the original AI Studio chat belonging strictly to [card].
     * Never matches a session linked to a different botId.
     */
    private fun findOriginalStudioSessionForBot(card: CharacterCard): StudioSession? {
        val all = _studioSessions.value
        val deterministicKey = "bot_${card.id}"
        val keyPrefix = "${deterministicKey}_"

        val idMatches = all.filter { s ->
            val explicitOtherBot = (!s.botId.isNullOrBlank() && s.botId != card.id) ||
                (!s.draft.id.isNullOrBlank() && s.draft.id != card.id)
            if (explicitOtherBot) return@filter false
            s.botId == card.id ||
                s.draft.id == card.id ||
                s.key == deterministicKey ||
                s.key.startsWith(keyPrefix)
        }

        val bestIdMatch = idMatches.maxWithOrNull(
            compareBy<StudioSession> { it.turns.isNotEmpty() }
                .thenBy { it.turns.size }
                .thenBy { it.updatedAtMs }
        )
        if (bestIdMatch != null && bestIdMatch.turns.isNotEmpty()) {
            return bestIdMatch
        }

        // Safe legacy fallback: recover an original chat saved before botId linking existed,
        // strictly only when the session has no botId and this user has no other bot with the same name.
        val myBots = (myCharactersState.value as? UiState.Success)?.data.orEmpty()
        val hasUniqueName = card.name.isNotBlank() &&
            myBots.count { it.name.trim().equals(card.name.trim(), ignoreCase = true) } <= 1
        if (hasUniqueName) {
            val cleanName = card.name.trim()
            val legacyMatch = all.filter { s ->
                s.botId.isNullOrBlank() &&
                    s.draft.id.isNullOrBlank() &&
                    !s.key.startsWith("bot_") &&
                    s.turns.isNotEmpty() &&
                    (s.draft.name.trim().equals(cleanName, ignoreCase = true) ||
                        s.title.trim().equals(cleanName, ignoreCase = true))
            }.maxWithOrNull(
                compareBy<StudioSession> { it.turns.size }
                    .thenBy { it.updatedAtMs }
            )
            if (legacyMatch != null) return legacyMatch
        }

        return bestIdMatch
    }

    fun createNewStudioBot() {
        stopStudioGeneration(silent = true)
        if (hasUnsavedStudioContent()) {
            syncActiveStudioSession()
        }
        val freshKey = UUID.randomUUID().toString()
        _activeStudioSessionKey.value = freshKey
        _draft.value = CharacterDraft()
        _studioTurns.value = emptyList()
        _quickDefinition.value = ""
        _pendingEditorProposal.value = null
        pendingWorldbookCallbacks.clear()
        studioDraftDirty = false
        _saveCharacterError.value = null
        _createTab.value = CreateModeTab.STUDIO
    }

    fun selectStudioSession(session: StudioSession) {
        if (session.key == _activeStudioSessionKey.value) return
        stopStudioGeneration(silent = true)
        if (hasUnsavedStudioContent()) {
            syncActiveStudioSession()
        }
        val latest = _studioSessions.value.firstOrNull { it.key == session.key } ?: session
        _activeStudioSessionKey.value = latest.key
        _draft.value = backfillPortraitForDraft(latest.draft, latest.botId)
        _studioTurns.value = latest.turns
        _pendingEditorProposal.value = null
        studioDraftDirty = false
        _createTab.value = CreateModeTab.STUDIO
    }

    fun deleteStudioSession(session: StudioSession) {
        val deletingActive = session.key == _activeStudioSessionKey.value
        val previousSessions = _studioSessions.value
        if (deletingActive) {
            stopStudioGeneration(silent = true)
            studioAutoSaveJob?.cancel()
            studioDraftDirty = false
        }
        deletedStudioSessionKeys.add(session.key)
        pendingStudioSaveTimestamps.remove(session.key)
        val remaining = previousSessions.filterNot { it.key == session.key }
        _studioSessions.value = remaining
        if (deletingActive) {
            _pendingEditorProposal.value = null
            pendingWorldbookCallbacks.clear()
            if (remaining.isNotEmpty()) {
                val next = remaining.first()
                _activeStudioSessionKey.value = next.key
                _draft.value = backfillPortraitForDraft(next.draft, next.botId)
                _studioTurns.value = next.turns
            } else {
                _activeStudioSessionKey.value = UUID.randomUUID().toString()
                _draft.value = CharacterDraft()
                _studioTurns.value = emptyList()
                _quickDefinition.value = ""
            }
        }
        viewModelScope.launch {
            repository.deleteStudioSession(session.key)
                .onSuccess { emitToast("Studio chat deleted.") }
                .onFailure { err ->
                    deletedStudioSessionKeys.remove(session.key)
                    _studioSessions.value = previousSessions
                    reportError(err.localizedMessage ?: "Failed to delete Studio chat.")
                }
        }
    }

    fun renameStudioSession(session: StudioSession, newTitle: String) {
        val clean = newTitle.trim().take(120)
        if (clean.isEmpty()) {
            emitToast("Please enter a chat name.")
            return
        }
        val previousSessions = _studioSessions.value
        _studioSessions.value = previousSessions.map { s ->
            if (s.key == session.key) s.copy(title = clean, customTitle = true) else s
        }
        viewModelScope.launch {
            repository.renameStudioSession(session.key, clean)
                .onSuccess { emitToast("Studio chat renamed.") }
                .onFailure { err ->
                    _studioSessions.value = previousSessions
                    reportError(err.localizedMessage ?: "Failed to rename Studio chat.")
                }
        }
    }

    fun selectMyBotInStudio(card: CharacterCard) {
        stopStudioGeneration(silent = true)
        if (hasUnsavedStudioContent() && _draft.value.id != card.id) {
            syncActiveStudioSession()
        }
        val existing = findOriginalStudioSessionForBot(card)
        if (existing != null) {
            _activeStudioSessionKey.value = existing.key
            val restored = backfillPortraitForDraft(existing.draft.copy(id = card.id), card.id)
            _draft.value = restored
            _studioTurns.value = existing.turns
            studioDraftDirty = false
            _createTab.value = CreateModeTab.STUDIO
            return
        }
        _activeStudioSessionKey.value = "bot_${card.id}"
        studioDraftDirty = false
        _draft.value = CharacterDraft(
            id = card.id,
            name = card.name,
            gender = card.gender,
            intro = card.intro,
            description = card.description,
            directives = card.directives,
            limitations = card.limitations,
            exampleDialogue = card.exampleDialogue,
            welcomeMessage = card.welcomeMessage,
            tags = card.tags,
            visibility = VisibilityOption.fromKey(card.visibility),
            disallowGroupChat = card.disallowGroupChat,
            portraitStyle = card.portraitStyle,
            portraitData = card.portraitData,
            avatarData = card.avatarData,
        )
        _studioTurns.value = emptyList()
        _createTab.value = CreateModeTab.STUDIO
        val editId = card.id
        viewModelScope.launch {
            try {
                val entries = repository.loadWorldbookForChat(card.id, card.ownerId)
                if (_draft.value.id == editId && _draft.value.worldbook.isEmpty()) {
                    _draft.value = _draft.value.copy(
                        worldbook = entries.mapIndexed { idx, e ->
                            WorldbookDraft(
                                id = e.id,
                                title = e.title,
                                content = e.content,
                                enabled = e.enabled,
                                everyTurn = e.everyTurn,
                                keywords = e.keywords,
                                requireKeywords = e.requireKeywords,
                                excludeKeywords = e.excludeKeywords,
                                wholeWord = e.wholeWord,
                                stickyTurns = e.stickyTurns.toInt().coerceIn(0, STICKY_UNTIL_MANUAL),
                                sortOrder = idx,
                            )
                        }
                    )
                }
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                reportError("Timed out loading worldbook entries.")
            } catch (e: Exception) {
                reportError(e.localizedMessage ?: "Couldn't load worldbook entries.")
            }
        }
    }

    fun startNewCharacter(mode: CreateModeTab) {
        _showCreateSheet.value = false
        if (hasUnsavedStudioContent()) {
            syncActiveStudioSession()
        }
        val freshKey = UUID.randomUUID().toString()
        _activeStudioSessionKey.value = freshKey
        _draft.value = CharacterDraft()
        _quickDefinition.value = ""
        _studioTurns.value = emptyList()
        _pendingEditorProposal.value = null
        pendingWorldbookCallbacks.clear()
        studioDraftDirty = false
        _saveCharacterError.value = null
        _createTab.value = mode
        _showCreateScreen.value = true
    }

    fun startEditCharacter(card: CharacterCard) {
        openCharacterEditor(card, CreateModeTab.EDITOR)
    }

    fun startEditWorldbook(card: CharacterCard) {
        openCharacterEditor(card, CreateModeTab.WORLDBOOK)
    }

    private fun openCharacterEditor(card: CharacterCard, initialTab: CreateModeTab) {
        if (card.ownerId != userId) {
            emitToast("Only the bot's owner can edit this character.")
            return
        }
        if (hasUnsavedStudioContent() && _draft.value.id != card.id) {
            syncActiveStudioSession()
        }
        val existing = findOriginalStudioSessionForBot(card)
        _showCreateSheet.value = false
        _activeStudioSessionKey.value = existing?.key ?: "bot_${card.id}"
        studioDraftDirty = false

        val hasSavedStudioDraft = existing != null && (
            existing.turns.isNotEmpty() ||
                existing.draft.name.isNotBlank() ||
                existing.draft.description.isNotBlank() ||
                existing.draft.intro.isNotBlank() ||
                existing.draft.directives.isNotBlank() ||
                existing.draft.limitations.isNotBlank() ||
                existing.draft.worldbook.isNotEmpty()
            )

        _draft.value = if (hasSavedStudioDraft && existing != null) {
            backfillPortraitForDraft(
                draft = existing.draft.copy(id = card.id),
                botId = card.id,
            )
        } else {
            CharacterDraft(
                id = card.id,
                name = card.name,
                gender = card.gender,
                intro = card.intro,
                description = card.description,
                directives = card.directives,
                limitations = card.limitations,
                exampleDialogue = card.exampleDialogue,
                welcomeMessage = card.welcomeMessage,
                tags = card.tags,
                visibility = VisibilityOption.fromKey(card.visibility),
                disallowGroupChat = card.disallowGroupChat,
                portraitStyle = card.portraitStyle,
                portraitData = card.portraitData,
                avatarData = card.avatarData,
            )
        }
        _createTab.value = initialTab
        _saveCharacterError.value = null
        _showCreateScreen.value = true
        _studioTurns.value = existing?.turns.orEmpty()
        _pendingEditorProposal.value = null

        // Only load Firestore worldbook entries if the restored Studio draft didn't already have its own worldbook progress
        if (!hasSavedStudioDraft || existing?.draft?.worldbook.isNullOrEmpty()) {
            val targetKey = _activeStudioSessionKey.value
            viewModelScope.launch {
                try {
                    val entries = repository.loadWorldbookForChat(card.id, card.ownerId)
                    if (_activeStudioSessionKey.value == targetKey && _draft.value.worldbook.isEmpty()) {
                        _draft.value = _draft.value.copy(
                            worldbook = entries.mapIndexed { idx, e ->
                                WorldbookDraft(
                                    id = e.id,
                                    title = e.title,
                                    content = e.content,
                                    enabled = e.enabled,
                                    everyTurn = e.everyTurn,
                                    keywords = e.keywords,
                                    requireKeywords = e.requireKeywords,
                                    excludeKeywords = e.excludeKeywords,
                                    wholeWord = e.wholeWord,
                                    stickyTurns = e.stickyTurns.toInt().coerceIn(0, STICKY_UNTIL_MANUAL),
                                    sortOrder = idx,
                                )
                            }
                        )
                    }
                } catch (e: CancellationException) {
                    if (e !is TimeoutCancellationException) throw e
                    reportError("Timed out loading worldbook entries.")
                } catch (e: Exception) {
                    reportError(e.localizedMessage ?: "Couldn't load worldbook entries.")
                }
            }
        }
    }

    fun closeCreateScreen() {
        studioAutoSaveJob?.cancel()
        val hadChanges = studioDraftDirty
        val shouldPersist = hasUnsavedStudioContent()
        if (shouldPersist) {
            syncActiveStudioSession(showErrorToast = true)
            if (hadChanges) {
                emitToast("Studio progress saved.")
            }
        }
        _saveCharacterError.value = null
        _showCreateScreen.value = false
    }

    fun flushStudioSession() {
        studioAutoSaveJob?.cancel()
        if (_showCreateScreen.value && hasUnsavedStudioContent()) {
            syncActiveStudioSession()
        } else if (studioDraftDirty && hasUnsavedStudioContent()) {
            syncActiveStudioSession()
        }
    }

    fun openGroupBuilder() {
        _showCreateSheet.value = false
        _showGroupBuilder.value = true
    }

    fun closeGroupBuilder() {
        _showGroupBuilder.value = false
    }

    fun setCreateTab(tab: CreateModeTab) {
        if (studioDraftDirty && hasUnsavedStudioContent()) {
            syncActiveStudioSession()
        }
        _createTab.value = tab
    }

    fun updateDraft(transform: (CharacterDraft) -> CharacterDraft) {
        _draft.value = transform(_draft.value)
        _saveCharacterError.value = null
        studioDraftDirty = true
        scheduleStudioAutoSave()
    }

    fun updateQuickDefinition(text: String) {
        _quickDefinition.value = text
    }

    fun generateFromQuickMode() {
        if (_isQuickGenerating.value) return
        val def = _quickDefinition.value.trim()
        if (def.isEmpty()) {
            emitToast("Describe the character you want AI to craft.")
            return
        }
        viewModelScope.launch {
            _isQuickGenerating.value = true
            try {
                val result = aiService.generateQuickCharacter(def)
                _draft.value = _draft.value.copy(
                    name = result.name,
                    gender = _draft.value.gender.ifBlank { result.gender },
                    intro = result.intro,
                    description = result.description,
                    welcomeMessage = result.welcomeMessage,
                    portraitStyle = if (_draft.value.portraitData != null) _draft.value.portraitStyle else result.portraitStyle,
                    worldbook = result.worldbook,
                )
                syncActiveStudioSession()
                _createTab.value = CreateModeTab.EDITOR
                emitToast("Character drafted! Add tags & example chats if you'd like.")
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Quick mode timed out", e)
                reportError("Quick character generation timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Quick mode failed", e)
                reportError(e.localizedMessage ?: "AI generation failed.")
            } finally {
                _isQuickGenerating.value = false
            }
        }
    }

    fun askStudioForField(fieldKey: String, extraPrompt: String = "") {
        if (_studioFieldLoading.value != null) return
        viewModelScope.launch {
            _studioFieldLoading.value = fieldKey
            try {
                val baseDraft = _draft.value
                val priorHistory = _studioTurns.value
                val cleanGuidance = extraPrompt.trim()
                if (cleanGuidance.isNotEmpty()) {
                    val userOrderTurn = StudioTurn(
                        id = UUID.randomUUID().toString(),
                        isUser = true,
                        text = "Ask Studio ($fieldKey): $cleanGuidance",
                    )
                    _studioTurns.value = priorHistory + userOrderTurn
                    syncActiveStudioSession()
                }
                val generated = aiService.askStudioForField(
                    fieldName = fieldKey,
                    draft = baseDraft,
                    extraPrompt = cleanGuidance,
                    studioHistory = priorHistory,
                )
                val proposal = when (fieldKey) {
                    "Name" -> StudioDiffProposal(
                        summary = "Update Name",
                        name = generated.lines().firstOrNull().orEmpty()
                            .trim()
                            .trim('"', '\'', '`', '*')
                            .take(80)
                            .ifBlank { return@launch },
                        beforeSnapshot = baseDraft,
                    )
                    "Intro" -> StudioDiffProposal(
                        summary = "Update $fieldKey",
                        intro = generated.take(8000),
                        beforeSnapshot = baseDraft,
                    )
                    "Description" -> StudioDiffProposal(
                        summary = "Update $fieldKey",
                        description = generated.take(20000),
                        beforeSnapshot = baseDraft,
                    )
                    "Must-Do Rules" -> StudioDiffProposal(
                        summary = "Update $fieldKey",
                        directives = generated.take(8000),
                        beforeSnapshot = baseDraft,
                    )
                    "Limitations" -> StudioDiffProposal(
                        summary = "Update $fieldKey",
                        limitations = generated.take(8000),
                        beforeSnapshot = baseDraft,
                    )
                    "Example dialogue" -> StudioDiffProposal(
                        summary = "Update $fieldKey",
                        exampleDialogue = generated.take(10000),
                        beforeSnapshot = baseDraft,
                    )
                    "Welcome message" -> StudioDiffProposal(
                        summary = "Update $fieldKey",
                        welcomeMessage = generated.take(10000),
                        beforeSnapshot = baseDraft,
                    )
                    "Tags" -> {
                        val parsed = generated.split(",")
                            .map { it.trim() }
                            .filter { tag -> CHARACTER_TAGS.any { it.equals(tag, ignoreCase = true) } }
                            .map { tag -> CHARACTER_TAGS.first { it.equals(tag, ignoreCase = true) } }
                            .distinct()
                            .take(5)
                        if (parsed.isEmpty()) {
                            emitToast("Studio couldn't match any tags. Try again.")
                            return@launch
                        }
                        StudioDiffProposal(
                            summary = "Update Tags",
                            tags = parsed,
                            beforeSnapshot = baseDraft,
                        )
                    }
                    else -> null
                } ?: return@launch

                val turnText = if (cleanGuidance.isNotBlank()) {
                    "I drafted a suggested update for $fieldKey following your guidance (\"${cleanGuidance.take(160)}\"). Review the diff and confirm to apply."
                } else {
                    "I drafted a suggested update for $fieldKey. Please review the diff and confirm before anything is changed."
                }
                val turn = StudioTurn(
                    id = UUID.randomUUID().toString(),
                    isUser = false,
                    text = turnText,
                    proposal = proposal,
                )
                _studioTurns.value = _studioTurns.value + turn
                syncActiveStudioSession()
                _pendingEditorProposal.value = turn.id to proposal
            } catch (e: TimeoutCancellationException) {
                reportError("Studio timed out generating $fieldKey. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Ask Studio field failed", e)
                reportError(e.localizedMessage ?: "Studio generation failed.")
            } finally {
                _studioFieldLoading.value = null
            }
        }
    }

    fun askStudioForWorldbookEntry(hint: String = "", onGenerated: (WorldbookDraft) -> Unit) {
        if (_studioFieldLoading.value != null) return
        viewModelScope.launch {
            _studioFieldLoading.value = "Worldbook"
            try {
                val baseDraft = _draft.value
                val priorHistory = _studioTurns.value
                val cleanHint = hint.trim()
                if (cleanHint.isNotEmpty()) {
                    val userOrderTurn = StudioTurn(
                        id = UUID.randomUUID().toString(),
                        isUser = true,
                        text = "Ask Studio (Worldbook): $cleanHint",
                    )
                    _studioTurns.value = priorHistory + userOrderTurn
                    syncActiveStudioSession()
                }
                val entry = aiService.askStudioForWorldbookEntry(
                    draft = baseDraft,
                    hint = cleanHint,
                    studioHistory = priorHistory,
                )
                val proposal = StudioDiffProposal(
                    summary = "Add Worldbook entry: ${entry.title}",
                    worldbookEntries = listOf(entry),
                    beforeSnapshot = baseDraft,
                )
                val turn = StudioTurn(
                    id = UUID.randomUUID().toString(),
                    isUser = false,
                    text = "I drafted a Worldbook entry (\"${entry.title}\"). Review and confirm before adding it to your bot.",
                    proposal = proposal,
                )
                pendingWorldbookCallbacks[turn.id] = onGenerated
                _studioTurns.value = _studioTurns.value + turn
                syncActiveStudioSession()
                _pendingEditorProposal.value = turn.id to proposal
            } catch (e: TimeoutCancellationException) {
                reportError("Studio timed out generating Worldbook lore. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Ask Studio worldbook failed", e)
                reportError(e.localizedMessage ?: "Failed to generate lore entry.")
            } finally {
                _studioFieldLoading.value = null
            }
        }
    }

    fun sendStudioMessage(prompt: String) {
        if (_isStudioSending.value) return
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        val targetSessionKey = _activeStudioSessionKey.value
        val targetDraft = _draft.value
        val priorHistory = _studioTurns.value
        val userTurn = StudioTurn(UUID.randomUUID().toString(), isUser = true, text = clean)
        val turnsWithUser = priorHistory + userTurn
        _studioTurns.value = turnsWithUser
        syncActiveStudioSession(
            overrideKey = targetSessionKey,
            overrideDraft = targetDraft,
            overrideTurns = turnsWithUser,
            showErrorToast = true,
        )
        executeStudioRequest(
            cleanPrompt = clean,
            targetSessionKey = targetSessionKey,
            targetDraft = targetDraft,
            priorHistory = priorHistory,
            turnsWithUser = turnsWithUser,
            activeMode = _studioMode.value,
        )
    }

    fun retryStudioMessage(
        errorTurnId: String,
        prompt: String,
        overrideMode: StudioMode? = null,
    ) {
        if (_isStudioSending.value) return
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        if (overrideMode != null) {
            _studioMode.value = overrideMode
        }
        val targetSessionKey = _activeStudioSessionKey.value
        val targetDraft = _draft.value
        val currentTurns = _studioTurns.value
        val errIdx = currentTurns.indexOfFirst { it.id == errorTurnId }
        val turnsWithoutError = if (errIdx >= 0) {
            currentTurns.filterNot { it.id == errorTurnId }
        } else {
            currentTurns
        }
        // Build clean prior history before the matching user prompt so it isn't duplicated
        val lastUserIdx = turnsWithoutError.indexOfLast { it.isUser && it.text.trim() == clean }
        val priorHistory = if (lastUserIdx >= 0) {
            turnsWithoutError.subList(0, lastUserIdx)
        } else {
            turnsWithoutError
        }
        val turnsWithUser = if (lastUserIdx >= 0) {
            turnsWithoutError
        } else {
            turnsWithoutError + StudioTurn(UUID.randomUUID().toString(), isUser = true, text = clean)
        }
        _studioTurns.value = turnsWithUser
        syncActiveStudioSession(
            overrideKey = targetSessionKey,
            overrideDraft = targetDraft,
            overrideTurns = turnsWithUser,
            showErrorToast = true,
        )
        executeStudioRequest(
            cleanPrompt = clean,
            targetSessionKey = targetSessionKey,
            targetDraft = targetDraft,
            priorHistory = priorHistory,
            turnsWithUser = turnsWithUser,
            activeMode = overrideMode ?: _studioMode.value,
        )
    }

    private fun executeStudioRequest(
        cleanPrompt: String,
        targetSessionKey: String,
        targetDraft: CharacterDraft,
        priorHistory: List<StudioTurn>,
        turnsWithUser: List<StudioTurn>,
        activeMode: StudioMode,
    ) {
        studioJob?.cancel()
        studioJob = viewModelScope.launch {
            _isStudioSending.value = true
            _studioProgress.value = StudioProgressState(
                phaseTitle = "Reviewing your draft",
                steps = listOf(
                    StudioProgressStep("Reading current bot sheet & worldbook…", done = false),
                ),
            )
            var streamStarted = false
            val pacingJob = launch {
                delay(750L)
                if (!streamStarted) {
                    _studioProgress.value = StudioProgressState(
                        phaseTitle = "Developing the idea",
                        steps = listOf(
                            StudioProgressStep("Reading current bot sheet & worldbook…", done = true),
                            StudioProgressStep("Analyzing character tone, traits & lorebook…", done = false),
                        ),
                    )
                }
                delay(1500L)
                if (!streamStarted) {
                    _studioProgress.value = StudioProgressState(
                        phaseTitle = "Thinking through your request",
                        steps = listOf(
                            StudioProgressStep("Reading current bot sheet & worldbook…", done = true),
                            StudioProgressStep("Analyzing character tone, traits & lorebook…", done = true),
                            StudioProgressStep("Deciding whether to answer or draft edits…", done = false),
                        ),
                    )
                }
            }
            var detectedEdit = false
            var detectedWorldbook = false
            try {
                val res = aiService.sendStudioMessage(
                    userPrompt = cleanPrompt,
                    currentDraft = targetDraft,
                    studioHistory = priorHistory,
                    studioMode = activeMode,
                    onStage = { stage ->
                        if (stage == StudioStage.REVIEWING_DRAFT) return@sendStudioMessage
                        streamStarted = true
                        pacingJob.cancel()
                        when (stage) {
                            StudioStage.REVIEWING_DRAFT -> Unit
                            StudioStage.DEVELOPING_IDEA -> _studioProgress.value = StudioProgressState(
                                phaseTitle = "Developing the idea",
                                steps = listOf(
                                    StudioProgressStep("Reading current bot sheet & worldbook…", done = true),
                                    StudioProgressStep("Analyzing character tone, traits & lorebook…", done = false),
                                ),
                            )
                            StudioStage.WRITING_ANSWER -> _studioProgress.value = StudioProgressState(
                                phaseTitle = "Writing an answer",
                                steps = listOf(
                                    StudioProgressStep("Reading current bot sheet & worldbook…", done = true),
                                    StudioProgressStep("Analyzing character tone, traits & lorebook…", done = true),
                                    StudioProgressStep("Composing a direct answer…", done = false),
                                ),
                            )
                            StudioStage.CRAFTING_CHANGES -> {
                                detectedEdit = true
                                _studioProgress.value = StudioProgressState(
                                    phaseTitle = "Crafting proposed edits",
                                    steps = listOf(
                                        StudioProgressStep("Reading current bot sheet & worldbook…", done = true),
                                        StudioProgressStep("Analyzing character tone, traits & lorebook…", done = true),
                                        StudioProgressStep("Drafting updated character fields…", done = false),
                                    ),
                                )
                            }
                            StudioStage.WRITING_WORLDBOOK -> {
                                detectedEdit = true
                                detectedWorldbook = true
                                _studioProgress.value = StudioProgressState(
                                    phaseTitle = "Building worldbook lore",
                                    steps = listOf(
                                        StudioProgressStep("Reading current bot sheet & worldbook…", done = true),
                                        StudioProgressStep("Analyzing character tone, traits & lorebook…", done = true),
                                        StudioProgressStep("Drafting updated character fields…", done = true),
                                        StudioProgressStep("Writing structured worldbook entries…", done = false),
                                    ),
                                )
                            }
                            StudioStage.PARSING_DIFF -> {
                                val steps = buildList {
                                    add(StudioProgressStep("Reading current bot sheet & worldbook…", done = true))
                                    add(StudioProgressStep("Analyzing character tone, traits & lorebook…", done = true))
                                    if (detectedEdit) {
                                        add(StudioProgressStep("Drafting updated character fields…", done = true))
                                        if (detectedWorldbook) {
                                            add(StudioProgressStep("Writing structured worldbook entries…", done = true))
                                        }
                                        add(StudioProgressStep("Preparing red/green diff preview…", done = false))
                                    } else {
                                        add(StudioProgressStep("Composing a direct answer…", done = true))
                                        add(StudioProgressStep("Finalizing response…", done = false))
                                    }
                                }
                                _studioProgress.value = StudioProgressState(
                                    phaseTitle = if (detectedEdit) "Preparing diff review" else "Finalizing response",
                                    steps = steps,
                                )
                            }
                        }
                    },
                )
                pacingJob.cancel()
                val completedLabels = if (res.isAnswer || res.proposal == null) {
                    listOf(
                        "Reviewed current bot draft & worldbook",
                        "Analyzed your question & lore context",
                        "Answered directly (no edits proposed)",
                    )
                } else {
                    listOfNotNull(
                        "Reviewed current bot draft & worldbook",
                        "Evaluated tone, traits & structure",
                        "Drafted structured changes for review",
                        if (detectedWorldbook) "Wrote structured worldbook lore entries" else null,
                    )
                }
                val replyTurn = StudioTurn(
                    id = UUID.randomUUID().toString(),
                    isUser = false,
                    text = res.replyText,
                    proposal = res.proposal,
                    thinkingSteps = completedLabels,
                    analysisNotes = res.analysisNotes,
                    modeLabel = activeMode.label,
                )
                if (_activeStudioSessionKey.value == targetSessionKey) {
                    val updatedTurns = _studioTurns.value + replyTurn
                    _studioTurns.value = updatedTurns
                    syncActiveStudioSession(
                        overrideKey = targetSessionKey,
                        overrideTurns = updatedTurns,
                        showErrorToast = true,
                    )
                } else {
                    val sess = _studioSessions.value.firstOrNull { it.key == targetSessionKey }
                    val updatedTurns = (sess?.turns ?: turnsWithUser) + replyTurn
                    syncActiveStudioSession(
                        overrideKey = targetSessionKey,
                        overrideDraft = sess?.draft ?: targetDraft,
                        overrideTurns = updatedTurns,
                        showErrorToast = true,
                    )
                }
            } catch (e: TimeoutCancellationException) {
                reportError("Studio timed out. Tap Retry or Try Fast to send again.")
                val timeoutTurn = StudioTurn(
                    id = UUID.randomUUID().toString(),
                    isUser = false,
                    text = if (activeMode != StudioMode.FAST) {
                        "Studio timed out waiting for a response on ${activeMode.label} mode. Tap Retry or Try Fast to send your prompt again."
                    } else {
                        "Studio timed out waiting for a response. Tap Retry to send your prompt again."
                    },
                    modeLabel = activeMode.label,
                    isError = true,
                    retryPrompt = cleanPrompt,
                )
                if (_activeStudioSessionKey.value == targetSessionKey) {
                    val updatedTurns = _studioTurns.value + timeoutTurn
                    _studioTurns.value = updatedTurns
                    syncActiveStudioSession(overrideKey = targetSessionKey, overrideTurns = updatedTurns)
                } else {
                    val sess = _studioSessions.value.firstOrNull { it.key == targetSessionKey }
                    syncActiveStudioSession(
                        overrideKey = targetSessionKey,
                        overrideDraft = sess?.draft ?: targetDraft,
                        overrideTurns = (sess?.turns ?: turnsWithUser) + timeoutTurn,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Studio chat failed", e)
                val rawMsg = e.localizedMessage.orEmpty()
                val friendly = when {
                    rawMsg.contains("unexpected", ignoreCase = true) || rawMsg.isBlank() ->
                        "Studio ran into a temporary hiccup. Tap Retry or Try Fast below."
                    rawMsg.contains("app check", ignoreCase = true) ->
                        "Studio couldn't verify app access ($rawMsg)."
                    else ->
                        "Studio hit an error: $rawMsg"
                }
                reportError(friendly)
                val errTurn = StudioTurn(
                    id = UUID.randomUUID().toString(),
                    isUser = false,
                    text = friendly,
                    modeLabel = activeMode.label,
                    isError = true,
                    retryPrompt = cleanPrompt,
                )
                if (_activeStudioSessionKey.value == targetSessionKey) {
                    val updatedTurns = _studioTurns.value + errTurn
                    _studioTurns.value = updatedTurns
                    syncActiveStudioSession(overrideKey = targetSessionKey, overrideTurns = updatedTurns)
                } else {
                    val sess = _studioSessions.value.firstOrNull { it.key == targetSessionKey }
                    syncActiveStudioSession(
                        overrideKey = targetSessionKey,
                        overrideDraft = sess?.draft ?: targetDraft,
                        overrideTurns = (sess?.turns ?: turnsWithUser) + errTurn,
                    )
                }
            } finally {
                pacingJob.cancel()
                _studioProgress.value = null
                _isStudioSending.value = false
            }
        }
    }

    fun stopStudioGeneration(silent: Boolean = false) {
        val wasRunning = _isStudioSending.value
        _isStudioSending.value = false
        _studioProgress.value = null
        studioJob?.cancel()
        studioJob = null
        if (wasRunning && !silent) {
            emitToast("Stopped Studio response.")
        }
    }

    fun applyStudioProposal(turnId: String, proposal: StudioDiffProposal) {
        _draft.value = _draft.value.let { d ->
            val mergedWb = d.worldbook.toMutableList()
            proposal.worldbookEntries.forEachIndexed { idx, entry ->
                val targetTitle = proposal.worldbookReplacesTitles.getOrNull(idx).orEmpty().trim()
                val matchIdx = if (targetTitle.isNotEmpty()) {
                    mergedWb.indexOfFirst { it.title.equals(targetTitle, ignoreCase = true) }
                } else {
                    -1
                }
                if (matchIdx >= 0) {
                    val prev = mergedWb[matchIdx]
                    mergedWb[matchIdx] = entry.copy(
                        id = prev.id,
                        sortOrder = prev.sortOrder,
                    )
                } else {
                    mergedWb.add(entry.copy(sortOrder = mergedWb.size))
                }
            }
            d.copy(
                name = proposal.name?.take(80) ?: d.name,
                gender = proposal.gender ?: d.gender,
                intro = proposal.intro?.take(8000) ?: d.intro,
                description = proposal.description?.take(20000) ?: d.description,
                directives = proposal.directives?.take(8000) ?: d.directives,
                limitations = proposal.limitations?.take(8000) ?: d.limitations,
                exampleDialogue = proposal.exampleDialogue?.take(10000) ?: d.exampleDialogue,
                welcomeMessage = proposal.welcomeMessage?.take(10000) ?: d.welcomeMessage,
                tags = proposal.tags ?: d.tags,
                portraitStyle = proposal.portraitStyle ?: d.portraitStyle,
                worldbook = mergedWb.take(MAX_WORLDBOOK_ENTRIES),
            )
        }
        _studioTurns.value = _studioTurns.value.map { t ->
            if (t.id == turnId && t.proposal != null) {
                t.copy(proposal = t.proposal.copy(applied = true, declined = false))
            } else {
                t
            }
        }
        if (_pendingEditorProposal.value?.first == turnId) {
            _pendingEditorProposal.value = null
        }
        proposal.worldbookEntries.firstOrNull()?.let { firstEntry ->
            pendingWorldbookCallbacks.remove(turnId)?.invoke(firstEntry)
        }
        syncActiveStudioSession(showErrorToast = true)
        emitToast("Applied changes! Tap 'View changes made' anytime to review.")
    }

    fun declineStudioProposal(turnId: String) {
        _studioTurns.value = _studioTurns.value.map { t ->
            if (t.id == turnId && t.proposal != null) {
                t.copy(proposal = t.proposal.copy(applied = false, declined = true))
            } else {
                t
            }
        }
        if (_pendingEditorProposal.value?.first == turnId) {
            _pendingEditorProposal.value = null
        }
        pendingWorldbookCallbacks.remove(turnId)
        syncActiveStudioSession(showErrorToast = true)
        emitToast("Declined changes. Your bot was not modified.")
    }

    fun dismissPendingEditorProposal() {
        _pendingEditorProposal.value?.first?.let { pendingWorldbookCallbacks.remove(it) }
        _pendingEditorProposal.value = null
    }

    fun saveCharacterAndOptionallyChat(startChatAfter: Boolean) {
        if (_isSavingCharacter.value) return
        val current = _draft.value
        if (current.name.isBlank()) {
            val msg = "Please enter a name for your bot before saving."
            _saveCharacterError.value = msg
            emitToast(msg)
            return
        }
        if (current.description.isBlank()) {
            val msg = "Please enter a character description before saving."
            _saveCharacterError.value = msg
            emitToast(msg)
            return
        }
        _saveCharacterError.value = null
        studioAutoSaveJob?.cancel()
        val existingCard = current.id?.takeIf { it.isNotBlank() }?.let { id ->
            (myCharactersState.value as? UiState.Success)?.data?.firstOrNull { it.id == id }
        }
        val skipPortrait = existingCard != null && existingCard.portraitData == current.portraitData
        val skipAvatar = existingCard != null && existingCard.avatarData == current.avatarData

        viewModelScope.launch {
            _isSavingCharacter.value = true
            _saveStep.value = "1. checking auth"
            val currentCreatorName = _liveCreatorDisplayName.value.ifBlank { resolvedAccountName.value }
            val res = try {
                repository.saveCharacter(
                    draft = current,
                    creatorName = currentCreatorName,
                    skipPortraitUpload = skipPortrait,
                    skipAvatarUpload = skipAvatar,
                    onStepChange = { step -> _saveStep.value = step },
                )
            } finally {
                _isSavingCharacter.value = false
                _saveStep.value = null
            }
            res.onSuccess { charId ->
                _saveCharacterError.value = null
                _draft.value = _draft.value.copy(id = charId)
                studioDraftDirty = false
                val card = CharacterCard(
                    id = charId,
                    ownerId = userId,
                    creatorName = currentCreatorName,
                    name = current.name,
                    gender = current.gender,
                    intro = current.intro,
                    description = current.description,
                    directives = current.directives,
                    limitations = current.limitations,
                    exampleDialogue = current.exampleDialogue,
                    welcomeMessage = current.welcomeMessage,
                    tags = current.tags,
                    visibility = current.visibility.key,
                    disallowGroupChat = current.disallowGroupChat,
                    portraitStyle = current.portraitStyle,
                    portraitData = current.portraitData,
                    avatarData = current.avatarData,
                    worldbookCount = current.worldbook.size.toLong(),
                )
                _recentlySavedCharactersById.update { it + (charId to card) }
                if (_studioTurns.value.isNotEmpty()) {
                    syncActiveStudioSession(showErrorToast = true)
                }
                _showCreateScreen.value = false
                emitToast("Saved ${current.name}!")
                if (startChatAfter) {
                    openOrCreateSoloChat(card)
                } else {
                    val openChatId = _activeChatId.value
                    val openSession = openChatId?.let { id ->
                        (chatsState.value as? UiState.Success)?.data?.firstOrNull { it.id == id }
                    }
                    if (openSession != null && charId in openSession.memberIds) {
                        loadWorldbookForSession(openSession, forceRefresh = true)
                    }
                }
            }.onFailure { err ->
                val msg = err.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Failed to save character. Please try again."
                _saveCharacterError.value = msg
                reportError(msg)
            }
        }
    }

    private fun cleanupLocalChatState(deletedChatIds: Collection<String>) {
        if (deletedChatIds.isEmpty()) return
        val idSet = deletedChatIds.toSet()
        if (_activeChatId.value in idSet) {
            closeChat()
        }
        val iterator = lastActiveBranchByRootChatId.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key in idSet || entry.value in idSet) {
                iterator.remove()
            }
        }
        idSet.forEach { id ->
            stickyTurnsByChat.remove(id)
            snoozedWorldbookUntilMsgCount.remove(id)
            pendingChatCreateJobs.remove(id)?.cancel()
        }
        _optimisticSessionsById.update { it - idSet }
        _optimisticPendingMessagesByChat.update { it - idSet }
        _welcomeInFlightChatIds.update { it - idSet }
        _optimisticDisabledWorldbookByChat.update { it - idSet }
        _optimisticPersistentWorldbookByChat.update { it - idSet }
        _optimisticPinnedMemoriesByChat.update { it - idSet }
        _optimisticDeletedIdsByChat.update { it - idSet }
        _failedReplyByChat.update { it - idSet }
        _snoozedWorldbookEntryIdsByChat.update { it - idSet }
        _activeStickyWorldbookEntryIdsByChat.update { it - idSet }
        viewModelScope.launch {
            idSet.forEach { id -> appearancePrefs.saveDraft(id, "") }
        }
    }

    fun deleteCharacter(characterId: String) {
        val allChats = (chatsState.value as? UiState.Success)?.data.orEmpty()
        val openSession = _activeChatId.value?.let { openId -> allChats.firstOrNull { it.id == openId } }
        if (openSession != null && characterId in openSession.memberIds &&
            (openSession.chatType != "GROUP" || openSession.memberIds.all { it == characterId })
        ) {
            closeChat()
        }

        // Remove any Studio session/draft tied to this bot so saving later never hits NOT_FOUND
        _recentlySavedCharactersById.update { it - characterId }
        _studioSessions.value = _studioSessions.value.filterNot {
            it.botId == characterId || it.draft.id == characterId || it.key == "bot_$characterId"
        }
        if (_draft.value.id == characterId) {
            stopStudioGeneration(silent = true)
            _activeStudioSessionKey.value = UUID.randomUUID().toString()
            _draft.value = CharacterDraft()
            _studioTurns.value = emptyList()
            _pendingEditorProposal.value = null
            pendingWorldbookCallbacks.clear()
        }

        viewModelScope.launch {
            repository.deleteCharacter(characterId)
                .onSuccess { deletedChatIds ->
                    _recentlySavedCharactersById.update { it - characterId }
                    cleanupLocalChatState(deletedChatIds)
                    emitToast(
                        if (deletedChatIds.isNotEmpty()) "Character and its chats deleted."
                        else "Character deleted."
                    )
                }
                .onFailure { err ->
                    reportError(err.localizedMessage ?: "Delete failed.")
                }
        }
    }

    fun duplicateCharacter(card: CharacterCard) {
        viewModelScope.launch {
            val currentCreatorName = _liveCreatorDisplayName.value.ifBlank { resolvedAccountName.value }
            repository.duplicateCharacter(card, currentCreatorName)
                .onSuccess { emitToast("Duplicated ${card.name}!") }
                .onFailure { reportError(it.localizedMessage ?: "Duplicate failed.") }
        }
    }

    // --- FAVORITES ---

    fun toggleFavorite(characterId: String) {
        val current = (favoritesState.value as? UiState.Success)?.data ?: emptySet()
        val makeFav = characterId !in current
        viewModelScope.launch {
            repository.setFavorite(characterId, makeFav)
                .onSuccess { emitToast(if (makeFav) "Added to Favorites" else "Removed from Favorites") }
                .onFailure { reportError(it.localizedMessage ?: "Could not update favorite.") }
        }
    }

    // --- PERSONAS ---

    fun savePersona(
        id: String?,
        name: String,
        gender: String,
        description: String,
        portraitStyle: String,
        portraitData: String?,
        avatarData: String?,
        defaultSelected: Boolean,
    ) {
        if (name.isBlank()) {
            emitToast("Persona name is required.")
            return
        }
        val displayName = name.autoCapitalizeName()
        viewModelScope.launch {
            repository.savePersona(id, name, gender, description, portraitStyle, portraitData, avatarData, defaultSelected)
                .onSuccess { emitToast("Saved persona $displayName") }
                .onFailure { reportError(it.localizedMessage ?: "Failed to save persona.") }
        }
    }

    fun disableDefaultPersona() {
        viewModelScope.launch {
            repository.clearDefaultPersonas()
                .onSuccess { emitToast("Default persona disabled — using Default Profile.") }
                .onFailure { reportError(it.localizedMessage ?: "Failed to disable persona.") }
        }
    }

    fun deletePersona(personaId: String) {
        viewModelScope.launch {
            repository.deletePersona(personaId)
                .onSuccess { emitToast("Persona deleted.") }
                .onFailure { reportError(it.localizedMessage ?: "Failed to delete persona.") }
        }
    }

    // --- CHATS (SOLO & GROUP) ---

    fun allAccessibleCharacters(): List<CharacterCard> {
        val recent = _recentlySavedCharactersById.value.values.toList()
        val mine = (myCharactersState.value as? UiState.Success)?.data.orEmpty()
        val comm = (communityState.value as? UiState.Success)?.data.orEmpty()
        return (recent + mine + comm).distinctBy { it.id }
    }

    private fun resolveUserName(activePersona: Persona? = null): String {
        val personaName = activePersona?.name?.trim()?.takeIf { it.isNotEmpty() }
        return (personaName ?: resolvedAccountName.value).autoCapitalizeName()
    }

    fun formatPlaceholderText(text: String, charName: String, activePersona: Persona?): String {
        return aiService.substituteRoleplayPlaceholders(
            text = text,
            charName = charName,
            userName = resolveUserName(activePersona),
        )
    }

    private fun checkAndAutoSendWelcome(
        session: ChatSession,
        explicitCharacter: CharacterCard? = null,
        knownEmpty: Boolean = false,
    ) {
        if (session.chatType != "SOLO") return
        val targetId = explicitCharacter?.id ?: session.memberIds.firstOrNull() ?: return
        val character = explicitCharacter ?: allAccessibleCharacters().firstOrNull { it.id == targetId } ?: return
        if (character.welcomeMessage.isBlank()) {
            _welcomeInFlightChatIds.update { it - session.id }
            return
        }
        val alreadyMarked = session.id in _welcomeInFlightChatIds.value
        if (!knownEmpty && alreadyMarked) return
        _welcomeInFlightChatIds.update { it + session.id }
        viewModelScope.launch {
            try {
                pendingChatCreateJobs[session.id]?.join()
                val shouldSend = if (knownEmpty) true else repository.getMessagesOnce(session.id).isEmpty()
                if (shouldSend) {
                    val personas = (personasState.value as? UiState.Success)?.data.orEmpty()
                    val activePersona = personas.firstOrNull { it.id == session.activePersonaId }
                    val welcomeContent = aiService.substituteRoleplayPlaceholders(
                        text = character.welcomeMessage,
                        charName = character.name,
                        userName = resolveUserName(activePersona),
                    )
                    val msgId = repository.newMessageId(session.id)
                    val pendingWelcome = ChatMessage(
                        id = msgId,
                        senderType = "BOT",
                        senderId = character.id,
                        senderName = character.name,
                        senderStyle = character.portraitStyle,
                        content = welcomeContent,
                        modelUsed = "Intro",
                    )
                    addOptimisticPendingMessage(session.id, pendingWelcome)
                    val res = repository.appendMessage(
                        chatId = session.id,
                        senderType = "BOT",
                        senderId = character.id,
                        senderName = character.name,
                        senderStyle = character.portraitStyle,
                        content = welcomeContent,
                        modelUsed = "Intro",
                        triggeredLore = emptyList(),
                        explicitMessageId = msgId,
                    )
                    if (res.isFailure) {
                        removeOptimisticPendingMessage(session.id, msgId)
                        reportError(res.exceptionOrNull()?.localizedMessage ?: "Couldn't send welcome message.")
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Auto-welcome timed out for ${session.id}", e)
                reportError("Timed out starting the welcome message.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Auto-welcome failed for ${session.id}", e)
                reportError(e.localizedMessage ?: "Couldn't send welcome message.")
            } finally {
                _welcomeInFlightChatIds.update { it - session.id }
            }
        }
    }

    private val lastActiveBranchByRootChatId = mutableMapOf<String, String>()

    fun openChat(chatId: String) {
        val all = (chatsState.value as? UiState.Success)?.data.orEmpty()
        val targetSession = all.firstOrNull { it.id == chatId }
        val effectiveId = if (targetSession != null && targetSession.parentChatId.isNullOrBlank()) {
            val remembered = lastActiveBranchByRootChatId[chatId]
            if (remembered != null && all.any { it.id == remembered }) {
                remembered
            } else {
                chatId
            }
        } else {
            chatId
        }
        _activeChatId.value = effectiveId
        val session = all.firstOrNull { it.id == effectiveId } ?: targetSession
        if (session != null) {
            val rootId = session.parentChatId?.ifBlank { null } ?: session.id
            lastActiveBranchByRootChatId[rootId] = session.id
            loadWorldbookForSession(session)
            checkAndAutoSendWelcome(session)
        }
    }

    fun switchBranch(branchChatId: String) {
        val all = (chatsState.value as? UiState.Success)?.data.orEmpty()
        val session = all.firstOrNull { it.id == branchChatId }
        if (session != null) {
            val rootId = session.parentChatId?.ifBlank { null } ?: session.id
            lastActiveBranchByRootChatId[rootId] = session.id
        }
        _activeChatId.value = branchChatId
        if (session != null) {
            loadWorldbookForSession(session)
            checkAndAutoSendWelcome(session)
        }
    }

    private val worldbookParentByEntryId = mutableMapOf<String, String>()
    private var loadedWorldbookMemberKey: String? = null

    fun closeChat() {
        val closingId = _activeChatId.value
        stopGroupBanter()
        cancelActiveReply()
        _activeChatId.value = null
        _streamingState.value = StreamingState.Idle
        _activeChatWorldbook.value = emptyList()
        _activeChatWorldbookCharIds.value = emptyMap()
        loadedWorldbookMemberKey = null
        _replySuggestions.value = emptyList()
        _isLoadingSuggestions.value = false
        _optimisticVariantSelections.value = emptyMap()
        if (!closingId.isNullOrBlank()) {
            _optimisticDeletedIdsByChat.update { it - closingId }
        }
        variantSaveJobs.values.forEach { it.cancel() }
        variantSaveJobs.clear()
        worldbookParentByEntryId.clear()
    }

    fun clearSuggestions() {
        _replySuggestions.value = emptyList()
    }

    fun generateReplySuggestions(session: ChatSession) {
        if (_isLoadingSuggestions.value) return
        val allChars = allAccessibleCharacters()
        val members = session.memberIds.mapNotNull { id -> allChars.firstOrNull { it.id == id } }
        if (members.isEmpty()) return
        val personas = (personasState.value as? UiState.Success)?.data.orEmpty()
        val activePersona = personas.firstOrNull { it.id == session.activePersonaId }
        val currentMessages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()

        viewModelScope.launch {
            _isLoadingSuggestions.value = true
            try {
                val activePinned = _optimisticPinnedMemoriesByChat.value[session.id] ?: session.pinnedMemories
                val list = aiService.generateReplySuggestions(
                    members = members,
                    persona = activePersona,
                    userFallbackName = resolveUserName(null),
                    recentMessages = currentMessages,
                    pinnedMemories = activePinned,
                )
                _replySuggestions.value = list
                if (list.isEmpty()) emitToast("Couldn't draft suggestions right now.")
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Reply suggestions timed out", e)
                reportError("Suggestions timed out. Try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Reply suggestions failed", e)
                reportError(e.localizedMessage ?: "Couldn't generate suggestions.")
            } finally {
                _isLoadingSuggestions.value = false
            }
        }
    }

    fun openOrCreateSoloChat(character: CharacterCard) {
        _recentlySavedCharactersById.update { it + (character.id to character) }
        val defaultPersona = (personasState.value as? UiState.Success)?.data
            ?.firstOrNull { it.defaultSelected }
        val existingChats = (chatsState.value as? UiState.Success)?.data.orEmpty()
        val existing = existingChats.firstOrNull {
            it.chatType == "SOLO" && it.memberIds.firstOrNull() == character.id && it.parentChatId.isNullOrBlank()
        }
        if (existing != null) {
            val sessionToOpen = if (existing.activePersonaId == null && existing.messageCount == 0L && defaultPersona != null) {
                viewModelScope.launch {
                    repository.updateChatSettings(
                        chatId = existing.id,
                        activePersonaId = defaultPersona.id,
                        updatePersona = true,
                    ).onFailure { err ->
                        reportError(err.localizedMessage ?: "Couldn't apply default persona.")
                    }
                }
                existing.copy(activePersonaId = defaultPersona.id)
            } else {
                existing
            }
            openChat(sessionToOpen.id)
            return
        }

        openingSoloChatIdsByBotId[character.id]?.let { inFlightChatId ->
            _activeChatId.value = inFlightChatId
            return
        }

        val chatId = repository.newChatId()
        openingSoloChatIdsByBotId[character.id] = chatId
        val newSession = ChatSession(
            id = chatId,
            title = character.name,
            chatType = "SOLO",
            memberIds = listOf(character.id),
            memberNames = listOf(character.name),
            memberStyles = listOf(com.example.data.PortraitStyle.fromKey(character.portraitStyle).key),
            activePersonaId = defaultPersona?.id,
            lastMessagePreview = character.intro.ifBlank { "Ready to begin the scene." }.take(300),
            lastSpeakerName = character.name,
        )
        _optimisticSessionsById.update { it + (chatId to newSession) }
        if (character.welcomeMessage.isNotBlank()) {
            _welcomeInFlightChatIds.update { it + chatId }
        }
        _activeChatId.value = chatId
        loadWorldbookForMembers(listOf(character))

        val createJob = viewModelScope.launch {
            try {
                val res = repository.createChatSession(
                    title = character.name,
                    chatType = "SOLO",
                    members = listOf(character),
                    activePersonaId = defaultPersona?.id,
                    explicitChatId = chatId,
                )
                if (res.isSuccess) {
                    checkAndAutoSendWelcome(newSession, explicitCharacter = character, knownEmpty = true)
                } else {
                    _welcomeInFlightChatIds.update { it - chatId }
                    _optimisticSessionsById.update { it - chatId }
                    if (_activeChatId.value == chatId) {
                        _activeChatId.value = null
                    }
                    reportError(res.exceptionOrNull()?.localizedMessage ?: "Failed to start chat.")
                }
            } finally {
                openingSoloChatIdsByBotId.remove(character.id, chatId)
                pendingChatCreateJobs.remove(chatId)
            }
        }
        pendingChatCreateJobs[chatId] = createJob
    }

    fun createGroupChat(title: String, members: List<CharacterCard>) {
        if (members.size < 2) {
            emitToast("Pick at least 2 bots for a group chat.")
            return
        }
        if (isCreatingGroupChat) return
        isCreatingGroupChat = true
        val safeMembers = members.take(com.example.data.MAX_GROUP_BOTS)
        _recentlySavedCharactersById.update { cur ->
            cur + safeMembers.associateBy { it.id }
        }
        val defaultPersona = (personasState.value as? UiState.Success)?.data
            ?.firstOrNull { it.defaultSelected }
        val safeTitle = title.trim().ifBlank { safeMembers.joinToString(" & ") { it.name }.take(60) }
        val chatId = repository.newChatId()
        val newSession = ChatSession(
            id = chatId,
            title = safeTitle,
            chatType = "GROUP",
            memberIds = safeMembers.map { it.id },
            memberNames = safeMembers.map { it.name },
            memberStyles = safeMembers.map { com.example.data.PortraitStyle.fromKey(it.portraitStyle).key },
            activePersonaId = defaultPersona?.id,
            lastMessagePreview = "Group chat with ${safeMembers.joinToString(", ") { it.name }}".take(300),
            lastSpeakerName = safeMembers.first().name,
        )
        _optimisticSessionsById.update { it + (chatId to newSession) }
        _showGroupBuilder.value = false
        _activeChatId.value = chatId
        _activeTab.value = LoreTab.CHATS
        loadWorldbookForMembers(safeMembers)

        val createJob = viewModelScope.launch {
            try {
                val res = repository.createChatSession(
                    title = safeTitle,
                    chatType = "GROUP",
                    members = safeMembers,
                    activePersonaId = defaultPersona?.id,
                    explicitChatId = chatId,
                )
                if (res.isSuccess) {
                    emitToast("Created group chat \"$safeTitle\"!")
                } else {
                    _optimisticSessionsById.update { it - chatId }
                    if (_activeChatId.value == chatId) {
                        _activeChatId.value = null
                    }
                    reportError(res.exceptionOrNull()?.localizedMessage ?: "Failed to create group chat.")
                }
            } finally {
                isCreatingGroupChat = false
                pendingChatCreateJobs.remove(chatId)
            }
        }
        pendingChatCreateJobs[chatId] = createJob
    }

    private fun worldbookMembersKey(members: List<CharacterCard>): String =
        members.map { it.id }.sorted().joinToString(",")

    private fun loadWorldbookForSession(session: ChatSession, forceRefresh: Boolean = false) {
        val all = allAccessibleCharacters()
        val members = session.memberIds.mapNotNull { id -> all.firstOrNull { it.id == id } }
        loadWorldbookForMembers(members, forceRefresh = forceRefresh)
    }

    private fun loadWorldbookForMembers(members: List<CharacterCard>, forceRefresh: Boolean = false) {
        val targetKey = worldbookMembersKey(members)
        viewModelScope.launch {
            try {
                val loadedPairs = withTimeout(15_000L) {
                    coroutineScope {
                        members.map { member ->
                            async {
                                member.id to repository.loadWorldbookForChat(
                                    characterId = member.id,
                                    ownerId = member.ownerId,
                                    forceRefresh = forceRefresh,
                                )
                            }
                        }.awaitAll()
                    }
                }
                val combined = mutableListOf<WorldbookEntry>()
                val parentMap = mutableMapOf<String, String>()
                loadedPairs.forEach { (charId, entries) ->
                    entries.forEach { parentMap[it.id] = charId }
                    combined += entries
                }
                worldbookParentByEntryId.clear()
                worldbookParentByEntryId.putAll(parentMap)
                loadedWorldbookMemberKey = targetKey
                _activeChatWorldbookCharIds.value = parentMap.toMap()
                _activeChatWorldbook.value = combined
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Worldbook load timed out", e)
                reportError("Timed out loading worldbook entries.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Worldbook load failed", e)
                reportError(e.localizedMessage ?: "Couldn't load worldbook entries.")
            }
        }
    }

    fun refreshActiveChatWorldbook(session: ChatSession) {
        loadWorldbookForSession(session, forceRefresh = true)
    }

    fun updateChatModel(chatId: String, model: ChatModelOption) {
        viewModelScope.launch {
            repository.updateChatSettings(chatId = chatId, selectedModel = model)
                .onFailure { reportError(it.localizedMessage ?: "Couldn't update model.") }
        }
    }

    fun updateChatStyle(chatId: String, style: ChatStyleOption) {
        viewModelScope.launch {
            repository.updateChatSettings(chatId = chatId, chatStyle = style)
                .onFailure { reportError(it.localizedMessage ?: "Couldn't update chat style.") }
        }
    }

    fun updateChatType(chatId: String, chatType: String) {
        viewModelScope.launch {
            repository.updateChatSettings(chatId = chatId, chatType = chatType)
                .onSuccess { emitToast("Chat type updated to ${ChatTypeOption.fromKey(chatType).label}!") }
                .onFailure { reportError(it.localizedMessage ?: "Couldn't update chat type.") }
        }
    }

    fun updateChatPersona(chatId: String, personaId: String?) {
        val personaName = (personasState.value as? UiState.Success)?.data
            ?.firstOrNull { it.id == personaId }?.name?.autoCapitalizeName()
        viewModelScope.launch {
            repository.updateChatSettings(chatId = chatId, activePersonaId = personaId, updatePersona = true)
                .onSuccess {
                    emitToast(if (personaName != null) "Roleplaying as $personaName" else "Switched to Default Profile")
                }
                .onFailure { err ->
                    reportError(err.localizedMessage ?: "Couldn't switch persona.")
                }
        }
    }

    fun updateChatAdvancedSettings(
        chatId: String,
        temperature: Double,
        memoryDepth: Long,
        customInstructions: String,
    ) {
        viewModelScope.launch {
            repository.updateChatSettings(
                chatId = chatId,
                temperature = temperature,
                memoryDepth = memoryDepth,
                customInstructions = customInstructions,
            )
                .onSuccess { emitToast("Chat settings saved.") }
                .onFailure { err -> reportError(err.localizedMessage ?: "Couldn't save chat settings.") }
        }
    }

    fun toggleWorldbookForChat(session: ChatSession, entryId: String, enabled: Boolean) {
        if (entryId.isBlank()) return
        clearSnoozeForEntry(session.id, entryId)
        val currentDisabled = _optimisticDisabledWorldbookByChat.value[session.id] ?: session.disabledWorldbookEntryIds
        val nextDisabled = if (enabled) {
            currentDisabled.filterNot { it == entryId }
        } else {
            (currentDisabled + entryId).distinct().take(100)
        }
        _optimisticDisabledWorldbookByChat.update { it + (session.id to nextDisabled) }
        if (!enabled) {
            removeEntryFromActiveSticky(session, entryId)
        }
        viewModelScope.launch {
            repository.updateChatDisabledWorldbookEntries(session.id, nextDisabled)
                .onSuccess {
                    emitToast(if (enabled) "Entry enabled for this chat." else "Entry disabled for this chat.")
                }
                .onFailure { err ->
                    _optimisticDisabledWorldbookByChat.update { it + (session.id to currentDisabled) }
                    reportError(err.localizedMessage ?: "Couldn't update chat worldbook.")
                }
        }
    }

    fun snoozeWorldbookUntilNextKeyword(session: ChatSession, entryId: String) {
        if (entryId.isBlank()) return
        val currentMsgCount = (activeMessagesState.value as? UiState.Success)?.data?.size ?: 0
        val nextMap = snoozedWorldbookUntilMsgCount[session.id].orEmpty().toMutableMap()
        nextMap[entryId] = currentMsgCount
        snoozedWorldbookUntilMsgCount[session.id] = nextMap
        _snoozedWorldbookEntryIdsByChat.update { it + (session.id to nextMap.keys.toSet()) }
        removeEntryFromActiveSticky(session, entryId)
        emitToast("Disabled until its next keyword is mentioned.")
    }

    private fun clearSnoozeForEntry(chatId: String, entryId: String) {
        val current = snoozedWorldbookUntilMsgCount[chatId] ?: return
        if (entryId !in current) return
        val next = current - entryId
        if (next.isEmpty()) {
            snoozedWorldbookUntilMsgCount.remove(chatId)
            _snoozedWorldbookEntryIdsByChat.update { it - chatId }
        } else {
            snoozedWorldbookUntilMsgCount[chatId] = next
            _snoozedWorldbookEntryIdsByChat.update { it + (chatId to next.keys.toSet()) }
        }
    }

    private fun applyClearedSnoozes(chatId: String, cleared: Set<String>) {
        if (cleared.isEmpty()) return
        val current = snoozedWorldbookUntilMsgCount[chatId] ?: return
        val next = current - cleared
        if (next.isEmpty()) {
            snoozedWorldbookUntilMsgCount.remove(chatId)
            _snoozedWorldbookEntryIdsByChat.update { it - chatId }
        } else {
            snoozedWorldbookUntilMsgCount[chatId] = next
            _snoozedWorldbookEntryIdsByChat.update { it + (chatId to next.keys.toSet()) }
        }
    }

    private fun removeEntryFromActiveSticky(session: ChatSession, entryId: String) {
        stickyTurnsByChat[session.id]?.let { sticky ->
            if (entryId in sticky) {
                val updated = sticky - entryId
                stickyTurnsByChat[session.id] = updated
                _activeStickyWorldbookEntryIdsByChat.update {
                    it + (session.id to updated.filterValues { v -> v > 0 }.keys.toSet())
                }
            }
        }
        val currentPersistent = _optimisticPersistentWorldbookByChat.value[session.id]
            ?: session.activePersistentWorldbookEntryIds
        if (entryId in currentPersistent) {
            val nextPersistent = currentPersistent.filterNot { it == entryId }
            _optimisticPersistentWorldbookByChat.update { it + (session.id to nextPersistent) }
            viewModelScope.launch {
                repository.updateChatActivePersistentWorldbookEntries(session.id, nextPersistent)
                    .onFailure { err ->
                        reportError(err.localizedMessage ?: "Couldn't update active worldbook state.")
                    }
            }
        }
    }

    private fun buildActiveStickyTurnsForChat(
        session: ChatSession,
        disabledForChat: Set<String>,
    ): Map<String, Int> {
        val merged = stickyTurnsByChat[session.id].orEmpty().toMutableMap()
        val persistedIds = _optimisticPersistentWorldbookByChat.value[session.id]
            ?: session.activePersistentWorldbookEntryIds
        persistedIds.forEach { entryId ->
            if (entryId !in disabledForChat) {
                merged[entryId] = STICKY_UNTIL_MANUAL
            }
        }
        return merged.filterKeys { it !in disabledForChat }
    }

    private fun persistStickyTurnsForChat(
        session: ChatSession,
        updatedSticky: Map<String, Int>,
    ) {
        stickyTurnsByChat[session.id] = updatedSticky
        _activeStickyWorldbookEntryIdsByChat.update {
            it + (session.id to updatedSticky.filterValues { v -> v > 0 }.keys.toSet())
        }
        val nextPersistent = updatedSticky
            .filterValues { it == STICKY_UNTIL_MANUAL }
            .keys
            .sorted()
            .take(MAX_WORLDBOOK_ENTRIES)
        val currentPersistent = (_optimisticPersistentWorldbookByChat.value[session.id]
            ?: session.activePersistentWorldbookEntryIds)
            .distinct()
            .sorted()
        if (nextPersistent != currentPersistent) {
            _optimisticPersistentWorldbookByChat.update { it + (session.id to nextPersistent) }
            viewModelScope.launch {
                repository.updateChatActivePersistentWorldbookEntries(session.id, nextPersistent)
                    .onFailure { err ->
                        reportError(err.localizedMessage ?: "Couldn't save active worldbook state.")
                    }
            }
        }
    }

    fun startFreshConversation(session: ChatSession) {
        viewModelScope.launch {
            cancelActiveReply(session.id)
            _failedReplyByChat.update { it - session.id }
            _optimisticDeletedIdsByChat.update { it - session.id }
            _optimisticPinnedMemoriesByChat.value = _optimisticPinnedMemoriesByChat.value - session.id
            _optimisticPersistentWorldbookByChat.value = _optimisticPersistentWorldbookByChat.value + (session.id to emptyList())
            stickyTurnsByChat.remove(session.id)
            snoozedWorldbookUntilMsgCount.remove(session.id)
            _snoozedWorldbookEntryIdsByChat.update { it - session.id }
            _activeStickyWorldbookEntryIdsByChat.update { it - session.id }
            repository.startFreshConversation(session)
                .onSuccess {
                    emitToast("Fresh conversation started. Past chat saved to Version History.")
                    checkAndAutoSendWelcome(session, knownEmpty = true)
                }
                .onFailure {
                    reportError(it.localizedMessage ?: "Failed to start fresh conversation.")
                }
        }
    }

    fun revertToPastChat(activeSession: ChatSession, pastChat: ChatSession) {
        viewModelScope.launch {
            cancelActiveReply(activeSession.id)
            _failedReplyByChat.update { it - activeSession.id }
            _optimisticDeletedIdsByChat.update { it - activeSession.id }
            _optimisticPinnedMemoriesByChat.value = _optimisticPinnedMemoriesByChat.value - activeSession.id
            stickyTurnsByChat.remove(activeSession.id)
            snoozedWorldbookUntilMsgCount.remove(activeSession.id)
            _snoozedWorldbookEntryIdsByChat.update { it - activeSession.id }
            _activeStickyWorldbookEntryIdsByChat.update { it - activeSession.id }
            repository.revertToPastChat(activeSession.id, pastChat.id)
                .onSuccess {
                    _optimisticPinnedMemoriesByChat.value = _optimisticPinnedMemoriesByChat.value + (activeSession.id to pastChat.pinnedMemories)
                    _optimisticPersistentWorldbookByChat.value = _optimisticPersistentWorldbookByChat.value + (activeSession.id to pastChat.activePersistentWorldbookEntryIds)
                    emitToast("Reverted to past conversation!")
                }
                .onFailure {
                    reportError(it.localizedMessage ?: "Failed to revert conversation.")
                }
        }
    }

    fun clearChat(chatId: String) {
        viewModelScope.launch {
            cancelActiveReply(chatId)
            _failedReplyByChat.update { it - chatId }
            _optimisticDeletedIdsByChat.update { it - chatId }
            stickyTurnsByChat.remove(chatId)
            snoozedWorldbookUntilMsgCount.remove(chatId)
            _snoozedWorldbookEntryIdsByChat.update { it - chatId }
            _activeStickyWorldbookEntryIdsByChat.update { it - chatId }
            _optimisticPersistentWorldbookByChat.value = _optimisticPersistentWorldbookByChat.value + (chatId to emptyList())
            repository.clearChatMessages(chatId)
                .onSuccess {
                    emitToast("Conversation cleared & restarted.")
                    val session = (chatsState.value as? UiState.Success)?.data?.firstOrNull { it.id == chatId }
                    if (session != null) {
                        checkAndAutoSendWelcome(session, knownEmpty = true)
                    }
                }
                .onFailure { reportError(it.localizedMessage ?: "Failed to clear chat.") }
        }
    }

    fun deleteChat(chatId: String) {
        viewModelScope.launch {
            repository.deleteChat(chatId)
                .onSuccess { deletedIds ->
                    cleanupLocalChatState(deletedIds)
                    emitToast("Chat deleted.")
                }
                .onFailure { reportError(it.localizedMessage ?: "Failed to delete chat.") }
        }
    }

    fun saveDraft(chatId: String, text: String) {
        viewModelScope.launch {
            appearancePrefs.saveDraft(chatId, text)
        }
    }

    fun toggleChatPinned(session: ChatSession) {
        val next = !session.pinned
        viewModelScope.launch {
            repository.updateChatFlags(session.id, pinned = next)
                .onSuccess { emitToast(if (next) "Pinned to top." else "Unpinned chat.") }
                .onFailure { reportError(it.localizedMessage ?: "Couldn't update pin.") }
        }
    }

    fun toggleChatArchived(session: ChatSession) {
        val next = !session.archived
        viewModelScope.launch {
            repository.updateChatFlags(session.id, archived = next)
                .onSuccess { emitToast(if (next) "Moved to Archive." else "Restored from Archive.") }
                .onFailure { reportError(it.localizedMessage ?: "Couldn't update archive.") }
        }
    }

    fun duplicateChat(session: ChatSession) {
        viewModelScope.launch {
            repository.duplicateChat(session)
                .onSuccess { newId ->
                    emitToast("Created copy of ${session.title}!")
                    openChat(newId)
                }
                .onFailure { reportError(it.localizedMessage ?: "Failed to duplicate chat.") }
        }
    }

    fun updateGroupMembers(
        session: ChatSession,
        members: List<CharacterCard>,
        mutedMemberIds: List<String>,
        userMuted: Boolean? = null,
    ) {
        viewModelScope.launch {
            repository.updateGroupMembers(session.id, members, mutedMemberIds, userMuted)
                .onSuccess {
                    loadWorldbookForMembers(members)
                    emitToast("Group cast updated!")
                }
                .onFailure { reportError(it.localizedMessage ?: "Couldn't update cast.") }
        }
    }

    fun toggleUserMuted(session: ChatSession) {
        val next = !session.userMuted
        viewModelScope.launch {
            repository.updateUserMuted(session.id, next)
                .onSuccess {
                    emitToast(
                        if (next) "You're muted — bots will talk only to each other."
                        else "You rejoined the scene."
                    )
                }
                .onFailure { reportError(it.localizedMessage ?: "Couldn't update mute status.") }
        }
    }

    fun deleteMessage(chatId: String, messageId: String) {
        cancelActiveReply(chatId)
        _replySuggestions.value = emptyList()
        _failedReplyByChat.update { it - chatId }
        variantSaveJobs.remove(messageId)?.cancel()
        _optimisticVariantSelections.update { it - messageId }
        _optimisticDeletedIdsByChat.update { current ->
            current + (chatId to (current[chatId].orEmpty() + messageId))
        }
        viewModelScope.launch {
            repository.deleteMessage(chatId, messageId)
                .onFailure { err ->
                    _optimisticDeletedIdsByChat.update { current ->
                        val updated = current[chatId].orEmpty() - messageId
                        if (updated.isEmpty()) current - chatId else current + (chatId to updated)
                    }
                    reportError(err.localizedMessage ?: "Couldn't delete message.")
                }
        }
    }

    fun editMessage(session: ChatSession, message: ChatMessage, newContent: String) {
        val clean = newContent.trim()
        if (clean.isEmpty()) {
            emitToast("Message cannot be empty.")
            return
        }
        val currentMessages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()
        val isLatest = currentMessages.lastOrNull()?.id == message.id
        val currentVariants = if (message.variants.isNotEmpty()) message.variants.toMutableList() else mutableListOf(message.resolvedContent())
        val idx = (_optimisticVariantSelections.value[message.id] ?: message.activeVariantIdx)
            .coerceIn(0, currentVariants.lastIndex)
        currentVariants[idx] = clean
        viewModelScope.launch {
            repository.updateMessageContent(
                chatId = session.id,
                messageId = message.id,
                newContent = clean,
                variants = currentVariants,
                activeVariantIdx = idx,
                updateChatPreview = isLatest,
            ).onSuccess {
                emitToast("Message updated.")
            }.onFailure {
                reportError(it.localizedMessage ?: "Couldn't edit message.")
            }
        }
    }

    fun selectMessageVariant(session: ChatSession, message: ChatMessage, newIndex: Int) {
        if (message.variants.isEmpty()) return
        val clamped = newIndex.coerceIn(0, message.variants.lastIndex)
        val currentIdx = (_optimisticVariantSelections.value[message.id] ?: message.activeVariantIdx)
            .coerceIn(0, message.variants.lastIndex)
        if (clamped == currentIdx) return

        _optimisticVariantSelections.update { it + (message.id to clamped) }
        val currentMessages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()
        val isLatest = currentMessages.lastOrNull()?.id == message.id
        variantSaveJobs[message.id]?.cancel()
        variantSaveJobs[message.id] = viewModelScope.launch {
            repository.updateMessageContent(
                chatId = session.id,
                messageId = message.id,
                newContent = message.variants[clamped],
                variants = message.variants,
                activeVariantIdx = clamped,
                updateChatPreview = isLatest,
            ).onFailure { err ->
                _optimisticVariantSelections.update { it + (message.id to currentIdx) }
                reportError(err.localizedMessage ?: "Couldn't switch response.")
            }
        }
    }

    fun rewindFromMessage(session: ChatSession, messageId: String) {
        stopGroupBanter()
        cancelActiveReply(session.id)
        _replySuggestions.value = emptyList()
        _failedReplyByChat.update { it - session.id }
        val currentMessages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()
        val pivotIdx = currentMessages.indexOfFirst { it.id == messageId }
        val removedIds = if (pivotIdx >= 0 && pivotIdx < currentMessages.lastIndex) {
            currentMessages.subList(pivotIdx + 1, currentMessages.size).map { it.id }.toSet()
        } else {
            emptySet()
        }
        val remainingCount = if (pivotIdx >= 0) pivotIdx + 1 else currentMessages.size

        if (removedIds.isNotEmpty()) {
            removedIds.forEach { id -> variantSaveJobs.remove(id)?.cancel() }
            _optimisticVariantSelections.update { it - removedIds }
            _optimisticDeletedIdsByChat.update { current ->
                current + (session.id to (current[session.id].orEmpty() + removedIds))
            }
        }
        stickyTurnsByChat.remove(session.id)
        _activeStickyWorldbookEntryIdsByChat.update { it - session.id }
        snoozedWorldbookUntilMsgCount[session.id]?.let { snoozes ->
            val clamped = snoozes.filterValues { it <= remainingCount }
            if (clamped.isEmpty()) {
                snoozedWorldbookUntilMsgCount.remove(session.id)
                _snoozedWorldbookEntryIdsByChat.update { it - session.id }
            } else {
                snoozedWorldbookUntilMsgCount[session.id] = clamped
                _snoozedWorldbookEntryIdsByChat.update { it + (session.id to clamped.keys) }
            }
        }

        viewModelScope.launch {
            repository.rewindFromMessage(session.id, messageId)
                .onSuccess { count ->
                    emitToast(if (count > 0) "Rewound $count message${if (count == 1) "" else "s"}." else "Nothing to rewind.")
                }
                .onFailure { err ->
                    if (removedIds.isNotEmpty()) {
                        _optimisticDeletedIdsByChat.update { current ->
                            val restored = current[session.id].orEmpty() - removedIds
                            if (restored.isEmpty()) current - session.id else current + (session.id to restored)
                        }
                    }
                    reportError(err.localizedMessage ?: "Rewind failed.")
                }
        }
    }

    fun regenerateBotMessage(session: ChatSession, message: ChatMessage) {
        val currentStreaming = _streamingState.value as? StreamingState.Generating
        if (currentStreaming != null) {
            if (currentStreaming.chatId == session.id) {
                emitToast("Still replying — wait a moment.")
                return
            } else {
                cancelActiveReply()
            }
        }
        if (message.senderType != "BOT") return
        val allChars = allAccessibleCharacters()
        val members = session.memberIds.mapNotNull { id -> allChars.firstOrNull { it.id == id } }
        val speaker = members.firstOrNull { it.id == message.senderId } ?: members.firstOrNull() ?: return
        val personas = (personasState.value as? UiState.Success)?.data.orEmpty()
        val activePersona = personas.firstOrNull { it.id == session.activePersonaId }
        val currentMessages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()
        val msgIdx = currentMessages.indexOfFirst { it.id == message.id }
        val historyBefore = if (msgIdx >= 0) currentMessages.subList(0, msgIdx) else currentMessages.dropLast(1)
        val isLatest = msgIdx == currentMessages.lastIndex

        _failedReplyByChat.update { it - session.id }
        activeReplyJob = viewModelScope.launch {
            _streamingState.value = StreamingState.Generating(
                chatId = session.id,
                speakerName = speaker.name,
                speakerStyle = speaker.portraitStyle,
                partialText = "",
                triggeredLore = emptyList(),
                regeneratingMessageId = message.id,
            )
            val membersKey = worldbookMembersKey(members)
            val wbEntries = if (loadedWorldbookMemberKey != membersKey) {
                try {
                    val pairs = withTimeout(15_000L) {
                        coroutineScope {
                            members.map { m ->
                                async { m.id to repository.loadWorldbookForChat(m.id, m.ownerId) }
                            }.awaitAll()
                        }
                    }
                    val combined = mutableListOf<WorldbookEntry>()
                    val parentMap = mutableMapOf<String, String>()
                    pairs.forEach { (charId, entries) ->
                        entries.forEach { parentMap[it.id] = charId }
                        combined += entries
                    }
                    worldbookParentByEntryId.clear()
                    worldbookParentByEntryId.putAll(parentMap)
                    loadedWorldbookMemberKey = membersKey
                    _activeChatWorldbookCharIds.value = parentMap.toMap()
                    _activeChatWorldbook.value = combined
                    combined
                } catch (e: TimeoutCancellationException) {
                    Log.w(TAG, "Worldbook refresh timed out during regenerate", e)
                    emitToast("Timed out loading worldbook entries; continuing reply.")
                    _activeChatWorldbook.value
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Worldbook refresh failed during regenerate", e)
                    emitToast("Couldn't refresh worldbook entries; continuing reply.")
                    _activeChatWorldbook.value
                }
            } else {
                _activeChatWorldbook.value
            }
            val disabledForChat = (_optimisticDisabledWorldbookByChat.value[session.id] ?: session.disabledWorldbookEntryIds).toSet()
            val activeWbEntries = wbEntries.filterNot { it.id in disabledForChat }
            val lastUserInput = historyBefore.lastOrNull { it.senderType == "USER" }?.resolvedContent().orEmpty()
            val snoozedForChat = snoozedWorldbookUntilMsgCount[session.id].orEmpty()
            val activeSticky = buildActiveStickyTurnsForChat(session, disabledForChat)
            val loreMatch = withContext(Dispatchers.Default) {
                WorldbookEngine.match(
                    entries = activeWbEntries,
                    recentMessages = historyBefore,
                    latestInput = lastUserInput,
                    activeStickyTurns = activeSticky,
                    snoozedUntilMsgCount = snoozedForChat,
                    hasFreshLatestInput = false,
                )
            }
            applyClearedSnoozes(session.id, loreMatch.clearedSnoozeEntryIds)
            persistStickyTurnsForChat(session, loreMatch.updatedStickyTurns)
            val modelOption = ChatModelOption.fromKey(session.selectedModel)
            val styleOption = ChatStyleOption.fromKey(session.chatStyle)
            val relationshipsBlock = formatRelationshipsBlock(session, members)

            _streamingState.value = StreamingState.Generating(
                chatId = session.id,
                speakerName = speaker.name,
                speakerStyle = speaker.portraitStyle,
                partialText = "",
                triggeredLore = loreMatch.triggeredTitles,
                regeneratingMessageId = message.id,
            )

            try {
                val reply = aiService.streamRoleplayReply(
                    speaker = speaker,
                    allMembers = members,
                    isGroupChat = session.chatType == "GROUP",
                    persona = activePersona,
                    userFallbackName = resolveUserName(null),
                    modelOption = modelOption,
                    styleOption = styleOption,
                    temperature = (session.temperature + 0.12).coerceAtMost(1.3),
                    memoryDepth = session.memoryDepth.toInt(),
                    customInstructions = session.customInstructions,
                    worldbookBlock = loreMatch.contextBlock,
                    historyMessages = historyBefore,
                    sceneLocation = session.sceneLocation,
                    sceneTime = session.sceneTime,
                    sceneMood = session.sceneMood,
                    pinnedMemories = _optimisticPinnedMemoriesByChat.value[session.id] ?: session.pinnedMemories,
                    autoSummary = session.autoSummary,
                    relationshipsBlock = relationshipsBlock,
                    promptDirective = "Write a fresh, distinct alternate take for ${speaker.name}'s reply in this exact moment. Vary phrasing, emotion, or beat choice from earlier takes.",
                    userMuted = session.userMuted,
                    onDelta = { partial ->
                        _streamingState.value = StreamingState.Generating(
                            chatId = session.id,
                            speakerName = speaker.name,
                            speakerStyle = speaker.portraitStyle,
                            partialText = partial,
                            triggeredLore = loreMatch.triggeredTitles,
                            regeneratingMessageId = message.id,
                        )
                    },
                )
                if (reply.isNotBlank()) {
                    val existingVariants = if (message.variants.isNotEmpty()) message.variants else listOf(message.resolvedContent())
                    val updatedVariants = (existingVariants + reply).takeLast(5)
                    val newIdx = updatedVariants.lastIndex
                    variantSaveJobs[message.id]?.cancel()
                    _optimisticVariantSelections.update { it - message.id }
                    repository.updateMessageContent(
                        chatId = session.id,
                        messageId = message.id,
                        newContent = reply,
                        variants = updatedVariants,
                        activeVariantIdx = newIdx,
                        modelUsed = modelOption.label,
                        triggeredLore = loreMatch.triggeredTitles,
                        triggeredLoreDetails = loreMatch.triggeredDetails.map { it.encode() },
                        updateChatPreview = isLatest,
                    ).onFailure { err ->
                        reportError(err.localizedMessage ?: "Couldn't save regenerated reply.")
                    }
                } else {
                    _failedReplyByChat.update { it + (session.id to "The model returned an empty reply.") }
                    reportError("The model returned an empty reply.")
                }
                _streamingState.value = StreamingState.Idle
            } catch (e: TimeoutCancellationException) {
                _streamingState.value = StreamingState.Idle
                _failedReplyByChat.update { it + (session.id to "Reply timed out.") }
                reportError("Reply timed out. Please try again.")
            } catch (e: CancellationException) {
                _streamingState.value = StreamingState.Idle
                throw e
            } catch (e: Exception) {
                _streamingState.value = StreamingState.Idle
                val reason = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Couldn't regenerate reply."
                _failedReplyByChat.update { it + (session.id to reason) }
                reportError(reason)
            }
        }
    }

    fun continueBotMessage(session: ChatSession, speakerId: String? = null) {
        val currentStreaming = _streamingState.value as? StreamingState.Generating
        if (currentStreaming != null) {
            if (currentStreaming.chatId == session.id) {
                emitToast("Still replying — wait a moment.")
                return
            } else {
                cancelActiveReply()
            }
        }
        val currentMessages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()
        val targetSpeakerId = speakerId ?: currentMessages.lastOrNull { it.senderType == "BOT" }?.senderId
        sendMessageAndReply(
            session = session,
            userText = "",
            preferredSpeakerId = targetSpeakerId,
            promptDirective = "Continue seamlessly from the previous beat, adding the next vivid action, reaction, or line of dialogue without repeating what was just said.",
        )
    }

    fun retryFailedReply(session: ChatSession) {
        cancelActiveReply(session.id)
        _failedReplyByChat.update { it - session.id }
        sendMessageAndReply(
            session = session,
            userText = "",
            isRetry = true,
        )
    }

    fun sendMessageAndReply(
        session: ChatSession,
        userText: String,
        preferredSpeakerId: String? = null,
        promptDirective: String? = null,
        isOoc: Boolean = false,
        whisperTarget: CharacterCard? = null,
        isRetry: Boolean = false,
    ) {
        val currentStreaming = _streamingState.value as? StreamingState.Generating
        if (currentStreaming != null) {
            if (currentStreaming.chatId == session.id) {
                emitToast("Still replying — wait a moment.")
                return
            } else {
                cancelActiveReply()
            }
        }
        val clean = userText.trim()
        val allChars = allAccessibleCharacters()
        val members = session.memberIds.mapNotNull { id -> allChars.firstOrNull { it.id == id } }
        if (members.isEmpty()) {
            val stillLoading = communityState.value is UiState.Loading || myCharactersState.value is UiState.Loading
            if (stillLoading) {
                emitToast("Character details are still loading.")
            } else {
                reportError("This character is no longer available.")
            }
            return
        }
        val activeMembers = members.filterNot { it.id in session.mutedMemberIds }.ifEmpty { members }
        val personas = (personasState.value as? UiState.Success)?.data.orEmpty()
        val activePersona = personas.firstOrNull { it.id == session.activePersonaId }
        val deletedIds = _optimisticDeletedIdsByChat.value[session.id].orEmpty()
        val currentMessages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()
            .filterNot { it.id in deletedIds }

        _failedReplyByChat.update { it - session.id }
        activeReplyJob = viewModelScope.launch {
            var pendingMsgId: String? = null
            try {
                pendingChatCreateJobs[session.id]?.join()

                var workingMessages = currentMessages
                val pendingUserMsg: ChatMessage? = if (clean.isNotEmpty()) {
                    val userSenderName = resolveUserName(activePersona)
                    val userSenderStyle = activePersona?.portraitStyle ?: "INDIGO"
                    val allocatedId = repository.newMessageId(session.id)
                    pendingMsgId = allocatedId
                    ChatMessage(
                        id = allocatedId,
                        senderType = "USER",
                        senderId = activePersona?.id ?: userId,
                        senderName = userSenderName,
                        senderStyle = userSenderStyle,
                        content = clean,
                        isOoc = isOoc,
                        whisperTargetId = whisperTarget?.id,
                        whisperTargetName = whisperTarget?.name,
                    ).also { msg ->
                        addOptimisticPendingMessage(session.id, msg)
                        workingMessages = workingMessages + msg
                    }
                } else {
                    null
                }

                val parsedRelationships = session.relationships.mapNotNull { BotRelationship.decode(it) }
                val lastBotId = workingMessages.lastOrNull { it.senderType == "BOT" }?.senderId
                val speaker = when {
                    whisperTarget != null -> whisperTarget
                    !preferredSpeakerId.isNullOrBlank() -> members.firstOrNull { it.id == preferredSpeakerId } ?: activeMembers.first()
                    activeMembers.size == 1 -> activeMembers.first()
                    session.directorMode == "SMART" -> aiService.pickNextGroupSpeaker(
                        members = activeMembers,
                        recentMessages = workingMessages,
                        relationships = parsedRelationships,
                        excludedLastSpeakerId = lastBotId,
                        persona = activePersona,
                        userFallbackName = resolveUserName(null),
                        userMuted = session.userMuted,
                    )
                    lastBotId != null -> {
                        val idx = activeMembers.indexOfFirst { it.id == lastBotId }
                        if (idx >= 0) activeMembers[(idx + 1) % activeMembers.size] else activeMembers.first()
                    }
                    else -> activeMembers.first()
                }

                // Show generating feedback right away before network calls so the UI never looks frozen
                if (!(clean.isEmpty() && currentMessages.isEmpty() && speaker.welcomeMessage.isNotBlank() && session.chatType == "SOLO")) {
                    _streamingState.value = StreamingState.Generating(
                        chatId = session.id,
                        speakerName = speaker.name,
                        speakerStyle = speaker.portraitStyle,
                        partialText = "",
                        triggeredLore = emptyList(),
                    )
                }

                if (pendingUserMsg != null) {
                    appearancePrefs.saveDraft(session.id, "")
                    val saveRes = repository.appendMessage(
                        chatId = session.id,
                        senderType = "USER",
                        senderId = pendingUserMsg.senderId,
                        senderName = pendingUserMsg.senderName,
                        senderStyle = pendingUserMsg.senderStyle,
                        content = clean,
                        modelUsed = "",
                        triggeredLore = emptyList(),
                        isOoc = isOoc,
                        whisperTargetId = whisperTarget?.id,
                        whisperTargetName = whisperTarget?.name,
                        explicitMessageId = pendingUserMsg.id,
                    )
                    if (saveRes.isFailure) {
                        val reason = saveRes.exceptionOrNull()?.localizedMessage?.takeIf { it.isNotBlank() } ?: "Failed to send message."
                        _streamingState.value = StreamingState.Idle
                        removeOptimisticPendingMessage(session.id, pendingUserMsg.id)
                        reportError(reason)
                        return@launch
                    }
                    removeOptimisticPendingMessage(session.id, pendingUserMsg.id)
                    pendingMsgId = null
                }

                // If scene is empty and user tapped fast-forward, use character's crafted welcomeMessage with {{user}}/{{char}} replaced!
                if (clean.isEmpty() && currentMessages.isEmpty() && speaker.welcomeMessage.isNotBlank() && session.chatType == "SOLO") {
                    val resolvedUserName = resolveUserName(activePersona)
                    val welcomeContent = aiService.substituteRoleplayPlaceholders(
                        text = speaker.welcomeMessage,
                        charName = speaker.name,
                        userName = resolvedUserName,
                    )
                    repository.appendMessage(
                        chatId = session.id,
                        senderType = "BOT",
                        senderId = speaker.id,
                        senderName = speaker.name,
                        senderStyle = speaker.portraitStyle,
                        content = welcomeContent,
                        modelUsed = "Intro",
                        triggeredLore = emptyList(),
                        markActive = true,
                    ).onFailure { err ->
                        reportError(err.localizedMessage ?: "Couldn't send intro.")
                    }
                    return@launch
                }

                val effectiveDirective = when {
                    !promptDirective.isNullOrBlank() -> promptDirective
                    isOoc -> "The user just provided an Out-Of-Character (OOC) story direction: \"$clean\". Follow it seamlessly in-character without mentioning OOC."
                    whisperTarget != null -> "The user whispered privately to ${whisperTarget.name}: \"$clean\". Reply quietly or subtly so other group members don't automatically know what was whispered."
                    else -> null
                }

                val latestInputForAi = if (isRetry && clean.isEmpty()) {
                    workingMessages.lastOrNull { it.senderType == "USER" }?.resolvedContent().orEmpty()
                } else {
                    clean
                }

                val generatedReply = runSingleBotTurn(
                    session = session,
                    speaker = speaker,
                    members = members,
                    activeMembers = activeMembers,
                    activePersona = activePersona,
                    historyForAi = workingMessages,
                    latestInput = latestInputForAi,
                    whisperContext = if (whisperTarget != null) clean else "",
                    whisperTarget = whisperTarget,
                    promptDirective = effectiveDirective,
                )
                if (!generatedReply.isNullOrBlank()) {
                    maybeAutoSummarize(
                        session,
                        workingMessages + ChatMessage(
                            senderType = "BOT",
                            senderId = speaker.id,
                            senderName = speaker.name,
                            content = generatedReply,
                        ),
                    )
                }
            } catch (e: TimeoutCancellationException) {
                _streamingState.value = StreamingState.Idle
                _failedReplyByChat.update { it + (session.id to "Reply timed out.") }
                reportError("Reply timed out. Tap Retry reply to try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "sendMessageAndReply failed", e)
                _streamingState.value = StreamingState.Idle
                val reason = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Failed to generate reply."
                _failedReplyByChat.update { it + (session.id to reason) }
                reportError(reason)
            } finally {
                pendingMsgId?.let { id -> removeOptimisticPendingMessage(session.id, id) }
                if (_streamingState.value.let { it is StreamingState.Generating && it.chatId == session.id }) {
                    _streamingState.value = StreamingState.Idle
                }
            }
        }
    }

    private suspend fun runSingleBotTurn(
        session: ChatSession,
        speaker: CharacterCard,
        members: List<CharacterCard>,
        activeMembers: List<CharacterCard>,
        activePersona: Persona?,
        historyForAi: List<ChatMessage>,
        latestInput: String,
        whisperContext: String = "",
        whisperTarget: CharacterCard? = null,
        promptDirective: String? = null,
    ): String? {
        val membersKey = worldbookMembersKey(members)
        val wbEntries = if (loadedWorldbookMemberKey != membersKey) {
            try {
                val pairs = withTimeout(15_000L) {
                    coroutineScope {
                        members.map { m ->
                            async { m.id to repository.loadWorldbookForChat(m.id, m.ownerId) }
                        }.awaitAll()
                    }
                }
                val combined = mutableListOf<WorldbookEntry>()
                val parentMap = mutableMapOf<String, String>()
                pairs.forEach { (charId, entries) ->
                    entries.forEach { parentMap[it.id] = charId }
                    combined += entries
                }
                worldbookParentByEntryId.clear()
                worldbookParentByEntryId.putAll(parentMap)
                loadedWorldbookMemberKey = membersKey
                _activeChatWorldbookCharIds.value = parentMap.toMap()
                _activeChatWorldbook.value = combined
                combined
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Worldbook refresh timed out during reply", e)
                emitToast("Timed out loading worldbook entries; continuing reply.")
                _activeChatWorldbook.value
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Worldbook refresh failed during reply", e)
                emitToast("Couldn't refresh worldbook entries; continuing reply.")
                _activeChatWorldbook.value
            }
        } else {
            _activeChatWorldbook.value
        }

        val disabledForChat = (_optimisticDisabledWorldbookByChat.value[session.id] ?: session.disabledWorldbookEntryIds).toSet()
        val activeWbEntries = wbEntries.filterNot { it.id in disabledForChat }
        val snoozedForChat = snoozedWorldbookUntilMsgCount[session.id].orEmpty()
        val activeSticky = buildActiveStickyTurnsForChat(session, disabledForChat)
        val loreMatch = withContext(Dispatchers.Default) {
            WorldbookEngine.match(
                entries = activeWbEntries,
                recentMessages = historyForAi,
                latestInput = latestInput,
                activeStickyTurns = activeSticky,
                snoozedUntilMsgCount = snoozedForChat,
                hasFreshLatestInput = latestInput.isNotBlank(),
            )
        }
        applyClearedSnoozes(session.id, loreMatch.clearedSnoozeEntryIds)
        persistStickyTurnsForChat(session, loreMatch.updatedStickyTurns)

        val modelOption = ChatModelOption.fromKey(session.selectedModel)
        val styleOption = ChatStyleOption.fromKey(session.chatStyle)
        val relationshipsBlock = formatRelationshipsBlock(session, members)

        _streamingState.value = StreamingState.Generating(
            chatId = session.id,
            speakerName = speaker.name,
            speakerStyle = speaker.portraitStyle,
            partialText = "",
            triggeredLore = loreMatch.triggeredTitles,
        )

        return try {
            val reply = aiService.streamRoleplayReply(
                speaker = speaker,
                allMembers = activeMembers,
                isGroupChat = session.chatType == "GROUP",
                persona = activePersona,
                userFallbackName = resolveUserName(null),
                modelOption = modelOption,
                styleOption = styleOption,
                temperature = session.temperature,
                memoryDepth = session.memoryDepth.toInt(),
                customInstructions = session.customInstructions,
                worldbookBlock = loreMatch.contextBlock,
                historyMessages = historyForAi,
                sceneLocation = session.sceneLocation,
                sceneTime = session.sceneTime,
                sceneMood = session.sceneMood,
                pinnedMemories = _optimisticPinnedMemoriesByChat.value[session.id] ?: session.pinnedMemories,
                autoSummary = session.autoSummary,
                relationshipsBlock = relationshipsBlock,
                whisperContext = whisperContext,
                promptDirective = promptDirective,
                userMuted = session.userMuted,
                onDelta = { partial ->
                    _streamingState.value = StreamingState.Generating(
                        chatId = session.id,
                        speakerName = speaker.name,
                        speakerStyle = speaker.portraitStyle,
                        partialText = partial,
                        triggeredLore = loreMatch.triggeredTitles,
                    )
                },
            )
            _streamingState.value = StreamingState.Idle
            if (reply.isNotBlank()) {
                _failedReplyByChat.update { it - session.id }
                val botMsgId = repository.newMessageId(session.id)
                val optimisticBotMsg = ChatMessage(
                    id = botMsgId,
                    senderType = "BOT",
                    senderId = speaker.id,
                    senderName = speaker.name,
                    senderStyle = speaker.portraitStyle,
                    content = reply,
                    modelUsed = modelOption.label,
                    triggeredLore = loreMatch.triggeredTitles,
                    triggeredLoreDetails = loreMatch.triggeredDetails.map { it.encode() },
                    whisperTargetId = whisperTarget?.id,
                    whisperTargetName = whisperTarget?.name,
                )
                addOptimisticPendingMessage(session.id, optimisticBotMsg)
                val saveBotRes = repository.appendMessage(
                    chatId = session.id,
                    senderType = "BOT",
                    senderId = speaker.id,
                    senderName = speaker.name,
                    senderStyle = speaker.portraitStyle,
                    content = reply,
                    modelUsed = modelOption.label,
                    triggeredLore = loreMatch.triggeredTitles,
                    triggeredLoreDetails = loreMatch.triggeredDetails.map { it.encode() },
                    whisperTargetId = whisperTarget?.id,
                    whisperTargetName = whisperTarget?.name,
                    explicitMessageId = botMsgId,
                )
                if (saveBotRes.isFailure) {
                    reportError(saveBotRes.exceptionOrNull()?.localizedMessage ?: "Generated reply, but couldn't sync to cloud.")
                }
                removeOptimisticPendingMessage(session.id, botMsgId)
                reply
            } else {
                _failedReplyByChat.update { it + (session.id to "Reply came back empty.") }
                reportError("The model returned an empty reply.")
                null
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Roleplay generation timed out", e)
            _streamingState.value = StreamingState.Idle
            _failedReplyByChat.update { it + (session.id to "Reply timed out.") }
            reportError("Reply timed out. Tap Retry reply to try again.")
            null
        } catch (e: CancellationException) {
            if (_streamingState.value.let { it is StreamingState.Generating && it.chatId == session.id }) {
                _streamingState.value = StreamingState.Idle
            }
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Roleplay generation failed", e)
            _streamingState.value = StreamingState.Idle
            val reason = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Failed to generate reply."
            _failedReplyByChat.update { it + (session.id to reason) }
            reportError(reason)
            null
        }
    }

    private fun formatRelationshipsBlock(session: ChatSession, members: List<CharacterCard>): String {
        val list = session.relationships.mapNotNull { BotRelationship.decode(it) }
        if (list.isEmpty()) return ""
        return list.joinToString("\n") { rel ->
            val a = members.firstOrNull { it.id == rel.botAId }?.name ?: rel.botAId
            val b = members.firstOrNull { it.id == rel.botBId }?.name ?: rel.botBId
            val extra = if (rel.note.isNotBlank()) " (${rel.note})" else ""
            "- $a <-> $b: ${rel.label}$extra"
        }
    }

    // --- ROLLING 8-TURN AUTO-SUMMARY & STORY MEMORY ---

    private fun maybeAutoSummarize(session: ChatSession, messages: List<ChatMessage>) {
        val count = messages.size.toLong()
        val needsInitialSummary = session.autoSummary.isBlank() && count >= 8L
        if (!needsInitialSummary && count - session.lastSummarizedCount < 6L) return
        if (_isSummarizing.value) return
        val personas = (personasState.value as? UiState.Success)?.data.orEmpty()
        val activePersona = personas.firstOrNull { it.id == session.activePersonaId }
        viewModelScope.launch {
            _isSummarizing.value = true
            try {
                val updated = aiService.summarizeStoryProgress(
                    existingSummary = session.autoSummary,
                    recentMessages = messages,
                    title = session.title,
                    persona = activePersona,
                    userFallbackName = resolveUserName(null),
                )
                if (updated.isNotBlank()) {
                    repository.updateStoryMemory(
                        chatId = session.id,
                        autoSummary = updated,
                        lastSummarizedCount = count,
                    ).onFailure { err ->
                        reportError(err.localizedMessage ?: "Couldn't save auto-summary.")
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.w(TAG, "Auto-summarize timed out", e)
                reportError("Auto-summary timed out.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Auto-summarize failed", e)
                reportError(e.localizedMessage ?: "Auto-summary failed.")
            } finally {
                _isSummarizing.value = false
            }
        }
    }

    fun summarizeNow(session: ChatSession) {
        if (_isSummarizing.value) return
        val messages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()
        if (messages.isEmpty()) {
            emitToast("Start the conversation before summarizing.")
            return
        }
        val personas = (personasState.value as? UiState.Success)?.data.orEmpty()
        val activePersona = personas.firstOrNull { it.id == session.activePersonaId }
        viewModelScope.launch {
            _isSummarizing.value = true
            try {
                val updated = aiService.summarizeStoryProgress(
                    existingSummary = session.autoSummary,
                    recentMessages = messages,
                    title = session.title,
                    persona = activePersona,
                    userFallbackName = resolveUserName(null),
                )
                if (updated.isNotBlank()) {
                    repository.updateStoryMemory(
                        chatId = session.id,
                        autoSummary = updated,
                        lastSummarizedCount = messages.size.toLong(),
                    )
                        .onSuccess { emitToast("Story summary updated!") }
                        .onFailure { err -> reportError(err.localizedMessage ?: "Couldn't save story summary.") }
                } else {
                    reportError("Couldn't generate story summary.")
                }
            } catch (e: TimeoutCancellationException) {
                reportError("Summary timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportError(e.localizedMessage ?: "Couldn't summarize story.")
            } finally {
                _isSummarizing.value = false
            }
        }
    }

    fun updateSceneCard(chatId: String, location: String, time: String, mood: String) {
        viewModelScope.launch {
            repository.updateSceneCard(chatId, location, time, mood)
                .onSuccess { emitToast("Scene card updated.") }
                .onFailure { reportError(it.localizedMessage ?: "Failed to update scene.") }
        }
    }

    fun updatePinnedMemories(chatId: String, memories: List<String>) {
        val normalized = memories
            .map { it.trim().take(com.example.data.MAX_PINNED_MEMORY_CHARS) }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(com.example.data.MAX_PINNED_MEMORIES)
        _optimisticPinnedMemoriesByChat.update { it + (chatId to normalized) }
        viewModelScope.launch {
            repository.updateStoryMemory(chatId = chatId, pinnedMemories = normalized)
                .onSuccess { emitToast("Pinned memories saved.") }
                .onFailure {
                    _optimisticPinnedMemoriesByChat.update { map -> map - chatId }
                    reportError(it.localizedMessage ?: "Failed to save memories.")
                }
        }
    }

    fun toggleMessagePinnedMemory(session: ChatSession, message: ChatMessage) {
        val personas = (personasState.value as? UiState.Success)?.data.orEmpty()
        val activePersona = personas.firstOrNull { it.id == session.activePersonaId }
        val resolved = message.resolvedContent()
        val body = if (message.senderType == "BOT" && resolved.contains("{{")) {
            formatPlaceholderText(resolved, message.senderName, activePersona)
        } else {
            resolved
        }
        val fact = com.example.data.formatMessageAsPinnedMemory(
            senderType = message.senderType,
            senderName = message.senderName,
            resolvedContent = body,
            isTwist = message.isTwist,
        )
        if (fact.isEmpty()) {
            emitToast("Nothing to pin from this message.")
            return
        }
        val current = (_optimisticPinnedMemoriesByChat.value[session.id] ?: session.pinnedMemories).toMutableList()
        val alreadyPinned = current.any { it == fact }
        if (alreadyPinned) {
            current.removeAll { it == fact }
        } else {
            if (current.size >= com.example.data.MAX_PINNED_MEMORIES) {
                emitToast("Story Memory is full (${com.example.data.MAX_PINNED_MEMORIES}/${com.example.data.MAX_PINNED_MEMORIES}). Unpin an item first.")
                return
            }
            current.add(fact)
        }
        val next = current.toList()
        _optimisticPinnedMemoriesByChat.update { it + (session.id to next) }
        viewModelScope.launch {
            repository.updateStoryMemory(chatId = session.id, pinnedMemories = next)
                .onSuccess {
                    emitToast(if (alreadyPinned) "Removed from Story Memory." else "Pinned to Story Memory!")
                }
                .onFailure {
                    _optimisticPinnedMemoriesByChat.update { map -> map - session.id }
                    reportError(it.localizedMessage ?: "Failed to update Story Memory.")
                }
        }
    }

    fun updateAutoSummaryText(chatId: String, summary: String) {
        viewModelScope.launch {
            repository.updateStoryMemory(chatId = chatId, autoSummary = summary)
                .onSuccess { emitToast("Summary updated.") }
                .onFailure { reportError(it.localizedMessage ?: "Failed to update summary.") }
        }
    }

    fun updateGroupDynamics(chatId: String, directorMode: String, relationships: List<BotRelationship>) {
        viewModelScope.launch {
            repository.updateGroupDynamics(
                chatId = chatId,
                directorMode = directorMode,
                relationships = relationships.map { it.encode() },
            ).onSuccess { emitToast("Group dynamics saved.") }
                .onFailure { reportError(it.localizedMessage ?: "Failed to save dynamics.") }
        }
    }

    fun injectPlotTwist(session: ChatSession, twistText: String, triggerReaction: Boolean) {
        val clean = twistText.trim()
        if (clean.isEmpty()) return
        val currentMessages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            val res = repository.appendMessage(
                chatId = session.id,
                senderType = "SYSTEM",
                senderId = "narrator",
                senderName = "Plot Twist",
                senderStyle = "GOLD",
                content = clean,
                modelUsed = "Twist",
                triggeredLore = emptyList(),
                isTwist = true,
            )
            if (res.isFailure) {
                reportError(res.exceptionOrNull()?.localizedMessage ?: "Failed to add plot twist.")
                return@launch
            }
            if (triggerReaction) {
                val allChars = allAccessibleCharacters()
                val members = session.memberIds.mapNotNull { id -> allChars.firstOrNull { it.id == id } }
                val activeMembers = members.filterNot { it.id in session.mutedMemberIds }.ifEmpty { members }
                if (activeMembers.isNotEmpty()) {
                    val personas = (personasState.value as? UiState.Success)?.data.orEmpty()
                    val activePersona = personas.firstOrNull { it.id == session.activePersonaId }
                    val twistMsg = ChatMessage(
                        id = res.getOrNull().orEmpty(),
                        senderType = "SYSTEM",
                        senderId = "narrator",
                        senderName = "Plot Twist",
                        content = clean,
                        isTwist = true,
                    )
                    val updatedMsgs = currentMessages + twistMsg
                    val parsedRels = session.relationships.mapNotNull { BotRelationship.decode(it) }
                    val lastBotId = updatedMsgs.lastOrNull { it.senderType == "BOT" }?.senderId
                    val speaker = if (activeMembers.size > 1 && session.directorMode == "SMART") {
                        aiService.pickNextGroupSpeaker(
                            members = activeMembers,
                            recentMessages = updatedMsgs,
                            relationships = parsedRels,
                            excludedLastSpeakerId = lastBotId,
                            persona = activePersona,
                            userFallbackName = resolveUserName(null),
                            userMuted = session.userMuted,
                        )
                    } else {
                        activeMembers.first()
                    }
                    runSingleBotTurn(
                        session = session,
                        speaker = speaker,
                        members = members,
                        activeMembers = activeMembers,
                        activePersona = activePersona,
                        historyForAi = updatedMsgs,
                        latestInput = clean,
                        promptDirective = "React dramatically and authentically as ${speaker.name} to the sudden plot twist: \"$clean\".",
                    )
                }
            }
        }
    }

    fun startGroupBanter(session: ChatSession, turns: Int = 3) {
        if (session.chatType != "GROUP" || _isBantering.value || _streamingState.value is StreamingState.Generating) return
        val allChars = allAccessibleCharacters()
        val members = session.memberIds.mapNotNull { id -> allChars.firstOrNull { it.id == id } }
        val activeMembers = members.filterNot { it.id in session.mutedMemberIds }
        if (activeMembers.size < 2) {
            emitToast("Need at least 2 unmuted bots to banter.")
            return
        }
        val personas = (personasState.value as? UiState.Success)?.data.orEmpty()
        val activePersona = personas.firstOrNull { it.id == session.activePersonaId }
        val initialMessages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()

        banterJob?.cancel()
        banterJob = viewModelScope.launch {
            _isBantering.value = true
            var workingMessages = initialMessages
            val parsedRels = session.relationships.mapNotNull { BotRelationship.decode(it) }
            try {
                repeat(turns.coerceIn(1, 5)) {
                    ensureActive()
                    if (!_isBantering.value) return@repeat
                    val lastBotId = workingMessages.lastOrNull { it.senderType == "BOT" }?.senderId
                    val speaker = if (session.directorMode == "SMART") {
                        aiService.pickNextGroupSpeaker(
                            members = activeMembers,
                            recentMessages = workingMessages,
                            relationships = parsedRels,
                            excludedLastSpeakerId = lastBotId,
                            persona = activePersona,
                            userFallbackName = resolveUserName(null),
                            userMuted = session.userMuted,
                        )
                    } else {
                        val idx = activeMembers.indexOfFirst { it.id == lastBotId }
                        if (idx >= 0) activeMembers[(idx + 1) % activeMembers.size] else activeMembers.first()
                    }
                    val reply = runSingleBotTurn(
                        session = session,
                        speaker = speaker,
                        members = members,
                        activeMembers = activeMembers,
                        activePersona = activePersona,
                        historyForAi = workingMessages,
                        latestInput = workingMessages.lastOrNull()?.resolvedContent().orEmpty(),
                        promptDirective = "Continue the lively conversation naturally among the group, reacting directly to what the others just said or did.",
                    )
                    if (reply.isNullOrBlank()) return@repeat
                    workingMessages = (activeMessagesState.value as? UiState.Success)?.data ?: (
                        workingMessages + ChatMessage(
                            senderType = "BOT",
                            senderId = speaker.id,
                            senderName = speaker.name,
                            content = reply,
                        )
                    )
                }
                maybeAutoSummarize(session, workingMessages)
            } finally {
                _isBantering.value = false
            }
        }
    }

    fun stopGroupBanter() {
        _isBantering.value = false
        banterJob?.cancel()
        banterJob = null
    }

    // --- FOLDERS, BRANCHING & EXPORT ---

    fun saveFolder(id: String?, name: String, colorHex: String) {
        viewModelScope.launch {
            repository.saveFolder(id, name, colorHex)
                .onSuccess { emitToast("Saved folder \"$name\"") }
                .onFailure { reportError(it.localizedMessage ?: "Couldn't save folder.") }
        }
    }

    fun deleteFolder(folderId: String) {
        viewModelScope.launch {
            repository.deleteFolder(folderId)
                .onSuccess { emitToast("Folder removed.") }
                .onFailure { reportError(it.localizedMessage ?: "Couldn't delete folder.") }
        }
    }

    fun assignChatFolder(chatId: String, folderId: String?) {
        viewModelScope.launch {
            repository.assignChatFolder(chatId, folderId)
                .onSuccess { emitToast(if (folderId == null) "Removed from folder." else "Moved to folder.") }
                .onFailure { reportError(it.localizedMessage ?: "Couldn't move chat.") }
        }
    }

    fun forkChatFromMessage(session: ChatSession, messageId: String, branchLabel: String) {
        viewModelScope.launch {
            repository.forkChatFromMessage(session, messageId, branchLabel)
                .onSuccess { newId ->
                    emitToast("Forked new branch!")
                    val rootId = session.parentChatId?.ifBlank { null } ?: session.id
                    lastActiveBranchByRootChatId[rootId] = newId
                    switchBranch(newId)
                }
                .onFailure { reportError(it.localizedMessage ?: "Couldn't fork branch.") }
        }
    }

    fun extractLoreFromChat(session: ChatSession, targetBot: CharacterCard) {
        if (_isExtractingLore.value) return
        val messages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()
        if (messages.isEmpty()) {
            emitToast("Have a few messages before extracting lore.")
            return
        }
        viewModelScope.launch {
            _isExtractingLore.value = true
            try {
                val existingTitles = _activeChatWorldbook.value.map { it.title }
                val entries = aiService.extractWorldbookEntriesFromChat(
                    targetLabel = targetBot.name,
                    existingTitles = existingTitles,
                    recentMessages = messages,
                )
                if (entries.isEmpty()) {
                    emitToast("No new lore found to extract yet.")
                } else {
                    _pendingExtractedLore.value = ExtractedLoreProposal(
                        targetBotId = targetBot.id,
                        targetBotName = targetBot.name,
                        proposal = StudioDiffProposal(
                            summary = "Add ${entries.size} extracted lore entr${if (entries.size == 1) "y" else "ies"} to ${targetBot.name}",
                            worldbookEntries = entries,
                        ),
                    )
                }
            } catch (e: TimeoutCancellationException) {
                reportError("Lore extraction timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportError(e.localizedMessage ?: "Lore extraction failed.")
            } finally {
                _isExtractingLore.value = false
            }
        }
    }

    fun confirmExtractedLore(session: ChatSession) {
        val pending = _pendingExtractedLore.value ?: return
        viewModelScope.launch {
            repository.appendWorldbookEntriesToCharacter(
                characterId = pending.targetBotId,
                entries = pending.proposal.worldbookEntries,
            ).onSuccess { added ->
                _pendingExtractedLore.value = null
                refreshActiveChatWorldbook(session)
                emitToast("Added $added lore entr${if (added == 1) "y" else "ies"} to ${pending.targetBotName}!")
            }.onFailure { err ->
                reportError(err.localizedMessage ?: "Couldn't save extracted lore.")
            }
        }
    }

    fun declineExtractedLore() {
        _pendingExtractedLore.value = null
        emitToast("Declined extracted lore. Nothing was changed.")
    }

    fun buildStoryExport(
        session: ChatSession,
        messages: List<ChatMessage>,
        format: StoryExportFormat,
        includeOoc: Boolean,
        includeLore: Boolean,
    ): String {
        val filtered = messages.filter { includeOoc || !it.isOoc }
        return buildString {
            when (format) {
                StoryExportFormat.MARKDOWN -> {
                    appendLine("# ${session.title}")
                    if (session.sceneLocation.isNotBlank() || session.sceneTime.isNotBlank() || session.sceneMood.isNotBlank()) {
                        appendLine("> Scene: ${listOf(session.sceneLocation, session.sceneTime, session.sceneMood).filter { it.isNotBlank() }.joinToString(" · ")}")
                    }
                    if (session.autoSummary.isNotBlank()) {
                        appendLine("\n## Summary\n${session.autoSummary}")
                    }
                    appendLine("\n---\n")
                    filtered.forEach { msg ->
                        val header = when {
                            msg.isTwist -> "### [Plot Twist]"
                            msg.isOoc -> "### ${msg.senderName} (OOC)"
                            !msg.whisperTargetName.isNullOrBlank() -> "### ${msg.senderName} (Whisper -> ${msg.whisperTargetName})"
                            else -> "### ${msg.senderName}"
                        }
                        appendLine(header)
                        appendLine(msg.resolvedContent())
                        if (includeLore && msg.triggeredLore.isNotEmpty()) {
                            appendLine("_Lore: ${msg.triggeredLore.joinToString(", ")}_")
                        }
                        appendLine()
                    }
                }
                StoryExportFormat.STORY -> {
                    appendLine(session.title)
                    appendLine("=".repeat(session.title.length.coerceIn(4, 32)))
                    if (session.sceneLocation.isNotBlank() || session.sceneMood.isNotBlank()) {
                        appendLine("[${listOf(session.sceneLocation, session.sceneTime, session.sceneMood).filter { it.isNotBlank() }.joinToString(" · ")}]")
                    }
                    appendLine()
                    filtered.forEach { msg ->
                        val body = msg.resolvedContent()
                        when {
                            msg.isTwist -> appendLine("[TWIST] $body")
                            msg.isOoc -> appendLine("((OOC ${msg.senderName}: $body))")
                            else -> {
                                appendLine("${msg.senderName}:")
                                appendLine(body)
                            }
                        }
                        appendLine()
                    }
                }
                StoryExportFormat.PLAIN_TEXT -> {
                    appendLine(session.title)
                    appendLine()
                    filtered.forEach { msg ->
                        appendLine("[${msg.senderName}]: ${msg.resolvedContent()}")
                        if (includeLore && msg.triggeredLore.isNotEmpty()) {
                            appendLine("  Lore: ${msg.triggeredLore.joinToString(", ")}")
                        }
                        appendLine()
                    }
                }
            }
        }.trim()
    }

    fun updateBranchMetadata(chatId: String, newLabel: String) {
        viewModelScope.launch {
            repository.updateBranchMetadata(chatId, newLabel)
                .onSuccess { emitToast("Branch renamed.") }
                .onFailure { reportError(it.localizedMessage ?: "Couldn't rename branch.") }
        }
    }

    fun deleteChatBranch(chatId: String, currentActiveId: String) {
        viewModelScope.launch {
            repository.deleteChatBranch(chatId)
                .onSuccess {
                    emitToast("Branch deleted.")
                    lastActiveBranchByRootChatId.values.removeIf { it == chatId }
                    if (chatId == currentActiveId) {
                        val all = (chatsState.value as? UiState.Success)?.data.orEmpty()
                        val currentSession = all.firstOrNull { it.id == chatId }
                        val rootId = currentSession?.parentChatId?.ifBlank { null }
                            ?: all.firstOrNull { it.parentChatId.isNullOrBlank() }?.id
                        rootId?.let { switchBranch(it) }
                    }
                }
                .onFailure { reportError(it.localizedMessage ?: "Couldn't delete branch.") }
        }
    }
}
