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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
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

    val profileState: StateFlow<UiState<com.example.data.UserProfile?>> =
        repository.observeProfile().toUiState("Failed to load profile.")

    val communityState: StateFlow<UiState<List<CharacterCard>>> =
        repository.observeCommunityCharacters().toUiState("Failed to load community bots.")

    val myCharactersState: StateFlow<UiState<List<CharacterCard>>> =
        repository.observeMyCharacters().toUiState("Failed to load your bots.")

    val favoritesState: StateFlow<UiState<Set<String>>> =
        repository.observeFavoriteIds().toUiState("Failed to load favorites.")

    val personasState: StateFlow<UiState<List<Persona>>> =
        repository.observePersonas().toUiState("Failed to load personas.")

    private val _optimisticDisabledWorldbookByChat = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    private val _optimisticPersistentWorldbookByChat = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    private val _optimisticPinnedMemoriesByChat = MutableStateFlow<Map<String, List<String>>>(emptyMap())

    val chatsState: StateFlow<UiState<List<ChatSession>>> =
        combine(
            repository.observeChats(),
            _optimisticDisabledWorldbookByChat,
            _optimisticPersistentWorldbookByChat,
            _optimisticPinnedMemoriesByChat,
        ) { chats, disabledOverrides, persistentOverrides, pinnedOverrides ->
            chats.map { chat ->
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

    // Active chat messages & streaming state
    val activeMessagesState: StateFlow<UiState<List<ChatMessage>>> =
        combine(
            _activeChatId.flatMapLatest { chatId ->
                if (chatId.isNullOrBlank()) flowOf(emptyList())
                else repository.observeMessages(chatId)
            },
            _optimisticVariantSelections,
        ) { msgs, overrides ->
            msgs.map { msg ->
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

    private var studioJob: Job? = null
    private var studioAutoSaveJob: Job? = null
    private var banterJob: Job? = null
    private val variantSaveJobs = mutableMapOf<String, Job>()
    private val stickyTurnsByChat = mutableMapOf<String, Map<String, Int>>()
    private val pendingWorldbookCallbacks = mutableMapOf<String, (WorldbookDraft) -> Unit>()
    private val welcomeInFlightChatIds = mutableSetOf<String>()

    init {
        viewModelScope.launch {
            repository.ensureProfile(userDisplayName, userPhotoUrl)
            repository.cleanupLegacyStarterCharacters()
        }
        viewModelScope.launch {
            repository.observeStudioSessions().collect { saved ->
                _studioSessions.value = saved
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
        }
    }

    fun setAccentColor(hex: String) {
        viewModelScope.launch {
            appearancePrefs.updateAccentHex(hex)
            val currentDark = (profileState.value as? UiState.Success)?.data?.darkTheme ?: true
            repository.updateAppearance(currentDark, hex)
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
                emitToast("Profile updated!")
            }.onFailure { err ->
                emitToast(err.message ?: "Failed to update profile.")
            }
        }
    }

    fun emitToast(message: String) {
        _toast.tryEmit(message)
    }

    // --- CREATE / EDIT CHARACTER ---

    private fun syncActiveStudioSession() {
        val key = _activeStudioSessionKey.value
        val curDraft = _draft.value
        val curTurns = _studioTurns.value
        val existing = _studioSessions.value.firstOrNull { it.key == key }
        val keepCustom = existing?.customTitle == true && existing.title.isNotBlank()
        val title = if (keepCustom) {
            existing!!.title
        } else {
            curDraft.name.trim().ifBlank {
                curTurns.firstOrNull { it.isUser }?.text?.take(36) ?: "New conversation"
            }
        }
        val updated = StudioSession(
            key = key,
            botId = curDraft.id?.ifBlank { null } ?: existing?.botId,
            title = title,
            customTitle = keepCustom,
            draft = curDraft,
            turns = curTurns,
            updatedAtMs = System.currentTimeMillis(),
        )
        val others = _studioSessions.value.filterNot { it.key == key }
        _studioSessions.value = listOf(updated) + others.take(19)
        studioAutoSaveJob?.cancel()
        viewModelScope.launch {
            repository.saveStudioSession(updated)
        }
    }

    private fun scheduleStudioAutoSave() {
        studioAutoSaveJob?.cancel()
        if (!hasUnsavedStudioContent()) return
        studioAutoSaveJob = viewModelScope.launch {
            delay(800L)
            if (hasUnsavedStudioContent()) {
                syncActiveStudioSession()
            }
        }
    }

    private fun hasUnsavedStudioContent(): Boolean {
        val d = _draft.value
        val activeKey = _activeStudioSessionKey.value
        // Don't create phantom 0-message Recents entries just from opening an existing saved bot.
        if (!d.id.isNullOrBlank() && _studioTurns.value.isEmpty() && _studioSessions.value.none { it.key == activeKey }) {
            return false
        }
        return _studioTurns.value.isNotEmpty() ||
            d.name.isNotBlank() ||
            d.description.isNotBlank() ||
            d.intro.isNotBlank() ||
            d.worldbook.isNotEmpty()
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
                .thenBy { -it.updatedAtMs }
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
                    .thenBy { -it.updatedAtMs }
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
        _createTab.value = CreateModeTab.STUDIO
    }

    fun selectStudioSession(session: StudioSession) {
        if (session.key == _activeStudioSessionKey.value) return
        stopStudioGeneration(silent = true)
        if (hasUnsavedStudioContent()) {
            syncActiveStudioSession()
        }
        _activeStudioSessionKey.value = session.key
        _draft.value = session.draft
        _studioTurns.value = session.turns
        _pendingEditorProposal.value = null
        _createTab.value = CreateModeTab.STUDIO
    }

    fun deleteStudioSession(session: StudioSession) {
        val deletingActive = session.key == _activeStudioSessionKey.value
        if (deletingActive) {
            stopStudioGeneration(silent = true)
        }
        val remaining = _studioSessions.value.filterNot { it.key == session.key }
        _studioSessions.value = remaining
        if (deletingActive) {
            _pendingEditorProposal.value = null
            pendingWorldbookCallbacks.clear()
            if (remaining.isNotEmpty()) {
                val next = remaining.first()
                _activeStudioSessionKey.value = next.key
                _draft.value = next.draft
                _studioTurns.value = next.turns
            } else {
                _activeStudioSessionKey.value = UUID.randomUUID().toString()
                _draft.value = CharacterDraft()
                _studioTurns.value = emptyList()
                _quickDefinition.value = ""
            }
        }
        emitToast("Studio chat deleted.")
        viewModelScope.launch {
            repository.deleteStudioSession(session.key)
        }
    }

    fun renameStudioSession(session: StudioSession, newTitle: String) {
        val clean = newTitle.trim().take(120)
        if (clean.isEmpty()) {
            emitToast("Please enter a chat name.")
            return
        }
        _studioSessions.value = _studioSessions.value.map { s ->
            if (s.key == session.key) s.copy(title = clean, customTitle = true) else s
        }
        emitToast("Studio chat renamed.")
        viewModelScope.launch {
            repository.renameStudioSession(session.key, clean)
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
            _draft.value = existing.draft.copy(
                id = card.id,
                portraitData = existing.draft.portraitData ?: card.portraitData,
                avatarData = existing.draft.avatarData ?: card.avatarData,
            )
            _studioTurns.value = existing.turns
            _createTab.value = CreateModeTab.STUDIO
            return
        }
        _activeStudioSessionKey.value = "bot_${card.id}"
        _draft.value = CharacterDraft(
            id = card.id,
            name = card.name,
            gender = card.gender,
            intro = card.intro,
            description = card.description,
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
        viewModelScope.launch {
            val entries = repository.loadWorldbookForChat(card.id, card.ownerId)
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
    }

    fun startNewCharacter(mode: CreateModeTab) {
        _showCreateSheet.value = false
        val freshKey = UUID.randomUUID().toString()
        _activeStudioSessionKey.value = freshKey
        _draft.value = CharacterDraft()
        _quickDefinition.value = ""
        _studioTurns.value = emptyList()
        _pendingEditorProposal.value = null
        pendingWorldbookCallbacks.clear()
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
        _draft.value = CharacterDraft(
            id = card.id,
            name = card.name,
            gender = card.gender,
            intro = card.intro,
            description = card.description,
            exampleDialogue = card.exampleDialogue,
            welcomeMessage = card.welcomeMessage,
            tags = card.tags,
            visibility = VisibilityOption.fromKey(card.visibility),
            disallowGroupChat = card.disallowGroupChat,
            portraitStyle = card.portraitStyle,
            portraitData = card.portraitData,
            avatarData = card.avatarData,
        )
        _createTab.value = initialTab
        _showCreateScreen.value = true
        _studioTurns.value = existing?.turns.orEmpty()
        _pendingEditorProposal.value = null

        // Load existing worldbook entries for editing without spawning duplicate empty Studio sessions
        viewModelScope.launch {
            val entries = repository.loadWorldbookForChat(card.id, card.ownerId)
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
            if (existing != null) {
                syncActiveStudioSession()
            }
        }
    }

    fun closeCreateScreen() {
        studioAutoSaveJob?.cancel()
        if (hasUnsavedStudioContent()) {
            syncActiveStudioSession()
        }
        _showCreateScreen.value = false
    }

    fun openGroupBuilder() {
        _showCreateSheet.value = false
        _showGroupBuilder.value = true
    }

    fun closeGroupBuilder() {
        _showGroupBuilder.value = false
    }

    fun setCreateTab(tab: CreateModeTab) {
        _createTab.value = tab
    }

    fun updateDraft(transform: (CharacterDraft) -> CharacterDraft) {
        _draft.value = transform(_draft.value)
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
                emitToast("Generation timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Quick mode failed", e)
                emitToast(e.localizedMessage ?: "AI generation failed.")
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
                        intro = generated.take(2500),
                        beforeSnapshot = baseDraft,
                    )
                    "Description" -> StudioDiffProposal(
                        summary = "Update $fieldKey",
                        description = generated.take(6000),
                        beforeSnapshot = baseDraft,
                    )
                    "Example dialogue" -> StudioDiffProposal(
                        summary = "Update $fieldKey",
                        exampleDialogue = generated.take(3500),
                        beforeSnapshot = baseDraft,
                    )
                    "Welcome message" -> StudioDiffProposal(
                        summary = "Update $fieldKey",
                        welcomeMessage = generated.take(3000),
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
                emitToast("Studio timed out. Try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Ask Studio field failed", e)
                emitToast(e.localizedMessage ?: "Studio generation failed.")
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
                emitToast("Studio timed out. Try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Ask Studio worldbook failed", e)
                emitToast(e.localizedMessage ?: "Failed to generate lore entry.")
            } finally {
                _studioFieldLoading.value = null
            }
        }
    }

    fun sendStudioMessage(prompt: String) {
        if (_isStudioSending.value) return
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        val priorHistory = _studioTurns.value
        val userTurn = StudioTurn(UUID.randomUUID().toString(), isUser = true, text = clean)
        _studioTurns.value = priorHistory + userTurn
        syncActiveStudioSession()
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
            val activeMode = _studioMode.value
            try {
                val res = aiService.sendStudioMessage(
                    userPrompt = clean,
                    currentDraft = _draft.value,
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
                _studioTurns.value = _studioTurns.value + StudioTurn(
                    id = UUID.randomUUID().toString(),
                    isUser = false,
                    text = res.replyText,
                    proposal = res.proposal,
                    thinkingSteps = completedLabels,
                    analysisNotes = res.analysisNotes,
                    modeLabel = activeMode.label,
                )
                syncActiveStudioSession()
            } catch (e: TimeoutCancellationException) {
                emitToast("Studio timed out. Please try again.")
                _studioTurns.value = _studioTurns.value + StudioTurn(
                    id = UUID.randomUUID().toString(),
                    isUser = false,
                    text = "Studio timed out waiting for a response. Please try again or shorten your request.",
                )
                syncActiveStudioSession()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Studio chat failed", e)
                val rawMsg = e.localizedMessage.orEmpty()
                val friendly = when {
                    rawMsg.contains("unexpected", ignoreCase = true) || rawMsg.isBlank() ->
                        "Studio ran into a temporary hiccup. Try sending again or switch to Fast / Balanced mode."
                    rawMsg.contains("app check", ignoreCase = true) ->
                        "Studio couldn't verify app access ($rawMsg)."
                    else ->
                        "Studio hit an error: $rawMsg. Please try again."
                }
                _studioTurns.value = _studioTurns.value + StudioTurn(
                    id = UUID.randomUUID().toString(),
                    isUser = false,
                    text = friendly,
                )
                syncActiveStudioSession()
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
                intro = proposal.intro?.take(2500) ?: d.intro,
                description = proposal.description?.take(6000) ?: d.description,
                exampleDialogue = proposal.exampleDialogue?.take(3500) ?: d.exampleDialogue,
                welcomeMessage = proposal.welcomeMessage?.take(3000) ?: d.welcomeMessage,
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
        syncActiveStudioSession()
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
        syncActiveStudioSession()
        emitToast("Declined changes. Your bot was not modified.")
    }

    fun dismissPendingEditorProposal() {
        _pendingEditorProposal.value?.first?.let { pendingWorldbookCallbacks.remove(it) }
        _pendingEditorProposal.value = null
    }

    fun saveCharacterAndOptionallyChat(startChatAfter: Boolean) {
        val current = _draft.value
        if (current.name.isBlank()) {
            emitToast("Please enter a name for your bot.")
            return
        }
        if (current.description.isBlank()) {
            emitToast("Please enter a character description.")
            return
        }
        viewModelScope.launch {
            _isSavingCharacter.value = true
            val res = repository.saveCharacter(current, userDisplayName)
            _isSavingCharacter.value = false
            res.onSuccess { charId ->
                _draft.value = _draft.value.copy(id = charId)
                if (_studioTurns.value.isNotEmpty() || _studioSessions.value.any { it.key == _activeStudioSessionKey.value }) {
                    syncActiveStudioSession()
                }
                _showCreateScreen.value = false
                emitToast("Saved ${current.name}!")
                if (startChatAfter) {
                    val card = CharacterCard(
                        id = charId,
                        ownerId = userId,
                        creatorName = userDisplayName,
                        name = current.name,
                        gender = current.gender,
                        intro = current.intro,
                        description = current.description,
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
                    openOrCreateSoloChat(card)
                } else {
                    val openChatId = _activeChatId.value
                    val openSession = openChatId?.let { id ->
                        (chatsState.value as? UiState.Success)?.data?.firstOrNull { it.id == id }
                    }
                    if (openSession != null && charId in openSession.memberIds) {
                        loadWorldbookForSession(openSession)
                    }
                }
            }.onFailure { err ->
                emitToast(err.localizedMessage ?: "Failed to save character.")
            }
        }
    }

    fun deleteCharacter(characterId: String) {
        viewModelScope.launch {
            repository.deleteCharacter(characterId)
                .onSuccess { emitToast("Character deleted.") }
                .onFailure { emitToast(it.localizedMessage ?: "Delete failed.") }
        }
    }

    fun duplicateCharacter(card: CharacterCard) {
        viewModelScope.launch {
            repository.duplicateCharacter(card, userDisplayName)
                .onSuccess { emitToast("Duplicated ${card.name}!") }
                .onFailure { emitToast(it.localizedMessage ?: "Duplicate failed.") }
        }
    }

    // --- FAVORITES ---

    fun toggleFavorite(characterId: String) {
        val current = (favoritesState.value as? UiState.Success)?.data ?: emptySet()
        val makeFav = characterId !in current
        viewModelScope.launch {
            repository.setFavorite(characterId, makeFav)
                .onSuccess { emitToast(if (makeFav) "Added to Favorites" else "Removed from Favorites") }
                .onFailure { emitToast(it.localizedMessage ?: "Could not update favorite.") }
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
                .onFailure { emitToast(it.localizedMessage ?: "Failed to save persona.") }
        }
    }

    fun deletePersona(personaId: String) {
        viewModelScope.launch {
            repository.deletePersona(personaId)
                .onSuccess { emitToast("Persona deleted.") }
                .onFailure { emitToast(it.localizedMessage ?: "Failed to delete persona.") }
        }
    }

    // --- CHATS (SOLO & GROUP) ---

    fun allAccessibleCharacters(): List<CharacterCard> {
        val comm = (communityState.value as? UiState.Success)?.data.orEmpty()
        val mine = (myCharactersState.value as? UiState.Success)?.data.orEmpty()
        return (mine + comm).distinctBy { it.id }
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

    private fun checkAndAutoSendWelcome(session: ChatSession, explicitCharacter: CharacterCard? = null) {
        if (session.chatType != "SOLO") return
        val targetId = explicitCharacter?.id ?: session.memberIds.firstOrNull() ?: return
        val character = explicitCharacter ?: allAccessibleCharacters().firstOrNull { it.id == targetId } ?: return
        if (character.welcomeMessage.isBlank()) return
        if (!welcomeInFlightChatIds.add(session.id)) return
        viewModelScope.launch {
            try {
                val messages = repository.getMessagesOnce(session.id)
                if (messages.isEmpty()) {
                    val personas = (personasState.value as? UiState.Success)?.data.orEmpty()
                    val activePersona = personas.firstOrNull { it.id == session.activePersonaId }
                    val welcomeContent = aiService.substituteRoleplayPlaceholders(
                        text = character.welcomeMessage,
                        charName = character.name,
                        userName = resolveUserName(activePersona),
                    )
                    repository.appendMessage(
                        chatId = session.id,
                        senderType = "BOT",
                        senderId = character.id,
                        senderName = character.name,
                        senderStyle = character.portraitStyle,
                        content = welcomeContent,
                        modelUsed = "Intro",
                        triggeredLore = emptyList(),
                    )
                }
            } finally {
                welcomeInFlightChatIds.remove(session.id)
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

    fun closeChat() {
        stopGroupBanter()
        _activeChatId.value = null
        _streamingState.value = StreamingState.Idle
        _activeChatWorldbook.value = emptyList()
        _activeChatWorldbookCharIds.value = emptyMap()
        _replySuggestions.value = emptyList()
        _isLoadingSuggestions.value = false
        _optimisticVariantSelections.value = emptyMap()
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
                emitToast("Suggestions timed out. Try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Reply suggestions failed", e)
                emitToast("Couldn't generate suggestions.")
            } finally {
                _isLoadingSuggestions.value = false
            }
        }
    }

    fun openOrCreateSoloChat(character: CharacterCard) {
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
                    )
                }
                existing.copy(activePersonaId = defaultPersona.id)
            } else {
                existing
            }
            openChat(sessionToOpen.id)
            return
        }
        viewModelScope.launch {
            repository.createChatSession(
                title = character.name,
                chatType = "SOLO",
                members = listOf(character),
                activePersonaId = defaultPersona?.id,
            ).onSuccess { chatId ->
                _activeChatId.value = chatId
                val entries = repository.loadWorldbookForChat(character.id, character.ownerId)
                worldbookParentByEntryId.clear()
                entries.forEach { worldbookParentByEntryId[it.id] = character.id }
                _activeChatWorldbookCharIds.value = worldbookParentByEntryId.toMap()
                _activeChatWorldbook.value = entries
                val newSession = (chatsState.value as? UiState.Success)?.data?.firstOrNull { it.id == chatId }
                    ?: ChatSession(
                        id = chatId,
                        title = character.name,
                        chatType = "SOLO",
                        memberIds = listOf(character.id),
                        activePersonaId = defaultPersona?.id,
                    )
                checkAndAutoSendWelcome(newSession, explicitCharacter = character)
            }.onFailure {
                emitToast(it.localizedMessage ?: "Failed to start chat.")
            }
        }
    }

    fun createGroupChat(title: String, members: List<CharacterCard>) {
        if (members.size < 2) {
            emitToast("Pick at least 2 bots for a group chat.")
            return
        }
        val defaultPersona = (personasState.value as? UiState.Success)?.data
            ?.firstOrNull { it.defaultSelected }
        val safeTitle = title.trim().ifBlank { members.joinToString(" & ") { it.name }.take(60) }
        viewModelScope.launch {
            repository.createChatSession(
                title = safeTitle,
                chatType = "GROUP",
                members = members.take(com.example.data.MAX_GROUP_BOTS),
                activePersonaId = defaultPersona?.id,
            ).onSuccess { chatId ->
                _showGroupBuilder.value = false
                _activeChatId.value = chatId
                loadWorldbookForMembers(members)
                _activeTab.value = LoreTab.CHATS
                emitToast("Created group chat \"$safeTitle\"!")
            }.onFailure {
                emitToast(it.localizedMessage ?: "Failed to create group chat.")
            }
        }
    }

    private fun loadWorldbookForSession(session: ChatSession) {
        val all = allAccessibleCharacters()
        val members = session.memberIds.mapNotNull { id -> all.firstOrNull { it.id == id } }
        loadWorldbookForMembers(members)
    }

    private fun loadWorldbookForMembers(members: List<CharacterCard>) {
        viewModelScope.launch {
            val combined = mutableListOf<WorldbookEntry>()
            val parentMap = mutableMapOf<String, String>()
            members.forEach { member ->
                val entries = repository.loadWorldbookForChat(member.id, member.ownerId)
                entries.forEach { parentMap[it.id] = member.id }
                combined += entries
            }
            worldbookParentByEntryId.clear()
            worldbookParentByEntryId.putAll(parentMap)
            _activeChatWorldbookCharIds.value = parentMap.toMap()
            _activeChatWorldbook.value = combined
        }
    }

    fun refreshActiveChatWorldbook(session: ChatSession) {
        loadWorldbookForSession(session)
    }

    fun updateChatModel(chatId: String, model: ChatModelOption) {
        viewModelScope.launch {
            repository.updateChatSettings(chatId = chatId, selectedModel = model)
                .onFailure { emitToast(it.localizedMessage ?: "Couldn't update model.") }
        }
    }

    fun updateChatStyle(chatId: String, style: ChatStyleOption) {
        viewModelScope.launch {
            repository.updateChatSettings(chatId = chatId, chatStyle = style)
                .onFailure { emitToast(it.localizedMessage ?: "Couldn't update chat style.") }
        }
    }

    fun updateChatType(chatId: String, chatType: String) {
        viewModelScope.launch {
            repository.updateChatSettings(chatId = chatId, chatType = chatType)
                .onSuccess { emitToast("Chat type updated to ${ChatTypeOption.fromKey(chatType).label}!") }
                .onFailure { emitToast(it.localizedMessage ?: "Couldn't update chat type.") }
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
            ).onSuccess { emitToast("Chat settings saved.") }
        }
    }

    fun toggleWorldbookForChat(session: ChatSession, entryId: String, enabled: Boolean) {
        if (entryId.isBlank()) return
        val currentDisabled = _optimisticDisabledWorldbookByChat.value[session.id] ?: session.disabledWorldbookEntryIds
        val nextDisabled = if (enabled) {
            currentDisabled.filterNot { it == entryId }
        } else {
            (currentDisabled + entryId).distinct().take(100)
        }
        _optimisticDisabledWorldbookByChat.update { it + (session.id to nextDisabled) }
        if (!enabled) {
            stickyTurnsByChat[session.id]?.let { sticky ->
                if (entryId in sticky) {
                    stickyTurnsByChat[session.id] = sticky - entryId
                }
            }
            val currentPersistent = _optimisticPersistentWorldbookByChat.value[session.id]
                ?: session.activePersistentWorldbookEntryIds
            if (entryId in currentPersistent) {
                val nextPersistent = currentPersistent.filterNot { it == entryId }
                _optimisticPersistentWorldbookByChat.update { it + (session.id to nextPersistent) }
                viewModelScope.launch {
                    repository.updateChatActivePersistentWorldbookEntries(session.id, nextPersistent)
                }
            }
        }
        viewModelScope.launch {
            repository.updateChatDisabledWorldbookEntries(session.id, nextDisabled)
                .onSuccess {
                    emitToast(if (enabled) "Entry enabled for this chat." else "Entry disabled for this chat.")
                }
                .onFailure { err ->
                    emitToast(err.localizedMessage ?: "Couldn't update chat worldbook.")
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
            }
        }
    }

    fun startFreshConversation(session: ChatSession) {
        viewModelScope.launch {
            _optimisticPinnedMemoriesByChat.value = _optimisticPinnedMemoriesByChat.value - session.id
            _optimisticPersistentWorldbookByChat.value = _optimisticPersistentWorldbookByChat.value + (session.id to emptyList())
            stickyTurnsByChat.remove(session.id)
            repository.startFreshConversation(session)
                .onSuccess {
                    emitToast("Fresh conversation started. Past chat saved to Version History.")
                    checkAndAutoSendWelcome(session)
                }
                .onFailure {
                    emitToast(it.localizedMessage ?: "Failed to start fresh conversation.")
                }
        }
    }

    fun revertToPastChat(activeSession: ChatSession, pastChat: ChatSession) {
        viewModelScope.launch {
            _optimisticPinnedMemoriesByChat.value = _optimisticPinnedMemoriesByChat.value - activeSession.id
            stickyTurnsByChat.remove(activeSession.id)
            repository.revertToPastChat(activeSession.id, pastChat.id)
                .onSuccess {
                    _optimisticPinnedMemoriesByChat.value = _optimisticPinnedMemoriesByChat.value + (activeSession.id to pastChat.pinnedMemories)
                    _optimisticPersistentWorldbookByChat.value = _optimisticPersistentWorldbookByChat.value + (activeSession.id to pastChat.activePersistentWorldbookEntryIds)
                    emitToast("Reverted to past conversation!")
                }
                .onFailure {
                    emitToast(it.localizedMessage ?: "Failed to revert conversation.")
                }
        }
    }

    fun clearChat(chatId: String) {
        viewModelScope.launch {
            stickyTurnsByChat.remove(chatId)
            _optimisticPersistentWorldbookByChat.value = _optimisticPersistentWorldbookByChat.value + (chatId to emptyList())
            repository.clearChatMessages(chatId)
                .onSuccess {
                    emitToast("Conversation cleared & restarted.")
                    val session = (chatsState.value as? UiState.Success)?.data?.firstOrNull { it.id == chatId }
                    if (session != null) {
                        checkAndAutoSendWelcome(session)
                    }
                }
                .onFailure { emitToast(it.localizedMessage ?: "Failed to clear chat.") }
        }
    }

    fun deleteChat(chatId: String) {
        viewModelScope.launch {
            repository.deleteChat(chatId)
                .onSuccess {
                    if (_activeChatId.value == chatId) closeChat()
                    emitToast("Chat deleted.")
                }
                .onFailure { emitToast(it.localizedMessage ?: "Failed to delete chat.") }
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
                .onFailure { emitToast(it.localizedMessage ?: "Couldn't update pin.") }
        }
    }

    fun toggleChatArchived(session: ChatSession) {
        val next = !session.archived
        viewModelScope.launch {
            repository.updateChatFlags(session.id, archived = next)
                .onSuccess { emitToast(if (next) "Moved to Archive." else "Restored from Archive.") }
                .onFailure { emitToast(it.localizedMessage ?: "Couldn't update archive.") }
        }
    }

    fun duplicateChat(session: ChatSession) {
        viewModelScope.launch {
            repository.duplicateChat(session)
                .onSuccess { newId ->
                    emitToast("Created copy of ${session.title}!")
                    openChat(newId)
                }
                .onFailure { emitToast(it.localizedMessage ?: "Failed to duplicate chat.") }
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
                .onFailure { emitToast(it.localizedMessage ?: "Couldn't update cast.") }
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
                .onFailure { emitToast(it.localizedMessage ?: "Couldn't update mute status.") }
        }
    }

    fun deleteMessage(chatId: String, messageId: String) {
        viewModelScope.launch {
            repository.deleteMessage(chatId, messageId)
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
                emitToast(it.localizedMessage ?: "Couldn't edit message.")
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
                emitToast(err.localizedMessage ?: "Couldn't switch response.")
            }
        }
    }

    fun rewindFromMessage(session: ChatSession, messageId: String) {
        viewModelScope.launch {
            repository.rewindFromMessage(session.id, messageId)
                .onSuccess { count ->
                    emitToast(if (count > 0) "Rewound $count message${if (count == 1) "" else "s"}." else "Nothing to rewind.")
                }
                .onFailure { emitToast(it.localizedMessage ?: "Rewind failed.") }
        }
    }

    fun regenerateBotMessage(session: ChatSession, message: ChatMessage) {
        if (_streamingState.value is StreamingState.Generating) return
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

        viewModelScope.launch {
            val wbEntries = if (_activeChatWorldbook.value.isEmpty()) {
                members.flatMap { repository.loadWorldbookForChat(it.id, it.ownerId) }
                    .also { _activeChatWorldbook.value = it }
            } else {
                _activeChatWorldbook.value
            }
            val disabledForChat = (_optimisticDisabledWorldbookByChat.value[session.id] ?: session.disabledWorldbookEntryIds).toSet()
            val activeWbEntries = wbEntries.filterNot { it.id in disabledForChat }
            val lastUserInput = historyBefore.lastOrNull { it.senderType == "USER" }?.resolvedContent().orEmpty()
            val loreMatch = WorldbookEngine.match(
                entries = activeWbEntries,
                recentMessages = historyBefore,
                latestInput = lastUserInput,
                activeStickyTurns = buildActiveStickyTurnsForChat(session, disabledForChat),
            )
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
                    )
                }
                _streamingState.value = StreamingState.Idle
            } catch (e: TimeoutCancellationException) {
                _streamingState.value = StreamingState.Idle
                emitToast("Reply timed out. Please try again.")
            } catch (e: CancellationException) {
                _streamingState.value = StreamingState.Idle
                throw e
            } catch (e: Exception) {
                _streamingState.value = StreamingState.Idle
                emitToast(e.localizedMessage ?: "Couldn't regenerate reply.")
            }
        }
    }

    fun continueBotMessage(session: ChatSession, speakerId: String? = null) {
        if (_streamingState.value is StreamingState.Generating) return
        val currentMessages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()
        val targetSpeakerId = speakerId ?: currentMessages.lastOrNull { it.senderType == "BOT" }?.senderId
        sendMessageAndReply(
            session = session,
            userText = "",
            preferredSpeakerId = targetSpeakerId,
            promptDirective = "Continue seamlessly from the previous beat, adding the next vivid action, reaction, or line of dialogue without repeating what was just said.",
        )
    }

    fun sendMessageAndReply(
        session: ChatSession,
        userText: String,
        preferredSpeakerId: String? = null,
        promptDirective: String? = null,
        isOoc: Boolean = false,
        whisperTarget: CharacterCard? = null,
    ) {
        if (_streamingState.value is StreamingState.Generating) return
        val clean = userText.trim()
        val allChars = allAccessibleCharacters()
        val members = session.memberIds.mapNotNull { id -> allChars.firstOrNull { it.id == id } }
        if (members.isEmpty()) {
            emitToast("Character details are still loading.")
            return
        }
        val activeMembers = members.filterNot { it.id in session.mutedMemberIds }.ifEmpty { members }
        val personas = (personasState.value as? UiState.Success)?.data.orEmpty()
        val activePersona = personas.firstOrNull { it.id == session.activePersonaId }
        val currentMessages = (activeMessagesState.value as? UiState.Success)?.data.orEmpty()

        viewModelScope.launch {
            var workingMessages = currentMessages
            if (clean.isNotEmpty()) {
                appearancePrefs.saveDraft(session.id, "")
                val userSenderName = resolveUserName(activePersona)
                val userSenderStyle = activePersona?.portraitStyle ?: "INDIGO"
                val saveRes = repository.appendMessage(
                    chatId = session.id,
                    senderType = "USER",
                    senderId = activePersona?.id ?: userId,
                    senderName = userSenderName,
                    senderStyle = userSenderStyle,
                    content = clean,
                    modelUsed = "",
                    triggeredLore = emptyList(),
                    isOoc = isOoc,
                    whisperTargetId = whisperTarget?.id,
                    whisperTargetName = whisperTarget?.name,
                )
                if (saveRes.isFailure) {
                    emitToast(saveRes.exceptionOrNull()?.localizedMessage ?: "Failed to send message.")
                    return@launch
                }
                workingMessages = workingMessages + ChatMessage(
                    id = saveRes.getOrNull().orEmpty(),
                    senderType = "USER",
                    senderId = activePersona?.id ?: userId,
                    senderName = userSenderName,
                    senderStyle = userSenderStyle,
                    content = clean,
                    isOoc = isOoc,
                    whisperTargetId = whisperTarget?.id,
                    whisperTargetName = whisperTarget?.name,
                )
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
                )
                return@launch
            }

            val effectiveDirective = when {
                !promptDirective.isNullOrBlank() -> promptDirective
                isOoc -> "The user just provided an Out-Of-Character (OOC) story direction: \"$clean\". Follow it seamlessly in-character without mentioning OOC."
                whisperTarget != null -> "The user whispered privately to ${whisperTarget.name}: \"$clean\". Reply quietly or subtly so other group members don't automatically know what was whispered."
                else -> null
            }

            val generated = runSingleBotTurn(
                session = session,
                speaker = speaker,
                members = members,
                activeMembers = activeMembers,
                activePersona = activePersona,
                historyForAi = workingMessages,
                latestInput = clean,
                whisperContext = if (whisperTarget != null) clean else "",
                whisperTarget = whisperTarget,
                promptDirective = effectiveDirective,
            )
            if (generated) {
                maybeAutoSummarize(session, workingMessages + ChatMessage(senderType = "BOT", senderName = speaker.name, content = ""))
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
    ): Boolean {
        val wbEntries = if (_activeChatWorldbook.value.isEmpty()) {
            members.flatMap { repository.loadWorldbookForChat(it.id, it.ownerId) }
                .also { _activeChatWorldbook.value = it }
        } else {
            _activeChatWorldbook.value
        }

        val disabledForChat = (_optimisticDisabledWorldbookByChat.value[session.id] ?: session.disabledWorldbookEntryIds).toSet()
        val activeWbEntries = wbEntries.filterNot { it.id in disabledForChat }
        val loreMatch = WorldbookEngine.match(
            entries = activeWbEntries,
            recentMessages = historyForAi,
            latestInput = latestInput,
            activeStickyTurns = buildActiveStickyTurnsForChat(session, disabledForChat),
        )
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
                repository.appendMessage(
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
                )
                true
            } else {
                emitToast("The model returned an empty reply.")
                false
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Roleplay generation timed out", e)
            _streamingState.value = StreamingState.Idle
            emitToast("Reply timed out. Please try again.")
            false
        } catch (e: CancellationException) {
            _streamingState.value = StreamingState.Idle
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Roleplay generation failed", e)
            _streamingState.value = StreamingState.Idle
            emitToast(e.localizedMessage ?: "Failed to generate reply.")
            false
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
        if (count - session.lastSummarizedCount < 8L) return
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
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Auto-summarize skipped", e)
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
                    ).onSuccess { emitToast("Story summary updated!") }
                }
            } catch (e: TimeoutCancellationException) {
                emitToast("Summary timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emitToast(e.localizedMessage ?: "Couldn't summarize story.")
            } finally {
                _isSummarizing.value = false
            }
        }
    }

    fun updateSceneCard(chatId: String, location: String, time: String, mood: String) {
        viewModelScope.launch {
            repository.updateSceneCard(chatId, location, time, mood)
                .onSuccess { emitToast("Scene card updated.") }
                .onFailure { emitToast(it.localizedMessage ?: "Failed to update scene.") }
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
                    emitToast(it.localizedMessage ?: "Failed to save memories.")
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
                    emitToast(it.localizedMessage ?: "Failed to update Story Memory.")
                }
        }
    }

    fun updateAutoSummaryText(chatId: String, summary: String) {
        viewModelScope.launch {
            repository.updateStoryMemory(chatId = chatId, autoSummary = summary)
                .onSuccess { emitToast("Summary updated.") }
        }
    }

    fun updateGroupDynamics(chatId: String, directorMode: String, relationships: List<BotRelationship>) {
        viewModelScope.launch {
            repository.updateGroupDynamics(
                chatId = chatId,
                directorMode = directorMode,
                relationships = relationships.map { it.encode() },
            ).onSuccess { emitToast("Group dynamics saved.") }
                .onFailure { emitToast(it.localizedMessage ?: "Failed to save dynamics.") }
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
                emitToast(res.exceptionOrNull()?.localizedMessage ?: "Failed to add plot twist.")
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
                    val ok = runSingleBotTurn(
                        session = session,
                        speaker = speaker,
                        members = members,
                        activeMembers = activeMembers,
                        activePersona = activePersona,
                        historyForAi = workingMessages,
                        latestInput = workingMessages.lastOrNull()?.resolvedContent().orEmpty(),
                        promptDirective = "Continue the lively conversation naturally among the group, reacting directly to what the others just said or did.",
                    )
                    if (!ok) return@repeat
                    workingMessages = (activeMessagesState.value as? UiState.Success)?.data ?: workingMessages
                }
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
                .onFailure { emitToast(it.localizedMessage ?: "Couldn't save folder.") }
        }
    }

    fun deleteFolder(folderId: String) {
        viewModelScope.launch {
            repository.deleteFolder(folderId)
                .onSuccess { emitToast("Folder removed.") }
                .onFailure { emitToast(it.localizedMessage ?: "Couldn't delete folder.") }
        }
    }

    fun assignChatFolder(chatId: String, folderId: String?) {
        viewModelScope.launch {
            repository.assignChatFolder(chatId, folderId)
                .onSuccess { emitToast(if (folderId == null) "Removed from folder." else "Moved to folder.") }
                .onFailure { emitToast(it.localizedMessage ?: "Couldn't move chat.") }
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
                .onFailure { emitToast(it.localizedMessage ?: "Couldn't fork branch.") }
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
                emitToast("Lore extraction timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emitToast(e.localizedMessage ?: "Lore extraction failed.")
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
                emitToast(err.localizedMessage ?: "Couldn't save extracted lore.")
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
                .onFailure { emitToast(it.localizedMessage ?: "Couldn't rename branch.") }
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
                .onFailure { emitToast(it.localizedMessage ?: "Couldn't delete branch.") }
        }
    }
}
