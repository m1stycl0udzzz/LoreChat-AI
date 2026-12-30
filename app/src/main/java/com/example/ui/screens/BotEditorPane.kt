package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CharacterDraft
import com.example.data.PortraitStyle
import com.example.data.PortraitUtils
import com.example.data.VisibilityOption
import com.example.data.parseExampleConversations
import com.example.ui.components.AskStudioPromptDialog
import com.example.ui.components.CosmicCard
import com.example.ui.components.ExampleConversationsDialog
import com.example.ui.components.GenderSelectorRow
import com.example.ui.components.GlowPillButton
import com.example.ui.components.ImageCropperDialog
import com.example.ui.components.OutlinePillChip
import com.example.ui.components.PortraitArt
import com.example.ui.components.TagPickerDialog
import com.example.ui.theme.LocalLoreColors
import com.example.ui.theme.portraitGradientColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BotEditorPane(
    showQuickMode: Boolean,
    draft: CharacterDraft,
    quickDefinition: String,
    isQuickGenerating: Boolean,
    studioFieldLoading: String?,
    isSaving: Boolean,
    onSwitchQuick: (Boolean) -> Unit,
    onUpdateDraft: ((CharacterDraft) -> CharacterDraft) -> Unit,
    onUpdateQuickDefinition: (String) -> Unit,
    onGenerateQuick: () -> Unit,
    onAskStudioField: (String, String) -> Unit,
    onCreateAndStartChat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalLoreColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pendingCropBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showTagPicker by remember { mutableStateOf(false) }
    var showExampleEditor by remember { mutableStateOf(false) }
    var askStudioDialogField by remember { mutableStateOf<String?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bmp = PortraitUtils.loadOrientedBitmap(context, uri)
                if (bmp != null) pendingCropBitmap = bmp
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Quick | Expert segmented switch
        CosmicCard(cornerRadius = 14.dp, modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth().padding(4.dp)) {
                SegmentTab(
                    label = "Quick",
                    selected = showQuickMode,
                    modifier = Modifier.weight(1f).testTag("segment_quick"),
                    onClick = { onSwitchQuick(true) },
                )
                SegmentTab(
                    label = "Expert",
                    selected = !showQuickMode,
                    modifier = Modifier.weight(1f).testTag("segment_editor"),
                    onClick = { onSwitchQuick(false) },
                )
            }
        }

        AnimatedContent(
            targetState = showQuickMode,
            transitionSpec = {
                val toExpert = !targetState
                (slideInHorizontally(tween(220)) { if (toExpert) it / 8 else -it / 8 } + fadeIn(tween(200))) togetherWith
                    (slideOutHorizontally(tween(180)) { if (toExpert) -it / 10 else it / 10 } + fadeOut(tween(160)))
            },
            label = "quick_expert_switch",
        ) { isQuick ->
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (isQuick) {
            PortraitAndVisibilitySection(
                draft = draft,
                onUploadClick = {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onUpdateDraft = onUpdateDraft,
            )

            Text("Gender", style = MaterialTheme.typography.titleSmall)
            GenderSelectorRow(
                selectedGender = draft.gender,
                onSelect = { g -> onUpdateDraft { it.copy(gender = g) } },
            )

            Text("Character definition *", style = MaterialTheme.typography.titleSmall)
            OutlinedTextField(
                value = quickDefinition,
                onValueChange = { onUpdateQuickDefinition(it.take(5000)) },
                placeholder = {
                    Text(
                        "Describe a character you wish to create (e.g., a witty sky-pirate captain who secretly collects rare tea leaves...)",
                        color = extra.textSecondary,
                    )
                },
                minLines = 5,
                maxLines = 8,
                shape = RoundedCornerShape(18.dp),
                colors = editorFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("quick_definition_input"),
            )

            Text(
                text = "AI swiftly crafts the name, intro, two-paragraph description, welcome message, and worldbook lore. You pick tags & example chats.",
                style = MaterialTheme.typography.bodySmall,
                color = extra.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            GlowPillButton(
                text = "Continue with AI",
                loading = isQuickGenerating,
                enabled = quickDefinition.isNotBlank() && !isQuickGenerating,
                leadingContent = {
                    Icon(Icons.Rounded.RocketLaunch, null, modifier = Modifier.size(18.dp))
                },
                modifier = Modifier.fillMaxWidth().testTag("quick_generate_button"),
                onClick = onGenerateQuick,
            )
            Spacer(Modifier.height(16.dp))
        } else {
            // Portrait & chat circle preview right inside Bot Editor too
            PortraitAndVisibilitySection(
                draft = draft,
                onUploadClick = {
                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onUpdateDraft = onUpdateDraft,
            )

            FieldWithHeader(
                label = "Name *",
                askStudioLoading = studioFieldLoading == "Name",
                askStudioEnabled = studioFieldLoading == null,
                onAskStudio = { askStudioDialogField = "Name" },
            )
            OutlinedTextField(
                value = draft.name,
                onValueChange = { v -> onUpdateDraft { it.copy(name = v.take(80)) } },
                placeholder = { Text("Provide a cool name for your bot", color = extra.textSecondary) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = editorFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("editor_name_input"),
            )
            CounterLine(draft.name.length, 80)

            Text("Gender", style = MaterialTheme.typography.titleSmall)
            GenderSelectorRow(
                selectedGender = draft.gender,
                onSelect = { g -> onUpdateDraft { it.copy(gender = g) } },
            )

            FieldWithHeader(
                label = "Intro (Scene & Setting)",
                askStudioLoading = studioFieldLoading == "Intro",
                askStudioEnabled = studioFieldLoading == null,
                onAskStudio = { askStudioDialogField = "Intro" },
            )
            OutlinedTextField(
                value = draft.intro,
                onValueChange = { v -> onUpdateDraft { it.copy(intro = v.take(8000)) } },
                placeholder = { Text("Set up the scene, location, atmosphere, and context in detail before the first message begins.", color = extra.textSecondary) },
                minLines = 3,
                maxLines = 6,
                shape = RoundedCornerShape(16.dp),
                colors = editorFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("editor_intro_input"),
            )
            CounterLine(draft.intro.length, 8000)

            FieldWithHeader(
                label = "Description *",
                askStudioLoading = studioFieldLoading == "Description",
                askStudioEnabled = studioFieldLoading == null,
                onAskStudio = { askStudioDialogField = "Description" },
            )
            OutlinedTextField(
                value = draft.description,
                onValueChange = { v -> onUpdateDraft { it.copy(description = v.take(20000)) } },
                placeholder = { Text("Two flowing paragraphs with no headings or bullets:\n\nFor a character: appearance/attire, then personality & abilities.\nFor a world/league: structure & scope, then dynamics & stakes.", color = extra.textSecondary) },
                minLines = 5,
                maxLines = 10,
                shape = RoundedCornerShape(16.dp),
                colors = editorFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("editor_description_input"),
            )
            CounterLine(draft.description.length, 20000)

            FieldWithHeader(
                label = "Must-Do Rules (Optional)",
                askStudioLoading = studioFieldLoading == "Must-Do Rules",
                askStudioEnabled = studioFieldLoading == null,
                onAskStudio = { askStudioDialogField = "Must-Do Rules" },
            )
            OutlinedTextField(
                value = draft.directives,
                onValueChange = { v -> onUpdateDraft { it.copy(directives = v.take(8000)) } },
                placeholder = {
                    Text(
                        "Opposite of Limitations — tell the bot what to make sure to ALWAYS do (e.g., use the correct offense or defense roster, track scores/injuries, match exact worldbook names).",
                        color = extra.textSecondary,
                    )
                },
                minLines = 3,
                maxLines = 7,
                shape = RoundedCornerShape(16.dp),
                colors = editorFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("editor_directives_input"),
            )
            CounterLine(draft.directives.length, 8000)

            FieldWithHeader(
                label = "Limitations (Optional)",
                askStudioLoading = studioFieldLoading == "Limitations",
                askStudioEnabled = studioFieldLoading == null,
                onAskStudio = { askStudioDialogField = "Limitations" },
            )
            OutlinedTextField(
                value = draft.limitations,
                onValueChange = { v -> onUpdateDraft { it.copy(limitations = v.take(8000)) } },
                placeholder = {
                    Text(
                        "Tell the chatbot what NOT to do (e.g., never speak or act for {{user}}, avoid modern slang, never break character).",
                        color = extra.textSecondary,
                    )
                },
                minLines = 3,
                maxLines = 7,
                shape = RoundedCornerShape(16.dp),
                colors = editorFieldColors(),
                modifier = Modifier.fillMaxWidth().testTag("editor_limitations_input"),
            )
            CounterLine(draft.limitations.length, 8000)

            // Example conversations card launching Reference Image 1 UI!
            val examplePairs = remember(draft.exampleDialogue) {
                parseExampleConversations(draft.exampleDialogue)
            }
            FieldWithHeader(
                label = "Example conversations",
                askStudioLoading = studioFieldLoading == "Example dialogue",
                askStudioEnabled = studioFieldLoading == null,
                onAskStudio = { askStudioDialogField = "Example dialogue" },
            )
            CosmicCard(
                cornerRadius = 16.dp,
                onClick = { showExampleEditor = true },
                modifier = Modifier.fillMaxWidth().testTag("open_example_conversations_card"),
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = extra.accent.copy(alpha = 0.16f),
                        modifier = Modifier.size(42.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.ChatBubbleOutline, null, tint = extra.accent, modifier = Modifier.size(20.dp))
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (examplePairs.isEmpty()) "Add example conversations" else "${examplePairs.size} conversation(s) set",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = if (examplePairs.isEmpty()) "Teach the bot how to format & speak" else "Tap to edit chat bubbles",
                            style = MaterialTheme.typography.bodySmall,
                            color = extra.textSecondary,
                        )
                    }
                    OutlinePillChip(onClick = { showExampleEditor = true }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                        Text(if (examplePairs.isEmpty()) "Add" else "Edit", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            FieldWithHeader(
                label = "Welcome message",
                askStudioLoading = studioFieldLoading == "Welcome message",
                askStudioEnabled = studioFieldLoading == null,
                onAskStudio = { askStudioDialogField = "Welcome message" },
            )
            OutlinedTextField(
                value = draft.welcomeMessage,
                onValueChange = { v -> onUpdateDraft { it.copy(welcomeMessage = v.take(10000)) } },
                placeholder = { Text("Use *asterisks for actions*, \"quotes for speech\", and {{user}} for the player's name.", color = extra.textSecondary) },
                minLines = 4,
                maxLines = 7,
                shape = RoundedCornerShape(16.dp),
                colors = editorFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )
            CounterLine(draft.welcomeMessage.length, 10000)

            // Categorized Tags picker card matching Reference Image 4!
            FieldWithHeader(label = "Tags (${draft.tags.size}/5)")
            CosmicCard(
                cornerRadius = 16.dp,
                onClick = { showTagPicker = true },
                modifier = Modifier.fillMaxWidth().testTag("open_tags_picker_card"),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (draft.tags.isEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.Style, null, tint = extra.accent, modifier = Modifier.size(20.dp))
                            Text(
                                text = "Choose up to 5 tags across Genre, Personality & Dynamic",
                                style = MaterialTheme.typography.bodyMedium,
                                color = extra.textSecondary,
                            )
                        }
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            draft.tags.forEach { tag ->
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = extra.accent.copy(alpha = 0.2f),
                                    border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.6f)),
                                ) {
                                    Text(
                                        text = tag,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = extra.accent,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                    OutlinePillChip(
                        onClick = { showTagPicker = true },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(if (draft.tags.isEmpty()) "Select Tags" else "Edit Tags", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            GlowPillButton(
                text = if (draft.id == null) "Create & Start Chat" else "Save & Start Chat",
                loading = isSaving,
                enabled = draft.name.isNotBlank() && draft.description.isNotBlank() && !isSaving,
                modifier = Modifier.fillMaxWidth().testTag("create_and_chat_button"),
                onClick = onCreateAndStartChat,
            )
            Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    pendingCropBitmap?.let { bmp ->
        ImageCropperDialog(
            sourceBitmap = bmp,
            onDismiss = { pendingCropBitmap = null },
            onCropped = { portraitUri, avatarUri ->
                onUpdateDraft {
                    it.copy(portraitData = portraitUri, avatarData = avatarUri, portraitStyle = "CUSTOM")
                }
                pendingCropBitmap = null
            },
        )
    }

    if (showTagPicker) {
        TagPickerDialog(
            initialSelected = draft.tags,
            maxTags = 5,
            onDismiss = { showTagPicker = false },
            onConfirm = { picked ->
                showTagPicker = false
                onUpdateDraft { it.copy(tags = picked) }
            },
        )
    }

    if (showExampleEditor) {
        ExampleConversationsDialog(
            botName = draft.name,
            initialRaw = draft.exampleDialogue,
            onDismiss = { showExampleEditor = false },
            onConfirm = { formatted ->
                showExampleEditor = false
                onUpdateDraft { it.copy(exampleDialogue = formatted) }
            },
        )
    }

    askStudioDialogField?.let { fieldKey ->
        val hasExisting = when (fieldKey) {
            "Name" -> draft.name.isNotBlank()
            "Intro" -> draft.intro.isNotBlank()
            "Description" -> draft.description.isNotBlank()
            "Must-Do Rules" -> draft.directives.isNotBlank()
            "Limitations" -> draft.limitations.isNotBlank()
            "Example dialogue" -> draft.exampleDialogue.isNotBlank()
            "Welcome message" -> draft.welcomeMessage.isNotBlank()
            else -> false
        }
        AskStudioPromptDialog(
            fieldLabel = fieldKey,
            hasExistingContent = hasExisting,
            onDismiss = { askStudioDialogField = null },
            onSubmit = { extraPrompt ->
                onAskStudioField(fieldKey, extraPrompt)
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PortraitAndVisibilitySection(
    draft: CharacterDraft,
    onUploadClick: () -> Unit,
    onUpdateDraft: ((CharacterDraft) -> CharacterDraft) -> Unit,
) {
    val extra = LocalLoreColors.current
    CosmicCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PortraitArt(
                name = draft.name.ifBlank { "?" },
                portraitStyle = draft.portraitStyle,
                portraitData = draft.portraitData,
                letterSize = 30.sp,
                modifier = Modifier
                    .width(64.dp)
                    .height(86.dp)
                    .clip(RoundedCornerShape(14.dp)),
            )
            Spacer(Modifier.width(8.dp))
            PortraitArt(
                name = draft.name.ifBlank { "?" },
                portraitStyle = draft.portraitStyle,
                portraitData = draft.avatarData ?: draft.portraitData,
                letterSize = 16.sp,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, extra.accent.copy(alpha = 0.6f), CircleShape),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Portrait & Circle", style = MaterialTheme.typography.titleSmall)
                OutlinePillChip(
                    onClick = onUploadClick,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Spacer(Modifier.weight(1f))
                    Icon(Icons.Rounded.CloudUpload, null, tint = extra.textSecondary, modifier = Modifier.size(16.dp))
                    Text("Upload & Crop", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.weight(1f))
                }
                FlowRow(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier.height(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Palette, null, tint = extra.textSecondary, modifier = Modifier.size(16.dp))
                    }
                    listOf(PortraitStyle.EMBER, PortraitStyle.TEAL, PortraitStyle.GOLD, PortraitStyle.PLUM).forEach { p ->
                        val (top, bottom) = portraitGradientColors(p.key)
                        val sel = draft.portraitStyle == p.key && draft.portraitData == null
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(32.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(Brush.verticalGradient(listOf(top, bottom)))
                                .border(
                                    if (sel) 2.dp else 1.dp,
                                    if (sel) extra.accent else Color.White.copy(alpha = 0.2f),
                                    RoundedCornerShape(9.dp),
                                )
                                .clickable {
                                    onUpdateDraft {
                                        it.copy(portraitStyle = p.key, portraitData = null, avatarData = null)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(p.letter, color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }

    CosmicCard(cornerRadius = 20.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    if (draft.visibility == VisibilityOption.PRIVATE) Icons.Rounded.Lock else Icons.Rounded.Public,
                    null,
                    tint = extra.accent,
                    modifier = Modifier.size(18.dp),
                )
                Text("Visibility", style = MaterialTheme.typography.titleMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                VisibilityPill(
                    label = "Private",
                    icon = Icons.Rounded.Lock,
                    selected = draft.visibility == VisibilityOption.PRIVATE,
                    modifier = Modifier.weight(1f),
                    onClick = { onUpdateDraft { it.copy(visibility = VisibilityOption.PRIVATE) } },
                )
                VisibilityPill(
                    label = "Public",
                    icon = Icons.Rounded.Public,
                    selected = draft.visibility == VisibilityOption.PUBLIC,
                    modifier = Modifier.weight(1f),
                    onClick = { onUpdateDraft { it.copy(visibility = VisibilityOption.PUBLIC) } },
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable {
                    onUpdateDraft { it.copy(disallowGroupChat = !it.disallowGroupChat) }
                },
            ) {
                Checkbox(
                    checked = draft.disallowGroupChat,
                    onCheckedChange = { checked -> onUpdateDraft { it.copy(disallowGroupChat = checked) } },
                    colors = CheckboxDefaults.colors(checkedColor = extra.accent),
                )
                Text(
                    text = "Disallow others from adding to group chats",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun SegmentTab(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val extra = LocalLoreColors.current
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) extra.accent.copy(alpha = 0.14f) else Color.Transparent,
        border = if (selected) BorderStroke(1.dp, extra.accent.copy(alpha = 0.65f)) else null,
    ) {
        Box(
            modifier = Modifier.padding(vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) extra.accent else extra.textSecondary,
            )
        }
    }
}

@Composable
private fun VisibilityPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val extra = LocalLoreColors.current
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) extra.accent.copy(alpha = 0.18f) else extra.card.copy(alpha = if (extra.isDark) 0.56f else 0.74f),
        border = BorderStroke(1.dp, if (selected) extra.accent else extra.cardBorder),
    ) {
        Row(
            modifier = Modifier.padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = if (selected) extra.accent else extra.textSecondary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = if (selected) MaterialTheme.colorScheme.onSurface else extra.textSecondary)
        }
    }
}

@Composable
private fun FieldWithHeader(
    label: String,
    askStudioLoading: Boolean = false,
    askStudioEnabled: Boolean = true,
    onAskStudio: (() -> Unit)? = null,
) {
    val extra = LocalLoreColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        if (onAskStudio != null) {
            val tagSuffix = label.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
            OutlinePillChip(
                onClick = onAskStudio,
                enabled = askStudioEnabled,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier.testTag("ask_studio_button_$tagSuffix"),
            ) {
                if (askStudioLoading) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = extra.accent)
                } else {
                    Icon(Icons.Rounded.AutoFixHigh, null, tint = extra.accent, modifier = Modifier.size(14.dp))
                }
                Text("Ask Studio", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun CounterLine(current: Int, max: Int) {
    Text(
        text = "$current/$max",
        style = MaterialTheme.typography.labelSmall,
        color = LocalLoreColors.current.textSecondary,
        textAlign = TextAlign.End,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun editorFieldColors(): androidx.compose.material3.TextFieldColors {
    val extra = LocalLoreColors.current
    val glass = extra.card.copy(alpha = if (extra.isDark) 0.56f else 0.76f)
    return OutlinedTextFieldDefaults.colors(
        focusedContainerColor = glass,
        unfocusedContainerColor = glass,
        focusedBorderColor = extra.accent,
        unfocusedBorderColor = extra.cardBorder,
    )
}
