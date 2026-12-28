package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.BotRelationship
import com.example.data.CharacterCard
import com.example.data.ChatMessage
import com.example.data.ChatSession
import com.example.data.TriggeredLoreDetail
import com.example.ui.theme.LocalLoreColors
import com.example.viewmodel.StoryExportFormat

@Composable
fun SceneCardHud(
    session: ChatSession,
    isSummarizing: Boolean,
    branchCount: Int,
    worldbookCount: Int,
    versionHistoryCount: Int = 0,
    showWorldbookChip: Boolean,
    onOpenWorldbook: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenBranches: () -> Unit,
    onOpenVersionHistory: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val extra = LocalLoreColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = Color(0xFF0E0C1A).copy(alpha = 0.40f),
            border = BorderStroke(1.dp, if (versionHistoryCount > 0) extra.accent.copy(alpha = 0.52f) else Color.White.copy(alpha = 0.18f)),
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .testTag("version_history_hud_chip")
                .clickable(onClick = onOpenVersionHistory),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(Icons.Rounded.History, null, tint = extra.accent, modifier = Modifier.size(14.dp))
                Text(
                    text = if (versionHistoryCount > 0) "History ($versionHistoryCount)" else "Version History",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
            }
        }

        if (showWorldbookChip) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xFF0E0C1A).copy(alpha = 0.40f),
                border = BorderStroke(1.dp, if (worldbookCount > 0) extra.accent.copy(alpha = 0.52f) else Color.White.copy(alpha = 0.18f)),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .testTag("worldbook_hud_chip")
                    .clickable(onClick = onOpenWorldbook),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = extra.accent, modifier = Modifier.size(14.dp))
                    Text(
                        text = if (worldbookCount > 0) "Worldbook ($worldbookCount)" else "Worldbook",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = Color(0xFF0E0C1A).copy(alpha = 0.40f),
            border = BorderStroke(1.dp, if (session.pinnedMemories.isNotEmpty() || session.autoSummary.isNotBlank()) extra.accent.copy(alpha = 0.52f) else Color.White.copy(alpha = 0.18f)),
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .testTag("memory_hud_chip")
                .clickable(onClick = onOpenMemory),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (isSummarizing) {
                    CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 1.6.dp, color = extra.accent)
                } else {
                    Icon(Icons.Rounded.Psychology, null, tint = extra.accent, modifier = Modifier.size(14.dp))
                }
                Text(
                    text = when {
                        isSummarizing -> "Summarizing…"
                        session.pinnedMemories.isNotEmpty() -> "Memory (${session.pinnedMemories.size})"
                        session.autoSummary.isNotBlank() -> "Summary"
                        else -> "Memory"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
            }
        }

        if (branchCount > 1 || !session.parentChatId.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color(0xFF0E0C1A).copy(alpha = 0.40f),
                border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.52f)),
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .testTag("branches_hud_chip")
                    .clickable(onClick = onOpenBranches),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.CallSplit, null, tint = extra.accent, modifier = Modifier.size(14.dp))
                    Text(
                        text = session.branchLabel.ifBlank { "Branches ($branchCount)" },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
fun SceneCardEditDialog(
    initialLocation: String,
    initialTime: String,
    initialMood: String,
    onDismiss: () -> Unit,
    onSave: (location: String, time: String, mood: String) -> Unit,
) {
    val extra = LocalLoreColors.current
    var location by remember(initialLocation) { mutableStateOf(initialLocation) }
    var time by remember(initialTime) { mutableStateOf(initialTime) }
    var mood by remember(initialMood) { mutableStateOf(initialMood) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Scene Card") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Keep every character grounded in the current setting and atmosphere.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary,
                )
                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it.take(120) },
                    label = { Text("Location") },
                    placeholder = { Text("e.g. Rooftop observatory") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("scene_location_input"),
                )
                OutlinedTextField(
                    value = time,
                    onValueChange = { time = it.take(80) },
                    label = { Text("Time / Weather") },
                    placeholder = { Text("e.g. Midnight · Heavy rain") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("scene_time_input"),
                )
                OutlinedTextField(
                    value = mood,
                    onValueChange = { mood = it.take(80) },
                    label = { Text("Mood / Tone") },
                    placeholder = { Text("e.g. Tense & secretive") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("scene_mood_input"),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(location, time, mood) },
                modifier = Modifier.testTag("scene_save_button"),
            ) { Text("Save", color = extra.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = extra.textSecondary) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryMemorySheet(
    session: ChatSession,
    isSummarizing: Boolean,
    onDismiss: () -> Unit,
    onSaveSummary: (String) -> Unit,
    onSummarizeNow: () -> Unit,
    onSavePinnedMemories: (List<String>) -> Unit,
) {
    val extra = LocalLoreColors.current
    var summaryText by remember(session.autoSummary) { mutableStateOf(session.autoSummary) }
    var newMemory by remember { mutableStateOf("") }
    val pinnedList = remember(session.pinnedMemories) {
        mutableStateListOf<String>().apply { addAll(session.pinnedMemories) }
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Story Memory & Summary", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Auto-summarizes every 12 turns · keeps long stories sharp",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary,
                    )
                }
            }

            // Rolling summary section
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Rolling Story Summary", style = MaterialTheme.typography.titleSmall)
                OutlinePillChip(
                    onClick = onSummarizeNow,
                    enabled = !isSummarizing,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("summarize_now_button"),
                ) {
                    if (isSummarizing) {
                        CircularProgressIndicator(Modifier.size(13.dp), strokeWidth = 2.dp, color = extra.accent)
                    } else {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = extra.accent, modifier = Modifier.size(14.dp))
                    }
                    Text(if (isSummarizing) "Summarizing…" else "Summarize Now", style = MaterialTheme.typography.labelMedium)
                }
            }

            OutlinedTextField(
                value = summaryText,
                onValueChange = { summaryText = it.take(4000) },
                placeholder = { Text("No summary yet — tap Summarize Now or write bullet points…") },
                minLines = 3,
                maxLines = 7,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = extra.accent,
                    unfocusedBorderColor = extra.cardBorder,
                ),
                modifier = Modifier.fillMaxWidth().testTag("story_summary_input"),
            )
            if (summaryText != session.autoSummary) {
                TextButton(
                    onClick = { onSaveSummary(summaryText) },
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text("Save edited summary", color = extra.accent)
                }
            }

            HorizontalDivider(color = extra.cardBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Bookmark, null, tint = extra.accent, modifier = Modifier.size(16.dp))
                    Text("Pinned Facts (${pinnedList.size}/20)", style = MaterialTheme.typography.titleSmall)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = newMemory,
                    onValueChange = { newMemory = it.take(240) },
                    placeholder = { Text("Add permanent story fact…") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).testTag("pinned_memory_input"),
                )
                OutlinePillChip(
                    selected = newMemory.isNotBlank(),
                    onClick = {
                        val clean = newMemory.trim()
                        if (clean.isNotEmpty() && pinnedList.size < 20) {
                            pinnedList.add(clean)
                            newMemory = ""
                            onSavePinnedMemories(pinnedList.toList())
                        }
                    },
                    modifier = Modifier.testTag("add_pinned_memory_button"),
                ) {
                    Icon(Icons.Rounded.Add, null, tint = extra.accent, modifier = Modifier.size(18.dp))
                    Text("Pin", style = MaterialTheme.typography.labelLarge)
                }
            }

            if (pinnedList.isEmpty()) {
                Text(
                    "Pin promises, injuries, inventory items, or secret reveals so bots never forget them.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary,
                )
            } else {
                pinnedList.forEachIndexed { idx, fact ->
                    CosmicCard(cornerRadius = 14.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(fact, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = {
                                    pinnedList.removeAt(idx)
                                    onSavePinnedMemories(pinnedList.toList())
                                },
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, "Remove memory", tint = extra.textSecondary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GroupDynamicsSheet(
    session: ChatSession,
    members: List<CharacterCard>,
    onDismiss: () -> Unit,
    onSave: (directorMode: String, relationships: List<BotRelationship>) -> Unit,
) {
    val extra = LocalLoreColors.current
    var directorMode by remember(session.directorMode) {
        mutableStateOf(if (session.directorMode in listOf("SMART", "ROUND_ROBIN")) session.directorMode else "SMART")
    }
    val relationships = remember(session.relationships) {
        mutableStateListOf<BotRelationship>().apply {
            addAll(session.relationships.mapNotNull { BotRelationship.decode(it) })
        }
    }
    var botA by remember(members) { mutableStateOf(members.firstOrNull()?.id.orEmpty()) }
    var botB by remember(members) { mutableStateOf(members.getOrNull(1)?.id ?: members.firstOrNull()?.id.orEmpty()) }
    var relLabel by remember { mutableStateOf("Rivals") }
    var relNote by remember { mutableStateOf("") }
    val presets = listOf("Allies", "Rivals", "Best Friends", "Secret Crush", "Suspicious", "Mentor", "Siblings", "Frenemies")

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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Group Dynamics & Director", style = MaterialTheme.typography.headlineSmall)

            CosmicCard(cornerRadius = 16.dp, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Smart AI Director", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = if (directorMode == "SMART") {
                                "AI picks the bot who naturally reacts next"
                            } else {
                                "Strict Round-Robin turn rotation"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.textSecondary,
                        )
                    }
                    Switch(
                        checked = directorMode == "SMART",
                        onCheckedChange = { directorMode = if (it) "SMART" else "ROUND_ROBIN" },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = extra.accent),
                        modifier = Modifier.testTag("smart_director_switch"),
                    )
                }
            }

            HorizontalDivider(color = extra.cardBorder)

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.FavoriteBorder, null, tint = extra.accent, modifier = Modifier.size(16.dp))
                Text("Bot-to-Bot Relationships (${relationships.size})", style = MaterialTheme.typography.titleSmall)
            }

            if (members.size >= 2) {
                Text("Bot A", style = MaterialTheme.typography.labelSmall, color = extra.textSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    members.forEach { m ->
                        OutlinePillChip(
                            selected = botA == m.id,
                            onClick = { botA = m.id },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                        ) { Text(m.name, style = MaterialTheme.typography.labelSmall) }
                    }
                }
                Text("Bot B", style = MaterialTheme.typography.labelSmall, color = extra.textSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    members.forEach { m ->
                        OutlinePillChip(
                            selected = botB == m.id,
                            onClick = { botB = m.id },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                        ) { Text(m.name, style = MaterialTheme.typography.labelSmall) }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { p ->
                        OutlinePillChip(
                            selected = relLabel.equals(p, ignoreCase = true),
                            onClick = { relLabel = p },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                        ) { Text(p, style = MaterialTheme.typography.labelSmall) }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = relNote,
                        onValueChange = { relNote = it.take(120) },
                        placeholder = { Text("Optional context (e.g. hiding a past betrayal)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinePillChip(
                        selected = botA != botB && botA.isNotBlank() && botB.isNotBlank(),
                        onClick = {
                            if (botA.isNotBlank() && botB.isNotBlank() && botA != botB && relationships.size < 20) {
                                relationships.add(BotRelationship(botA, botB, relLabel.ifBlank { "Allies" }, relNote.trim()))
                                relNote = ""
                            }
                        },
                    ) {
                        Icon(Icons.Rounded.Add, null, tint = extra.accent, modifier = Modifier.size(16.dp))
                        Text("Link", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            relationships.forEachIndexed { idx, rel ->
                val nameA = members.firstOrNull { it.id == rel.botAId }?.name ?: rel.botAId
                val nameB = members.firstOrNull { it.id == rel.botBId }?.name ?: rel.botBId
                CosmicCard(cornerRadius = 14.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("$nameA ↔ $nameB · ${rel.label}", style = MaterialTheme.typography.titleSmall)
                            if (rel.note.isNotBlank()) {
                                Text(rel.note, style = MaterialTheme.typography.bodySmall, color = extra.textSecondary)
                            }
                        }
                        IconButton(onClick = { relationships.removeAt(idx) }) {
                            Icon(Icons.Rounded.DeleteOutline, "Remove", tint = extra.textSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            GlowPillButton(
                text = "Save Dynamics",
                leadingContent = { Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.fillMaxWidth().testTag("save_group_dynamics_button"),
                onClick = { onSave(directorMode, relationships.toList()) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlotTwistSheet(
    onDismiss: () -> Unit,
    onInject: (twistText: String, reactNow: Boolean) -> Unit,
) {
    val extra = LocalLoreColors.current
    var twistText by remember { mutableStateOf("") }
    var reactNow by remember { mutableStateOf(true) }
    val presets = listOf(
        "The lights suddenly flicker and go completely dark.",
        "A locked door clicks open from the other side.",
        "An unexpected stranger steps onto the scene carrying urgent news.",
        "Someone's hidden secret slips out at the worst possible second.",
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Bolt, null, tint = extra.accent)
                Text("Inject Plot Twist", style = MaterialTheme.typography.headlineSmall)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                presets.forEach { p ->
                    OutlinePillChip(
                        onClick = { twistText = p },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    ) { Text(p.take(36) + if (p.length > 36) "…" else "", style = MaterialTheme.typography.labelSmall) }
                }
            }
            OutlinedTextField(
                value = twistText,
                onValueChange = { twistText = it.take(600) },
                placeholder = { Text("Describe the sudden event or interruption…") },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().testTag("plot_twist_input"),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Have cast react immediately", style = MaterialTheme.typography.titleSmall)
                Switch(
                    checked = reactNow,
                    onCheckedChange = { reactNow = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = extra.accent),
                )
            }
            GlowPillButton(
                text = "Drop Plot Twist",
                enabled = twistText.isNotBlank(),
                leadingContent = { Icon(Icons.Rounded.Bolt, null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.fillMaxWidth().testTag("confirm_plot_twist_button"),
                onClick = { onInject(twistText, reactNow) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhisperTargetSheet(
    members: List<CharacterCard>,
    activeTargetId: String?,
    onDismiss: () -> Unit,
    onSelect: (CharacterCard?) -> Unit,
) {
    val extra = LocalLoreColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.VisibilityOff, null, tint = extra.accent)
                Text("Private Whisper", style = MaterialTheme.typography.headlineSmall)
            }
            Text(
                "Only the chosen bot and you will see your whisper and their whispered reply.",
                style = MaterialTheme.typography.bodySmall,
                color = extra.textSecondary,
            )
            if (activeTargetId != null) {
                CosmicCard(
                    onClick = { onSelect(null) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Turn off Whisper (speak to everyone)", modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.titleSmall)
                }
            }
            members.forEach { m ->
                CosmicCard(
                    borderColor = if (m.id == activeTargetId) extra.accent else null,
                    onClick = { onSelect(m) },
                    modifier = Modifier.fillMaxWidth().testTag("whisper_target_${m.id}"),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PortraitArt(
                            name = m.name,
                            portraitStyle = m.portraitStyle,
                            portraitData = m.avatarData ?: m.portraitData,
                            letterSize = 16.sp,
                            modifier = Modifier.size(38.dp).clip(CircleShape),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(m.name, style = MaterialTheme.typography.titleSmall)
                            Text("Whisper privately to ${m.name}", style = MaterialTheme.typography.bodySmall, color = extra.textSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LoreInspectorDialog(
    details: List<TriggeredLoreDetail>,
    onDismiss: () -> Unit,
) {
    val extra = LocalLoreColors.current
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = extra.accent)
                        Text("Triggered Lore Inspector", style = MaterialTheme.typography.titleMedium)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, "Close")
                    }
                }
                details.forEach { d ->
                    CosmicCard(cornerRadius = 14.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(d.title, style = MaterialTheme.typography.titleSmall, color = extra.accent)
                            Text("Matched: ${d.reason}", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                            if (d.snippet.isNotBlank()) {
                                Text(d.snippet, style = MaterialTheme.typography.bodySmall, color = extra.textSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ForkBranchDialog(
    onDismiss: () -> Unit,
    onConfirmFork: (branchLabel: String) -> Unit,
) {
    val extra = LocalLoreColors.current
    var label by remember { mutableStateOf("Alternate Path") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Fork Story Branch") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Create a new story branch starting right after this message while keeping the original intact.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary,
                )
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it.take(60) },
                    label = { Text("Branch Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("fork_branch_label_input"),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirmFork(label) },
                enabled = label.isNotBlank(),
                modifier = Modifier.testTag("confirm_fork_button"),
            ) { Text("Fork", color = extra.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = extra.textSecondary) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BranchesSwitcherSheet(
    currentChatId: String,
    branches: List<ChatSession>,
    onDismiss: () -> Unit,
    onSelectChat: (String) -> Unit,
    onUpdateBranch: (String, String) -> Unit,
    onDeleteBranch: (String) -> Unit,
) {
    BranchTreeOverlay(
        currentChatId = currentChatId,
        branches = branches,
        onDismiss = onDismiss,
        onSelectChat = onSelectChat,
        onUpdateBranch = onUpdateBranch,
        onDeleteBranch = onDeleteBranch,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryExportSheet(
    session: ChatSession,
    messages: List<ChatMessage>,
    buildExportText: (StoryExportFormat, Boolean, Boolean) -> String,
    onCopied: () -> Unit,
    onDismiss: () -> Unit,
) {
    val extra = LocalLoreColors.current
    val context = LocalContext.current
    var format by remember { mutableStateOf(StoryExportFormat.STORY) }
    var includeOoc by remember { mutableStateOf(false) }
    var includeLore by remember { mutableStateOf(false) }
    val exported = remember(format, includeOoc, includeLore, messages, session) {
        buildExportText(format, includeOoc, includeLore)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Export Story", style = MaterialTheme.typography.headlineSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StoryExportFormat.entries.forEach { fmt ->
                    OutlinePillChip(
                        selected = format == fmt,
                        onClick = { format = fmt },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) { Text(fmt.label, style = MaterialTheme.typography.labelMedium) }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Include OOC notes", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = includeOoc,
                    onCheckedChange = { includeOoc = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = extra.accent),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Include Lore tags", style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = includeLore,
                    onCheckedChange = { includeLore = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = extra.accent),
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = extra.card,
                border = BorderStroke(1.dp, extra.cardBorder),
                modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 240.dp),
            ) {
                Text(
                    text = exported,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinePillChip(
                    onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText(session.title, exported))
                        onCopied()
                    },
                    modifier = Modifier.weight(1f).height(48.dp).testTag("export_copy_button"),
                ) {
                    Icon(Icons.Rounded.ContentCopy, null, tint = extra.accent, modifier = Modifier.size(18.dp))
                    Text("Copy", style = MaterialTheme.typography.labelLarge)
                }
                GlowPillButton(
                    text = "Share Story",
                    leadingContent = { Icon(Icons.Rounded.Share, null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.weight(1.3f).testTag("export_share_button"),
                    onClick = {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, session.title)
                            putExtra(Intent.EXTRA_TEXT, exported)
                        }
                        context.startActivity(Intent.createChooser(intent, "Share Story"))
                    },
                )
            }
        }
    }
}
