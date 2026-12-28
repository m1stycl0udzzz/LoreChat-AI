package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.TAG_CATEGORIES
import com.example.ui.theme.LocalLoreColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagPickerDialog(
    initialSelected: List<String>,
    maxTags: Int = 5,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit,
) {
    val extra = LocalLoreColors.current
    val selected = remember(initialSelected) {
        mutableStateListOf<String>().apply { addAll(initialSelected.take(maxTags)) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        CosmicBackdrop {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .windowInsetsPadding(WindowInsets.navigationBars),
            ) {
                // Header: centered "Tags" + "X/5" count matching Reference Image 4
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                ) {
                    Text(
                        text = "Tags",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.align(Alignment.Center),
                    )
                    Text(
                        text = "${selected.size}/$maxTags",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (selected.size == maxTags) extra.accent else extra.textSecondary,
                        modifier = Modifier.align(Alignment.CenterEnd),
                    )
                }

                // Categorized tag chips
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    TAG_CATEGORIES.forEach { category ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = category.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = extra.accent,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                category.tags.forEach { tag ->
                                    val isPicked = tag in selected
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (isPicked) extra.accent.copy(alpha = 0.24f) else extra.card,
                                        border = BorderStroke(
                                            width = if (isPicked) 1.4.dp else 1.dp,
                                            color = if (isPicked) extra.accent else extra.cardBorder,
                                        ),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable {
                                                if (isPicked) {
                                                    selected.remove(tag)
                                                } else if (selected.size < maxTags) {
                                                    selected.add(tag)
                                                }
                                            },
                                    ) {
                                        Text(
                                            text = tag,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (isPicked) extra.accent else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }

                // Bottom Cancel / Confirm buttons matching Reference Image 4
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = extra.card,
                        border = BorderStroke(1.dp, extra.cardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .testTag("tags_cancel_button")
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
                        text = "Confirm",
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tags_confirm_button"),
                        onClick = { onConfirm(selected.toList()) },
                    )
                }
            }
        }
    }
}
