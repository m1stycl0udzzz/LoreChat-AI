package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ExampleConversationPair
import com.example.data.formatExampleConversations
import com.example.data.parseExampleConversations
import com.example.ui.theme.LocalLoreColors

@Composable
fun ExampleConversationsDialog(
    botName: String,
    initialRaw: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val extra = LocalLoreColors.current
    val pairs = remember(initialRaw) {
        val parsed = parseExampleConversations(initialRaw)
        mutableStateListOf<ExampleConversationPair>().apply {
            if (parsed.isEmpty()) add(ExampleConversationPair())
            else addAll(parsed)
        }
    }
    val safeBotName = botName.trim().ifBlank { "Bot" }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        CosmicBackdrop {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    Text(
                        text = "Example conversations",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    // Info banner matching Reference Image 1
                    item(key = "banner") {
                        CosmicCard(cornerRadius = 18.dp, modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    tint = extra.accent,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "Let the bot better imitate the text structure and speaking style you expect.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    itemsIndexed(pairs, key = { _, p -> p.id }) { index, pair ->
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            // User message bubble (Right aligned, accent surface)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = extra.accent,
                                    modifier = Modifier.widthIn(min = 160.dp, max = 300.dp),
                                ) {
                                    BasicTextField(
                                        value = pair.userText,
                                        onValueChange = { v ->
                                            pairs[index] = pair.copy(userText = v.take(600))
                                        },
                                        cursorBrush = SolidColor(Color.White),
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = Color.White),
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                        decorationBox = { inner ->
                                            if (pair.userText.isEmpty()) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Edit,
                                                        null,
                                                        tint = Color.White.copy(alpha = 0.8f),
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Text(
                                                        "Start the conversation…",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = Color.White.copy(alpha = 0.8f),
                                                    )
                                                }
                                            }
                                            inner()
                                        },
                                    )
                                }
                            }

                            // Bot reply bubble (Left aligned, card surface) + delete icon
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = extra.card,
                                    border = BorderStroke(1.dp, extra.cardBorder),
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp),
                                ) {
                                    BasicTextField(
                                        value = pair.botText,
                                        onValueChange = { v ->
                                            pairs[index] = pair.copy(botText = v.take(1000))
                                        },
                                        cursorBrush = SolidColor(extra.accent),
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                                            color = MaterialTheme.colorScheme.onSurface,
                                        ),
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                        decorationBox = { inner ->
                                            if (pair.botText.isEmpty()) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.Edit,
                                                        null,
                                                        tint = extra.textSecondary,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Text(
                                                        "$safeBotName reply…",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = extra.textSecondary,
                                                    )
                                                }
                                            }
                                            inner()
                                        },
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (pairs.size > 1) pairs.removeAt(index)
                                        else pairs[0] = ExampleConversationPair()
                                    },
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete conversation",
                                        tint = extra.textSecondary,
                                    )
                                }
                            }

                            if (index < pairs.lastIndex) {
                                Spacer(Modifier.height(2.dp))
                                HorizontalDivider(color = extra.cardBorder.copy(alpha = 0.6f))
                            }
                        }
                    }

                    // Add a conversation button
                    item(key = "add_button") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            OutlinePillChip(
                                onClick = {
                                    if (pairs.size < 8) {
                                        pairs.add(ExampleConversationPair())
                                    }
                                },
                                modifier = Modifier.testTag("add_example_pair_button"),
                            ) {
                                Icon(Icons.Rounded.Add, null, tint = extra.accent, modifier = Modifier.size(18.dp))
                                Text("Add a conversation", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }

                // Bottom Confirm button
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    GlowPillButton(
                        text = "Confirm",
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("example_confirm_button"),
                        onClick = { onConfirm(formatExampleConversations(pairs.toList())) },
                    )
                }
            }
        }
    }
}
