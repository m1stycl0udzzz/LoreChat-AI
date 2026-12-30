package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CharacterCard
import com.example.data.CharacterDraft
import com.example.data.StudioDiffProposal
import com.example.data.StudioMode
import com.example.data.StudioProgressState
import com.example.data.StudioSession
import com.example.data.StudioTurn
import com.example.data.WorldbookDraft
import com.example.ui.components.CosmicBackdrop
import com.example.ui.components.OutlinePillChip
import com.example.ui.components.PortraitArt
import com.example.ui.components.StudioDiffDialog
import com.example.ui.theme.LocalLoreColors
import com.example.viewmodel.CreateModeTab

@Composable
fun CreateBotScreen(
    activeTab: CreateModeTab,
    draft: CharacterDraft,
    quickDefinition: String,
    isQuickGenerating: Boolean,
    studioFieldLoading: String?,
    isSaving: Boolean,
    saveStep: String? = null,
    saveError: String?,
    onDismissSaveError: () -> Unit,
    studioTurns: List<StudioTurn>,
    myBots: List<CharacterCard>,
    studioSessions: List<StudioSession>,
    activeStudioSessionKey: String,
    isStudioSending: Boolean,
    studioProgress: StudioProgressState?,
    studioMode: StudioMode,
    pendingEditorProposal: Pair<String, StudioDiffProposal>?,
    onSelectTab: (CreateModeTab) -> Unit,
    onSelectStudioMode: (StudioMode) -> Unit,
    onBack: () -> Unit,
    onSave: (startChatAfter: Boolean) -> Unit,
    onUpdateDraft: ((CharacterDraft) -> CharacterDraft) -> Unit,
    onUpdateQuickDefinition: (String) -> Unit,
    onGenerateQuick: () -> Unit,
    onAskStudioField: (String, String) -> Unit,
    onAskStudioWorldbook: (String, (WorldbookDraft) -> Unit) -> Unit,
    onSendStudioMessage: (String) -> Unit,
    onRetryStudioMessage: (String, String, StudioMode?) -> Unit,
    onStopStudioSending: () -> Unit,
    onApplyProposal: (String, StudioDiffProposal) -> Unit,
    onDeclineProposal: (String) -> Unit,
    onDismissPendingEditorProposal: () -> Unit,
    onCreateNewStudioBot: () -> Unit,
    onSelectMyBotInStudio: (CharacterCard) -> Unit,
    onSelectStudioSession: (StudioSession) -> Unit,
    onRenameStudioSession: (StudioSession, String) -> Unit,
    onDeleteStudioSession: (StudioSession) -> Unit,
) {
    BackHandler(onBack = onBack)
    val extra = LocalLoreColors.current

    CosmicBackdrop {
        Box(modifier = Modifier.fillMaxSize()) {
            // Subtle ambient portrait atmosphere behind the glass workspace
            if (!draft.portraitData.isNullOrBlank() || draft.name.isNotBlank()) {
                PortraitArt(
                    name = draft.name.ifBlank { "Studio" },
                    portraitStyle = draft.portraitStyle,
                    portraitData = draft.portraitData,
                    letterSize = 72.sp,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(32.dp)
                        .alpha(if (extra.isDark) 0.16f else 0.10f),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    MaterialTheme.colorScheme.background.copy(alpha = if (extra.isDark) 0.72f else 0.80f),
                                ),
                            ),
                        ),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = extra.card.copy(alpha = if (extra.isDark) 0.56f else 0.82f),
                    border = BorderStroke(1.dp, extra.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("create_back_button")) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onSurface)
                        }

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinePillChip(
                                selected = activeTab == CreateModeTab.STUDIO,
                                onClick = { onSelectTab(CreateModeTab.STUDIO) },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("tab_ai_studio"),
                            ) {
                                Icon(
                                    Icons.Rounded.AutoFixHigh,
                                    null,
                                    tint = if (activeTab == CreateModeTab.STUDIO) extra.accent else extra.textSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text("AI Studio", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                            OutlinePillChip(
                                selected = activeTab == CreateModeTab.EDITOR || activeTab == CreateModeTab.QUICK,
                                onClick = { onSelectTab(CreateModeTab.EDITOR) },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("tab_bot_editor"),
                            ) {
                                Icon(
                                    Icons.Rounded.PersonOutline,
                                    null,
                                    tint = if (activeTab == CreateModeTab.EDITOR || activeTab == CreateModeTab.QUICK) extra.accent else extra.textSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text("Bot Studio", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                            OutlinePillChip(
                                selected = activeTab == CreateModeTab.WORLDBOOK,
                                onClick = { onSelectTab(CreateModeTab.WORLDBOOK) },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("tab_worldbook"),
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.MenuBook,
                                    null,
                                    tint = if (activeTab == CreateModeTab.WORLDBOOK) extra.accent else extra.textSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text("Worldbook", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            }
                        }

                        IconButton(
                            onClick = { onSave(false) },
                            enabled = !isSaving,
                            modifier = Modifier.testTag("create_save_check_button"),
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = extra.accent)
                            } else {
                                Icon(Icons.Rounded.Check, "Save character", tint = extra.accent)
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = isSaving && !saveStep.isNullOrBlank(),
                    enter = fadeIn(tween(180)) + expandVertically(tween(180)),
                    exit = fadeOut(tween(140)) + shrinkVertically(tween(140)),
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = extra.accent.copy(alpha = if (extra.isDark) 0.18f else 0.12f),
                        border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .testTag("create_save_step_banner"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = extra.accent,
                            )
                            Text(
                                text = "Saving: ${saveStep.orEmpty()}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = !saveError.isNullOrBlank(),
                    enter = fadeIn(tween(200)) + expandVertically(tween(200)),
                    exit = fadeOut(tween(150)) + shrinkVertically(tween(150)),
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = extra.danger.copy(alpha = if (extra.isDark) 0.22f else 0.14f),
                        border = BorderStroke(1.dp, extra.danger.copy(alpha = 0.65f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .testTag("create_save_error_banner"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = "Save error",
                                tint = extra.danger,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "Couldn't save bot",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = extra.danger,
                                )
                                Text(
                                    text = saveError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            IconButton(
                                onClick = onDismissSaveError,
                                modifier = Modifier.testTag("dismiss_create_save_error_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss error",
                                    tint = extra.textSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }

                val paneKey = when (activeTab) {
                    CreateModeTab.STUDIO -> 0
                    CreateModeTab.QUICK, CreateModeTab.EDITOR -> 1
                    CreateModeTab.WORLDBOOK -> 2
                }
                AnimatedContent(
                    targetState = paneKey,
                    transitionSpec = {
                        val forward = targetState > initialState
                        (slideInHorizontally(tween(240)) { if (forward) it / 8 else -it / 8 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(200)) { if (forward) -it / 10 else it / 10 } + fadeOut(tween(180)))
                    },
                    modifier = Modifier.weight(1f),
                    label = "create_bot_tabs",
                ) { tabIdx ->
                    when (tabIdx) {
                        0 -> StudioBuilderPane(
                            draft = draft,
                            turns = studioTurns,
                            myBots = myBots,
                            studioSessions = studioSessions,
                            activeSessionKey = activeStudioSessionKey,
                            isSending = isStudioSending,
                            studioProgress = studioProgress,
                            studioMode = studioMode,
                            onSelectStudioMode = onSelectStudioMode,
                            onSendMessage = onSendStudioMessage,
                            onRetryMessage = onRetryStudioMessage,
                            onStopSending = onStopStudioSending,
                            onApplyProposal = onApplyProposal,
                            onDeclineProposal = onDeclineProposal,
                            onCreateNewStudioBot = onCreateNewStudioBot,
                            onSelectMyBot = onSelectMyBotInStudio,
                            onSelectStudioSession = onSelectStudioSession,
                            onRenameStudioSession = onRenameStudioSession,
                            onDeleteStudioSession = onDeleteStudioSession,
                            modifier = Modifier.fillMaxSize(),
                        )
                        1 -> BotEditorPane(
                            showQuickMode = activeTab == CreateModeTab.QUICK,
                            draft = draft,
                            quickDefinition = quickDefinition,
                            isQuickGenerating = isQuickGenerating,
                            studioFieldLoading = studioFieldLoading,
                            isSaving = isSaving,
                            onSwitchQuick = { isQuick ->
                                onSelectTab(if (isQuick) CreateModeTab.QUICK else CreateModeTab.EDITOR)
                            },
                            onUpdateDraft = onUpdateDraft,
                            onUpdateQuickDefinition = onUpdateQuickDefinition,
                            onGenerateQuick = onGenerateQuick,
                            onAskStudioField = onAskStudioField,
                            onCreateAndStartChat = { onSave(true) },
                            modifier = Modifier.fillMaxSize(),
                        )
                        else -> WorldbookPane(
                            draft = draft,
                            isGenerating = studioFieldLoading == "Worldbook",
                            onUpdateDraft = onUpdateDraft,
                            onAskStudioForWorldbook = onAskStudioWorldbook,
                            onOpenStudio = { onSelectTab(CreateModeTab.STUDIO) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }

    pendingEditorProposal?.let { (turnId, proposal) ->
        StudioDiffDialog(
            proposal = proposal,
            currentDraft = draft,
            onDismiss = onDismissPendingEditorProposal,
            onApply = { onApplyProposal(turnId, proposal) },
            onDecline = { onDeclineProposal(turnId) },
        )
    }
}
