package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.window.Dialog
import androidx.core.graphics.toColorInt
import com.example.data.ChatFolder
import com.example.data.FOLDER_COLORS
import com.example.data.WorldbookEngine
import com.example.data.WorldbookEntry
import com.example.ui.theme.LocalLoreColors

@Composable
fun WorldbookDryRunDialog(
    entries: List<WorldbookEntry>,
    onDismiss: () -> Unit,
) {
    val extra = LocalLoreColors.current
    var sampleInput by remember { mutableStateOf("") }
    val result = remember(entries, sampleInput) {
        WorldbookEngine.match(entries = entries, recentMessages = emptyList(), latestInput = sampleInput)
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Science, null, tint = extra.accent)
                        Text("Lore Dry-Run Tester", style = MaterialTheme.typography.titleMedium)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Close") }
                }

                OutlinedTextField(
                    value = sampleInput,
                    onValueChange = { sampleInput = it },
                    label = { Text("Sample chat message") },
                    placeholder = { Text("Type keywords to test AND / NOT / whole-word rules…") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("dry_run_input"),
                )

                Text(
                    text = "${result.triggeredTitles.size} of ${entries.size} entries triggered",
                    style = MaterialTheme.typography.labelLarge,
                    color = extra.accent,
                )

                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false).heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(result.traces, key = { it.entry.id.ifBlank { it.entry.title } }) { trace ->
                        val bg = if (trace.matched) Color(0xFF14532D).copy(alpha = 0.25f) else extra.card
                        val border = if (trace.matched) Color(0xFF4ADE80).copy(alpha = 0.6f) else extra.cardBorder
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = bg,
                            border = BorderStroke(1.dp, border),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(trace.entry.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = if (trace.matched) "TRIGGERED" else "SKIPPED",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (trace.matched) Color(0xFF4ADE80) else extra.textSecondary,
                                    )
                                }
                                Text(trace.reason, style = MaterialTheme.typography.bodySmall, color = extra.textSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FolderCreateDialog(
    onDismiss: () -> Unit,
    onSave: (name: String, colorHex: String) -> Unit,
) {
    val extra = LocalLoreColors.current
    var name by remember { mutableStateOf("") }
    var colorHex by remember { mutableStateOf(FOLDER_COLORS.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("New Chat Folder") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(50) },
                    label = { Text("Folder Name") },
                    placeholder = { Text("e.g. Fantasy Arc, Cozy Slice of Life") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().testTag("folder_name_input"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FOLDER_COLORS.forEach { hex ->
                        val parsed = Color(hex.toColorInt())
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(parsed)
                                .border(
                                    width = if (colorHex == hex) 3.dp else 1.dp,
                                    color = if (colorHex == hex) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.25f),
                                    shape = CircleShape,
                                )
                                .clickable { colorHex = hex },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name.trim(), colorHex) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("save_folder_button"),
            ) { Text("Create", color = extra.accent) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = extra.textSecondary) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveToFolderSheet(
    folders: List<ChatFolder>,
    currentFolderId: String?,
    onDismiss: () -> Unit,
    onSelectFolder: (String?) -> Unit,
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
            Text("Move to Folder", style = MaterialTheme.typography.headlineSmall)
            CosmicCard(
                borderColor = if (currentFolderId == null) extra.accent else null,
                onClick = { onSelectFolder(null) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("No Folder (Unfiled)", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(14.dp))
            }
            folders.forEach { folder ->
                val tint = runCatching { Color(folder.colorHex.toColorInt()) }.getOrElse { extra.accent }
                CosmicCard(
                    borderColor = if (currentFolderId == folder.id) tint else null,
                    onClick = { onSelectFolder(folder.id) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Rounded.Folder, null, tint = tint)
                        Text(folder.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        if (currentFolderId == folder.id) {
                            Icon(Icons.Rounded.Check, null, tint = tint, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
