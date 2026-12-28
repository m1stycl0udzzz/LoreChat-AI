package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.ChatSession
import com.example.ui.theme.LocalLoreColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private data class BranchTreeNode(
    val session: ChatSession,
    val label: String,
    val isRoot: Boolean,
    val parentId: String?,
    val children: List<String>,
    val depth: Int,
    // Relative layout coords in dp (root centered at (0, 0), children grow upward into negative Y)
    val xDp: Float,
    val yDp: Float,
)

private fun buildBottomUpBranchTree(branches: List<ChatSession>): List<BranchTreeNode> {
    if (branches.isEmpty()) return emptyList()
    val sorted = branches.sortedBy { it.createdAt?.seconds ?: Long.MAX_VALUE }
    val root = sorted.firstOrNull { it.parentChatId.isNullOrBlank() } ?: sorted.first()
    val byId = sorted.associateBy { it.id }

    // Resolve each node's visual parent using exact forkedFromChatId when valid
    val parentById = mutableMapOf<String, String?>()
    val childrenById = mutableMapOf<String, MutableList<String>>()
    sorted.forEach { childrenById[it.id] = mutableListOf() }

    sorted.forEach { session ->
        if (session.id == root.id) {
            parentById[session.id] = null
        } else {
            val candidateParent = session.forkedFromChatId?.takeIf { it.isNotBlank() && it != session.id && it in byId }
                ?: root.id
            parentById[session.id] = candidateParent
            childrenById.getOrPut(candidateParent) { mutableListOf() }.add(session.id)
        }
    }

    // Cycle safety guard + subtree width calculation
    val nodeSpacingXDp = 152f
    val levelSpacingYDp = 136f
    val visited = mutableSetOf<String>()
    val subtreeWidth = mutableMapOf<String, Float>()

    fun measureWidth(id: String): Float {
        if (!visited.add(id)) return nodeSpacingXDp
        val kids = childrenById[id].orEmpty().filter { it !in visited }
        val w = if (kids.isEmpty()) {
            nodeSpacingXDp
        } else {
            kids.sumOf { measureWidth(it).toDouble() }.toFloat().coerceAtLeast(nodeSpacingXDp)
        }
        subtreeWidth[id] = w
        return w
    }
    measureWidth(root.id)

    val positions = mutableMapOf<String, Pair<Float, Float>>()
    val depths = mutableMapOf<String, Int>()
    val placed = mutableSetOf<String>()

    fun layout(id: String, centerX: Float, depth: Int) {
        if (!placed.add(id)) return
        positions[id] = centerX to (-depth * levelSpacingYDp)
        depths[id] = depth
        val kids = childrenById[id].orEmpty().filter { it !in placed }
        if (kids.isEmpty()) return
        val totalW = kids.sumOf { (subtreeWidth[it] ?: nodeSpacingXDp).toDouble() }.toFloat()
        var cursorX = centerX - totalW / 2f
        kids.forEach { kidId ->
            val kw = subtreeWidth[kidId] ?: nodeSpacingXDp
            layout(kidId, cursorX + kw / 2f, depth + 1)
            cursorX += kw
        }
    }
    layout(root.id, 0f, 0)

    // Place any disconnected leftovers neatly in a row above root
    sorted.filter { it.id !in placed }.forEachIndexed { idx, s ->
        positions[s.id] = ((idx + 1) * nodeSpacingXDp) to -levelSpacingYDp
        depths[s.id] = 1
    }

    return sorted.mapIndexed { idx, s ->
        val (x, y) = positions[s.id] ?: (0f to 0f)
        val isRoot = s.id == root.id
        val label = s.branchLabel.ifBlank { if (isRoot) "Main Timeline" else "Branch #${idx + 1}" }
        BranchTreeNode(
            session = s,
            label = label,
            isRoot = isRoot,
            parentId = parentById[s.id],
            children = childrenById[s.id].orEmpty(),
            depth = depths[s.id] ?: 0,
            xDp = x,
            yDp = y,
        )
    }
}

private fun formatBranchTimestamp(session: ChatSession): String {
    val seconds = session.createdAt?.seconds ?: session.updatedAt?.seconds ?: return "Created recently"
    val df = SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault())
    return df.format(Date(seconds * 1000L))
}

@Composable
fun BranchTreeOverlay(
    currentChatId: String,
    branches: List<ChatSession>,
    onDismiss: () -> Unit,
    onSelectChat: (String) -> Unit,
    onUpdateBranch: (String, String) -> Unit,
    onDeleteBranch: (String) -> Unit,
) {
    val extra = LocalLoreColors.current
    val density = LocalDensity.current

    val nodes = remember(branches) { buildBottomUpBranchTree(branches) }
    val nodeById = remember(nodes) { nodes.associateBy { it.session.id } }

    // Highlight active timeline's ancestor chain
    val activeChainIds = remember(nodes, currentChatId) {
        buildSet {
            var cursor: String? = currentChatId
            var guard = 0
            while (!cursor.isNullOrBlank() && guard < 100) {
                add(cursor)
                cursor = nodeById[cursor]?.parentId
                guard++
            }
        }
    }

    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val overlayAlpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(260),
        label = "tree_fade",
    )
    val contentScale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.94f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "tree_scale",
    )

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var selectedNodeId by remember { mutableStateOf<String?>(currentChatId) }
    var renameTarget by remember { mutableStateOf<BranchTreeNode?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<BranchTreeNode?>(null) }

    val selectedNode = selectedNodeId?.let { nodeById[it] } ?: nodes.firstOrNull { it.session.id == currentChatId } ?: nodes.firstOrNull()

    fun centerOnTree() {
        zoom = 1f
        panOffset = Offset.Zero
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        CosmicBackdrop(
            modifier = Modifier
                .fillMaxSize()
                .alpha(overlayAlpha),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = contentScale
                        scaleY = contentScale
                    },
            ) {
                // Interactive Zoom & Pan Canvas Layer
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { viewportSize = it }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, gestureZoom, _ ->
                                zoom = (zoom * gestureZoom).coerceIn(0.45f, 2.4f)
                                panOffset += pan
                            }
                        },
                ) {
                    val centerX = viewportSize.width / 2f
                    // Root anchors near bottom-center so the tree visibly blooms upward
                    val rootAnchorY = viewportSize.height * 0.62f

                    val nodeWidthPx = with(density) { 128.dp.toPx() }
                    val nodeHeightPx = with(density) { 64.dp.toPx() }

                    // Glowing curved Bézier branch connectors
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        if (viewportSize.width == 0) return@Canvas
                        nodes.forEach { child ->
                            val parentId = child.parentId ?: return@forEach
                            val parent = nodeById[parentId] ?: return@forEach
                            val isActiveEdge = child.session.id in activeChainIds && parent.session.id in activeChainIds

                            val startX = centerX + (parent.xDp.dp.toPx() * zoom) + panOffset.x
                            val startY = rootAnchorY + (parent.yDp.dp.toPx() * zoom) + panOffset.y - (nodeHeightPx * 0.36f * zoom)

                            val endX = centerX + (child.xDp.dp.toPx() * zoom) + panOffset.x
                            val endY = rootAnchorY + (child.yDp.dp.toPx() * zoom) + panOffset.y + (nodeHeightPx * 0.36f * zoom)

                            val midY = (startY + endY) / 2f
                            val path = Path().apply {
                                moveTo(startX, startY)
                                cubicTo(
                                    startX, midY,
                                    endX, midY,
                                    endX, endY,
                                )
                            }

                            if (isActiveEdge) {
                                // Outer soft glow
                                drawPath(
                                    path = path,
                                    color = extra.accent.copy(alpha = 0.28f),
                                    style = Stroke(width = (10.dp.toPx() * zoom).coerceAtLeast(4f), cap = StrokeCap.Round),
                                )
                                drawPath(
                                    path = path,
                                    brush = Brush.verticalGradient(
                                        colors = listOf(extra.accentSecondary, extra.accent),
                                        startY = endY,
                                        endY = startY,
                                    ),
                                    style = Stroke(width = (3.2.dp.toPx() * zoom).coerceAtLeast(2f), cap = StrokeCap.Round),
                                )
                            } else {
                                drawPath(
                                    path = path,
                                    color = Color.White.copy(alpha = 0.22f),
                                    style = Stroke(width = (2.dp.toPx() * zoom).coerceAtLeast(1.2f), cap = StrokeCap.Round),
                                )
                            }
                        }
                    }

                    // Interactive Node Buttons positioned in transformed space
                    if (viewportSize.width > 0) {
                        nodes.forEach { node ->
                            val isCurrent = node.session.id == currentChatId
                            val isSelected = node.session.id == selectedNode?.session?.id
                            val isOnActivePath = node.session.id in activeChainIds

                            val nodeCenterX = centerX + with(density) { node.xDp.dp.toPx() } * zoom + panOffset.x
                            val nodeCenterY = rootAnchorY + with(density) { node.yDp.dp.toPx() } * zoom + panOffset.y

                            val itemScale by animateFloatAsState(
                                targetValue = when {
                                    isSelected -> 1.07f
                                    isCurrent -> 1.03f
                                    else -> 1f
                                },
                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                label = "node_scale_${node.session.id}",
                            )

                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = when {
                                    isCurrent -> extra.accent.copy(alpha = 0.30f)
                                    isSelected -> Color(0xFF231B3E).copy(alpha = 0.94f)
                                    else -> Color(0xFF131124).copy(alpha = 0.88f)
                                },
                                border = BorderStroke(
                                    width = when {
                                        isCurrent || isSelected -> 2.dp
                                        isOnActivePath -> 1.3.dp
                                        else -> 1.dp
                                    },
                                    color = when {
                                        isCurrent -> extra.accent
                                        isSelected -> extra.accentSecondary
                                        isOnActivePath -> extra.accent.copy(alpha = 0.6f)
                                        else -> extra.cardBorder.copy(alpha = 0.8f)
                                    },
                                ),
                                shadowElevation = if (isCurrent || isSelected) 12.dp else 4.dp,
                                modifier = Modifier
                                    .offset {
                                        IntOffset(
                                            x = (nodeCenterX - nodeWidthPx / 2f).roundToInt(),
                                            y = (nodeCenterY - nodeHeightPx / 2f).roundToInt(),
                                        )
                                    }
                                    .size(width = 128.dp, height = 64.dp)
                                    .graphicsLayer {
                                        scaleX = zoom * itemScale
                                        scaleY = zoom * itemScale
                                    }
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { selectedNodeId = node.session.id }
                                    .testTag("branch_node_${node.session.id}"),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        if (node.isRoot) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isCurrent) Color.White else extra.accent),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.CallSplit,
                                                contentDescription = null,
                                                tint = if (isCurrent) Color.White else extra.accent,
                                                modifier = Modifier.size(12.dp),
                                            )
                                        }
                                        Text(
                                            text = node.label,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = if (isCurrent) "Active · ${node.session.messageCount} msgs" else "${node.session.messageCount} msgs",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = if (isCurrent) Color.White.copy(alpha = 0.9f) else extra.textSecondary,
                                        maxLines = 1,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    }
                }

                // Top Header Bar
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xFF0E0C1B).copy(alpha = 0.80f),
                    border = BorderStroke(1.dp, extra.cardBorder.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .align(Alignment.TopCenter),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("branch_tree_back_button"),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Close Branch Tree",
                                tint = Color.White,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Story Timeline Tree",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                            )
                            Text(
                                text = "${nodes.size} timeline${if (nodes.size == 1) "" else "s"} · Pinch to zoom, drag to pan",
                                style = MaterialTheme.typography.labelSmall,
                                color = extra.textSecondary,
                            )
                        }
                        IconButton(
                            onClick = { centerOnTree() },
                            modifier = Modifier.testTag("branch_tree_reset_view"),
                        ) {
                            Icon(
                                Icons.Rounded.CenterFocusStrong,
                                contentDescription = "Reset view",
                                tint = extra.accent,
                            )
                        }
                    }
                }

                // Floating Zoom Controls (right side)
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF121022).copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, extra.cardBorder.copy(alpha = 0.7f)),
                    ) {
                        IconButton(
                            onClick = { zoom = (zoom + 0.25f).coerceAtMost(2.4f) },
                            modifier = Modifier.testTag("branch_tree_zoom_in"),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Zoom in", tint = Color.White)
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF121022).copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, extra.cardBorder.copy(alpha = 0.7f)),
                    ) {
                        IconButton(
                            onClick = { zoom = (zoom - 0.25f).coerceAtLeast(0.45f) },
                            modifier = Modifier.testTag("branch_tree_zoom_out"),
                        ) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Zoom out", tint = Color.White)
                        }
                    }
                }

                // Bottom Node Detail Card
                AnimatedVisibility(
                    visible = selectedNode != null,
                    enter = fadeIn(tween(200)) + slideInVertically { it / 2 },
                    exit = fadeOut(tween(150)) + slideOutVertically { it / 2 },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                ) {
                    selectedNode?.let { node ->
                        val isCurrent = node.session.id == currentChatId
                        val parentLabel = node.parentId?.let { nodeById[it]?.label }
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = Color(0xFF121024).copy(alpha = 0.94f),
                            border = BorderStroke(1.2.dp, extra.accent.copy(alpha = if (isCurrent) 0.85f else 0.45f)),
                            shadowElevation = 16.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(extra.accent.copy(alpha = if (isCurrent) 0.30f else 0.16f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = if (isCurrent) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.CallSplit,
                                            contentDescription = null,
                                            tint = extra.accent,
                                            modifier = Modifier.size(19.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = node.label,
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.Schedule,
                                                contentDescription = null,
                                                tint = extra.textSecondary,
                                                modifier = Modifier.size(13.dp),
                                            )
                                            Text(
                                                text = formatBranchTimestamp(node.session),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = extra.textSecondary,
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            renameTarget = node
                                            renameText = node.label
                                        },
                                        modifier = Modifier.testTag("branch_detail_rename"),
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Rename timeline", tint = extra.textSecondary)
                                    }
                                    if (!node.isRoot && nodes.size > 1) {
                                        IconButton(
                                            onClick = { deleteTarget = node },
                                            modifier = Modifier.testTag("branch_detail_delete"),
                                        ) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete timeline", tint = extra.danger)
                                        }
                                    }
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = Color.White.copy(alpha = 0.08f),
                                    ) {
                                        Text(
                                            text = "${node.session.messageCount} messages",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.88f),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                    if (parentLabel != null) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = extra.accent.copy(alpha = 0.14f),
                                        ) {
                                            Text(
                                                text = "Forked from $parentLabel",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = extra.accent,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            )
                                        }
                                    } else if (node.isRoot) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = extra.accent.copy(alpha = 0.14f),
                                        ) {
                                            Text(
                                                text = "Original Timeline",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = extra.accent,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                }

                                if (node.session.lastMessagePreview.isNotBlank()) {
                                    Text(
                                        text = node.session.lastMessagePreview,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.82f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (isCurrent) {
                                        FilledTonalButton(
                                            onClick = onDismiss,
                                            shape = RoundedCornerShape(999.dp),
                                            colors = ButtonDefaults.filledTonalButtonColors(
                                                containerColor = extra.accent.copy(alpha = 0.22f),
                                                contentColor = Color.White,
                                            ),
                                            contentPadding = PaddingValues(vertical = 12.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Icon(Icons.Rounded.Check, null, tint = extra.accent, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("You're on this timeline")
                                        }
                                    } else {
                                        GlowPillButton(
                                            text = "Go to Timeline",
                                            leadingContent = {
                                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("branch_detail_go_button"),
                                            onClick = {
                                                onDismiss()
                                                onSelectChat(node.session.id)
                                            },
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

    // Rename Dialog
    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Rename Timeline") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it.take(80) },
                    label = { Text("Timeline Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = extra.accent,
                        unfocusedBorderColor = extra.cardBorder,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUpdateBranch(target.session.id, renameText.trim().ifBlank { target.label })
                        renameTarget = null
                    },
                    modifier = Modifier.testTag("branch_rename_confirm"),
                ) {
                    Text("Save", color = extra.accent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("Cancel", color = extra.textSecondary)
                }
            },
        )
    }

    // Delete Confirmation Dialog
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = MaterialTheme.colorScheme.surface,
            icon = { Icon(Icons.Rounded.Warning, null, tint = extra.danger) },
            title = { Text("Delete Timeline?") },
            text = {
                Text("Are you sure you want to permanently delete \"${target.label}\"? This action cannot be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = target.session.id
                        deleteTarget = null
                        if (selectedNodeId == id) {
                            selectedNodeId = nodes.firstOrNull { it.isRoot }?.session?.id
                        }
                        onDeleteBranch(id)
                    },
                    modifier = Modifier.testTag("branch_delete_confirm"),
                ) {
                    Text("Delete", color = extra.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancel", color = extra.textSecondary)
                }
            },
        )
    }
}
