package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.CharacterCard
import com.example.data.STICKY_UNTIL_MANUAL
import com.example.data.STICKY_UNTIL_REPLACED
import com.example.data.WorldbookEntry
import com.example.ui.theme.LocalLoreColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WorldbookViewerSheet(
    sessionTitle: String,
    isGroup: Boolean,
    members: List<CharacterCard>,
    entries: List<WorldbookEntry>,
    worldbookCharacterIds: Map<String, String>,
    disabledEntryIds: Set<String>,
    activePersistentEntryIds: Set<String> = emptySet(),
    activeStickyEntryIds: Set<String> = emptySet(),
    snoozedEntryIds: Set<String> = emptySet(),
    currentUserId: String,
    initialFocusEntryId: String? = null,
    onDismiss: () -> Unit,
    onCopied: () -> Unit,
    onToggleEntryForChat: (entryId: String, enabled: Boolean) -> Unit,
    onSnoozeUntilNextKeyword: (entryId: String) -> Unit = {},
    onEditOwnerWorldbook: (CharacterCard) -> Unit,
) {
    val extra = LocalLoreColors.current
    val context = LocalContext.current

    // Non-owners only inspect globally enabled entries;
    // owners can browse all of their entries (with globally disabled ones clearly badged).
    // Anyone can disable/re-enable visible entries strictly for ONLY their own chat.
    val visibleEntries = remember(entries, currentUserId) {
        entries.filter { it.enabled || it.ownerId == currentUserId }
    }
    val activeInChatCount = remember(visibleEntries, disabledEntryIds) {
        visibleEntries.count { it.enabled && it.id !in disabledEntryIds }
    }
    val ownedMembers = remember(members, currentUserId) {
        members.filter { it.ownerId == currentUserId }
    }
    val membersById = remember(members) { members.associateBy { it.id } }

    fun ownerCharacterFor(entry: WorldbookEntry): CharacterCard? {
        val mappedId = worldbookCharacterIds[entry.id]
        return if (!mappedId.isNullOrBlank()) {
            membersById[mappedId]
        } else {
            members.firstOrNull { it.ownerId == entry.ownerId }
        }
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedMemberId by remember { mutableStateOf<String?>(null) }

    val characterFilterOptions = remember(visibleEntries, members, worldbookCharacterIds) {
        val counts = mutableMapOf<String, Int>()
        visibleEntries.forEach { entry ->
            val charId = ownerCharacterFor(entry)?.id
            if (!charId.isNullOrBlank()) {
                counts[charId] = (counts[charId] ?: 0) + 1
            }
        }
        members.filter { (counts[it.id] ?: 0) > 0 }.map { it to (counts[it.id] ?: 0) }
    }

    val filteredEntries = remember(visibleEntries, searchQuery, selectedMemberId, members, worldbookCharacterIds) {
        val q = searchQuery.trim().lowercase()
        visibleEntries.filter { entry ->
            val matchesMember = selectedMemberId == null || ownerCharacterFor(entry)?.id == selectedMemberId
            val matchesQuery = q.isEmpty() ||
                entry.title.lowercase().contains(q) ||
                entry.content.lowercase().contains(q) ||
                entry.keywords.any { it.lowercase().contains(q) }
            matchesMember && matchesQuery
        }
    }

    val expandedMap = remember(visibleEntries, initialFocusEntryId) {
        mutableStateMapOf<String, Boolean>().apply {
            if (!initialFocusEntryId.isNullOrBlank()) {
                put(initialFocusEntryId, true)
            } else if (visibleEntries.size <= 2) {
                visibleEntries.forEach { put(it.id, true) }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = extra.accent.copy(alpha = 0.16f),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = extra.accent, modifier = Modifier.size(21.dp))
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Worldbook",
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = extra.accent.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.38f)),
                            modifier = Modifier.testTag("worldbook_viewer_readonly_badge"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Rounded.Visibility, null, tint = extra.accent, modifier = Modifier.size(12.dp))
                                Text(
                                    text = "View only",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extra.accent,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    Text(
                        text = "$sessionTitle · $activeInChatCount/${visibleEntries.size} active in this chat",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("worldbook_viewer_close_button"),
                ) {
                    Icon(Icons.Rounded.Close, "Close worldbook viewer")
                }
            }

            if (visibleEntries.isNotEmpty()) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search lore, keywords, or locations…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, "Search", tint = extra.accent) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = extra.accent,
                        unfocusedBorderColor = extra.cardBorder,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("worldbook_viewer_search"),
                )
            }

            if (isGroup && characterFilterOptions.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinePillChip(
                        selected = selectedMemberId == null,
                        onClick = { selectedMemberId = null },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text("All (${visibleEntries.size})", style = MaterialTheme.typography.labelMedium)
                    }
                    characterFilterOptions.forEach { (char, count) ->
                        OutlinePillChip(
                            selected = selectedMemberId == char.id,
                            onClick = { selectedMemberId = char.id },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text("${char.name} ($count)", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            if (visibleEntries.isEmpty()) {
                CosmicCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("No Worldbook Lore Yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (ownedMembers.isNotEmpty()) {
                                "You haven't added any worldbook entries to this bot yet. Open the Worldbook editor below to write lore, locations, and rules."
                            } else {
                                "This character doesn't have any public worldbook lore published yet."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.textSecondary,
                        )
                    }
                }
            } else if (filteredEntries.isEmpty()) {
                CosmicCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No worldbook entries match \"$searchQuery\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = 440.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(filteredEntries, key = { it.id.ifBlank { "${it.sortOrder}_${it.title}" } }) { entry ->
                        val isExpanded = expandedMap[entry.id] == true || searchQuery.isNotBlank()
                        val ownerChar = ownerCharacterFor(entry)
                        val isEnabledInChat = entry.enabled && entry.id !in disabledEntryIds
                        val isSnoozed = isEnabledInChat && entry.id in snoozedEntryIds
                        val isLockedActive = isEnabledInChat && !isSnoozed && entry.id in activePersistentEntryIds
                        val isStickyActive = isEnabledInChat && !isSnoozed && !isLockedActive && entry.id in activeStickyEntryIds
                        WorldbookViewerEntryCard(
                            entry = entry,
                            ownerCharacterName = if (isGroup) ownerChar?.name else null,
                            isEnabledInChat = isEnabledInChat,
                            isSnoozed = isSnoozed,
                            isLockedActive = isLockedActive,
                            isStickyActive = isStickyActive,
                            isGloballyDisabled = !entry.enabled,
                            canToggleForChat = entry.enabled && entry.id.isNotBlank(),
                            expanded = isExpanded,
                            onToggleExpand = { expandedMap[entry.id] = !(expandedMap[entry.id] ?: false) },
                            onToggleForChat = { enabled -> onToggleEntryForChat(entry.id, enabled) },
                            onSnoozeUntilNextKeyword = { onSnoozeUntilNextKeyword(entry.id) },
                            onCopy = {
                                val textToCopy = buildString {
                                    append(entry.title.ifBlank { "Worldbook Entry" })
                                    if (entry.content.isNotBlank()) {
                                        append("\n\n")
                                        append(entry.content)
                                    }
                                }
                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cb.setPrimaryClip(ClipData.newPlainText(entry.title.ifBlank { "Lore" }, textToCopy))
                                onCopied()
                            },
                        )
                    }
                }
            }

            HorizontalDivider(color = extra.cardBorder)

            // Strict permissions boundary: anyone can toggle entries on/off for ONLY their chat; only owners can edit lore.
            if (ownedMembers.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = extra.card,
                    border = BorderStroke(1.dp, extra.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("worldbook_viewer_owner_notice"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Rounded.Lock, null, tint = extra.textSecondary, modifier = Modifier.size(16.dp))
                        Text(
                            text = "Viewing mode · Switches only affect this chat. Only the bot's owner can edit lore.",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.textSecondary,
                        )
                    }
                }
            } else if (ownedMembers.size == 1) {
                val ownedBot = ownedMembers.first()
                GlowPillButton(
                    text = "Edit Worldbook",
                    leadingContent = { Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(18.dp)) },
                    onClick = { onEditOwnerWorldbook(ownedBot) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("worldbook_viewer_edit_button"),
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Your bots in this chat (only owners can edit):",
                        style = MaterialTheme.typography.labelMedium,
                        color = extra.textSecondary,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ownedMembers.forEach { ownedBot ->
                            OutlinePillChip(
                                selected = true,
                                onClick = { onEditOwnerWorldbook(ownedBot) },
                                modifier = Modifier.testTag("worldbook_viewer_edit_${ownedBot.id}"),
                            ) {
                                Icon(Icons.Rounded.Edit, null, tint = extra.accent, modifier = Modifier.size(15.dp))
                                Text("Edit ${ownedBot.name}", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorldbookViewerEntryCard(
    entry: WorldbookEntry,
    ownerCharacterName: String?,
    isEnabledInChat: Boolean,
    isSnoozed: Boolean,
    isLockedActive: Boolean,
    isStickyActive: Boolean,
    isGloballyDisabled: Boolean,
    canToggleForChat: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onToggleForChat: (Boolean) -> Unit,
    onSnoozeUntilNextKeyword: () -> Unit,
    onCopy: () -> Unit,
) {
    val extra = LocalLoreColors.current
    val hasLongContent = entry.content.length > 220 || entry.content.lines().size > 4 || entry.keywords.size > 4

    CosmicCard(
        cornerRadius = 16.dp,
        borderColor = when {
            !isEnabledInChat -> extra.cardBorder
            expanded -> extra.accent.copy(alpha = 0.48f)
            else -> null
        },
        onClick = onToggleExpand,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .testTag("worldbook_viewer_entry_${entry.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = entry.title.ifBlank { "Untitled Entry" },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (isEnabledInChat) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                            },
                            maxLines = if (expanded) 3 else 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isGloballyDisabled) {
                            ViewerMetaPill(text = "Disabled by owner", isMuted = true)
                        } else if (!isEnabledInChat) {
                            ViewerMetaPill(text = "Off in this chat", isMuted = true)
                        } else if (isSnoozed) {
                            ViewerMetaPill(text = "Paused until keyword", isMuted = true)
                        } else if (isLockedActive) {
                            ViewerMetaPill(text = "Active (locked)", highlight = true)
                        } else if (isStickyActive) {
                            ViewerMetaPill(text = "Active (sticky)", highlight = true)
                        }
                    }
                    if (!ownerCharacterName.isNullOrBlank()) {
                        Text(
                            text = "From $ownerCharacterName",
                            style = MaterialTheme.typography.labelSmall,
                            color = extra.textSecondary,
                        )
                    }
                }
                if (canToggleForChat) {
                    Switch(
                        checked = isEnabledInChat,
                        onCheckedChange = onToggleForChat,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = androidx.compose.ui.graphics.Color.White,
                            checkedTrackColor = extra.accent,
                        ),
                        modifier = Modifier.testTag("worldbook_viewer_toggle_${entry.id}"),
                    )
                }
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier.testTag("worldbook_viewer_copy_${entry.id}"),
                ) {
                    Icon(Icons.Rounded.ContentCopy, "Copy worldbook entry", tint = extra.textSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onToggleExpand) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse entry" else "Expand entry",
                        tint = extra.accent,
                    )
                }
            }

            // Trigger & behavior pills (read-only)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(end = 8.dp),
            ) {
                if (entry.everyTurn) {
                    ViewerMetaPill(text = "Every turn", highlight = true)
                } else if (entry.keywords.isNotEmpty()) {
                    val shownKeywords = if (expanded) entry.keywords else entry.keywords.take(4)
                    shownKeywords.forEach { kw ->
                        ViewerMetaPill(text = kw, highlight = false)
                    }
                    if (!expanded && entry.keywords.size > 4) {
                        ViewerMetaPill(text = "+${entry.keywords.size - 4} more", isMuted = true)
                    }
                } else {
                    ViewerMetaPill(text = "Manual / no keywords", isMuted = true)
                }
                if (entry.wholeWord) {
                    ViewerMetaPill(text = "Whole-word", isMuted = true)
                }
                if (entry.stickyTurns > 0) {
                    val stickyLabel = when {
                        entry.stickyTurns >= STICKY_UNTIL_MANUAL -> "Sticky: until disabled"
                        entry.stickyTurns >= STICKY_UNTIL_REPLACED -> "Sticky: until next keyword"
                        else -> "Sticky: ${entry.stickyTurns} turns"
                    }
                    ViewerMetaPill(text = stickyLabel, highlight = true)
                }
            }

            // Full readable lore content
            if (entry.content.isNotBlank()) {
                SelectionContainer {
                    Text(
                        text = entry.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f),
                        maxLines = if (expanded) Int.MAX_VALUE else 4,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
                if (!expanded && hasLongContent) {
                    Text(
                        text = "Tap to read full entry (${entry.content.length} chars)",
                        style = MaterialTheme.typography.labelSmall,
                        color = extra.accent,
                    )
                }
            } else {
                Text(
                    text = "No description written for this entry.",
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary,
                )
            }

            if (canToggleForChat && isEnabledInChat && !entry.everyTurn && entry.keywords.isNotEmpty()) {
                if (isSnoozed) {
                    Text(
                        text = "Disabled for now — will automatically turn back on the next time a keyword is mentioned.",
                        style = MaterialTheme.typography.labelSmall,
                        color = extra.textSecondary,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                } else {
                    OutlinedButton(
                        onClick = onSnoozeUntilNextKeyword,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isLockedActive || isStickyActive) extra.accent.copy(alpha = 0.6f) else extra.cardBorder,
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (isLockedActive || isStickyActive) extra.accent else MaterialTheme.colorScheme.onSurface,
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .padding(end = 6.dp)
                            .testTag("worldbook_viewer_snooze_${entry.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PauseCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = if (isLockedActive || isStickyActive) "Disable until next keyword" else "Mute until next keyword",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerMetaPill(
    text: String,
    highlight: Boolean = false,
    isMuted: Boolean = false,
) {
    val extra = LocalLoreColors.current
    val bg = when {
        highlight -> extra.accent.copy(alpha = 0.18f)
        isMuted -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
        else -> extra.accentSecondary.copy(alpha = 0.14f)
    }
    val border = when {
        highlight -> extra.accent.copy(alpha = 0.45f)
        isMuted -> extra.cardBorder
        else -> extra.accentSecondary.copy(alpha = 0.35f)
    }
    val fg = when {
        highlight -> extra.accent
        isMuted -> extra.textSecondary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
        border = BorderStroke(0.8.dp, border),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}
