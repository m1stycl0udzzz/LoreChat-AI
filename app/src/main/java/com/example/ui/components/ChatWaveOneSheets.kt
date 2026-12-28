package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CharacterCard
import com.example.data.ChatMessage
import com.example.ui.theme.LocalLoreColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageActionsSheet(
    message: ChatMessage,
    isGenerating: Boolean,
    canExtractLore: Boolean = false,
    isPinnedMemory: Boolean = false,
    isMemoryFull: Boolean = false,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onRegenerate: () -> Unit,
    onContinue: () -> Unit,
    onTogglePinMemory: () -> Unit = {},
    onCopy: () -> Unit,
    onForkFromHere: () -> Unit = {},
    onExtractLore: () -> Unit = {},
    onRewindFromHere: () -> Unit,
    onDelete: () -> Unit,
) {
    val extra = LocalLoreColors.current
    val isBot = message.senderType == "BOT"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "${message.senderName}'s message",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            )
            HorizontalDivider(color = extra.cardBorder, modifier = Modifier.padding(bottom = 6.dp))

            SheetActionRow(
                icon = Icons.Rounded.Edit,
                label = "Edit message",
                tint = extra.accent,
                tag = "msg_action_edit",
                onClick = { onDismiss(); onEdit() },
            )
            if (isBot) {
                SheetActionRow(
                    icon = Icons.Rounded.Refresh,
                    label = "Regenerate new take",
                    subtitle = "Saves up to 5 swipeable variants",
                    tint = extra.accent,
                    enabled = !isGenerating,
                    tag = "msg_action_regenerate",
                    onClick = { onDismiss(); onRegenerate() },
                )
                SheetActionRow(
                    icon = Icons.Rounded.FastForward,
                    label = "Continue / expand reply",
                    tint = MaterialTheme.colorScheme.onSurface,
                    enabled = !isGenerating,
                    tag = "msg_action_continue",
                    onClick = { onDismiss(); onContinue() },
                )
            }
            SheetActionRow(
                icon = if (isPinnedMemory) Icons.Rounded.BookmarkAdded else Icons.Rounded.Bookmark,
                label = if (isPinnedMemory) "Unpin from memory" else "Pin as memory",
                subtitle = when {
                    isPinnedMemory -> "Saved in Story Memory · Tap to remove"
                    isMemoryFull -> "Story Memory is full (20/20)"
                    else -> "Save this message so the bot remembers it"
                },
                tint = extra.accent,
                enabled = isPinnedMemory || !isMemoryFull,
                tag = "msg_action_pin_memory",
                onClick = { onDismiss(); onTogglePinMemory() },
            )
            SheetActionRow(
                icon = Icons.Rounded.ContentCopy,
                label = "Copy text",
                tint = MaterialTheme.colorScheme.onSurface,
                tag = "msg_action_copy",
                onClick = { onDismiss(); onCopy() },
            )
            SheetActionRow(
                icon = Icons.AutoMirrored.Rounded.CallSplit,
                label = "Fork story from here",
                subtitle = "Create a new branch keeping messages up to here",
                tint = extra.accent,
                tag = "msg_action_fork",
                onClick = { onDismiss(); onForkFromHere() },
            )
            if (canExtractLore) {
                SheetActionRow(
                    icon = Icons.AutoMirrored.Rounded.MenuBook,
                    label = "Extract lore to Worldbook",
                    subtitle = "Review & confirm AI-drafted lore from this chat",
                    tint = extra.accent,
                    enabled = !isGenerating,
                    tag = "msg_action_extract_lore",
                    onClick = { onDismiss(); onExtractLore() },
                )
            }
            SheetActionRow(
                icon = Icons.Rounded.History,
                label = "Rewind from here",
                subtitle = "Delete this message and everything after",
                tint = MaterialTheme.colorScheme.onSurface,
                tag = "msg_action_rewind",
                onClick = { onDismiss(); onRewindFromHere() },
            )
            SheetActionRow(
                icon = Icons.Rounded.DeleteOutline,
                label = "Delete this message",
                tint = extra.danger,
                tag = "msg_action_delete",
                onClick = { onDismiss(); onDelete() },
            )
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    subtitle: String? = null,
    tint: Color,
    enabled: Boolean = true,
    tag: String,
    onClick: () -> Unit,
) {
    val extra = LocalLoreColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.45f)
            .clip(RoundedCornerShape(14.dp))
            .testTag(tag)
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = extra.textSecondary)
                }
            }
        }
    }
}

@Composable
fun EditMessageDialog(
    initialText: String,
    senderName: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val extra = LocalLoreColors.current
    var text by remember(initialText) { mutableStateOf(initialText) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0912).copy(alpha = 0.88f))
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(16.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Edit, null, tint = extra.accent, modifier = Modifier.size(18.dp))
                            Text("Edit $senderName's message", style = MaterialTheme.typography.titleMedium)
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, "Cancel", tint = extra.textSecondary, modifier = Modifier.size(18.dp))
                        }
                    }

                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.take(12_000) },
                        minLines = 4,
                        maxLines = 10,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = extra.accent,
                            unfocusedBorderColor = extra.cardBorder,
                            focusedContainerColor = extra.card.copy(alpha = 0.4f),
                            unfocusedContainerColor = extra.card.copy(alpha = 0.2f),
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("edit_message_input"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text("Cancel", color = extra.textSecondary)
                        }
                        Spacer(Modifier.width(8.dp))
                        GlowPillButton(
                            text = "Save",
                            enabled = text.isNotBlank(),
                            leadingContent = { Icon(Icons.Rounded.Check, null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("edit_message_save_button"),
                            onClick = { onSave(text) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupCastManagerSheet(
    currentMembers: List<CharacterCard>,
    candidates: List<CharacterCard>,
    initialMutedIds: List<String>,
    initialUserMuted: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (members: List<CharacterCard>, mutedIds: List<String>, userMuted: Boolean) -> Unit,
) {
    val extra = LocalLoreColors.current
    val allPool = remember(currentMembers, candidates) {
        (currentMembers + candidates).distinctBy { it.id }
    }
    val selectedIds = remember { mutableStateListOf<String>().apply { addAll(currentMembers.map { it.id }) } }
    val mutedIds = remember { mutableStateListOf<String>().apply { addAll(initialMutedIds) } }
    var userMuted by remember { mutableStateOf(initialUserMuted) }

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
                .padding(bottom = 24.dp),
        ) {
            Text("Manage Group Cast", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Add or remove bots (2–9, up to 10 with you) and mute anyone who stepped out of the scene.",
                style = MaterialTheme.typography.bodySmall,
                color = extra.textSecondary,
            )
            Spacer(Modifier.height(12.dp))

            // Mute Yourself toggle card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (userMuted) extra.accent.copy(alpha = 0.14f) else extra.card,
                border = BorderStroke(1.dp, if (userMuted) extra.accent.copy(alpha = 0.65f) else extra.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { userMuted = !userMuted }
                    .testTag("cast_mute_self_card"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (userMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                        contentDescription = null,
                        tint = if (userMuted) extra.textSecondary else extra.accent,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (userMuted) "You are muted" else "You are in the scene",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (userMuted) "Bots won't talk to you and will interact with each other" else "Tap to step out so bots talk among themselves",
                            style = MaterialTheme.typography.labelSmall,
                            color = extra.textSecondary,
                        )
                    }
                    Icon(
                        imageVector = if (userMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                        contentDescription = if (userMuted) "Unmute yourself" else "Mute yourself",
                        tint = if (userMuted) extra.danger else extra.accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(allPool, key = { it.id }) { bot ->
                    val isInCast = bot.id in selectedIds
                    val isMuted = bot.id in mutedIds
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isInCast) extra.accent.copy(alpha = 0.12f) else extra.card,
                        border = BorderStroke(1.dp, if (isInCast) extra.accent.copy(alpha = 0.6f) else extra.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                if (isInCast) {
                                    if (selectedIds.size > 2) {
                                        selectedIds.remove(bot.id)
                                        mutedIds.remove(bot.id)
                                    }
                                } else if (selectedIds.size < 9) {
                                    selectedIds.add(bot.id)
                                }
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PortraitArt(
                                name = bot.name,
                                portraitStyle = bot.portraitStyle,
                                portraitData = bot.avatarData ?: bot.portraitData,
                                letterSize = 18.sp,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .alpha(if (isMuted) 0.45f else 1f),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bot.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = when {
                                        !isInCast -> "Tap to invite"
                                        isMuted -> "Muted · skipped in Auto"
                                        else -> "Active in scene"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isMuted) extra.textSecondary else extra.accent,
                                )
                            }
                            if (isInCast) {
                                IconButton(
                                    onClick = {
                                        if (isMuted) mutedIds.remove(bot.id) else mutedIds.add(bot.id)
                                    },
                                    modifier = Modifier.testTag("cast_mute_${bot.id}"),
                                ) {
                                    Icon(
                                        imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                                        contentDescription = if (isMuted) "Unmute ${bot.name}" else "Mute ${bot.name}",
                                        tint = if (isMuted) extra.textSecondary else extra.accent,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Checkbox(
                                checked = isInCast,
                                onCheckedChange = { checked ->
                                    if (!checked && selectedIds.size > 2) {
                                        selectedIds.remove(bot.id)
                                        mutedIds.remove(bot.id)
                                    } else if (checked && selectedIds.size < 9 && bot.id !in selectedIds) {
                                        selectedIds.add(bot.id)
                                    }
                                },
                                colors = CheckboxDefaults.colors(checkedColor = extra.accent),
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            GlowPillButton(
                text = "Save Cast (${selectedIds.size}/9)",
                enabled = selectedIds.size >= 2,
                leadingContent = { Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp)) },
                modifier = Modifier.fillMaxWidth().testTag("save_group_cast_button"),
                onClick = {
                    val chosen = selectedIds.mapNotNull { id -> allPool.firstOrNull { it.id == id } }
                    onSave(chosen, mutedIds.toList(), userMuted)
                },
            )
        }
    }
}
