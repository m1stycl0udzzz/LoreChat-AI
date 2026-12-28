package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ChatSession
import com.example.ui.theme.LocalLoreColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatVersionHistorySheet(
    activeSession: ChatSession,
    pastChats: List<ChatSession>,
    onDismiss: () -> Unit,
    onStartFresh: () -> Unit,
    onRevert: (ChatSession) -> Unit,
    onDelete: (String) -> Unit,
) {
    val extra = LocalLoreColors.current
    var confirmRevertTarget by remember { mutableStateOf<ChatSession?>(null) }
    var confirmDeleteTarget by remember { mutableStateOf<ChatSession?>(null) }
    var showFreshConfirm by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(extra.accent.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = extra.accent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Column {
                        Text(
                            text = "Version History",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                        )
                        Text(
                            text = "Past chats with ${activeSession.title}",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.textSecondary,
                        )
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Close, "Close", tint = extra.textSecondary, modifier = Modifier.size(20.dp))
                }
            }

            // Fresh Conversation Card / Callout
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = extra.accent.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(extra.accent.copy(alpha = 0.25f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = extra.accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Fresh Conversation",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                        )
                        Text(
                            text = "Wipe bot memory & save this chat to history",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.textSecondary,
                        )
                    }
                    FilledTonalButton(
                        onClick = { showFreshConfirm = true },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = extra.accent.copy(alpha = 0.28f),
                            contentColor = Color.White,
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("version_history_fresh_button"),
                    ) {
                        Text("Fresh", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // Current Active Conversation
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "CURRENT ACTIVE CHAT",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                    color = extra.accent,
                )
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF131122),
                    border = BorderStroke(1.5.dp, extra.accent.copy(alpha = 0.75f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = activeSession.title,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = extra.accent.copy(alpha = 0.20f),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Rounded.Check, null, tint = extra.accent, modifier = Modifier.size(12.dp))
                                    Text(
                                        text = "Active",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extra.accent,
                                    )
                                }
                            }
                        }
                        Text(
                            text = "${activeSession.messageCount} messages · ${activeSession.pinnedMemories.size} memories",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.textSecondary,
                        )
                        if (activeSession.lastMessagePreview.isNotBlank()) {
                            Text(
                                text = activeSession.lastMessagePreview,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = extra.cardBorder.copy(alpha = 0.6f), modifier = Modifier.padding(vertical = 4.dp))

            // Past Conversations
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "PAST CONVERSATIONS (${pastChats.size})",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp),
                    color = extra.textSecondary,
                )

                if (pastChats.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF100E1C).copy(alpha = 0.60f),
                        border = BorderStroke(1.dp, extra.cardBorder.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Rounded.History, null, tint = extra.textSecondary, modifier = Modifier.size(28.dp))
                            Text(
                                text = "No past conversations yet",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                            )
                            Text(
                                text = "Tap 'Fresh Conversation' whenever you want to wipe memory and save your story.",
                                style = MaterialTheme.typography.bodySmall,
                                color = extra.textSecondary,
                            )
                        }
                    }
                } else {
                    pastChats.forEachIndexed { index, pastChat ->
                        val dateFormatted = remember(pastChat.updatedAt) {
                            val seconds = pastChat.updatedAt?.seconds
                            if (seconds != null) {
                                val df = SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault())
                                df.format(Date(seconds * 1000L))
                            } else {
                                "Past session #${pastChats.size - index}"
                            }
                        }
                        val titleLabel = pastChat.branchLabel.ifBlank {
                            "Chat #${pastChats.size - index} ($dateFormatted)"
                        }

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF110F20),
                            border = BorderStroke(1.dp, extra.cardBorder.copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = titleLabel,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = dateFormatted,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = extra.textSecondary,
                                        )
                                    }
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = Color.White.copy(alpha = 0.08f),
                                    ) {
                                        Text(
                                            text = "${pastChat.messageCount} msgs",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.85f),
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                    if (pastChat.pinnedMemories.isNotEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = extra.accent.copy(alpha = 0.16f),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            ) {
                                                Icon(Icons.Rounded.Bookmark, null, tint = extra.accent, modifier = Modifier.size(11.dp))
                                                Text(
                                                    text = "${pastChat.pinnedMemories.size} memories",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = extra.accent,
                                                )
                                            }
                                        }
                                    }
                                }

                                if (pastChat.lastMessagePreview.isNotBlank()) {
                                    Text(
                                        text = pastChat.lastMessagePreview,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.82f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                // Actions row: Revert or Delete
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    IconButton(
                                        onClick = { confirmDeleteTarget = pastChat },
                                        modifier = Modifier.size(36.dp).testTag("delete_past_chat_${pastChat.id}"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete past chat",
                                            tint = extra.danger,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }

                                    Spacer(Modifier.width(8.dp))

                                    FilledTonalButton(
                                        onClick = { confirmRevertTarget = pastChat },
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = extra.accent.copy(alpha = 0.22f),
                                            contentColor = Color.White,
                                        ),
                                        shape = RoundedCornerShape(999.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("revert_past_chat_${pastChat.id}"),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.Undo,
                                                contentDescription = null,
                                                tint = extra.accent,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Text(
                                                text = "Revert",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color.White,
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

    // Confirm Start Fresh Dialog
    if (showFreshConfirm) {
        AlertDialog(
            onDismissRequest = { showFreshConfirm = false },
            icon = { Icon(Icons.Rounded.AutoAwesome, null, tint = extra.accent) },
            title = { Text("Start Fresh Conversation?") },
            text = {
                Text("Your current conversation will be safely saved in Version History, and the bot's memory, auto-summary, and messages will be completely wiped clean so you can start a brand new story.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showFreshConfirm = false
                        onDismiss()
                        onStartFresh()
                    },
                    modifier = Modifier.testTag("confirm_fresh_conversation_button"),
                ) {
                    Text("Start Fresh", color = extra.accent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showFreshConfirm = false }) {
                    Text("Cancel", color = extra.textSecondary)
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    // Confirm Revert Dialog
    confirmRevertTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmRevertTarget = null },
            icon = { Icon(Icons.AutoMirrored.Rounded.Undo, null, tint = extra.accent) },
            title = { Text("Revert to this Conversation?") },
            text = {
                Text("Your current active chat will be automatically saved in Version History so nothing is lost, and the conversation with ${activeSession.title} will be restored to this previous version.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val selected = target
                        confirmRevertTarget = null
                        onDismiss()
                        onRevert(selected)
                    },
                    modifier = Modifier.testTag("confirm_revert_button"),
                ) {
                    Text("Revert Now", color = extra.accent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmRevertTarget = null }) {
                    Text("Cancel", color = extra.textSecondary)
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }

    // Confirm Delete Dialog
    confirmDeleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmDeleteTarget = null },
            icon = { Icon(Icons.Rounded.Warning, null, tint = extra.danger) },
            title = { Text("Delete Past Conversation?") },
            text = {
                Text("Are you sure you want to permanently delete this past conversation from Version History? This cannot be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = target.id
                        confirmDeleteTarget = null
                        onDelete(id)
                    },
                    modifier = Modifier.testTag("confirm_delete_past_chat_button"),
                ) {
                    Text("Delete", color = extra.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteTarget = null }) {
                    Text("Cancel", color = extra.textSecondary)
                }
            },
            containerColor = MaterialTheme.colorScheme.surface,
        )
    }
}
