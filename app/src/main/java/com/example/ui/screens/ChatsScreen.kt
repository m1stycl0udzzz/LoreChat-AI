package com.example.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.core.graphics.toColorInt
import com.example.data.CharacterCard
import com.example.data.ChatFolder
import com.example.data.ChatModelOption
import com.example.data.ChatSession
import com.example.data.UiState
import com.example.ui.components.CosmicCard
import com.example.ui.components.FadeInEntrance
import com.example.ui.components.FolderCreateDialog
import com.example.ui.components.GlowPillButton
import com.example.ui.components.MoveToFolderSheet
import com.example.ui.components.OutlinePillChip
import com.example.ui.components.PortraitArt
import com.example.ui.theme.LocalLoreColors

private enum class ChatsFilter(val label: String) {
    ALL("All"),
    SOLO("Solo"),
    GROUP("Group"),
    PINNED("Pinned"),
}

private fun hasSentMessageInChat(session: ChatSession): Boolean {
    if (session.chatType == "GROUP") {
        return session.hasUserMessage == true || session.messageCount >= 1L
    }
    return when (session.hasUserMessage) {
        true -> true
        false -> false
        // Legacy sessions created before hasUserMessage existed:
        // auto-sent solo welcome messages leave messageCount == 1 and lastSpeakerName == bot name.
        null -> session.messageCount >= 2L ||
            (session.messageCount == 1L && session.memberNames.firstOrNull() != session.lastSpeakerName)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatsScreen(
    chatsState: UiState<List<ChatSession>>,
    foldersState: UiState<List<ChatFolder>>,
    characters: List<CharacterCard>,
    onOpenChat: (String) -> Unit,
    onTogglePin: (ChatSession) -> Unit,
    onToggleArchive: (ChatSession) -> Unit,
    onDuplicateChat: (ChatSession) -> Unit,
    onDeleteChat: (String) -> Unit,
    onSaveFolder: (id: String?, name: String, colorHex: String) -> Unit,
    onDeleteFolder: (String) -> Unit,
    onAssignFolder: (chatId: String, folderId: String?) -> Unit,
    onCreateFirstBot: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalLoreColors.current
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(ChatsFilter.ALL) }
    var activeFolderId by remember { mutableStateOf<String?>(null) }
    var showCreateFolder by remember { mutableStateOf(false) }
    var deleteFolderConfirm by remember { mutableStateOf<ChatFolder?>(null) }
    var moveFolderTarget by remember { mutableStateOf<ChatSession?>(null) }

    val folders = (foldersState as? UiState.Success)?.data.orEmpty()
    val foldersById = remember(folders) { folders.associateBy { it.id } }
    val charactersById = remember(characters) { characters.associateBy { it.id } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 10.dp),
    ) {
        // Header row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Chats",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        if (foldersState is UiState.Error && chatsState !is UiState.Error) {
            CosmicCard(
                cornerRadius = 16.dp,
                borderColor = extra.danger.copy(alpha = 0.65f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("folders_error_card"),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = "Folders error",
                        tint = extra.danger,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = foldersState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = extra.danger,
                    )
                }
            }
        }

        when (chatsState) {
            is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = extra.accent)
            }
            is UiState.Error -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                CosmicCard(
                    cornerRadius = 22.dp,
                    borderColor = extra.danger.copy(alpha = 0.65f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chats_error_card"),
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
                            text = "Couldn't load chats",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = chatsState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = extra.danger,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            is UiState.Success -> {
                val branchesByRoot = remember(chatsState.data) {
                    chatsState.data
                        .filter { !it.parentChatId.isNullOrBlank() && !it.archived }
                        .groupBy { it.parentChatId!! }
                }
                val rootChats = remember(chatsState.data, branchesByRoot) {
                    chatsState.data.filter { session ->
                        if (!session.parentChatId.isNullOrBlank() || session.archived) return@filter false
                        val branches = branchesByRoot[session.id].orEmpty()
                        hasSentMessageInChat(session) || branches.any { hasSentMessageInChat(it) }
                    }
                }
                if (rootChats.isEmpty()) {
                    FadeInEntrance {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 28.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "No Active Stories Yet",
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Create a character or pick one from Discover to start streaming a roleplay conversation.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = extra.textSecondary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(26.dp))
                            GlowPillButton(
                                text = "Create First Bot",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("create_first_bot_button"),
                                onClick = onCreateFirstBot,
                            )
                        }
                    }
                    }
                } else {
                    val q = searchQuery.trim().lowercase()
                    val filteredChats = remember(branchesByRoot, rootChats, q, activeFilter, activeFolderId) {
                        rootChats
                            .filter { session ->
                                val matchesFilter = when (activeFilter) {
                                    ChatsFilter.ALL -> true
                                    ChatsFilter.SOLO -> session.chatType == "SOLO"
                                    ChatsFilter.GROUP -> session.chatType == "GROUP"
                                    ChatsFilter.PINNED -> session.pinned
                                }
                                val matchesFolder = activeFolderId == null || session.folderId == activeFolderId
                                val matchesQuery = q.isEmpty() ||
                                    session.title.lowercase().contains(q) ||
                                    session.lastMessagePreview.lowercase().contains(q) ||
                                    session.memberNames.any { it.lowercase().contains(q) } ||
                                    (branchesByRoot[session.id]?.any { b ->
                                        b.branchLabel.lowercase().contains(q) ||
                                        b.lastMessagePreview.lowercase().contains(q)
                                    } == true)
                                matchesFilter && matchesFolder && matchesQuery
                            }
                            .map { session ->
                                val branches = branchesByRoot[session.id].orEmpty()
                                val latestSession = (listOf(session) + branches).maxByOrNull { it.updatedAt?.seconds ?: 0L } ?: session
                                if (latestSession.id != session.id && (latestSession.updatedAt?.seconds ?: 0L) > (session.updatedAt?.seconds ?: 0L)) {
                                    session.copy(
                                        lastMessagePreview = latestSession.lastMessagePreview,
                                        lastSpeakerName = latestSession.lastSpeakerName,
                                        updatedAt = latestSession.updatedAt,
                                    )
                                } else {
                                    session
                                }
                            }
                            .sortedWith(
                                compareByDescending<ChatSession> { it.pinned }
                                    .thenByDescending { it.updatedAt?.seconds ?: 0L }
                            )
                    }

                    // Instant search bar
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search chats, bots, previews…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = extra.textSecondary) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Rounded.Close, "Clear search", tint = extra.textSecondary)
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(999.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = extra.accent.copy(alpha = 0.85f),
                            unfocusedBorderColor = extra.cardBorder.copy(alpha = 0.80f),
                            focusedContainerColor = extra.card.copy(alpha = if (extra.isDark) 0.56f else 0.76f),
                            unfocusedContainerColor = extra.card.copy(alpha = if (extra.isDark) 0.46f else 0.68f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag("chats_search_input"),
                    )

                    // Filter chips row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ChatsFilter.entries.forEach { filter ->
                            OutlinePillChip(
                                selected = activeFilter == filter,
                                onClick = { activeFilter = filter },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                                modifier = Modifier.testTag("chats_filter_${filter.name.lowercase()}"),
                            ) {
                                Text(filter.label, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    // Custom Folder filter row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinePillChip(
                            selected = activeFolderId == null,
                            onClick = { activeFolderId = null },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("folder_filter_all"),
                        ) {
                            Text("All Folders", style = MaterialTheme.typography.labelSmall)
                        }
                        folders.forEach { folder ->
                            val tint = runCatching { Color(folder.colorHex.toColorInt()) }.getOrElse { extra.accent }
                            val isSelected = activeFolderId == folder.id
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (isSelected) tint.copy(alpha = 0.22f) else extra.card.copy(alpha = if (extra.isDark) 0.48f else 0.68f),
                                border = BorderStroke(1.dp, if (isSelected) tint else extra.cardBorder.copy(alpha = 0.82f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .testTag("folder_filter_${folder.id}")
                                    .combinedClickable(
                                        onClick = { activeFolderId = if (isSelected) null else folder.id },
                                        onLongClick = { deleteFolderConfirm = folder },
                                    ),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(Modifier.size(8.dp).clip(CircleShape).background(tint))
                                    Text(folder.name, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        OutlinePillChip(
                            onClick = { showCreateFolder = true },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("new_folder_chip"),
                        ) {
                            Icon(Icons.Rounded.Add, null, tint = extra.accent, modifier = Modifier.size(14.dp))
                            Text("Folder", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    if (filteredChats.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = when {
                                    q.isNotEmpty() -> "No chats match \"$searchQuery\"."
                                    activeFolderId != null -> "No chats in this folder yet. Tap a chat's menu to move it here!"
                                    activeFilter == ChatsFilter.PINNED -> "Pin a favorite story to keep it at the top!"
                                    else -> "No stories in this filter yet."
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                color = extra.textSecondary,
                                textAlign = TextAlign.Center,
                            )
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(filteredChats, key = { it.id }) { session ->
                                val members = remember(session.memberIds, charactersById) {
                                    session.memberIds.mapNotNull { charactersById[it] }
                                }
                                ChatRowCard(
                                    session = session,
                                    members = members,
                                    folder = session.folderId?.let { foldersById[it] },
                                    onClick = { onOpenChat(session.id) },
                                    onMoveToFolder = { moveFolderTarget = session },
                                    onTogglePin = { onTogglePin(session) },
                                    onToggleArchive = { onToggleArchive(session) },
                                    onDuplicate = { onDuplicateChat(session) },
                                    onDelete = { onDeleteChat(session.id) },
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = tween(250, easing = FastOutSlowInEasing),
                                        fadeOutSpec = tween(160),
                                        placementSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateFolder) {
        FolderCreateDialog(
            onDismiss = { showCreateFolder = false },
            onSave = { name, hex ->
                showCreateFolder = false
                onSaveFolder(null, name, hex)
            },
        )
    }

    deleteFolderConfirm?.let { folder ->
        AlertDialog(
            onDismissRequest = { deleteFolderConfirm = null },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Delete folder \"${folder.name}\"?") },
            text = { Text("Chats inside this folder won't be deleted, just unfiled.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (activeFolderId == folder.id) activeFolderId = null
                        onDeleteFolder(folder.id)
                        deleteFolderConfirm = null
                    },
                ) { Text("Delete", color = extra.danger) }
            },
            dismissButton = {
                TextButton(onClick = { deleteFolderConfirm = null }) { Text("Cancel", color = extra.textSecondary) }
            },
        )
    }

    moveFolderTarget?.let { targetChat ->
        MoveToFolderSheet(
            folders = folders,
            currentFolderId = targetChat.folderId,
            onDismiss = { moveFolderTarget = null },
            onSelectFolder = { chosenId ->
                moveFolderTarget = null
                onAssignFolder(targetChat.id, chosenId)
            },
        )
    }
}

@Composable
private fun ChatRowCard(
    session: ChatSession,
    members: List<CharacterCard>,
    folder: ChatFolder?,
    onClick: () -> Unit,
    onMoveToFolder: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleArchive: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalLoreColors.current
    val modelOption = ChatModelOption.fromKey(session.selectedModel)
    val isGroup = session.chatType == "GROUP"
    var showMenu by remember { mutableStateOf(false) }

    CosmicCard(
        cornerRadius = 20.dp,
        borderColor = if (session.pinned) extra.accent.copy(alpha = 0.55f) else null,
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .testTag("chat_row_${session.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Avatar (stacked bot avatars for group chats, bot profile picture for solo chats)
            Box(modifier = Modifier.size(54.dp)) {
                if (isGroup && (members.size >= 2 || session.memberNames.size >= 2)) {
                    val firstMember = members.getOrNull(0)
                    val secondMember = members.getOrNull(1)
                    PortraitArt(
                        name = firstMember?.name ?: session.memberNames.getOrElse(0) { "A" },
                        portraitStyle = firstMember?.portraitStyle ?: session.memberStyles.getOrElse(0) { "EMBER" },
                        portraitData = firstMember?.avatarData ?: firstMember?.portraitData,
                        letterSize = 18.sp,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .align(Alignment.TopStart),
                    )
                    PortraitArt(
                        name = secondMember?.name ?: session.memberNames.getOrElse(1) { "B" },
                        portraitStyle = secondMember?.portraitStyle ?: session.memberStyles.getOrElse(1) { "TEAL" },
                        portraitData = secondMember?.avatarData ?: secondMember?.portraitData,
                        letterSize = 18.sp,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .align(Alignment.BottomEnd)
                            .offset(x = 0.dp, y = 0.dp),
                    )
                } else {
                    val primaryMember = members.firstOrNull()
                    PortraitArt(
                        name = primaryMember?.name ?: session.title,
                        portraitStyle = primaryMember?.portraitStyle ?: session.memberStyles.firstOrNull() ?: "PLUM",
                        portraitData = primaryMember?.avatarData ?: primaryMember?.portraitData,
                        letterSize = 24.sp,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(16.dp)),
                    )
                }
            }

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = session.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (session.pinned) {
                        Icon(
                            imageVector = Icons.Rounded.PushPin,
                            contentDescription = "Pinned",
                            tint = extra.accent,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    if (isGroup) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = extra.accent.copy(alpha = 0.16f),
                        ) {
                            Text(
                                text = "Group · ${session.memberIds.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = extra.accent,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    if (folder != null) {
                        val fTint = runCatching { Color(folder.colorHex.toColorInt()) }.getOrElse { extra.accent }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = fTint.copy(alpha = 0.16f),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Box(Modifier.size(6.dp).clip(CircleShape).background(fTint))
                                Text(folder.name, style = MaterialTheme.typography.labelSmall, color = fTint, maxLines = 1)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = session.lastMessagePreview.ifBlank { "Tap to continue the story" },
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${modelOption.label} · ${session.messageCount} msgs",
                    style = MaterialTheme.typography.labelSmall,
                    color = extra.accent.copy(alpha = 0.85f),
                )
            }

            Box {
                IconButton(
                    onClick = { showMenu = true },
                    modifier = Modifier.testTag("chat_row_menu_${session.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Chat actions",
                        tint = extra.textSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    containerColor = MaterialTheme.colorScheme.surface,
                ) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Folder, null, tint = extra.accent, modifier = Modifier.size(18.dp)) },
                        text = { Text("Move to folder") },
                        onClick = { showMenu = false; onMoveToFolder() },
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.PushPin, null, tint = extra.accent, modifier = Modifier.size(18.dp)) },
                        text = { Text(if (session.pinned) "Unpin" else "Pin to top") },
                        onClick = { showMenu = false; onTogglePin() },
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = extra.danger, modifier = Modifier.size(18.dp)) },
                        text = { Text("Delete", color = extra.danger) },
                        onClick = { showMenu = false; onDelete() },
                    )
                }
            }
        }
    }
}
