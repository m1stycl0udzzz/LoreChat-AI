package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.CharacterCard
import com.example.data.Persona
import com.example.data.PortraitUtils
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.ui.components.CosmicCard
import com.example.ui.components.GlowPillButton
import com.example.ui.components.ImageCropperDialog
import com.example.ui.components.PortraitArt
import com.example.ui.theme.LocalLoreColors
import com.example.ui.theme.findAccentPreset
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    uid: String,
    fallbackName: String,
    fallbackPhotoUrl: String?,
    darkTheme: Boolean,
    accentHex: String,
    profileState: UiState<UserProfile?>,
    myCharactersState: UiState<List<CharacterCard>>,
    personasState: UiState<List<Persona>>,
    onToggleDark: () -> Unit,
    onUpdateProfile: (displayName: String, bio: String, avatarData: String?, clearPhotoUrl: Boolean) -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenPersonas: () -> Unit,
    onOpenCreate: () -> Unit,
    onSignOut: () -> Unit,
    onEditBot: (CharacterCard) -> Unit,
    onDuplicateBot: (CharacterCard) -> Unit,
    onChatBot: (CharacterCard) -> Unit,
    onDeleteBot: (String) -> Unit,
    onCopiedUid: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalLoreColors.current
    val context = LocalContext.current
    var showEditProfile by remember { mutableStateOf(false) }
    var deleteBotConfirm by remember { mutableStateOf<CharacterCard?>(null) }

    val profile = (profileState as? UiState.Success)?.data
    val myBots = (myCharactersState as? UiState.Success)?.data.orEmpty()
    val personas = (personasState as? UiState.Success)?.data.orEmpty()
    val displayName = profile?.displayName?.ifBlank { fallbackName } ?: fallbackName.ifBlank { "Creator" }
    val bio = profile?.bio.orEmpty()
    val avatarData = profile?.avatarData
    val photoUrl = profile?.photoUrl ?: fallbackPhotoUrl
    val totalMessages = profile?.totalMessages ?: 0L
    val accentPreset = findAccentPreset(accentHex)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Profile Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .testTag("profile_avatar_edit_trigger")
                        .clickable { showEditProfile = true },
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .align(Alignment.Center)
                            .clip(CircleShape),
                    ) {
                        if (!avatarData.isNullOrBlank()) {
                            PortraitArt(
                                name = displayName,
                                portraitStyle = "PLUM",
                                portraitData = avatarData,
                                letterSize = 26.sp,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .border(2.dp, extra.accent.copy(alpha = 0.65f), CircleShape),
                            )
                        } else if (!photoUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = photoUrl,
                                contentDescription = displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                                    .border(2.dp, extra.cardBorder, CircleShape),
                            )
                        } else {
                            PortraitArt(
                                name = displayName,
                                portraitStyle = "PLUM",
                                portraitData = null,
                                letterSize = 26.sp,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape),
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = extra.accent,
                        border = BorderStroke(2.dp, MaterialTheme.colorScheme.background),
                        modifier = Modifier
                            .size(26.dp)
                            .align(Alignment.BottomEnd),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.CameraAlt,
                                contentDescription = "Edit profile photo",
                                tint = Color.White,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(18.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 2.dp),
                    )
                    if (bio.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = bio,
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 2.dp),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = extra.card.copy(alpha = if (extra.isDark) 0.56f else 0.76f),
                            border = BorderStroke(1.dp, extra.cardBorder),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cb.setPrimaryClip(ClipData.newPlainText("LoreChat UID", uid))
                                    onCopiedUid()
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    text = "UID:${uid.take(8)}…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extra.textSecondary,
                                    maxLines = 1,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy UID",
                                    tint = extra.textSecondary,
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = extra.accent.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(999.dp))
                                .testTag("edit_profile_button")
                                .clickable { showEditProfile = true },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = null,
                                    tint = extra.accent,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = "Edit",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = extra.accent,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
                IconButton(
                    onClick = onToggleDark,
                    modifier = Modifier.testTag("profile_theme_toggle"),
                ) {
                    Icon(
                        imageVector = if (darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = "Toggle Light/Dark Mode",
                        tint = extra.accent,
                    )
                }
            }
        }

        // Profile / Personas Load Errors
        if (profileState is UiState.Error) {
            item(key = "profile_error") {
                CosmicCard(
                    cornerRadius = 16.dp,
                    borderColor = extra.danger.copy(alpha = 0.65f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_error_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Rounded.Warning, "Profile error", tint = extra.danger, modifier = Modifier.size(18.dp))
                        Text(profileState.message, style = MaterialTheme.typography.bodySmall, color = extra.danger)
                    }
                }
            }
        }
        if (personasState is UiState.Error) {
            item(key = "profile_personas_error") {
                CosmicCard(
                    cornerRadius = 16.dp,
                    borderColor = extra.danger.copy(alpha = 0.65f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_personas_error_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Rounded.Warning, "Personas error", tint = extra.danger, modifier = Modifier.size(18.dp))
                        Text(personasState.message, style = MaterialTheme.typography.bodySmall, color = extra.danger)
                    }
                }
            }
        }

        // Stats Row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                StatColumn(value = totalMessages.toString(), label = "Messages")
                StatColumn(value = myBots.size.toString(), label = "Characters")
                StatColumn(value = personas.size.toString(), label = "Personas")
            }
        }

        // Appearance card
        item {
            CosmicCard(
                cornerRadius = 22.dp,
                onClick = onOpenAppearance,
                modifier = Modifier.fillMaxWidth().testTag("profile_appearance_card"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(extra.accent.copy(alpha = 0.22f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Palette,
                            contentDescription = null,
                            tint = extra.accent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Appearance",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "${if (darkTheme) "Dark" else "Light"} · ${accentPreset.label} accent",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.textSecondary,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(accentPreset.primary)
                            .border(1.5.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(Icons.Rounded.ChevronRight, null, tint = extra.textSecondary)
                }
            }
        }

        // Quick Actions Card: Personas | Create | Sign out
        item {
            CosmicCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    QuickActionTile(
                        icon = Icons.Rounded.SatelliteAlt,
                        label = "Personas",
                        tag = "profile_personas_action",
                        onClick = onOpenPersonas,
                    )
                    QuickActionTile(
                        icon = Icons.Rounded.RocketLaunch,
                        label = "Create",
                        tag = "profile_create_action",
                        onClick = onOpenCreate,
                    )
                    QuickActionTile(
                        icon = Icons.AutoMirrored.Rounded.Logout,
                        label = "Sign out",
                        tag = "profile_signout_action",
                        onClick = onSignOut,
                    )
                }
            }
        }

        // My Bots Section
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "My Bots",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = myBots.size.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    color = extra.accent,
                )
            }
        }

        when (myCharactersState) {
            is UiState.Loading -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = extra.accent, modifier = Modifier.size(28.dp))
                    }
                }
            }
            is UiState.Error -> {
                item {
                    CosmicCard(
                        cornerRadius = 20.dp,
                        borderColor = extra.danger.copy(alpha = 0.65f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_bots_error_card"),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.Warning, "My bots error", tint = extra.danger, modifier = Modifier.size(20.dp))
                            Text(
                                text = myCharactersState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = extra.danger,
                            )
                        }
                    }
                }
            }
            is UiState.Success -> if (myBots.isEmpty()) {
                item {
                    CosmicCard(
                        cornerRadius = 20.dp,
                        onClick = onOpenCreate,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 26.dp, horizontal = 18.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Tap Create to build your first character.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = extra.textSecondary,
                            )
                        }
                    }
                }
            } else {
                items(myBots, key = { it.id }) { bot ->
                var showMenu by remember(bot.id) { mutableStateOf(false) }
                CosmicCard(
                    cornerRadius = 18.dp,
                    onClick = { onChatBot(bot) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PortraitArt(
                            name = bot.name,
                            portraitStyle = bot.portraitStyle,
                            portraitData = bot.avatarData ?: bot.portraitData,
                            letterSize = 20.sp,
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(14.dp)),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                bot.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${bot.visibility.lowercase().replaceFirstChar { it.uppercase() }} · ${bot.worldbookCount} lore",
                                style = MaterialTheme.typography.bodySmall,
                                color = extra.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { onEditBot(bot) }) {
                            Icon(Icons.Rounded.Edit, "Edit ${bot.name}", tint = extra.accent, modifier = Modifier.size(20.dp))
                        }
                        Box {
                            IconButton(
                                onClick = { showMenu = true },
                                modifier = Modifier.testTag("bot_more_${bot.id}"),
                            ) {
                                Icon(Icons.Rounded.MoreVert, "More actions for ${bot.name}", tint = extra.textSecondary, modifier = Modifier.size(20.dp))
                            }
                            DropdownMenu(
                                expanded = showMenu,
                                onDismissRequest = { showMenu = false },
                                containerColor = MaterialTheme.colorScheme.surface,
                            ) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.Edit, null, tint = extra.accent) },
                                    text = { Text("Edit character") },
                                    onClick = {
                                        showMenu = false
                                        onEditBot(bot)
                                    },
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, null, tint = extra.textSecondary) },
                                    text = { Text("Duplicate") },
                                    modifier = Modifier.testTag("duplicate_bot_${bot.id}"),
                                    onClick = {
                                        showMenu = false
                                        onDuplicateBot(bot)
                                    },
                                )
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = extra.danger) },
                                    text = { Text("Delete", color = extra.danger) },
                                    onClick = {
                                        showMenu = false
                                        deleteBotConfirm = bot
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

    deleteBotConfirm?.let { botToDelete ->
        AlertDialog(
            onDismissRequest = { deleteBotConfirm = null },
            containerColor = MaterialTheme.colorScheme.surface,
            icon = { Icon(Icons.Rounded.Warning, null, tint = extra.danger) },
            title = { Text("Delete ${botToDelete.name}?") },
            text = {
                Text("This permanently deletes this bot, its worldbook entries, and its solo chats. This cannot be undone.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteBotConfirm = null
                        onDeleteBot(botToDelete.id)
                    },
                    modifier = Modifier.testTag("profile_confirm_delete_bot"),
                ) {
                    Text("Delete", color = extra.danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteBotConfirm = null }) {
                    Text("Cancel", color = extra.textSecondary)
                }
            },
        )
    }

    if (showEditProfile) {
        EditProfileSheet(
            initialName = displayName,
            initialBio = bio,
            initialAvatarData = avatarData,
            fallbackPhotoUrl = photoUrl,
            onDismiss = { showEditProfile = false },
            onSave = { newName, newBio, newAvatar, clearPhoto ->
                showEditProfile = false
                onUpdateProfile(newName, newBio, newAvatar, clearPhoto)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditProfileSheet(
    initialName: String,
    initialBio: String,
    initialAvatarData: String?,
    fallbackPhotoUrl: String?,
    onDismiss: () -> Unit,
    onSave: (displayName: String, bio: String, avatarData: String?, clearPhotoUrl: Boolean) -> Unit,
) {
    val extra = LocalLoreColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var displayName by remember { mutableStateOf(initialName) }
    var bio by remember { mutableStateOf(initialBio) }
    var avatarData by remember { mutableStateOf(initialAvatarData) }
    var removedPhoto by remember { mutableStateOf(false) }
    var pendingCropBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bmp = PortraitUtils.loadOrientedBitmap(context, uri)
                if (bmp != null) pendingCropBitmap = bmp
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Edit Profile",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
            )

            // Circular avatar preview with unclipped camera badge
            Box(
                modifier = Modifier
                    .size(102.dp)
                    .clickable {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
            ) {
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .align(Alignment.Center)
                        .clip(CircleShape),
                ) {
                    if (!avatarData.isNullOrBlank()) {
                        PortraitArt(
                            name = displayName,
                            portraitStyle = "PLUM",
                            portraitData = avatarData,
                            letterSize = 36.sp,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .border(2.dp, extra.accent, CircleShape),
                        )
                    } else if (!removedPhoto && !fallbackPhotoUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = fallbackPhotoUrl,
                            contentDescription = displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .border(2.dp, extra.cardBorder, CircleShape),
                        )
                    } else {
                        PortraitArt(
                            name = displayName,
                            portraitStyle = "PLUM",
                            portraitData = null,
                            letterSize = 36.sp,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape),
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = extra.accent,
                    border = BorderStroke(2.dp, MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .size(32.dp)
                        .align(Alignment.BottomEnd),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.CameraAlt,
                            contentDescription = "Choose photo",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                ) {
                    Text("Change Photo", color = extra.accent)
                }
                if (!avatarData.isNullOrBlank() || (!removedPhoto && !fallbackPhotoUrl.isNullOrBlank())) {
                    TextButton(
                        onClick = {
                            avatarData = null
                            removedPhoto = true
                        },
                    ) {
                        Text("Remove", color = extra.danger)
                    }
                }
            }

            OutlinedTextField(
                value = displayName,
                onValueChange = { displayName = it.take(80) },
                label = { Text("Display Name") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_name_input"),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = extra.accent,
                    unfocusedBorderColor = extra.cardBorder,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                ),
            )

            OutlinedTextField(
                value = bio,
                onValueChange = { bio = it.take(300) },
                label = { Text("Bio (optional)") },
                placeholder = { Text("Tell creators a bit about yourself…") },
                minLines = 3,
                maxLines = 4,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_bio_input"),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = extra.accent,
                    unfocusedBorderColor = extra.cardBorder,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                ),
            )

            GlowPillButton(
                text = "Save Profile",
                enabled = displayName.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_profile_button"),
                onClick = {
                    onSave(
                        displayName.trim(),
                        bio.trim(),
                        avatarData,
                        removedPhoto,
                    )
                },
            )
        }
    }

    pendingCropBitmap?.let { bmp ->
        ImageCropperDialog(
            sourceBitmap = bmp,
            avatarOnly = true,
            onDismiss = { pendingCropBitmap = null },
            onCropped = { _, croppedAvatar ->
                avatarData = croppedAvatar
                removedPhoto = false
                pendingCropBitmap = null
            },
        )
    }
}

@Composable
private fun StatColumn(value: String, label: String) {
    val extra = LocalLoreColors.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = extra.textSecondary,
        )
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    tag: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .testTag(tag)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
