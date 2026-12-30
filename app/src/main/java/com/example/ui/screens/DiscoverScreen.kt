package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CHARACTER_TAGS
import com.example.data.CharacterCard
import com.example.data.UiState
import com.example.ui.components.CosmicCard
import com.example.ui.components.FadeInEntrance
import com.example.ui.components.GlowPillButton
import com.example.ui.components.OutlinePillChip
import com.example.ui.components.PortraitArt
import com.example.ui.theme.LocalLoreColors

@Composable
fun DiscoverScreen(
    communityState: UiState<List<CharacterCard>>,
    myCharactersState: UiState<List<CharacterCard>>,
    favoritesState: UiState<Set<String>>,
    onOpenChat: (CharacterCard) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onOpenAppearance: () -> Unit,
    onCreateBot: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalLoreColors.current
    var searchQuery by remember { mutableStateOf("") }
    var showFavoritesOnly by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf("All") }

    val favoriteIds = (favoritesState as? UiState.Success)?.data ?: emptySet()
    val communityList = (communityState as? UiState.Success)?.data.orEmpty()
    val myList = (myCharactersState as? UiState.Success)?.data.orEmpty()

    val sourceList = remember(showFavoritesOnly, communityList, myList, favoriteIds) {
        if (showFavoritesOnly) {
            (myList + communityList).distinctBy { it.id }.filter { it.id in favoriteIds }
        } else {
            communityList
        }
    }

    val filtered = remember(sourceList, searchQuery, selectedCategory) {
        sourceList.filter { card ->
            val matchCat = selectedCategory == "All" || card.tags.any { it.equals(selectedCategory, ignoreCase = true) }
            val q = searchQuery.trim().lowercase()
            val matchQ = q.isEmpty() ||
                card.name.lowercase().contains(q) ||
                card.intro.lowercase().contains(q) ||
                card.creatorName.lowercase().contains(q) ||
                card.tags.any { it.lowercase().contains(q) }
            matchCat && matchQ
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 8.dp),
    ) {
        // Search bar + Palette accent button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        text = "Search characters...",
                        style = MaterialTheme.typography.bodyLarge,
                        color = extra.textSecondary,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search",
                        tint = extra.accent,
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(999.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = extra.card.copy(alpha = if (extra.isDark) 0.58f else 0.78f),
                    unfocusedContainerColor = extra.card.copy(alpha = if (extra.isDark) 0.46f else 0.68f),
                    focusedBorderColor = extra.accent.copy(alpha = 0.85f),
                    unfocusedBorderColor = extra.cardBorder.copy(alpha = 0.80f),
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("discover_search_input"),
            )

            Surface(
                shape = CircleShape,
                color = extra.card.copy(alpha = if (extra.isDark) 0.54f else 0.74f),
                border = BorderStroke(1.dp, extra.cardBorder.copy(alpha = 0.80f)),
            ) {
                IconButton(
                    onClick = onOpenAppearance,
                    modifier = Modifier.testTag("discover_palette_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = "Customize Theme",
                        tint = extra.accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Community / Favorites toggle pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinePillChip(
                selected = !showFavoritesOnly,
                onClick = { showFavoritesOnly = false },
                modifier = Modifier.testTag("discover_community_tab"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = null,
                    tint = if (!showFavoritesOnly) extra.accent else extra.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Community",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (!showFavoritesOnly) MaterialTheme.colorScheme.onSurface else extra.textSecondary,
                )
            }
            OutlinePillChip(
                selected = showFavoritesOnly,
                onClick = { showFavoritesOnly = true },
                modifier = Modifier.testTag("discover_favorites_tab"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = if (showFavoritesOnly) extra.accent else extra.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Favorites (${favoriteIds.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (showFavoritesOnly) MaterialTheme.colorScheme.onSurface else extra.textSecondary,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Category underline tab strip
        val categories = remember { listOf("All") + CHARACTER_TAGS }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            categories.forEach { cat ->
                val isSelected = selectedCategory == cat
                Column(
                    modifier = Modifier
                        .clickable { selectedCategory = cat }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = cat,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else extra.textSecondary,
                    )
                    Spacer(Modifier.height(6.dp))
                    val indicatorColor by animateColorAsState(
                        targetValue = if (isSelected) extra.accent else Color.Transparent,
                        animationSpec = tween(220),
                        label = "cat_indicator_color",
                    )
                    val indicatorWidth by animateDpAsState(
                        targetValue = if (isSelected) 28.dp else 8.dp,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioMediumBouncy),
                        label = "cat_indicator_width",
                    )
                    Box(
                        modifier = Modifier
                            .width(indicatorWidth)
                            .height(2.5.dp)
                            .background(indicatorColor, RoundedCornerShape(2.dp))
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        val secondaryErrors = buildList {
            if (myCharactersState is UiState.Error) add(myCharactersState.message)
            if (favoritesState is UiState.Error) add(favoritesState.message)
        }
        if (secondaryErrors.isNotEmpty() && communityState !is UiState.Error) {
            CosmicCard(
                cornerRadius = 16.dp,
                borderColor = extra.danger.copy(alpha = 0.65f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("discover_secondary_error_card"),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = "Error",
                        tint = extra.danger,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = secondaryErrors.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.danger,
                    )
                }
            }
        }

        val viewModeKey = when {
            communityState is UiState.Loading -> "loading"
            communityState is UiState.Error -> "error"
            filtered.isEmpty() -> "empty_$showFavoritesOnly"
            else -> "grid_${showFavoritesOnly}_$selectedCategory"
        }
        AnimatedContent(
            targetState = viewModeKey,
            transitionSpec = { fadeIn(tween(240, easing = FastOutSlowInEasing)) togetherWith fadeOut(tween(150)) },
            label = "discover_content_transition",
            modifier = Modifier.fillMaxSize(),
        ) { stateKey ->
            when {
                stateKey == "loading" -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = extra.accent)
                    }
                }
                stateKey == "error" && communityState is UiState.Error -> {
                    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                        CosmicCard(
                            cornerRadius = 22.dp,
                            borderColor = extra.danger.copy(alpha = 0.65f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("discover_error_card"),
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = "Load error",
                                    tint = extra.danger,
                                    modifier = Modifier.size(28.dp),
                                )
                                Text(
                                    text = "Couldn't load characters",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = communityState.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = extra.danger,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
                filtered.isEmpty() -> {
                    FadeInEntrance {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(28.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = if (showFavoritesOnly) "No Favorites Yet" else "No Characters Found",
                                    style = MaterialTheme.typography.headlineSmall,
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = if (showFavoritesOnly) {
                                        "Tap the star on any character card to bookmark it for solo chats and group adventures."
                                    } else {
                                        "No public characters yet. Create your first AI character with custom personas and worldbooks."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = extra.textSecondary,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(22.dp))
                                if (!showFavoritesOnly) {
                                    GlowPillButton(
                                        text = "Create Character",
                                        modifier = Modifier.testTag("discover_create_character_button"),
                                        onClick = onCreateBot,
                                    )
                                }
                            }
                        }
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 158.dp),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(filtered, key = { it.id }) { card ->
                            CharacterGridCard(
                                card = card,
                                isFavorite = card.id in favoriteIds,
                                onClick = { onOpenChat(card) },
                                onToggleFavorite = { onToggleFavorite(card.id) },
                                modifier = Modifier.animateItem(
                                    fadeInSpec = tween(260, easing = FastOutSlowInEasing),
                                    fadeOutSpec = tween(160),
                                    placementSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                ),
                            )
                        }
                        if (!showFavoritesOnly && communityList.isNotEmpty() && selectedCategory == "All" && searchQuery.isBlank()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Spacer(Modifier.height(8.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CharacterGridCard(
    card: CharacterCard,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalLoreColors.current
    CosmicCard(
        cornerRadius = 20.dp,
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .testTag("character_card_${card.id}"),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.95f),
            ) {
                PortraitArt(
                    name = card.name,
                    portraitStyle = card.portraitStyle,
                    portraitData = card.portraitData,
                    letterSize = 58.sp,
                    modifier = Modifier.fillMaxSize(),
                )

                // Dark scrim at bottom of portrait for creator name legibility
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                            )
                        )
                )

                // Frosted pill Public badge
                if (card.visibility == "PUBLIC") {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = extra.accent.copy(alpha = 0.74f),
                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.30f)),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Public,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = "Public",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                        }
                    }
                }

                // Top-right favorite star (48dp touch target)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp),
                ) {
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.testTag("fav_button_${card.id}"),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF0E0C1A).copy(alpha = 0.44f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Outlined.StarBorder,
                                contentDescription = if (isFavorite) "Remove favorite" else "Add favorite",
                                tint = if (isFavorite) extra.accent else Color.White,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }

                Text(
                    text = "by ${card.creatorName.ifBlank { "Creator" }}",
                    style = MaterialTheme.typography.bodySmall.copy(color = Color.White.copy(alpha = 0.92f)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(extra.card.copy(alpha = if (extra.isDark) 0.42f else 0.62f))
                    .padding(12.dp),
            ) {
                Text(
                    text = card.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = card.intro.ifBlank { card.description },
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (card.tags.isNotEmpty() || card.worldbookCount > 0) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (card.tags.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = extra.accent.copy(alpha = 0.14f),
                                border = BorderStroke(0.8.dp, extra.cardBorder.copy(alpha = 0.7f)),
                            ) {
                                Text(
                                    text = card.tags.first(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extra.textSecondary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                )
                            }
                        }
                        if (card.worldbookCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = extra.accent.copy(alpha = 0.14f),
                                border = BorderStroke(0.8.dp, extra.accent.copy(alpha = 0.38f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                                        contentDescription = null,
                                        tint = extra.accent,
                                        modifier = Modifier.size(11.dp),
                                    )
                                    Text(
                                        text = "${card.worldbookCount} lore",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extra.accent,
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
