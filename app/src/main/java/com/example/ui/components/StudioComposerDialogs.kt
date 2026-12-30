package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.StudioMode
import com.example.ui.theme.LocalLoreColors
import java.text.NumberFormat

fun readClipboardText(context: Context): String {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
    val clip = cm.primaryClip ?: return ""
    if (clip.itemCount <= 0) return ""
    val parts = buildList {
        for (i in 0 until clip.itemCount) {
            val coerced = clip.getItemAt(i).coerceToText(context)?.toString().orEmpty()
            if (coerced.isNotEmpty()) add(coerced)
        }
    }
    return parts.joinToString("\n")
}

fun copyToClipboard(context: Context, label: String, text: String, silent: Boolean = false) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    if (!silent) {
        val formatted = NumberFormat.getIntegerInstance().format(text.length)
        Toast.makeText(context, "Copied $formatted chars", Toast.LENGTH_SHORT).show()
    }
}

fun formatCharWordSummary(text: String): String {
    val chars = NumberFormat.getIntegerInstance().format(text.length)
    val words = if (text.isBlank()) 0 else text.trim().split(Regex("\\s+")).size
    val wordsFmt = NumberFormat.getIntegerInstance().format(words)
    return "$chars chars · $wordsFmt words"
}

@Composable
fun StudioLargeTextDialog(
    text: String,
    isSending: Boolean,
    onTextChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onSend: () -> Unit,
) {
    val extra = LocalLoreColors.current
    val context = LocalContext.current
    val bgColor = if (extra.isDark) Color(0xFF0B0A14) else MaterialTheme.colorScheme.background

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(bgColor.copy(alpha = 0.98f))
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f).padding(start = 6.dp)) {
                    Text(
                        text = "Studio Large Text Editor",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = formatCharWordSummary(text),
                        style = MaterialTheme.typography.labelSmall,
                        color = extra.accent,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("studio_large_editor_close"),
                ) {
                    Icon(Icons.Rounded.Close, "Close editor", tint = MaterialTheme.colorScheme.onSurface)
                }
            }

            // Clipboard toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinePillChip(
                    onClick = {
                        val pasted = readClipboardText(context)
                        if (pasted.isEmpty()) {
                            Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                        } else {
                            val next = if (text.isBlank()) pasted else "$text\n\n$pasted"
                            onTextChange(next)
                            val fmt = NumberFormat.getIntegerInstance().format(pasted.length)
                            Toast.makeText(context, "Pasted $fmt chars", Toast.LENGTH_SHORT).show()
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    modifier = Modifier.testTag("studio_large_paste_button"),
                ) {
                    Icon(Icons.Rounded.ContentPaste, null, tint = extra.accent, modifier = Modifier.size(16.dp))
                    Text("Paste", style = MaterialTheme.typography.labelMedium)
                }

                OutlinePillChip(
                    onClick = {
                        if (text.isNotBlank()) {
                            copyToClipboard(context, "LoreChat Studio draft", text)
                        }
                    },
                    enabled = text.isNotBlank(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    modifier = Modifier.testTag("studio_large_copy_button"),
                ) {
                    Icon(Icons.Rounded.ContentCopy, null, tint = extra.textSecondary, modifier = Modifier.size(16.dp))
                    Text("Copy all", style = MaterialTheme.typography.labelMedium)
                }

                OutlinePillChip(
                    onClick = { onTextChange("") },
                    enabled = text.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    modifier = Modifier.testTag("studio_large_clear_button"),
                ) {
                    Icon(Icons.Rounded.DeleteSweep, null, tint = extra.textSecondary, modifier = Modifier.size(16.dp))
                    Text("Clear", style = MaterialTheme.typography.labelMedium)
                }
            }

            Spacer(Modifier.height(8.dp))

            // Full-height scrollable editor
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = extra.card.copy(alpha = if (extra.isDark) 0.56f else 0.85f),
                border = BorderStroke(1.dp, extra.cardBorder),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                ) {
                    BasicTextField(
                        value = text,
                        onValueChange = onTextChange,
                        cursorBrush = SolidColor(extra.accent),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 23.sp,
                        ),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("studio_large_text_input"),
                        decorationBox = { inner ->
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (text.isEmpty()) {
                                    Text(
                                        text = "Paste a full character sheet, Google Doc, lore dump, or write a detailed prompt…\n\nTip: tell Studio whether you want it to analyze your text or convert it into editable bot fields.",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = extra.textSecondary,
                                    )
                                }
                                inner()
                            }
                        },
                    )
                }
            }

            // Bottom action bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, extra.cardBorder),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .testTag("studio_large_done_button")
                        .clickable(onClick = onDismiss),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "Done",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                GlowPillButton(
                    text = "Send to Studio",
                    enabled = text.isNotBlank() && !isSending,
                    leadingContent = {
                        Icon(Icons.Rounded.ArrowUpward, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    },
                    onClick = onSend,
                    modifier = Modifier
                        .weight(1.35f)
                        .testTag("studio_large_send_button"),
                )
            }
        }
    }
}

@Composable
fun StudioModePickerDialog(
    selectedMode: StudioMode,
    onSelect: (StudioMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val extra = LocalLoreColors.current

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = if (extra.isDark) Color(0xFF141122) else MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.32f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            text = "Studio Intelligence",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Choose how deeply LoreChat Agent reasons",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.textSecondary,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, "Close", tint = extra.textSecondary)
                    }
                }

                StudioMode.entries.forEach { mode ->
                    val isSelected = mode == selectedMode
                    val icon = when (mode) {
                        StudioMode.FAST -> Icons.Rounded.Bolt
                        StudioMode.BALANCED -> Icons.Rounded.AutoAwesome
                        StudioMode.DEEP -> Icons.Rounded.Psychology
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (isSelected) {
                            extra.accent.copy(alpha = if (extra.isDark) 0.22f else 0.14f)
                        } else {
                            extra.card.copy(alpha = if (extra.isDark) 0.60f else 0.85f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) extra.accent else extra.cardBorder,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .testTag("studio_mode_option_${mode.key.lowercase()}")
                            .clickable {
                                onSelect(mode)
                                onDismiss()
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (isSelected) extra.accent else extra.accent.copy(alpha = 0.14f),
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = if (isSelected) Color.White else extra.accent,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = extra.accent.copy(alpha = if (isSelected) 0.30f else 0.14f),
                                    ) {
                                        Text(
                                            text = mode.badge,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = extra.accent,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = mode.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extra.textSecondary,
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = extra.accent,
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

@Composable
fun RenameStudioSessionDialog(
    currentTitle: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val extra = LocalLoreColors.current
    var titleInput by remember(currentTitle) { mutableStateOf(currentTitle) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = if (extra.isDark) Color(0xFF141122) else MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.34f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Rename Studio Chat",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, "Close", tint = extra.textSecondary)
                    }
                }
                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it.take(120) },
                    label = { Text("Chat title") },
                    singleLine = true,
                    supportingText = { Text("${titleInput.length}/120") },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().testTag("rename_studio_input"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, extra.cardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .testTag("rename_studio_cancel_button")
                            .clickable(onClick = onDismiss),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Cancel",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    GlowPillButton(
                        text = "Save",
                        enabled = titleInput.isNotBlank(),
                        onClick = {
                            onConfirm(titleInput.trim())
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("rename_studio_save_button"),
                    )
                }
            }
        }
    }
}

@Composable
fun AskStudioPromptDialog(
    fieldLabel: String,
    hasExistingContent: Boolean,
    initialPrompt: String = "",
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    val extra = LocalLoreColors.current
    val context = LocalContext.current
    var promptText by remember(fieldLabel, initialPrompt) { mutableStateOf(initialPrompt) }

    val quickChips = remember(fieldLabel, hasExistingContent) {
        when (fieldLabel) {
            "Name" -> listOf(
                "Short & punchy",
                "Mythic / fantasy",
                "Modern & grounded",
                "Include a cool nickname",
            )
            "Intro" -> listOf(
                "Moodier atmosphere",
                "High-tension hook",
                "Cozy slow-burn setting",
                if (hasExistingContent) "Tighten & sharpen" else "Rich sensory detail",
            )
            "Description" -> listOf(
                "Describe the world/setting",
                "More vivid attire",
                "Deeper inner duality",
                "Sharper abilities",
                if (hasExistingContent) "Keep facts, polish prose" else "Gritty & grounded",
            )
            "Example dialogue" -> listOf(
                "Witty banter",
                "Cold then softening",
                "Action-heavy exchange",
                "Use {{user}} naturally",
            )
            "Welcome message" -> listOf(
                "Start mid-action",
                "Warm & inviting",
                "Mysterious cliffhanger",
                "Include {{user}}",
            )
            "Must-Do Rules" -> listOf(
                "Use exact roster names",
                "Match offense vs defense",
                "Track scores & stats",
                "Reference active lore",
            )
            "Limitations" -> listOf(
                "Never control {{user}}",
                "No out-of-character talk",
                "Avoid modern slang",
                "Stay calm, never beg",
            )
            "Worldbook" -> listOf(
                "Secret faction",
                "Key location & rules",
                "Power system / relic",
                "Rival or ally dossier",
            )
            else -> listOf("More vivid", "Concise & punchy")
        }
    }

    val placeholderText = remember(fieldLabel) {
        when (fieldLabel) {
            "Name" -> "e.g., A gritty cyberpunk surname, intimidating but easy to say…"
            "Intro" -> "e.g., Rain-soaked rooftop at midnight just before the heist goes wrong…"
            "Description" -> "e.g., Keep the scar and jacket color, make the personality more guarded…"
            "Example dialogue" -> "e.g., Show dry sarcasm under pressure and softer voice with friends…"
            "Welcome message" -> "e.g., Catching {{user}} sneaking into the archive after curfew…"
            "Must-Do Rules" -> "e.g., Always pull names from the correct offense/defense roster, track game clock and score…"
            "Limitations" -> "e.g., Never speak or act for {{user}}, avoid breaking lore, never reveal secrets immediately…"
            "Worldbook" -> "e.g., The underground market, key rules, slang, and who runs it…"
            else -> "Optional guidance for LoreChat Studio…"
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = if (extra.isDark) Color(0xFF141122) else MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.36f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = extra.accent.copy(alpha = 0.16f),
                        modifier = Modifier.size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = extra.accent,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ask Studio · $fieldLabel",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (hasExistingContent) {
                                "Guide how to revise it, or leave blank to polish"
                            } else {
                                "Add optional direction, or leave blank to draft"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.textSecondary,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, "Close", tint = extra.textSecondary)
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    quickChips.forEach { chip ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = extra.accent.copy(alpha = if (extra.isDark) 0.12f else 0.10f),
                            border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.34f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    promptText = if (promptText.isBlank()) {
                                        chip
                                    } else if (!promptText.contains(chip, ignoreCase = true)) {
                                        "${promptText.trimEnd('.', ' ', ',')}, ${chip.lowercase()}"
                                    } else {
                                        promptText
                                    }.take(6000)
                                },
                        ) {
                            Text(
                                text = chip,
                                style = MaterialTheme.typography.labelMedium,
                                color = extra.accent,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = promptText,
                    onValueChange = { promptText = it.take(6000) },
                    placeholder = {
                        Text(placeholderText, color = extra.textSecondary, style = MaterialTheme.typography.bodyMedium)
                    },
                    minLines = 3,
                    maxLines = 6,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ask_studio_prompt_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    val pasted = readClipboardText(context)
                                    if (!pasted.isNullOrBlank()) {
                                        promptText = (if (promptText.isBlank()) pasted else "$promptText\n$pasted").take(6000)
                                    } else {
                                        Toast.makeText(context, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                                    }
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(Icons.Rounded.ContentPaste, null, tint = extra.accent, modifier = Modifier.size(14.dp))
                                Text("Paste", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        if (promptText.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { promptText = "" },
                            ) {
                                Text(
                                    "Clear",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = extra.textSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = "${promptText.length}/2000",
                        style = MaterialTheme.typography.labelSmall,
                        color = extra.textSecondary,
                    )
                }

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
                            .testTag("ask_studio_cancel_button")
                            .clickable(onClick = onDismiss),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("Cancel", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    GlowPillButton(
                        text = "Generate",
                        leadingContent = {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        },
                        onClick = {
                            onSubmit(promptText.trim())
                            onDismiss()
                        },
                        modifier = Modifier
                            .weight(1.3f)
                            .testTag("ask_studio_generate_button"),
                    )
                }
            }
        }
    }
}

