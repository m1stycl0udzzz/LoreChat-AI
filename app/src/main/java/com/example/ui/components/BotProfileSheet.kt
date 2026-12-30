package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.CharacterCard
import com.example.data.GenderOption
import com.example.ui.theme.LocalLoreColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BotProfileModal(
    character: CharacterCard,
    isOwner: Boolean,
    isFavorite: Boolean,
    worldbookCount: Int,
    formattedIntro: String,
    onDismiss: () -> Unit,
    onStartChat: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenWorldbook: () -> Unit,
    onEditBot: (() -> Unit)? = null,
    onDeleteBot: (() -> Unit)? = null,
) {
    val extra = LocalLoreColors.current
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val alpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(220),
        label = "bot_profile_fade",
    )

    var menuExpanded by remember { mutableStateOf(false) }
    var introExpanded by remember { mutableStateOf(true) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val genderLabel = GenderOption.fromKey(character.gender)?.let { "${it.symbol} ${it.label}" }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(alpha)
                .background(Color(0xFF0A0813)),
        ) {
            // Scrollable Full-Bleed Portrait & Details
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 112.dp),
            ) {
                // Hero Portrait with Smooth Dark Gradient Fade
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(420.dp),
                ) {
                    PortraitArt(
                        name = character.name,
                        portraitStyle = character.portraitStyle,
                        portraitData = character.portraitData ?: character.avatarData,
                        letterSize = 96.sp,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colorStops = arrayOf(
                                        0.0f to Color.Black.copy(alpha = 0.42f),
                                        0.38f to Color.Transparent,
                                        0.72f to Color(0xFF0A0813).copy(alpha = 0.65f),
                                        1.0f to Color(0xFF0A0813),
                                    )
                                )
                            ),
                    )
                }

                // Content Body Overlapping Bottom Edge of Hero
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = character.name,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            ),
                        )

                        // Visibility, Gender, Worldbook & Tags
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = extra.accent.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.45f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = if (character.visibility == "PUBLIC") Icons.Rounded.Public else Icons.Rounded.Lock,
                                        contentDescription = null,
                                        tint = extra.accent,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = if (character.visibility == "PUBLIC") "Public" else "Private",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                    )
                                }
                            }
                            if (genderLabel != null) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color.White.copy(alpha = 0.08f),
                                ) {
                                    Text(
                                        text = genderLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.9f),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                            character.tags.forEach { tag ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color.White.copy(alpha = 0.08f),
                                ) {
                                    Text(
                                        text = tag,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Creator Card
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF151226),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(extra.accent.copy(alpha = 0.28f))
                                    .border(1.dp, extra.accent.copy(alpha = 0.6f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = character.creatorName.trim().firstOrNull()?.uppercase() ?: "C",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = character.creatorName.ifBlank { "Creator" },
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (isOwner) "Creator · You" else "Creator",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extra.textSecondary,
                                )
                            }
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = extra.textSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    // Worldbook Shortcut Row
                    if (worldbookCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF151226),
                            border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.35f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    onDismiss()
                                    onOpenWorldbook()
                                }
                                .testTag("bot_profile_worldbook_card"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                    contentDescription = null,
                                    tint = extra.accent,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Worldbook & Lore",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = Color.White,
                                    )
                                    Text(
                                        text = "$worldbookCount active lore ${if (worldbookCount == 1) "entry" else "entries"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extra.textSecondary,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = extra.accent,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    // Expandable Intro Card
                    val introText = formattedIntro.ifBlank { character.intro }.ifBlank { "No intro written yet." }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF151226),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { introExpanded = !introExpanded },
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "About & Scenario",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                )
                                Icon(
                                    imageVector = if (introExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (introExpanded) "Collapse" else "Expand",
                                    tint = extra.textSecondary,
                                )
                            }
                            AnimatedVisibility(visible = introExpanded, enter = fadeIn()) {
                                RoleplayFormattedText(
                                    text = introText,
                                    baseColor = Color.White,
                                    actionColor = Color.White.copy(alpha = 0.78f),
                                    dialogueColor = Color.White,
                                )
                            }
                            if (!introExpanded) {
                                Text(
                                    text = introText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = extra.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Floating Top Controls (Back & Overflow Menu)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("bot_profile_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White,
                        )
                    }
                }

                Box {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    ) {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.testTag("bot_profile_menu_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreHoriz,
                                contentDescription = "More options",
                                tint = Color.White,
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        DropdownMenuItem(
                            text = { Text("View Worldbook") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = extra.accent) },
                            onClick = {
                                menuExpanded = false
                                onDismiss()
                                onOpenWorldbook()
                            },
                        )
                        if (isOwner && onEditBot != null) {
                            DropdownMenuItem(
                                text = { Text("Edit Bot") },
                                leadingIcon = { Icon(Icons.Rounded.Edit, null, tint = Color.White) },
                                onClick = {
                                    menuExpanded = false
                                    onDismiss()
                                    onEditBot()
                                },
                            )
                        }
                        if (isOwner && onDeleteBot != null) {
                            DropdownMenuItem(
                                text = { Text("Delete Bot", color = extra.danger) },
                                leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = extra.danger) },
                                onClick = {
                                    menuExpanded = false
                                    showDeleteConfirm = true
                                },
                            )
                        }
                    }
                }
            }

            // Bottom Action Bar ("Chat" pill + Bookmark toggle)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xFF0A0813).copy(alpha = 0.94f), Color(0xFF0A0813))
                        )
                    )
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlowPillButton(
                    text = "Chat",
                    onClick = {
                        onDismiss()
                        onStartChat()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("bot_profile_chat_button"),
                )
                Surface(
                    shape = CircleShape,
                    color = if (isFavorite) extra.accent.copy(alpha = 0.24f) else Color(0xFF1A162D),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isFavorite) extra.accent else Color.White.copy(alpha = 0.20f),
                    ),
                    modifier = Modifier.size(52.dp),
                ) {
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("bot_profile_favorite_button"),
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = if (isFavorite) "Remove from favorites" else "Save to favorites",
                            tint = if (isFavorite) extra.accent else Color.White,
                        )
                    }
                }
            }
        }
    }

    if (showDeleteConfirm && onDeleteBot != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            icon = { Icon(Icons.Rounded.Warning, null, tint = extra.danger) },
            title = { Text("Delete ${character.name}?") },
            text = {
                Text("This permanently deletes this bot, its worldbook entries, and its solo chats. This cannot be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDismiss()
                        onDeleteBot()
                    },
                    modifier = Modifier.testTag("bot_profile_confirm_delete"),
                ) {
                    Text("Delete", color = extra.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = extra.textSecondary)
                }
            },
        )
    }
}
