package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.SatelliteAlt
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalLoreColors
import com.example.viewmodel.LoreTab

@Composable
fun LoreBottomBar(
    activeTab: LoreTab,
    onSelectTab: (LoreTab) -> Unit,
    onCreateClicked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalLoreColors.current
    val dockShape = RoundedCornerShape(28.dp)
    val glassBg = if (extra.isDark) {
        Color(0xFF100E1B).copy(alpha = 0.68f)
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .shadow(
                    elevation = 16.dp,
                    shape = dockShape,
                    ambientColor = extra.accentGlow.copy(alpha = 0.35f),
                    spotColor = Color.Black.copy(alpha = 0.45f),
                )
                .clip(dockShape)
                .background(glassBg)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (extra.isDark) 0.08f else 0.36f),
                            Color.Transparent,
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (extra.isDark) 0.20f else 0.65f),
                            extra.cardBorder.copy(alpha = 0.65f),
                        )
                    ),
                    shape = dockShape,
                )
                .padding(horizontal = 8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.Center),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NavSlot(
                    icon = if (activeTab == LoreTab.DISCOVER) Icons.Rounded.RocketLaunch else Icons.Outlined.RocketLaunch,
                    contentDescription = "Discover",
                    selected = activeTab == LoreTab.DISCOVER,
                    tag = "nav_discover",
                    onClick = { onSelectTab(LoreTab.DISCOVER) },
                )
                NavSlot(
                    icon = if (activeTab == LoreTab.CHATS) Icons.Rounded.ChatBubble else Icons.Outlined.ChatBubbleOutline,
                    contentDescription = "Chats",
                    selected = activeTab == LoreTab.CHATS,
                    tag = "nav_chats",
                    onClick = { onSelectTab(LoreTab.CHATS) },
                )

                // Center glowing accent + button
                val shape = RoundedCornerShape(15.dp)
                val createInteraction = remember { MutableInteractionSource() }
                val createPressed by createInteraction.collectIsPressedAsState()
                val createScale by animateFloatAsState(
                    targetValue = if (createPressed) 0.90f else 1f,
                    animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = Spring.DampingRatioMediumBouncy),
                    label = "create_fab_scale",
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .scale(createScale)
                        .shadow(
                            elevation = 14.dp,
                            shape = shape,
                            ambientColor = extra.accentGlow,
                            spotColor = extra.accentGlow,
                        )
                        .clip(shape)
                        .background(
                            Brush.linearGradient(
                                listOf(extra.accent, extra.accentSecondary)
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.34f), shape)
                        .testTag("nav_create_button")
                        .clickable(
                            interactionSource = createInteraction,
                            indication = androidx.compose.foundation.LocalIndication.current,
                            onClick = onCreateClicked,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Create",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp),
                    )
                }

                NavSlot(
                    icon = if (activeTab == LoreTab.PERSONAS) Icons.Rounded.SatelliteAlt else Icons.Outlined.SatelliteAlt,
                    contentDescription = "Personas",
                    selected = activeTab == LoreTab.PERSONAS,
                    tag = "nav_personas",
                    onClick = { onSelectTab(LoreTab.PERSONAS) },
                )
                NavSlot(
                    icon = if (activeTab == LoreTab.PROFILE) Icons.Rounded.Hub else Icons.Outlined.Hub,
                    contentDescription = "Profile",
                    selected = activeTab == LoreTab.PROFILE,
                    tag = "nav_profile",
                    onClick = { onSelectTab(LoreTab.PROFILE) },
                )
            }
        }
    }
}

@Composable
private fun NavSlot(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    val extra = LocalLoreColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = when {
            pressed -> 0.88f
            selected -> 1.06f
            else -> 1f
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "nav_slot_scale",
    )
    val bg by animateColorAsState(
        targetValue = if (selected) extra.accent.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = tween(200),
        label = "nav_slot_bg",
    )
    val tint by animateColorAsState(
        targetValue = if (selected) extra.accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.76f),
        animationSpec = tween(200),
        label = "nav_slot_tint",
    )
    Box(
        modifier = Modifier
            .size(48.dp)
            .scale(scale)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .testTag(tag)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(23.dp),
            )
            AnimatedVisibility(
                visible = selected,
                enter = fadeIn(tween(180)) + scaleIn(tween(180)),
                exit = fadeOut(tween(140)) + scaleOut(tween(140)),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(3.dp))
                    Box(
                        modifier = Modifier
                            .width(14.dp)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(extra.accent),
                    )
                }
            }
        }
    }
}
