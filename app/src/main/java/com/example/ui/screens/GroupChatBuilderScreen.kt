package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CharacterCard
import com.example.ui.components.CosmicBackdrop
import com.example.ui.components.CosmicCard
import com.example.ui.components.GlowPillButton
import com.example.ui.components.OutlinePillChip
import com.example.ui.components.PortraitArt
import com.example.ui.theme.LocalLoreColors

private enum class GroupSourceFilter(val label: String) {
    ALL("All"),
    CREATED("Created by me"),
    FAVORITES("Favorites"),
}

@Composable
fun GroupChatBuilderScreen(
    myBots: List<CharacterCard>,
    favoriteBots: List<CharacterCard>,
    onBack: () -> Unit,
    onCreateGroupChat: (title: String, members: List<CharacterCard>) -> Unit,
) {
    BackHandler(onBack = onBack)
    val extra = LocalLoreColors.current

    val myIds = remember(myBots) { myBots.map { it.id }.toSet() }
    val favIds = remember(favoriteBots) { favoriteBots.map { it.id }.toSet() }
    val allCandidates = remember(myBots, favoriteBots) {
        (myBots + favoriteBots.filterNot { it.disallowGroupChat }).distinctBy { it.id }
    }

    var groupTitle by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(GroupSourceFilter.ALL) }
    val selectedIds = remember { mutableStateListOf<String>() }

    val filtered = remember(allCandidates, filter, myIds, favIds) {
        when (filter) {
            GroupSourceFilter.ALL -> allCandidates
            GroupSourceFilter.CREATED -> allCandidates.filter { it.id in myIds }
            GroupSourceFilter.FAVORITES -> allCandidates.filter { it.id in favIds }
        }
    }

    val selectedMembers = remember(selectedIds.toList(), allCandidates) {
        selectedIds.mapNotNull { id -> allCandidates.firstOrNull { it.id == id } }
    }

    CosmicBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
        ) {
            // Top bar
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = extra.card.copy(alpha = if (extra.isDark) 0.56f else 0.82f),
                border = BorderStroke(1.dp, extra.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("group_builder_back")) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Icon(
                        Icons.Rounded.Groups,
                        contentDescription = null,
                        tint = extra.accent,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "New Group Chat",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = extra.accent.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.45f)),
                        modifier = Modifier.padding(end = 10.dp),
                    ) {
                        Text(
                            text = "${selectedIds.size}/9",
                            style = MaterialTheme.typography.labelMedium,
                            color = extra.accent,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Pick 2–9 bots (up to 10 speakers with you) to share a live scene.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = extra.textSecondary,
                )

                OutlinedTextField(
                    value = groupTitle,
                    onValueChange = { groupTitle = it.take(80) },
                    label = { Text("Group Title (optional)") },
                    placeholder = { Text("e.g. Midnight Café, Rival Squad…") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = extra.accent,
                        unfocusedBorderColor = extra.cardBorder,
                        focusedContainerColor = extra.card.copy(alpha = if (extra.isDark) 0.56f else 0.78f),
                        unfocusedContainerColor = extra.card.copy(alpha = if (extra.isDark) 0.48f else 0.70f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("group_builder_title_input"),
                )

                // Selected members preview strip
                AnimatedVisibility(visible = selectedMembers.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        selectedMembers.forEach { member ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = extra.accent.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { selectedIds.remove(member.id) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    PortraitArt(
                                        name = member.name,
                                        portraitStyle = member.portraitStyle,
                                        portraitData = member.avatarData ?: member.portraitData,
                                        letterSize = 12.sp,
                                        modifier = Modifier.size(26.dp).clip(CircleShape),
                                    )
                                    Text(
                                        text = member.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                    )
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Remove ${member.name}",
                                        tint = extra.accent,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Filter chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    GroupSourceFilter.entries.forEach { tab ->
                        OutlinePillChip(
                            selected = filter == tab,
                            onClick = { filter = tab },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("group_filter_${tab.name.lowercase()}"),
                        ) {
                            when (tab) {
                                GroupSourceFilter.CREATED -> Icon(
                                    Icons.Rounded.Person,
                                    null,
                                    tint = if (filter == tab) extra.accent else extra.textSecondary,
                                    modifier = Modifier.size(15.dp),
                                )
                                GroupSourceFilter.FAVORITES -> Icon(
                                    Icons.Rounded.Favorite,
                                    null,
                                    tint = if (filter == tab) extra.accent else extra.textSecondary,
                                    modifier = Modifier.size(15.dp),
                                )
                                GroupSourceFilter.ALL -> Unit
                            }
                            Text(tab.label, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                AnimatedContent(
                    targetState = filtered,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    modifier = Modifier.weight(1f),
                    label = "group_candidates_list",
                ) { list ->
                    if (list.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CosmicCard(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(22.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Groups,
                                        contentDescription = null,
                                        tint = extra.accent.copy(alpha = 0.7f),
                                        modifier = Modifier.size(34.dp),
                                    )
                                    Text(
                                        text = when (filter) {
                                            GroupSourceFilter.CREATED -> "You haven't created any bots yet."
                                            GroupSourceFilter.FAVORITES -> "You haven't favorited any bots yet."
                                            GroupSourceFilter.ALL -> "Create bots or favorite public bots in Discover first."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = extra.textSecondary,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(list, key = { it.id }) { bot ->
                                val isPicked = bot.id in selectedIds
                                val isFav = bot.id in favIds
                                val isMine = bot.id in myIds
                                CosmicCard(
                                    cornerRadius = 18.dp,
                                    borderColor = if (isPicked) extra.accent else null,
                                    onClick = {
                                        if (isPicked) selectedIds.remove(bot.id)
                                        else if (selectedIds.size < 9) selectedIds.add(bot.id)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("group_bot_card_${bot.id}"),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(
                                                if (isPicked) extra.accent.copy(alpha = 0.12f) else Color.Transparent
                                            )
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        PortraitArt(
                                            name = bot.name,
                                            portraitStyle = bot.portraitStyle,
                                            portraitData = bot.avatarData ?: bot.portraitData,
                                            letterSize = 20.sp,
                                            modifier = Modifier
                                                .size(52.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .border(
                                                    width = if (isPicked) 2.dp else 0.8.dp,
                                                    color = if (isPicked) extra.accent else extra.cardBorder,
                                                    shape = RoundedCornerShape(14.dp),
                                                ),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            Text(
                                                text = bot.name,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = buildString {
                                                    append(
                                                        when {
                                                            isMine && isFav -> "My Bot · Favorite"
                                                            isMine -> "My Bot"
                                                            else -> "Favorite"
                                                        }
                                                    )
                                                    bot.tags.firstOrNull()?.let { append(" · $it") }
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = extra.accent.copy(alpha = 0.85f),
                                            )
                                            if (bot.intro.isNotBlank()) {
                                                Text(
                                                    text = bot.intro,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = extra.textSecondary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(if (isPicked) extra.accent else Color.Transparent)
                                                .border(
                                                    width = 1.5.dp,
                                                    color = if (isPicked) extra.accent else extra.cardBorder,
                                                    shape = CircleShape,
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            if (isPicked) {
                                                Icon(
                                                    Icons.Rounded.Check,
                                                    contentDescription = "Selected",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp),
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

            // Bottom Create button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                GlowPillButton(
                    text = if (selectedIds.size < 2) {
                        "Pick at least 2 bots"
                    } else {
                        "Create Group Chat (${selectedIds.size})"
                    },
                    enabled = selectedIds.size >= 2,
                    leadingContent = {
                        Icon(
                            Icons.Rounded.Groups,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("confirm_group_chat_button"),
                    onClick = { onCreateGroupChat(groupTitle, selectedMembers) },
                )
            }
        }
    }
}
