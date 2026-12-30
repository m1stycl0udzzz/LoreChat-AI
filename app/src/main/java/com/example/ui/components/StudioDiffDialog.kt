package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.CharacterDraft
import com.example.data.STICKY_UNTIL_MANUAL
import com.example.data.STICKY_UNTIL_REPLACED
import com.example.data.StudioDiffProposal
import com.example.ui.theme.LocalLoreColors

private enum class DiffKind { SAME, ADDED, REMOVED }

private data class DiffLineItem(
    val kind: DiffKind,
    val lineNum: Int,
    val text: String,
)

private val DiffAddedText = Color(0xFF4ADE80)
private val DiffAddedBg = Color(0xFF14532D).copy(alpha = 0.55f)
private val DiffAddedHighlight = Color(0xFF166534).copy(alpha = 0.72f)
private val DiffRemovedText = Color(0xFFF87171)
private val DiffRemovedBg = Color(0xFF7F1D1D).copy(alpha = 0.45f)
private val DiffRemovedHighlight = Color(0xFF991B1B).copy(alpha = 0.62f)

/**
 * Line-level LCS diff algorithm comparing old text and new text cleanly.
 */
private fun computeLineDiff(before: String, after: String): List<DiffLineItem> {
    val oldLines = if (before.isBlank()) emptyList() else before.replace("\r\n", "\n").split("\n")
    val newLines = if (after.isBlank()) emptyList() else after.replace("\r\n", "\n").split("\n")

    if (oldLines.isEmpty()) {
        return newLines.mapIndexed { idx, line -> DiffLineItem(DiffKind.ADDED, idx + 1, line) }
    }
    if (newLines.isEmpty()) {
        return oldLines.mapIndexed { idx, line -> DiffLineItem(DiffKind.REMOVED, idx + 1, line) }
    }

    val m = oldLines.size
    val n = newLines.size
    // Guard against huge inputs so LCS stays snappy on mobile
    if (m * n > 25_000) {
        return buildList {
            oldLines.forEachIndexed { idx, line -> add(DiffLineItem(DiffKind.REMOVED, idx + 1, line)) }
            newLines.forEachIndexed { idx, line -> add(DiffLineItem(DiffKind.ADDED, idx + 1, line)) }
        }
    }

    val dp = Array(m + 1) { IntArray(n + 1) }
    for (i in m - 1 downTo 0) {
        for (j in n - 1 downTo 0) {
            dp[i][j] = if (oldLines[i] == newLines[j]) {
                dp[i + 1][j + 1] + 1
            } else {
                maxOf(dp[i + 1][j], dp[i][j + 1])
            }
        }
    }

    val result = mutableListOf<DiffLineItem>()
    var i = 0
    var j = 0
    var displayLine = 1
    while (i < m && j < n) {
        when {
            oldLines[i] == newLines[j] -> {
                result.add(DiffLineItem(DiffKind.SAME, displayLine++, oldLines[i]))
                i++
                j++
            }
            dp[i + 1][j] >= dp[i][j + 1] -> {
                result.add(DiffLineItem(DiffKind.REMOVED, i + 1, oldLines[i]))
                i++
            }
            else -> {
                result.add(DiffLineItem(DiffKind.ADDED, displayLine++, newLines[j]))
                j++
            }
        }
    }
    while (i < m) {
        result.add(DiffLineItem(DiffKind.REMOVED, i + 1, oldLines[i]))
        i++
    }
    while (j < n) {
        result.add(DiffLineItem(DiffKind.ADDED, displayLine++, newLines[j]))
        j++
    }
    return result
}

private data class DiffSectionData(
    val title: String,
    val lines: List<DiffLineItem>,
    val copyText: String,
)

private fun formatWorldbookForDiff(
    title: String,
    keywords: List<String>,
    everyTurn: Boolean,
    wholeWord: Boolean,
    stickyTurns: Int,
    content: String,
): String = buildString {
    appendLine(title)
    if (keywords.isNotEmpty()) appendLine("Keywords: ${keywords.joinToString(", ")}")
    val flags = buildList {
        if (everyTurn) add("Every turn")
        if (wholeWord) add("Whole-word")
        when {
            stickyTurns >= STICKY_UNTIL_MANUAL -> add("Sticky: until manually disabled")
            stickyTurns >= STICKY_UNTIL_REPLACED -> add("Sticky: until next keyword")
            stickyTurns > 0 -> add("Sticky: $stickyTurns turns")
        }
    }
    if (flags.isNotEmpty()) appendLine("Triggers: ${flags.joinToString(" · ")}")
    appendLine()
    append(content)
}

private fun copyPlainText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "Copied ${text.length} chars", Toast.LENGTH_SHORT).show()
}

@Composable
fun StudioDiffDialog(
    proposal: StudioDiffProposal,
    currentDraft: CharacterDraft,
    contextLabel: String = "Expert",
    onDismiss: () -> Unit,
    onApply: () -> Unit,
    onDecline: (() -> Unit)? = null,
) {
    val extra = LocalLoreColors.current
    val context = LocalContext.current
    val base = proposal.beforeSnapshot ?: currentDraft

    val sections = remember(proposal, base, currentDraft) {
        buildList {
            proposal.name?.let { next ->
                add(DiffSectionData("Name", computeLineDiff(base.name, next), next))
            }
            proposal.gender?.let { next ->
                add(DiffSectionData("Gender", computeLineDiff(base.gender, next), next))
            }
            proposal.intro?.let { next ->
                add(DiffSectionData("Intro (Scene & Setting)", computeLineDiff(base.intro, next), next))
            }
            proposal.description?.let { next ->
                add(DiffSectionData("Description", computeLineDiff(base.description, next), next))
            }
            proposal.directives?.let { next ->
                add(DiffSectionData("Must-Do Rules (Optional)", computeLineDiff(base.directives, next), next))
            }
            proposal.limitations?.let { next ->
                add(DiffSectionData("Limitations (Optional)", computeLineDiff(base.limitations, next), next))
            }
            proposal.welcomeMessage?.let { next ->
                add(DiffSectionData("Welcome message", computeLineDiff(base.welcomeMessage, next), next))
            }
            proposal.exampleDialogue?.let { next ->
                add(DiffSectionData("Example dialogue", computeLineDiff(base.exampleDialogue, next), next))
            }
            proposal.tags?.let { next ->
                val joined = next.joinToString(", ")
                add(DiffSectionData("Tags", computeLineDiff(base.tags.joinToString(", "), joined), joined))
            }
            proposal.portraitStyle?.let { next ->
                add(DiffSectionData("Portrait style", computeLineDiff(base.portraitStyle, next), next))
            }
            proposal.worldbookEntries.forEachIndexed { idx, entry ->
                val replacesTitle = proposal.worldbookReplacesTitles.getOrNull(idx).orEmpty().trim()
                val existingWb = if (replacesTitle.isNotEmpty()) {
                    currentDraft.worldbook.firstOrNull { it.title.equals(replacesTitle, ignoreCase = true) }
                } else {
                    null
                }
                val body = formatWorldbookForDiff(
                    title = entry.title,
                    keywords = entry.keywords,
                    everyTurn = entry.everyTurn,
                    wholeWord = entry.wholeWord,
                    stickyTurns = entry.stickyTurns,
                    content = entry.content,
                )
                val oldBody = existingWb?.let {
                    formatWorldbookForDiff(
                        title = it.title,
                        keywords = it.keywords,
                        everyTurn = it.everyTurn,
                        wholeWord = it.wholeWord,
                        stickyTurns = it.stickyTurns,
                        content = it.content,
                    )
                }.orEmpty()
                val label = if (replacesTitle.isNotEmpty()) {
                    "Worldbook update · ${entry.title}"
                } else {
                    "Worldbook new · ${entry.title}"
                }
                add(DiffSectionData(label, computeLineDiff(oldBody, body), body))
            }
        }
    }
    val allProposedText = remember(sections) {
        sections.joinToString("\n\n---\n\n") { "### ${it.title}\n${it.copyText}" }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0B0A14).copy(alpha = 0.94f))
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            // Top bar matching Reference Images 3 & 5 ("Bot editor" / "View details x")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Rounded.PersonOutline, null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(16.dp))
                        Text(contextLabel, style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.6f)),
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Rounded.Description, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Text(
                            text = "View details",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                }
                if (allProposedText.isNotBlank()) {
                    IconButton(
                        onClick = { copyPlainText(context, proposal.summary, allProposedText) },
                        modifier = Modifier.testTag("diff_copy_all_button"),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, "Copy all proposed text", tint = extra.accent, modifier = Modifier.size(20.dp))
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, "Close diff", tint = Color.White)
                }
            }

            // Summary header + status
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = proposal.summary,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                val (statusLabel, statusFg, statusBg) = when {
                    proposal.applied -> Triple("Applied", DiffAddedText, DiffAddedBg)
                    proposal.declined -> Triple("Declined", DiffRemovedText, DiffRemovedBg)
                    else -> Triple("Needs confirm", extra.accent, extra.accent.copy(alpha = 0.22f))
                }
                LegendPill(statusLabel, statusFg, statusBg)
            }
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LegendPill("+ Added", DiffAddedText, DiffAddedBg)
                LegendPill("- Removed", DiffRemovedText, DiffRemovedBg)
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                sections.forEach { sec ->
                    item(key = sec.title) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF14151C)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF1B1C26))
                                    .padding(start = 12.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = sec.title,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = extra.accent,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { copyPlainText(context, sec.title, sec.copyText) },
                                ) {
                                    Icon(
                                        Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy ${sec.title}",
                                        tint = Color.White.copy(alpha = 0.72f),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            SelectionContainer {
                                Column {
                                    sec.lines.forEach { item ->
                                        val rowBg = when (item.kind) {
                                            DiffKind.ADDED -> DiffAddedBg
                                            DiffKind.REMOVED -> DiffRemovedBg
                                            DiffKind.SAME -> Color.Transparent
                                        }
                                        val spanBg = when (item.kind) {
                                            DiffKind.ADDED -> DiffAddedHighlight
                                            DiffKind.REMOVED -> DiffRemovedHighlight
                                            DiffKind.SAME -> Color.Transparent
                                        }
                                        val txtColor = when (item.kind) {
                                            DiffKind.ADDED -> DiffAddedText
                                            DiffKind.REMOVED -> DiffRemovedText
                                            DiffKind.SAME -> Color.White.copy(alpha = 0.72f)
                                        }
                                        val marker = when (item.kind) {
                                            DiffKind.ADDED -> "+"
                                            DiffKind.REMOVED -> "-"
                                            DiffKind.SAME -> " "
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(rowBg)
                                                .padding(horizontal = 8.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.Top,
                                        ) {
                                            Text(
                                                text = "${item.lineNum}".padStart(3, ' '),
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.sp,
                                                color = Color.White.copy(alpha = 0.42f),
                                                modifier = Modifier.width(30.dp),
                                            )
                                            Text(
                                                text = marker,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = txtColor,
                                                modifier = Modifier.width(16.dp),
                                            )
                                            Text(
                                                text = item.text.ifEmpty { " " },
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 12.5.sp,
                                                lineHeight = 18.sp,
                                                color = txtColor,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .background(spanBg, RoundedCornerShape(3.dp))
                                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }
            }

            // Bottom confirm / review bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!proposal.applied && !proposal.declined) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.08f),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .testTag("diff_decline_button")
                            .clickable {
                                onDecline?.invoke()
                                onDismiss()
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                if (onDecline != null) "Decline" else "Close",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                            )
                        }
                    }
                    GlowPillButton(
                        text = "Confirm & Apply",
                        leadingContent = { Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.weight(1.3f).testTag("diff_confirm_button"),
                        onClick = {
                            onApply()
                            onDismiss()
                        },
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.White.copy(alpha = 0.12f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .testTag("diff_close_button")
                            .clickable(onClick = onDismiss),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("Close", style = MaterialTheme.typography.labelLarge, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendPill(label: String, textColor: Color, bg: Color) {
    Surface(shape = RoundedCornerShape(6.dp), color = bg) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = textColor,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}
