package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CharacterCard
import com.example.data.CharacterDraft
import com.example.data.StudioDiffProposal
import com.example.data.StudioProgressState
import com.example.data.StudioSession
import com.example.data.StudioTurn
import com.example.ui.components.GlowPillButton
import com.example.ui.components.OutlinePillChip
import com.example.ui.components.PortraitArt
import com.example.ui.components.StudioDiffDialog
import com.example.ui.theme.LocalLoreColors
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.ui.platform.LocalContext
import com.example.data.StudioMode
import com.example.ui.components.RenameStudioSessionDialog
import com.example.ui.components.StudioLargeTextDialog
import com.example.ui.components.StudioModePickerDialog
import com.example.ui.components.copyToClipboard
import com.example.ui.components.formatCharWordSummary
import com.example.ui.components.readClipboardText
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val InlineGreenTextDark = Color(0xFF4ADE80)
private val InlineGreenBgDark = Color(0xFF14532D).copy(alpha = 0.45f)
private val InlineGreenTextLight = Color(0xFF15803D)
private val InlineGreenBgLight = Color(0xFFDCFCE7)

@Composable
fun StudioBuilderPane(
    draft: CharacterDraft,
    turns: List<StudioTurn>,
    myBots: List<CharacterCard>,
    studioSessions: List<StudioSession>,
    activeSessionKey: String,
    isSending: Boolean,
    studioProgress: StudioProgressState?,
    studioMode: StudioMode,
    onSelectStudioMode: (StudioMode) -> Unit,
    onSendMessage: (String) -> Unit,
    onRetryMessage: (String, String, StudioMode?) -> Unit,
    onStopSending: () -> Unit,
    onApplyProposal: (String, StudioDiffProposal) -> Unit,
    onDeclineProposal: (String) -> Unit,
    onCreateNewStudioBot: () -> Unit,
    onSelectMyBot: (CharacterCard) -> Unit,
    onSelectStudioSession: (StudioSession) -> Unit,
    onRenameStudioSession: (StudioSession, String) -> Unit,
    onDeleteStudioSession: (StudioSession) -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalLoreColors.current
    val context = LocalContext.current
    var prompt by remember { mutableStateOf("") }
    var showDrawer by remember { mutableStateOf(false) }
    var showLargeEditor by remember { mutableStateOf(false) }
    var showModePicker by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<StudioSession?>(null) }
    var diffProposalPair by remember { mutableStateOf<Pair<String, StudioDiffProposal>?>(null) }
    val listState = rememberLazyListState()

    val glassSurfaceColor = extra.card.copy(alpha = if (extra.isDark) 0.56f else 0.78f)
    val activeSession = remember(studioSessions, activeSessionKey) {
        studioSessions.firstOrNull { it.key == activeSessionKey }
    }

    LaunchedEffect(turns.size, isSending, studioProgress?.steps?.size) {
        val totalItems = turns.size + (if (isSending && studioProgress != null) 1 else 0)
        if (totalItems > 0) {
            listState.animateScrollToItem((totalItems - 1).coerceAtLeast(0))
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact Studio status header with drawer & delete/new controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(
                    onClick = { showDrawer = true },
                    modifier = Modifier.testTag("studio_drawer_button"),
                ) {
                    Icon(Icons.Rounded.Menu, "Open Studio bots & history", tint = MaterialTheme.colorScheme.onSurface)
                }
                Icon(Icons.Rounded.AutoFixHigh, null, tint = extra.accent, modifier = Modifier.size(18.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "LoreChat Studio",
                        style = MaterialTheme.typography.titleMedium,
                        color = extra.accent,
                    )
                    Text(
                        text = if (isSending) {
                            studioProgress?.phaseTitle ?: "Developing the idea…"
                        } else if (activeSession != null && activeSession.customTitle) {
                            activeSession.title
                        } else {
                            "Ready · ${draft.name.ifBlank { "New bot" }}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = extra.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (activeSession != null && !isSending) {
                    IconButton(
                        onClick = { renameTarget = activeSession },
                        modifier = Modifier.testTag("studio_rename_active_session_button"),
                    ) {
                        Icon(
                            Icons.Rounded.Edit,
                            "Rename active Studio chat",
                            tint = extra.textSecondary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    IconButton(
                        onClick = { onDeleteStudioSession(activeSession) },
                        modifier = Modifier.testTag("studio_delete_active_session_button"),
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            "Delete active Studio chat",
                            tint = extra.textSecondary,
                        )
                    }
                }
                OutlinePillChip(
                    onClick = onCreateNewStudioBot,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("studio_new_bot_button"),
                ) {
                    Icon(Icons.Rounded.Add, null, tint = extra.accent, modifier = Modifier.size(16.dp))
                    Text("New Bot", style = MaterialTheme.typography.labelMedium)
                }
            }

            // Studio conversation
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (turns.isEmpty() && !isSending) {
                    item(key = "studio_welcome") {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = glassSurfaceColor,
                            border = BorderStroke(1.dp, extra.cardBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.TrackChanges,
                                        contentDescription = null,
                                        tint = extra.accent,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "LoreChat Agent",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = extra.accent,
                                    )
                                }
                                Text(
                                    text = "Ask me questions about your character or lore, paste large docs or sheets to analyze or convert, or tell me exactly what to build or revise. I'll only propose diff edits when you want changes.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Tip: use the Paste or Expand button in the box below for long text, and copy any message or diff anytime.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extra.textSecondary,
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val starters = listOf(
                                        "Audit my bot" to "Audit my current character draft and worldbook. Point out weak spots, consistency gaps, trigger issues, and your top 3 suggestions without editing yet.",
                                        "Convert notes" to "I'm about to paste raw character notes. Ask me to paste them, then convert them faithfully into LoreChat's two-paragraph description, intro, welcome message, and worldbook entries.",
                                        "Set must-do rules" to "Draft clear Must-Do Rules telling this bot what it MUST ALWAYS do during roleplay (e.g., always use matching rosters, factions, or exact worldbook facts).",
                                        "Set limitations" to "Draft clear behavioral limitations telling this character what NOT to do during roleplay.",
                                        "Design lorebook" to "Propose a smart interconnected set of worldbook entries for this character, using whole-word matching and sticky-until-next-keyword triggers where appropriate.",
                                        "Sharpen dialogue" to "Write vivid example dialogue pairs (User/Bot) that nail this character's voice, subtext, and emotional duality.",
                                    )
                                    starters.forEach { (label, starterPrompt) ->
                                        OutlinePillChip(
                                            onClick = { prompt = starterPrompt },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                                        ) {
                                            Text(label, style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                items(turns, key = { it.id }) { turn ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                fadeInSpec = tween(260, easing = FastOutSlowInEasing),
                                fadeOutSpec = tween(180),
                            ),
                        horizontalAlignment = if (turn.isUser) Alignment.End else Alignment.Start,
                    ) {
                        if (turn.isUser) {
                            val isLongUserMsg = turn.text.length > 600
                            var expandedUserMsg by remember(turn.id) { mutableStateOf(false) }
                            val displayUserText = if (isLongUserMsg && !expandedUserMsg) {
                                turn.text.take(420).trimEnd() + "…"
                            } else {
                                turn.text
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = extra.accent.copy(alpha = if (extra.isDark) 0.22f else 0.16f),
                                    border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.50f)),
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp)) {
                                        SelectionContainer {
                                            Text(
                                                text = displayUserText,
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                        if (isLongUserMsg) {
                                            val formattedLen = NumberFormat.getIntegerInstance().format(turn.text.length)
                                            Spacer(Modifier.height(6.dp))
                                            Text(
                                                text = if (expandedUserMsg) {
                                                    "Show less"
                                                } else {
                                                    "Show full message ($formattedLen chars)"
                                                },
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = extra.accent,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable { expandedUserMsg = !expandedUserMsg }
                                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                            )
                                        }
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    if (turn.text.length >= 200) {
                                        Text(
                                            text = "${NumberFormat.getIntegerInstance().format(turn.text.length)} chars",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = extra.textSecondary,
                                        )
                                    }
                                    IconButton(
                                        onClick = { copyToClipboard(context, "Studio prompt", turn.text) },
                                        modifier = Modifier.testTag("studio_copy_user_${turn.id}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = "Copy message",
                                            tint = extra.textSecondary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        } else {
                            var showCompletedSteps by remember(turn.id) { mutableStateOf(false) }
                            val isErrTurn = turn.isError
                            val errorColor = MaterialTheme.colorScheme.error
                            val cardBorderColor = if (isErrTurn) errorColor.copy(alpha = 0.48f) else extra.cardBorder
                            val cardBgColor = if (isErrTurn) {
                                errorColor.copy(alpha = if (extra.isDark) 0.12f else 0.07f)
                            } else {
                                glassSurfaceColor
                            }
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = cardBgColor,
                                border = BorderStroke(1.dp, cardBorderColor),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    ) {
                                        Icon(
                                            if (isErrTurn) Icons.Rounded.ErrorOutline else Icons.Rounded.TrackChanges,
                                            contentDescription = if (isErrTurn) "Error" else null,
                                            tint = if (isErrTurn) errorColor else extra.accent,
                                            modifier = Modifier.size(17.dp),
                                        )
                                        Text(
                                            text = if (isErrTurn) "Studio Error" else "LoreChat Agent",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = if (isErrTurn) errorColor else extra.accent,
                                        )
                                        if (turn.modeLabel.isNotBlank()) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = (if (isErrTurn) errorColor else extra.accent).copy(alpha = 0.14f),
                                            ) {
                                                Text(
                                                    text = turn.modeLabel,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isErrTurn) errorColor else extra.accent,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                        Spacer(Modifier.weight(1f))
                                        IconButton(
                                            onClick = { copyToClipboard(context, "LoreChat Agent reply", turn.text) },
                                            modifier = Modifier.testTag("studio_copy_agent_${turn.id}"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ContentCopy,
                                                contentDescription = "Copy reply",
                                                tint = extra.textSecondary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }

                                    if (turn.thinkingSteps.isNotEmpty()) {
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { showCompletedSteps = !showCompletedSteps }
                                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = "Completed ${turn.thinkingSteps.size} steps",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = extra.textSecondary,
                                                )
                                                Icon(
                                                    imageVector = if (showCompletedSteps) {
                                                        Icons.Rounded.KeyboardArrowUp
                                                    } else {
                                                        Icons.Rounded.KeyboardArrowDown
                                                    },
                                                    contentDescription = "Toggle step details",
                                                    tint = extra.textSecondary,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                            AnimatedVisibility(
                                                visible = showCompletedSteps,
                                                enter = expandVertically() + fadeIn(),
                                                exit = shrinkVertically() + fadeOut(),
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(start = 6.dp, top = 2.dp, bottom = 4.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    turn.thinkingSteps.forEach { step ->
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        ) {
                                                            Icon(
                                                                Icons.Rounded.Check,
                                                                contentDescription = null,
                                                                tint = extra.accent.copy(alpha = 0.85f),
                                                                modifier = Modifier.size(14.dp),
                                                            )
                                                            Text(
                                                                text = step,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = extra.textSecondary,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    SelectionContainer {
                                        Text(
                                            text = turn.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }

                                    if (isErrTurn && turn.retryPrompt.isNotBlank()) {
                                        val offerFast = !turn.modeLabel.equals(StudioMode.FAST.label, ignoreCase = true)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = if (isSending) extra.cardBorder else extra.accent,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .testTag("studio_retry_button")
                                                    .clickable(enabled = !isSending) {
                                                        onRetryMessage(turn.id, turn.retryPrompt, null)
                                                    },
                                            ) {
                                                Row(
                                                    horizontalArrangement = Arrangement.Center,
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier.padding(horizontal = 14.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Refresh,
                                                        contentDescription = "Retry prompt",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(18.dp),
                                                    )
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(
                                                        text = "Retry",
                                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                        color = Color.White,
                                                    )
                                                }
                                            }
                                            if (offerFast) {
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isSending) 0.04f else 0.09f),
                                                    border = BorderStroke(1.dp, extra.accent.copy(alpha = if (isSending) 0.18f else 0.45f)),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                        .clip(RoundedCornerShape(999.dp))
                                                        .testTag("studio_retry_fast_button")
                                                        .clickable(enabled = !isSending) {
                                                            onRetryMessage(turn.id, turn.retryPrompt, StudioMode.FAST)
                                                        },
                                                ) {
                                                    Row(
                                                        horizontalArrangement = Arrangement.Center,
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier.padding(horizontal = 14.dp),
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.Bolt,
                                                            contentDescription = "Retry in Fast mode",
                                                            tint = extra.accent.copy(alpha = if (isSending) 0.45f else 1f),
                                                            modifier = Modifier.size(18.dp),
                                                        )
                                                        Spacer(Modifier.width(4.dp))
                                                        Text(
                                                            text = "Try Fast",
                                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                            color = extra.accent.copy(alpha = if (isSending) 0.45f else 1f),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (turn.analysisNotes.isNotEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = extra.accent.copy(alpha = if (extra.isDark) 0.10f else 0.08f),
                                            border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.25f)),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalArrangement = Arrangement.spacedBy(5.dp),
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Lightbulb,
                                                        contentDescription = null,
                                                        tint = extra.accent,
                                                        modifier = Modifier.size(15.dp),
                                                    )
                                                    Text(
                                                        text = "Editor notes",
                                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                        color = extra.accent,
                                                    )
                                                }
                                                SelectionContainer {
                                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                        turn.analysisNotes.forEach { note ->
                                                            Text(
                                                                text = "• $note",
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (turn.proposal != null) {
                                        val p = turn.proposal
                                        val inlineGreenText = if (extra.isDark) InlineGreenTextDark else InlineGreenTextLight
                                        val inlineGreenBg = if (extra.isDark) InlineGreenBgDark else InlineGreenBgLight
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = if (extra.isDark) Color(0xFF10111A).copy(alpha = 0.72f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                            border = BorderStroke(1.dp, extra.cardBorder),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(14.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text(
                                                        text = p.summary,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                    val fullProposalCopy = remember(p) {
                                                        buildString {
                                                            p.name?.let { appendLine("Name: $it\n") }
                                                            p.gender?.let { appendLine("Gender: $it\n") }
                                                            p.intro?.let { appendLine("Intro:\n$it\n") }
                                                            p.description?.let { appendLine("Description:\n$it\n") }
                                                            p.directives?.let { appendLine("Must-Do Rules:\n$it\n") }
                                                            p.limitations?.let { appendLine("Limitations:\n$it\n") }
                                                            p.welcomeMessage?.let { appendLine("Welcome Message:\n$it\n") }
                                                            p.exampleDialogue?.let { appendLine("Example Dialogue:\n$it\n") }
                                                            p.tags?.let { appendLine("Tags: ${it.joinToString(", ")}\n") }
                                                            p.worldbookEntries.forEach { wb ->
                                                                appendLine("Worldbook · ${wb.title}\n${wb.content}\n")
                                                            }
                                                        }.trim()
                                                    }
                                                    if (fullProposalCopy.isNotBlank()) {
                                                        IconButton(
                                                            onClick = { copyToClipboard(context, p.summary, fullProposalCopy) },
                                                        ) {
                                                            Icon(
                                                                Icons.Rounded.ContentCopy,
                                                                contentDescription = "Copy proposed text",
                                                                tint = extra.textSecondary,
                                                                modifier = Modifier.size(16.dp),
                                                            )
                                                        }
                                                    }
                                                }

                                                val previewText = buildString {
                                                    p.name?.let { appendLine("+ Name: $it") }
                                                    p.gender?.let { appendLine("+ Gender: $it") }
                                                    p.portraitStyle?.let { appendLine("+ Portrait style: $it") }
                                                    p.tags?.takeIf { it.isNotEmpty() }?.let {
                                                        appendLine("+ Tags: ${it.joinToString(", ")}")
                                                    }
                                                    p.intro?.let { txt ->
                                                        appendLine("+ Intro:")
                                                        txt.lines().filter { it.isNotBlank() }.take(2).forEach {
                                                            appendLine("  ${it.take(90)}")
                                                        }
                                                    }
                                                    p.description?.let { txt ->
                                                        appendLine("+ Description:")
                                                        txt.lines().filter { it.isNotBlank() }.take(2).forEach {
                                                            appendLine("  ${it.take(90)}")
                                                        }
                                                    }
                                                    p.directives?.let { txt ->
                                                        appendLine("+ Must-Do Rules:")
                                                        txt.lines().filter { it.isNotBlank() }.take(2).forEach {
                                                            appendLine("  ${it.take(90)}")
                                                        }
                                                    }
                                                    p.limitations?.let { txt ->
                                                        appendLine("+ Limitations:")
                                                        txt.lines().filter { it.isNotBlank() }.take(2).forEach {
                                                            appendLine("  ${it.take(90)}")
                                                        }
                                                    }
                                                    p.welcomeMessage?.let { txt ->
                                                        appendLine("+ Welcome message:")
                                                        txt.lines().filter { it.isNotBlank() }.take(2).forEach {
                                                            appendLine("  ${it.take(90)}")
                                                        }
                                                    }
                                                    p.exampleDialogue?.let { txt ->
                                                        appendLine("+ Example dialogue:")
                                                        txt.lines().filter { it.isNotBlank() }.take(2).forEach {
                                                            appendLine("  ${it.take(90)}")
                                                        }
                                                    }
                                                    p.worldbookEntries.forEachIndexed { idx, wb ->
                                                        val replaces = p.worldbookReplacesTitles.getOrNull(idx).orEmpty().trim()
                                                        if (replaces.isNotEmpty()) {
                                                            appendLine("~ Update Worldbook: ${wb.title}")
                                                        } else {
                                                            appendLine("+ Worldbook: ${wb.title}")
                                                        }
                                                    }
                                                }.trim()
                                                if (previewText.isNotBlank()) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(inlineGreenBg)
                                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                                    ) {
                                                        Text(
                                                            text = previewText,
                                                            fontFamily = FontFamily.Monospace,
                                                            fontSize = 11.5.sp,
                                                            lineHeight = 17.sp,
                                                            color = inlineGreenText,
                                                        )
                                                    }
                                                }

                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .testTag("studio_view_changes_button")
                                                        .clickable { diffProposalPair = turn.id to p }
                                                        .padding(vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Text(
                                                        text = when {
                                                            p.applied -> "View changes made"
                                                            p.declined -> "View proposed diff"
                                                            else -> "View changes"
                                                        },
                                                        style = MaterialTheme.typography.labelLarge,
                                                        color = extra.accent,
                                                    )
                                                    Icon(
                                                        Icons.AutoMirrored.Rounded.OpenInNew,
                                                        null,
                                                        tint = extra.accent,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }

                                                when {
                                                    p.applied -> {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        ) {
                                                            Icon(Icons.Rounded.Check, null, tint = inlineGreenText, modifier = Modifier.size(16.dp))
                                                            Text(
                                                                "Confirmed & applied to draft",
                                                                color = inlineGreenText,
                                                                style = MaterialTheme.typography.labelLarge,
                                                            )
                                                        }
                                                    }
                                                    p.declined -> {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        ) {
                                                            Icon(Icons.Rounded.Close, null, tint = extra.textSecondary, modifier = Modifier.size(16.dp))
                                                            Text(
                                                                "Declined · No changes applied",
                                                                color = extra.textSecondary,
                                                                style = MaterialTheme.typography.labelLarge,
                                                            )
                                                        }
                                                    }
                                                    else -> {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                        ) {
                                                            Surface(
                                                                shape = RoundedCornerShape(999.dp),
                                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)),
                                                                modifier = Modifier
                                                                    .weight(1f)
                                                                    .height(48.dp)
                                                                    .clip(RoundedCornerShape(999.dp))
                                                                    .testTag("studio_decline_button")
                                                                    .clickable { onDeclineProposal(turn.id) },
                                                            ) {
                                                                Box(contentAlignment = Alignment.Center) {
                                                                    Text(
                                                                        "Decline",
                                                                        style = MaterialTheme.typography.labelLarge,
                                                                        color = MaterialTheme.colorScheme.onSurface,
                                                                    )
                                                                }
                                                            }
                                                            GlowPillButton(
                                                                text = "Confirm & apply",
                                                                leadingContent = {
                                                                    Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                                                },
                                                                onClick = { onApplyProposal(turn.id, p) },
                                                                modifier = Modifier
                                                                    .weight(1.35f)
                                                                    .testTag("studio_confirm_button"),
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

                // Live collapsible Agent Progress card matching the reference aesthetic
                if (isSending && studioProgress != null) {
                    item(key = "live_agent_progress") {
                        StudioAgentProgressBlock(
                            progress = studioProgress,
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = tween(240, easing = FastOutSlowInEasing),
                                    fadeOutSpec = tween(160),
                                )
                                .testTag("studio_live_progress"),
                        )
                    }
                }
            }

            // Bottom pills ("Choose Bot" + "Studio Mode") + large-text-ready composer
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = glassSurfaceColor,
                        border = BorderStroke(1.dp, extra.cardBorder),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .testTag("studio_choose_bot_pill")
                            .clickable { showDrawer = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Rounded.PersonOutline, null, tint = extra.textSecondary, modifier = Modifier.size(16.dp))
                            Text(
                                text = draft.name.ifBlank { "Choose Bot" },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Icon(Icons.Rounded.KeyboardArrowDown, null, tint = extra.textSecondary, modifier = Modifier.size(16.dp))
                        }
                    }

                    val modeIcon = when (studioMode) {
                        StudioMode.FAST -> Icons.Rounded.Bolt
                        StudioMode.BALANCED -> Icons.Rounded.AutoAwesome
                        StudioMode.DEEP -> Icons.Rounded.Psychology
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = extra.accent.copy(alpha = if (extra.isDark) 0.16f else 0.12f),
                        border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.42f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .testTag("studio_mode_pill")
                            .clickable { showModePicker = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(modeIcon, null, tint = extra.accent, modifier = Modifier.size(16.dp))
                            Text(
                                text = "${studioMode.label} · ${studioMode.badge}",
                                style = MaterialTheme.typography.labelLarge,
                                color = extra.accent,
                                maxLines = 1,
                            )
                            Icon(Icons.Rounded.KeyboardArrowDown, null, tint = extra.accent, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = extra.card.copy(alpha = if (extra.isDark) 0.60f else 0.84f),
                    border = BorderStroke(
                        1.dp,
                        if (prompt.isNotBlank() || isSending) extra.accent.copy(alpha = 0.42f) else extra.cardBorder,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 6.dp)) {
                        BasicTextField(
                            value = prompt,
                            onValueChange = { prompt = it },
                            cursorBrush = SolidColor(extra.accent),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                            maxLines = 8,
                            modifier = Modifier.fillMaxWidth().testTag("studio_prompt_input"),
                            decorationBox = { inner ->
                                Box {
                                    if (prompt.isEmpty()) {
                                        Text(
                                            text = "Ask a question, paste long notes, or tell me what to change…",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = extra.textSecondary,
                                        )
                                    }
                                    inner()
                                }
                            },
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(
                                onClick = {
                                    val pasted = readClipboardText(context)
                                    if (pasted.isEmpty()) {
                                        Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                    } else {
                                        prompt = if (prompt.isBlank()) pasted else "$prompt\n\n$pasted"
                                        val fmt = NumberFormat.getIntegerInstance().format(pasted.length)
                                        Toast.makeText(context, "Pasted $fmt chars", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.testTag("studio_paste_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentPaste,
                                    contentDescription = "Paste from clipboard",
                                    tint = extra.textSecondary,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                            IconButton(
                                onClick = { showLargeEditor = true },
                                modifier = Modifier.testTag("studio_expand_editor_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.OpenInFull,
                                    contentDescription = "Open large text editor",
                                    tint = extra.textSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            if (prompt.length >= 250) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = extra.accent.copy(alpha = 0.14f),
                                ) {
                                    Text(
                                        text = formatCharWordSummary(prompt),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extra.accent,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            if (isSending) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .testTag("studio_stop_button")
                                        .clickable(onClick = onStopSending),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (extra.isDark) Color.White.copy(alpha = 0.14f) else extra.accent.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, extra.cardBorder),
                                        modifier = Modifier.size(40.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.Stop,
                                                contentDescription = "Stop generation",
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .testTag("studio_send_button")
                                        .clickable(enabled = prompt.isNotBlank()) {
                                            val txt = prompt
                                            prompt = ""
                                            onSendMessage(txt)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(if (prompt.isNotBlank()) extra.accent else extra.cardBorder),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ArrowUpward,
                                            contentDescription = "Send to Studio",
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

        // Translucent frosted Slide-over Drawer
        AnimatedVisibility(
            visible = showDrawer,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.58f))
                    .clickable { showDrawer = false },
            )
        }
        AnimatedVisibility(
            visible = showDrawer,
            enter = slideInHorizontally(initialOffsetX = { it }),
            exit = slideOutHorizontally(targetOffsetX = { it }),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            StudioSideDrawer(
                myBots = myBots,
                sessions = studioSessions,
                activeSessionKey = activeSessionKey,
                onClose = { showDrawer = false },
                onCreateNew = {
                    showDrawer = false
                    onCreateNewStudioBot()
                },
                onPickBot = { bot ->
                    showDrawer = false
                    onSelectMyBot(bot)
                },
                onPickSession = { sess ->
                    showDrawer = false
                    onSelectStudioSession(sess)
                },
                onRenameSession = { sess ->
                    renameTarget = sess
                },
                onDeleteSession = onDeleteStudioSession,
            )
        }
    }

    renameTarget?.let { target ->
        RenameStudioSessionDialog(
            currentTitle = target.title,
            onDismiss = { renameTarget = null },
            onConfirm = { newTitle -> onRenameStudioSession(target, newTitle) },
        )
    }

    if (showLargeEditor) {
        StudioLargeTextDialog(
            text = prompt,
            isSending = isSending,
            onTextChange = { prompt = it },
            onDismiss = { showLargeEditor = false },
            onSend = {
                val txt = prompt
                prompt = ""
                showLargeEditor = false
                onSendMessage(txt)
            },
        )
    }

    if (showModePicker) {
        StudioModePickerDialog(
            selectedMode = studioMode,
            onSelect = onSelectStudioMode,
            onDismiss = { showModePicker = false },
        )
    }

    diffProposalPair?.let { (turnId, prop) ->
        StudioDiffDialog(
            proposal = prop,
            currentDraft = draft,
            onDismiss = { diffProposalPair = null },
            onApply = { onApplyProposal(turnId, prop) },
            onDecline = if (!prop.applied && !prop.declined) ({ onDeclineProposal(turnId) }) else null,
        )
    }
}

@Composable
private fun StudioAgentProgressBlock(
    progress: StudioProgressState,
    modifier: Modifier = Modifier,
) {
    val extra = LocalLoreColors.current
    var expanded by remember { mutableStateOf(true) }
    val infiniteTransition = rememberInfiniteTransition(label = "studio_agent_shimmer")
    val shimmerFraction by infiniteTransition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer_sweep",
    )

    val shimmerBrush = Brush.linearGradient(
        colors = listOf(
            extra.textSecondary,
            MaterialTheme.colorScheme.onSurface,
            extra.textSecondary,
        ),
        start = Offset(x = shimmerFraction * 420f - 140f, y = 0f),
        end = Offset(x = shimmerFraction * 420f + 140f, y = 0f),
    )

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = extra.card.copy(alpha = if (extra.isDark) 0.56f else 0.78f),
        border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.28f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .animateContentSize(animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.TrackChanges,
                    contentDescription = null,
                    tint = extra.accent,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "LoreChat Agent",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = extra.accent,
                )
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .testTag("studio_progress_toggle")
                    .clickable { expanded = !expanded }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AnimatedContent(
                    targetState = progress.phaseTitle,
                    transitionSpec = {
                        (fadeIn(tween(220)) + slideInVertically { it / 3 }) togetherWith
                            (fadeOut(tween(180)) + slideOutVertically { -it / 3 })
                    },
                    label = "studio_phase_title",
                ) { title ->
                    Text(
                        text = title,
                        style = TextStyle(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            brush = shimmerBrush,
                        ),
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                    contentDescription = if (expanded) "Collapse steps" else "Expand steps",
                    tint = extra.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .animateContentSize(animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing))
                        .padding(start = 6.dp, top = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    progress.steps.forEach { step ->
                        key(step.label) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AnimatedContent(
                                    targetState = step.done,
                                    transitionSpec = {
                                        (fadeIn(tween(200)) + scaleIn(tween(200))) togetherWith
                                            (fadeOut(tween(150)) + scaleOut(tween(150)))
                                    },
                                    label = "studio_step_icon",
                                ) { isDone ->
                                    if (isDone) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Done",
                                            tint = extra.accent.copy(alpha = 0.85f),
                                            modifier = Modifier.size(15.dp),
                                        )
                                    } else {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 1.8.dp,
                                            color = extra.accent,
                                        )
                                    }
                                }
                                Text(
                                    text = step.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (step.done) extra.textSecondary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioSideDrawer(
    myBots: List<CharacterCard>,
    sessions: List<StudioSession>,
    activeSessionKey: String,
    onClose: () -> Unit,
    onCreateNew: () -> Unit,
    onPickBot: (CharacterCard) -> Unit,
    onPickSession: (StudioSession) -> Unit,
    onRenameSession: (StudioSession) -> Unit,
    onDeleteSession: (StudioSession) -> Unit,
) {
    val extra = LocalLoreColors.current
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }

    Surface(
        modifier = Modifier
            .fillMaxHeight()
            .width(304.dp),
        color = if (extra.isDark) Color(0xFF100E1B).copy(alpha = 0.90f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, extra.cardBorder),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = extra.accent,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.AutoFixHigh, null, tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                    }
                    Text(
                        "LoreChat Studio",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, "Close drawer", tint = extra.textSecondary)
                }
            }

            GlowPillButton(
                text = "Create new",
                leadingContent = { Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(18.dp)) },
                onClick = onCreateNew,
                modifier = Modifier.fillMaxWidth().testTag("drawer_create_new_button"),
            )

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "divider_bots") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                    ) {
                        Icon(Icons.Rounded.FolderOpen, null, tint = extra.accent, modifier = Modifier.size(18.dp))
                        Text(
                            "My Bots (${myBots.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                items(myBots, key = { it.id }) { bot ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = extra.card.copy(alpha = if (extra.isDark) 0.56f else 0.78f),
                        border = BorderStroke(1.dp, extra.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onPickBot(bot) },
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            PortraitArt(
                                name = bot.name,
                                portraitStyle = bot.portraitStyle,
                                portraitData = bot.avatarData ?: bot.portraitData,
                                letterSize = 16.sp,
                                modifier = Modifier.size(34.dp).clip(CircleShape),
                            )
                            Text(
                                text = bot.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                item(key = "header_recents") {
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider(color = extra.cardBorder)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Recents (${sessions.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = extra.textSecondary,
                        modifier = Modifier.padding(bottom = 2.dp),
                    )
                }
                if (sessions.isEmpty()) {
                    item(key = "no_recents") {
                        Text(
                            text = "No Studio chats yet — start typing to begin.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = extra.textSecondary,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    }
                } else {
                    items(sessions, key = { it.key }) { sess ->
                        val isActive = sess.key == activeSessionKey
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isActive) {
                                extra.accent.copy(alpha = 0.18f)
                            } else {
                                extra.card.copy(alpha = if (extra.isDark) 0.52f else 0.72f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isActive) extra.accent.copy(alpha = 0.65f) else extra.cardBorder,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onPickSession(sess) },
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = sess.title.ifBlank { "New conversation" },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${timeFmt.format(Date(sess.updatedAtMs))} · ${sess.turns.size} msgs",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extra.textSecondary,
                                    )
                                }
                                IconButton(
                                    onClick = { onRenameSession(sess) },
                                    modifier = Modifier.testTag("rename_studio_session_${sess.key}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Rename Studio chat",
                                        tint = extra.textSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteSession(sess) },
                                    modifier = Modifier.testTag("delete_studio_session_${sess.key}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete Studio chat",
                                        tint = extra.textSecondary,
                                        modifier = Modifier.size(19.dp),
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
