package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.data.CharacterDraft
import com.example.data.MAX_WORLDBOOK_ENTRIES
import com.example.data.MAX_WORLDBOOK_ENTRY_CHARS
import com.example.data.MAX_WORLDBOOK_KEYWORDS
import com.example.data.STICKY_UNTIL_MANUAL
import com.example.data.STICKY_UNTIL_REPLACED
import com.example.data.WorldbookDraft
import com.example.data.WorldbookEntry
import com.example.ui.components.AskStudioPromptDialog
import com.example.ui.components.CosmicCard
import com.example.ui.components.GlowPillButton
import com.example.ui.components.OutlinePillChip
import com.example.ui.components.WorldbookDryRunDialog
import com.example.ui.theme.LocalLoreColors
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorldbookPane(
    draft: CharacterDraft,
    isGenerating: Boolean,
    onUpdateDraft: ((CharacterDraft) -> CharacterDraft) -> Unit,
    onAskStudioForWorldbook: (String, (WorldbookDraft) -> Unit) -> Unit,
    onOpenStudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalLoreColors.current
    var search by remember { mutableStateOf("") }
    var editingIndex by remember { mutableIntStateOf(-1) }
    var isEditing by remember { mutableStateOf(false) }

    var showDryRun by remember { mutableStateOf(false) }
    var showAskStudioDialog by remember { mutableStateOf(false) }

    // Editor state
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var enabled by remember { mutableStateOf(true) }
    var everyTurn by remember { mutableStateOf(false) }
    var keywordInput by remember { mutableStateOf("") }
    val keywords = remember { mutableStateListOf<String>() }
    var wholeWord by remember { mutableStateOf(false) }
    var stickyTurns by remember { mutableIntStateOf(0) }

    fun openEditor(idx: Int, entry: WorldbookDraft?) {
        editingIndex = idx
        title = entry?.title.orEmpty()
        content = entry?.content.orEmpty()
        enabled = entry?.enabled ?: true
        everyTurn = entry?.everyTurn ?: false
        keywordInput = ""
        keywords.clear()
        entry?.keywords?.let { keywords.addAll(it) }
        wholeWord = entry?.wholeWord ?: false
        stickyTurns = entry?.stickyTurns?.coerceIn(0, STICKY_UNTIL_MANUAL) ?: 0
        isEditing = true
    }

    fun reindexWorldbook(list: List<WorldbookDraft>): List<WorldbookDraft> =
        list.mapIndexed { idx, item -> item.copy(sortOrder = idx) }

    fun moveEntry(fromIndex: Int, toIndex: Int) {
        onUpdateDraft { current ->
            val list = current.worldbook.toMutableList()
            if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) {
                current
            } else {
                val item = list.removeAt(fromIndex)
                list.add(toIndex, item)
                current.copy(worldbook = reindexWorldbook(list))
            }
        }
    }

    if (isEditing) {
        // Worldbook Entry Editor matching Screenshot 7
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.clickable { isEditing = false },
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to entries", tint = extra.textSecondary, modifier = Modifier.size(18.dp))
                    Text(
                        text = "Worldbook entries · ${draft.worldbook.size}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
                OutlinePillChip(
                    onClick = { showAskStudioDialog = true },
                    enabled = !isGenerating,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    if (isGenerating) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = extra.accent)
                    else Icon(Icons.Rounded.AutoFixHigh, null, tint = extra.accent, modifier = Modifier.size(15.dp))
                    Text("Ask Studio", style = MaterialTheme.typography.labelMedium)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Enable", style = MaterialTheme.typography.titleSmall)
                Switch(
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = extra.accent),
                )
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Entry title", style = MaterialTheme.typography.titleSmall)
                Text("${title.length}/120", style = MaterialTheme.typography.labelSmall, color = extra.textSecondary)
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(120) },
                placeholder = { Text("Enter an entry title", color = extra.textSecondary) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = wbFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("wb_title_input"),
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Content", style = MaterialTheme.typography.titleSmall)
                Text("${content.length}/$MAX_WORLDBOOK_ENTRY_CHARS", style = MaterialTheme.typography.labelSmall, color = extra.textSecondary)
            }
            OutlinedTextField(
                value = content,
                onValueChange = { content = it.take(MAX_WORLDBOOK_ENTRY_CHARS) },
                placeholder = { Text("Enter entry content", color = extra.textSecondary) },
                minLines = 5,
                maxLines = 9,
                shape = RoundedCornerShape(16.dp),
                colors = wbFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("wb_content_input"),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Every turn", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = if (everyTurn) "Always injected on every message" else "Trigger when a message mentions any keyword",
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary,
                    )
                }
                Switch(
                    checked = everyTurn,
                    onCheckedChange = { everyTurn = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = extra.accent),
                )
            }

            if (!everyTurn) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Keyword trigger", style = MaterialTheme.typography.titleSmall)
                    Text("${keywords.size}/$MAX_WORLDBOOK_KEYWORDS", style = MaterialTheme.typography.labelSmall, color = extra.textSecondary)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = keywordInput,
                        onValueChange = { keywordInput = it.take(4000) },
                        placeholder = { Text("Add keyword (comma-separated OK)", color = extra.textSecondary) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = wbFieldColors(),
                        modifier = Modifier.weight(1f).testTag("wb_keyword_input"),
                    )
                    OutlinePillChip(
                        selected = keywordInput.isNotBlank(),
                        onClick = {
                            val existingLower = keywords.map { it.lowercase() }.toMutableSet()
                            val parsed = keywordInput.split(',', '\n')
                                .map { it.trim().take(40) }
                                .filter { it.isNotEmpty() }
                            for (item in parsed) {
                                if (keywords.size >= MAX_WORLDBOOK_KEYWORDS) break
                                if (existingLower.add(item.lowercase())) {
                                    keywords.add(item)
                                }
                            }
                            keywordInput = ""
                        },
                        modifier = Modifier.testTag("wb_add_keyword_button"),
                    ) {
                        Icon(Icons.Rounded.Add, null, tint = extra.accent, modifier = Modifier.size(18.dp))
                        Text("Add", style = MaterialTheme.typography.labelLarge)
                    }
                }
                if (keywords.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        keywords.forEach { kw ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = extra.accent.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.45f)),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clickable { keywords.remove(kw) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(kw, style = MaterialTheme.typography.labelMedium, color = extra.accent)
                                    Icon(Icons.Rounded.Close, "Remove", tint = extra.accent, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Whole-word matching", style = MaterialTheme.typography.titleSmall)
                        Text("Prevent partial substring hits", style = MaterialTheme.typography.bodySmall, color = extra.textSecondary)
                    }
                    Switch(
                        checked = wholeWord,
                        onCheckedChange = { wholeWord = it },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = extra.accent),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val stickyLabel = when (stickyTurns) {
                        0 -> "Off"
                        STICKY_UNTIL_REPLACED -> "Until next keyword"
                        STICKY_UNTIL_MANUAL -> "Until disabled"
                        1 -> "1 turn"
                        else -> "$stickyTurns turns"
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Sticky Turns", style = MaterialTheme.typography.titleSmall)
                        Text(stickyLabel, color = extra.accent, style = MaterialTheme.typography.labelLarge)
                    }
                    Text(
                        text = when (stickyTurns) {
                            STICKY_UNTIL_MANUAL -> "Once triggered by a keyword, stays active forever in that chat until you manually toggle it off in the chat's Worldbook. Never replaced by other entries."
                            STICKY_UNTIL_REPLACED -> "Stays remembered until a new keyword for this entry or a different entry is mentioned."
                            else -> "Keep this entry active after it triggers, stay on until another keyword fires, or stay on forever until manually disabled."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.textSecondary,
                    )
                    Slider(
                        value = stickyTurns.toFloat(),
                        onValueChange = { stickyTurns = it.toInt().coerceIn(0, STICKY_UNTIL_MANUAL) },
                        valueRange = 0f..STICKY_UNTIL_MANUAL.toFloat(),
                        steps = STICKY_UNTIL_MANUAL - 1,
                        colors = SliderDefaults.colors(thumbColor = extra.accent, activeTrackColor = extra.accent),
                        modifier = Modifier.testTag("wb_sticky_turns_slider"),
                    )
                    val isUntilNext = stickyTurns == STICKY_UNTIL_REPLACED
                    val isUntilManual = stickyTurns == STICKY_UNTIL_MANUAL
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinePillChip(
                            selected = isUntilNext,
                            onClick = { stickyTurns = if (isUntilNext) 0 else STICKY_UNTIL_REPLACED },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier.testTag("wb_sticky_until_next_chip"),
                        ) {
                            Text(
                                text = if (isUntilNext) "Until next keyword (On)" else "Remember until next keyword",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        OutlinePillChip(
                            selected = isUntilManual,
                            onClick = { stickyTurns = if (isUntilManual) 0 else STICKY_UNTIL_MANUAL },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier.testTag("wb_sticky_until_manual_chip"),
                        ) {
                            Text(
                                text = if (isUntilManual) "Last until disabled (On)" else "Last until manually disabled",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            GlowPillButton(
                text = "Save entry",
                enabled = title.isNotBlank() && content.isNotBlank(),
                modifier = Modifier.fillMaxWidth().testTag("wb_save_entry_button"),
                onClick = {
                    val existingId = if (editingIndex in draft.worldbook.indices) {
                        draft.worldbook[editingIndex].id?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                    val saved = WorldbookDraft(
                        id = existingId ?: UUID.randomUUID().toString().replace("-", ""),
                        title = title.trim(),
                        content = content.trim(),
                        enabled = enabled,
                        everyTurn = everyTurn,
                        keywords = keywords.toList(),
                        requireKeywords = emptyList(),
                        excludeKeywords = emptyList(),
                        wholeWord = wholeWord,
                        stickyTurns = stickyTurns,
                        sortOrder = if (editingIndex >= 0) editingIndex else draft.worldbook.size,
                    )
                    val list = draft.worldbook.toMutableList()
                    if (editingIndex in list.indices) list[editingIndex] = saved
                    else if (list.size < MAX_WORLDBOOK_ENTRIES) list.add(saved)
                    onUpdateDraft { it.copy(worldbook = reindexWorldbook(list)) }
                    isEditing = false
                },
            )
            Spacer(Modifier.height(18.dp))
        }
        if (showAskStudioDialog) {
            AskStudioPromptDialog(
                fieldLabel = "Worldbook",
                hasExistingContent = title.isNotBlank() || content.isNotBlank(),
                initialPrompt = "",
                onDismiss = { showAskStudioDialog = false },
                onSubmit = { extraPrompt ->
                    val combinedHint = listOfNotNull(
                        title.trim().takeIf { it.isNotEmpty() }?.let { "Entry focus/title: $it" },
                        extraPrompt.trim().takeIf { it.isNotEmpty() },
                    ).joinToString("\n")
                    onAskStudioForWorldbook(combinedHint) { _ ->
                        isEditing = false
                    }
                },
            )
        }
        return
    }

    // Worldbook List View matching Screenshot 8
    val filtered = remember(draft.worldbook, search) {
        val q = search.trim().lowercase()
        draft.worldbook.mapIndexed { idx, entry -> idx to entry }.filter { (_, e) ->
            q.isEmpty() ||
                e.title.lowercase().contains(q) ||
                e.content.lowercase().contains(q) ||
                e.keywords.any { it.lowercase().contains(q) }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = extra.accent, modifier = Modifier.size(20.dp))
                Text("Worldbook", style = MaterialTheme.typography.titleLarge)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (draft.worldbook.isNotEmpty()) {
                    OutlinePillChip(
                        onClick = { showDryRun = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("wb_dry_run_button"),
                    ) {
                        Icon(Icons.Rounded.Science, null, tint = extra.accent, modifier = Modifier.size(15.dp))
                        Text("Test", style = MaterialTheme.typography.labelMedium)
                    }
                }
                OutlinePillChip(
                    onClick = onOpenStudio,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, null, tint = extra.accent, modifier = Modifier.size(15.dp))
                    Text("Studio", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Search titles, content or keywords", color = extra.textSecondary) },
            leadingIcon = { Icon(Icons.Rounded.Search, "Search lore", tint = extra.textSecondary) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = wbFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(10.dp))

        val canReorder = search.isBlank() && draft.worldbook.size > 1
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = when {
                    search.isNotBlank() && draft.worldbook.size > 1 -> "${draft.worldbook.size} entries · Clear search to reorder"
                    canReorder -> "${draft.worldbook.size} entries · Drag to reorder"
                    else -> "${draft.worldbook.size} entries"
                },
                style = MaterialTheme.typography.bodySmall,
                color = extra.textSecondary,
            )
            Text("${draft.worldbook.size}/$MAX_WORLDBOOK_ENTRIES max", style = MaterialTheme.typography.bodySmall, color = extra.textSecondary)
        }

        Spacer(Modifier.height(10.dp))

        if (draft.worldbook.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 18.dp)) {
                    Text("Your Worldbook Is Empty", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Add lore entries with trigger keywords so your character automatically recalls world facts, places, and secrets during chat.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = extra.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            val listState = rememberLazyListState()
            val haptic = LocalHapticFeedback.current
            val density = LocalDensity.current
            val latestWorldbook by rememberUpdatedState(draft.worldbook)
            val latestCanReorder by rememberUpdatedState(canReorder)
            var draggedItemKey by remember { mutableStateOf<String?>(null) }
            var draggingDeltaY by remember { mutableFloatStateOf(0f) }
            var pendingSwapFromLayoutIndex by remember { mutableStateOf<Int?>(null) }
            val autoScrollEdgePx = with(density) { 64.dp.toPx() }
            val maxAutoScrollPx = with(density) { 14.dp.toPx() }

            LaunchedEffect(canReorder) {
                if (!canReorder) {
                    draggedItemKey = null
                    draggingDeltaY = 0f
                    pendingSwapFromLayoutIndex = null
                }
            }

            fun checkAndSwap(itemKey: String) {
                if (!latestCanReorder) return
                val list = latestWorldbook
                val fromIdx = list.indexOfFirst { it.id == itemKey }
                if (fromIdx !in list.indices) return
                val visible = listState.layoutInfo.visibleItemsInfo
                val currentItemInfo = visible.firstOrNull { it.key == itemKey } ?: return

                if (pendingSwapFromLayoutIndex != null) {
                    if (currentItemInfo.index == pendingSwapFromLayoutIndex) return
                    pendingSwapFromLayoutIndex = null
                }
                if (currentItemInfo.index != fromIdx) return

                val currentCenterY = currentItemInfo.offset + draggingDeltaY + currentItemInfo.size / 2f
                val prevInfo = if (fromIdx > 0) visible.firstOrNull { it.index == fromIdx - 1 } else null
                val nextInfo = if (fromIdx < list.lastIndex) visible.firstOrNull { it.index == fromIdx + 1 } else null

                val targetInfo = when {
                    draggingDeltaY > 0f && nextInfo != null &&
                        currentCenterY > nextInfo.offset + nextInfo.size / 2f -> nextInfo
                    draggingDeltaY < 0f && prevInfo != null &&
                        currentCenterY < prevInfo.offset + prevInfo.size / 2f -> prevInfo
                    else -> null
                } ?: return

                val toIdx = targetInfo.index
                val deltaOffset = if (toIdx > fromIdx) {
                    (targetInfo.offset + targetInfo.size) - (currentItemInfo.offset + currentItemInfo.size)
                } else {
                    targetInfo.offset - currentItemInfo.offset
                }
                pendingSwapFromLayoutIndex = currentItemInfo.index
                moveEntry(fromIdx, toIdx)
                draggingDeltaY -= deltaOffset
            }

            LaunchedEffect(draggedItemKey) {
                val activeKey = draggedItemKey ?: return@LaunchedEffect
                while (draggedItemKey == activeKey && latestCanReorder) {
                    val layoutInfo = listState.layoutInfo
                    val info = layoutInfo.visibleItemsInfo.firstOrNull { it.key == activeKey }
                    if (info != null) {
                        val visualTop = info.offset + draggingDeltaY
                        val visualBottom = visualTop + info.size
                        val viewportStart = layoutInfo.viewportStartOffset.toFloat()
                        val viewportEnd = layoutInfo.viewportEndOffset.toFloat()
                        val scrollDelta = when {
                            visualTop < viewportStart + autoScrollEdgePx -> {
                                val ratio = ((viewportStart + autoScrollEdgePx - visualTop) / autoScrollEdgePx).coerceIn(0f, 1f)
                                -maxAutoScrollPx * ratio
                            }
                            visualBottom > viewportEnd - autoScrollEdgePx -> {
                                val ratio = ((visualBottom - (viewportEnd - autoScrollEdgePx)) / autoScrollEdgePx).coerceIn(0f, 1f)
                                maxAutoScrollPx * ratio
                            }
                            else -> 0f
                        }
                        if (abs(scrollDelta) > 0.5f) {
                            val scrolled = listState.scrollBy(scrollDelta)
                            if (abs(scrolled) > 0.1f) {
                                draggingDeltaY += scrolled
                                checkAndSwap(activeKey)
                            }
                        }
                    }
                    delay(16L)
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                itemsIndexed(
                    items = filtered,
                    key = { _, pair ->
                        pair.second.id?.takeIf { it.isNotBlank() }
                            ?: "wb_${pair.first}_${pair.second.title.hashCode()}"
                    },
                ) { _, (origIdx, entry) ->
                    val entryKey = entry.id?.takeIf { it.isNotBlank() }
                        ?: "wb_${origIdx}_${entry.title.hashCode()}"
                    val isDragging = canReorder && draggedItemKey == entryKey
                    val canDragEntry = canReorder && !entry.id.isNullOrBlank()
                    val triggerModeLabel = when {
                        entry.everyTurn -> "Every turn"
                        entry.stickyTurns == STICKY_UNTIL_MANUAL -> "Until disabled"
                        entry.stickyTurns == STICKY_UNTIL_REPLACED -> "Until next keyword"
                        entry.stickyTurns > 0 -> "Sticky ${entry.stickyTurns}t"
                        else -> null
                    }
                    CosmicCard(
                        cornerRadius = 18.dp,
                        borderColor = if (isDragging) extra.accent else null,
                        onClick = { if (draggedItemKey == null) openEditor(origIdx, entry) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDragging) 1f else 0f)
                            .then(if (!isDragging) Modifier.animateItem() else Modifier)
                            .graphicsLayer {
                                translationY = if (isDragging) draggingDeltaY else 0f
                                scaleX = if (isDragging) 1.02f else 1f
                                scaleY = if (isDragging) 1.02f else 1f
                            }
                            .pointerInput(entryKey, canDragEntry) {
                                if (!canDragEntry) return@pointerInput
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        pendingSwapFromLayoutIndex = null
                                        draggedItemKey = entryKey
                                        draggingDeltaY = 0f
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        draggingDeltaY += dragAmount.y
                                        checkAndSwap(entryKey)
                                    },
                                    onDragEnd = {
                                        draggedItemKey = null
                                        draggingDeltaY = 0f
                                        pendingSwapFromLayoutIndex = null
                                    },
                                    onDragCancel = {
                                        draggedItemKey = null
                                        draggingDeltaY = 0f
                                        pendingSwapFromLayoutIndex = null
                                    },
                                )
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 4.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (canDragEntry) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(48.dp)
                                        .pointerInput(entryKey, canDragEntry) {
                                            detectDragGestures(
                                                onDragStart = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    pendingSwapFromLayoutIndex = null
                                                    draggedItemKey = entryKey
                                                    draggingDeltaY = 0f
                                                },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    draggingDeltaY += dragAmount.y
                                                    checkAndSwap(entryKey)
                                                },
                                                onDragEnd = {
                                                    draggedItemKey = null
                                                    draggingDeltaY = 0f
                                                    pendingSwapFromLayoutIndex = null
                                                },
                                                onDragCancel = {
                                                    draggedItemKey = null
                                                    draggingDeltaY = 0f
                                                    pendingSwapFromLayoutIndex = null
                                                },
                                            )
                                        }
                                        .testTag("wb_drag_handle_$origIdx"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DragHandle,
                                        contentDescription = "Drag to reorder ${entry.title}",
                                        tint = if (isDragging) extra.accent else extra.textSecondary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            } else {
                                Spacer(Modifier.width(10.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = buildString {
                                        if (entry.everyTurn) {
                                            append("Every turn")
                                        } else {
                                            append(if (entry.keywords.isEmpty()) "No keywords" else entry.keywords.joinToString(", "))
                                            if (triggerModeLabel != null) {
                                                append(" · ")
                                                append(triggerModeLabel)
                                            }
                                        }
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extra.accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = entry.content,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extra.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            Switch(
                                checked = entry.enabled,
                                onCheckedChange = { checked ->
                                    val list = draft.worldbook.toMutableList()
                                    list[origIdx] = entry.copy(enabled = checked)
                                    onUpdateDraft { it.copy(worldbook = list) }
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = extra.accent),
                            )
                            IconButton(onClick = {
                                val list = draft.worldbook.toMutableList()
                                list.removeAt(origIdx)
                                onUpdateDraft { it.copy(worldbook = reindexWorldbook(list)) }
                            }) {
                                Icon(Icons.Rounded.DeleteOutline, "Delete entry", tint = extra.textSecondary, modifier = Modifier.size(19.dp))
                            }
                        }
                    }
                }
            }
        }

        // Bottom white pill "+ New entry" matching Screenshot 8
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(999.dp))
                .testTag("wb_new_entry_button")
                .clickable(enabled = draft.worldbook.size < MAX_WORLDBOOK_ENTRIES) { openEditor(-1, null) },
            shape = RoundedCornerShape(999.dp),
            color = if (extra.isDark) Color(0xFFF3F1FA) else extra.accent,
        ) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = if (extra.isDark) Color(0xFF141320) else Color.White,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "New entry",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (extra.isDark) Color(0xFF141320) else Color.White,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
    }

    if (showDryRun) {
        val mappedEntries = remember(draft.worldbook) {
            draft.worldbook.mapIndexed { idx, w ->
                WorldbookEntry(
                    id = w.id ?: "draft_$idx",
                    title = w.title,
                    content = w.content,
                    enabled = w.enabled,
                    everyTurn = w.everyTurn,
                    keywords = w.keywords,
                    requireKeywords = w.requireKeywords,
                    excludeKeywords = w.excludeKeywords,
                    wholeWord = w.wholeWord,
                    stickyTurns = w.stickyTurns.toLong(),
                    sortOrder = idx.toLong(),
                )
            }
        }
        WorldbookDryRunDialog(
            entries = mappedEntries,
            onDismiss = { showDryRun = false },
        )
    }
}

@Composable
private fun wbFieldColors(): androidx.compose.material3.TextFieldColors {
    val extra = LocalLoreColors.current
    val glass = extra.card.copy(alpha = if (extra.isDark) 0.56f else 0.76f)
    return OutlinedTextFieldDefaults.colors(
        focusedContainerColor = glass,
        unfocusedContainerColor = glass,
        focusedBorderColor = extra.accent,
        unfocusedBorderColor = extra.cardBorder,
    )
}
