package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.GenderOption
import com.example.data.Persona
import com.example.data.PortraitStyle
import com.example.data.PortraitUtils
import com.example.data.UiState
import com.example.ui.components.CosmicCard
import com.example.ui.components.GenderSelectorRow
import com.example.ui.components.GlowPillButton
import com.example.ui.components.ImageCropperDialog
import com.example.ui.components.OutlinePillChip
import com.example.ui.components.PortraitArt
import com.example.ui.theme.LocalLoreColors
import com.example.ui.theme.portraitGradientColors
import kotlinx.coroutines.launch

private const val NO_PERSONA_SELECTED_ID = "__none__"

@Composable
fun PersonasScreen(
    personasState: UiState<List<Persona>>,
    onSavePersona: (String?, String, String, String, String, String?, String?, Boolean) -> Unit,
    onDisableDefaultPersona: () -> Unit,
    onDeletePersona: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val extra = LocalLoreColors.current
    var editingPersona by remember { mutableStateOf<Persona?>(null) }
    var showEditor by remember { mutableStateOf(false) }
    var selectedPersonaId by remember { mutableStateOf<String?>(null) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showHud by remember { mutableStateOf(true) }
    var awaitingNewPersona by remember { mutableStateOf(false) }
    var knownPersonaIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    val personaList = (personasState as? UiState.Success)?.data.orEmpty()
    val defaultPersonaId = remember(personaList) { personaList.firstOrNull { it.defaultSelected }?.id }
    val effectiveSelectedId = selectedPersonaId ?: defaultPersonaId ?: NO_PERSONA_SELECTED_ID

    androidx.compose.runtime.LaunchedEffect(personaList) {
        val currentIds = personaList.map { it.id }.toSet()
        if (awaitingNewPersona) {
            val createdId = currentIds.firstOrNull { it !in knownPersonaIds }
            if (createdId != null) {
                selectedPersonaId = createdId
                awaitingNewPersona = false
            }
        }
        knownPersonaIds = currentIds
    }

    Box(modifier = modifier.fillMaxSize()) {
        when (personasState) {
            is UiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = extra.accent)
            }
            is UiState.Error -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                CosmicCard(
                    cornerRadius = 22.dp,
                    borderColor = extra.danger.copy(alpha = 0.65f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("personas_error_card"),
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
                            text = "Couldn't load personas",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = personasState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = extra.danger,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            is UiState.Success -> {
                val personas = personasState.data
                if (personas.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(horizontal = 24.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp, bottom = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Persona",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(bottom = 96.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CosmicCard(
                                cornerRadius = 26.dp,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(24.dp),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(22.dp),
                                        color = extra.accent.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.38f)),
                                        modifier = Modifier.size(72.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.SatelliteAlt,
                                                contentDescription = null,
                                                tint = extra.accent,
                                                modifier = Modifier.size(32.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(20.dp))
                                    Text("No Personas Yet", style = MaterialTheme.typography.headlineSmall)
                                    Spacer(Modifier.height(10.dp))
                                    Text(
                                        text = "Create a persona with your name, gender, portrait, and backstory so characters always know who they're talking to.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = extra.textSecondary,
                                        textAlign = TextAlign.Center,
                                    )
                                    Spacer(Modifier.height(24.dp))
                                    GlowPillButton(
                                        text = "New Persona",
                                        leadingContent = {
                                            Icon(Icons.Rounded.Add, null, modifier = Modifier.size(20.dp))
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("new_persona_button"),
                                        onClick = {
                                            editingPersona = null
                                            showEditor = true
                                        },
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // Full-bleed Immersive Persona Showcase
                    val isNoneSelected = effectiveSelectedId == NO_PERSONA_SELECTED_ID
                    val active = if (isNoneSelected) {
                        null
                    } else {
                        personas.firstOrNull { it.id == effectiveSelectedId }
                            ?: personas.firstOrNull { it.defaultSelected }
                            ?: personas.firstOrNull()
                    }
                    var bioExpanded by remember(active?.id ?: NO_PERSONA_SELECTED_ID) { mutableStateOf(false) }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(onDoubleTap = { showHud = !showHud })
                            },
                    ) {
                        if (active != null) {
                            PortraitArt(
                                name = active.name,
                                portraitStyle = active.portraitStyle,
                                portraitData = active.portraitData ?: active.avatarData,
                                letterSize = 150.sp,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color(0xFF171329),
                                                Color(0xFF0E0C1A),
                                                Color(0xFF080710),
                                            )
                                        )
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(bottom = 170.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = extra.accent.copy(alpha = 0.14f),
                                        border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.32f)),
                                        modifier = Modifier.size(92.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Rounded.PersonOff,
                                                contentDescription = null,
                                                tint = extra.accent.copy(alpha = 0.90f),
                                                modifier = Modifier.size(40.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Soft atmospheric scrim so full-bleed artwork stays vivid behind translucent glass
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        0.0f to Color.Black.copy(alpha = if (showHud) 0.34f else 0.14f),
                                        0.26f to Color.Transparent,
                                        0.58f to Color(0xFF0E0D17).copy(alpha = if (showHud) 0.16f else 0.04f),
                                        0.86f to Color(0xFF0E0D17).copy(alpha = if (showHud) 0.56f else 0.20f),
                                        1.0f to Color(0xFF0E0D17).copy(alpha = if (showHud) 0.76f else 0.32f),
                                    )
                                )
                        )

                        // Top frosted overlay bar
                        AnimatedVisibility(
                            visible = showHud,
                            enter = fadeIn() + slideInVertically { -it / 2 },
                            exit = fadeOut() + slideOutVertically { -it / 2 },
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .windowInsetsPadding(WindowInsets.statusBars)
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color(0xFF0E0C1A).copy(alpha = 0.42f),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = "Persona",
                                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                                            color = Color.White,
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = extra.accent.copy(alpha = 0.24f),
                                        ) {
                                            Text(
                                                text = "${personas.size}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = extra.accent,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(0xFF0E0C1A).copy(alpha = 0.42f),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        IconButton(onClick = { showHud = false }) {
                                            Icon(Icons.Rounded.VisibilityOff, "Hide overlay", tint = Color.White, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                    Surface(
                                        shape = CircleShape,
                                        color = Color(0xFF0E0C1A).copy(alpha = 0.42f),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                                        modifier = Modifier.size(48.dp),
                                    ) {
                                        IconButton(
                                            onClick = {
                                                editingPersona = null
                                                showEditor = true
                                            },
                                            modifier = Modifier.testTag("add_persona_header_button"),
                                        ) {
                                            Icon(Icons.Rounded.Add, "New Persona", tint = Color.White, modifier = Modifier.size(24.dp))
                                        }
                                    }
                                }
                            }
                        }

                        if (!showHud) {
                            Surface(
                                shape = CircleShape,
                                color = Color(0xFF0E0C1A).copy(alpha = 0.42f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.20f)),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .windowInsetsPadding(WindowInsets.statusBars)
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                                    .size(48.dp),
                            ) {
                                IconButton(onClick = { showHud = true }) {
                                    Icon(Icons.Rounded.Visibility, "Show overlay", tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                            }
                        }

                        // Frosted translucent bottom showcase card
                        AnimatedVisibility(
                            visible = showHud,
                            enter = fadeIn() + slideInVertically { it / 2 },
                            exit = fadeOut() + slideOutVertically { it / 2 },
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter),
                        ) {
                            val glassCardShape = RoundedCornerShape(26.dp)
                            Surface(
                                shape = glassCardShape,
                                color = Color(0xFF0D0A18).copy(alpha = 0.46f),
                                border = BorderStroke(
                                    width = 1.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            Color.White.copy(alpha = 0.24f),
                                            extra.accent.copy(alpha = 0.28f),
                                        )
                                    ),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .windowInsetsPadding(WindowInsets.navigationBars)
                                    .padding(start = 16.dp, end = 16.dp, bottom = 92.dp),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(
                                                    Color.White.copy(alpha = 0.06f),
                                                    Color.Transparent,
                                                )
                                            )
                                        )
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(11.dp),
                                ) {
                                    // Thumbnail strip
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(13.dp),
                                            color = if (isNoneSelected) extra.accent.copy(alpha = 0.26f) else Color.White.copy(alpha = 0.10f),
                                            border = BorderStroke(
                                                width = if (isNoneSelected) 2.2.dp else 1.dp,
                                                color = if (isNoneSelected) extra.accent else Color.White.copy(alpha = 0.22f),
                                            ),
                                            modifier = Modifier
                                                .size(52.dp)
                                                .clip(RoundedCornerShape(13.dp))
                                                .testTag("persona_none_tile")
                                                .clickable {
                                                    selectedPersonaId = NO_PERSONA_SELECTED_ID
                                                    showOverflowMenu = false
                                                    onDisableDefaultPersona()
                                                },
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    Icons.Rounded.PersonOff,
                                                    contentDescription = "Disable default persona",
                                                    tint = Color.White.copy(alpha = 0.90f),
                                                    modifier = Modifier.size(21.dp),
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(13.dp),
                                            color = Color.White.copy(alpha = 0.10f),
                                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                                            modifier = Modifier
                                                .size(52.dp)
                                                .clip(RoundedCornerShape(13.dp))
                                                .testTag("persona_add_tile")
                                                .clickable {
                                                    editingPersona = null
                                                    showEditor = true
                                                },
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Rounded.Add, "Create persona", tint = Color.White)
                                            }
                                        }
                                        personas.forEach { p ->
                                            val isCurrent = !isNoneSelected && p.id == active?.id
                                            Box(
                                                modifier = Modifier
                                                    .size(52.dp)
                                                    .clip(RoundedCornerShape(13.dp))
                                                    .border(
                                                        width = if (isCurrent) 2.2.dp else 1.dp,
                                                        color = if (isCurrent) extra.accent else Color.White.copy(alpha = 0.24f),
                                                        shape = RoundedCornerShape(13.dp),
                                                    )
                                                    .testTag("persona_tile_${p.id}")
                                                    .clickable { selectedPersonaId = p.id },
                                            ) {
                                                PortraitArt(
                                                    name = p.name,
                                                    portraitStyle = p.portraitStyle,
                                                    portraitData = p.avatarData ?: p.portraitData,
                                                    letterSize = 20.sp,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                                if (p.defaultSelected) {
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.BottomEnd)
                                                            .padding(4.dp)
                                                            .size(8.dp)
                                                            .clip(CircleShape)
                                                            .background(extra.accent)
                                                            .border(1.dp, Color.White, CircleShape)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (active == null) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = "No Active Persona",
                                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                                color = Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = extra.accent.copy(alpha = 0.24f),
                                                border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.55f)),
                                            ) {
                                                Text(
                                                    text = "Default Profile",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White,
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                                )
                                            }
                                        }
                                        Text(
                                            text = "Personas are disabled. New chats will use your account profile name without a persona backstory. Tap a portrait above to preview or select one.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Color.White.copy(alpha = 0.84f),
                                        )
                                        GlowPillButton(
                                            text = "Create Persona",
                                            leadingContent = {
                                                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("persona_select_button"),
                                            onClick = {
                                                editingPersona = null
                                                showEditor = true
                                            },
                                        )
                                    } else {
                                        // Name + gender symbol + Active badge + trailing overflow menu
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                val genderOpt = GenderOption.fromKey(active.gender)
                                                Text(
                                                    text = active.name,
                                                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false),
                                                )
                                                if (genderOpt != null) {
                                                    Spacer(Modifier.width(7.dp))
                                                    Text(
                                                        text = genderOpt.symbol,
                                                        style = MaterialTheme.typography.titleLarge,
                                                        color = extra.accent,
                                                    )
                                                }
                                                if (active.defaultSelected) {
                                                    Spacer(Modifier.width(9.dp))
                                                    Surface(
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = extra.accent.copy(alpha = 0.26f),
                                                        border = BorderStroke(1.dp, extra.accent.copy(alpha = 0.65f)),
                                                    ) {
                                                        Text(
                                                            text = "Active",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = Color.White,
                                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                                        )
                                                    }
                                                }
                                            }
                                            Box {
                                                IconButton(onClick = { showOverflowMenu = true }) {
                                                    Icon(Icons.Rounded.MoreHoriz, "Persona options", tint = Color.White)
                                                }
                                                DropdownMenu(
                                                    expanded = showOverflowMenu,
                                                    onDismissRequest = { showOverflowMenu = false },
                                                    containerColor = MaterialTheme.colorScheme.surface,
                                                ) {
                                                    DropdownMenuItem(
                                                        text = { Text("Edit Persona") },
                                                        onClick = {
                                                            showOverflowMenu = false
                                                            editingPersona = active
                                                            showEditor = true
                                                        },
                                                    )
                                                    if (active.defaultSelected) {
                                                        DropdownMenuItem(
                                                            text = { Text("Disable Default") },
                                                            onClick = {
                                                                showOverflowMenu = false
                                                                selectedPersonaId = NO_PERSONA_SELECTED_ID
                                                                onDisableDefaultPersona()
                                                            },
                                                        )
                                                    } else {
                                                        DropdownMenuItem(
                                                            text = { Text("Set as Default") },
                                                            onClick = {
                                                                showOverflowMenu = false
                                                                selectedPersonaId = active.id
                                                                onSavePersona(
                                                                    active.id,
                                                                    active.name,
                                                                    active.gender,
                                                                    active.description,
                                                                    active.portraitStyle,
                                                                    active.portraitData,
                                                                    active.avatarData,
                                                                    true,
                                                                )
                                                            },
                                                        )
                                                    }
                                                    DropdownMenuItem(
                                                        text = { Text("Delete Persona", color = extra.danger) },
                                                        onClick = {
                                                            showOverflowMenu = false
                                                            if (selectedPersonaId == active.id) {
                                                                selectedPersonaId = null
                                                            }
                                                            onDeletePersona(active.id)
                                                        },
                                                    )
                                                }
                                            }
                                        }

                                        if (active.gender.isNotBlank()) {
                                            val g = GenderOption.fromKey(active.gender)
                                            if (g != null) {
                                                Surface(
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = Color.White.copy(alpha = 0.12f),
                                                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.16f)),
                                                ) {
                                                    Text(
                                                        text = g.label,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        color = Color.White.copy(alpha = 0.92f),
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                                    )
                                                }
                                            }
                                        }

                                        Text(
                                            text = active.description.ifBlank { "No bio added yet. Tap Edit to add appearance & backstory for your bots." },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Color.White.copy(alpha = 0.88f),
                                            maxLines = if (bioExpanded) 14 else 3,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { bioExpanded = !bioExpanded },
                                        )

                                        GlowPillButton(
                                            text = if (active.defaultSelected) "Edit Persona" else "Select",
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("persona_select_button"),
                                            onClick = {
                                                if (active.defaultSelected) {
                                                    editingPersona = active
                                                    showEditor = true
                                                } else {
                                                    selectedPersonaId = active.id
                                                    onSavePersona(
                                                        active.id,
                                                        active.name,
                                                        active.gender,
                                                        active.description,
                                                        active.portraitStyle,
                                                        active.portraitData,
                                                        active.avatarData,
                                                        true,
                                                    )
                                                }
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

    if (showEditor) {
        PersonaEditorSheet(
            initial = editingPersona,
            hasAnyPersonas = personaList.isNotEmpty(),
            onDismiss = { showEditor = false },
            onSave = { name, gender, desc, style, photo, avatar, isDefault ->
                val edited = editingPersona
                showEditor = false
                if (edited != null) {
                    selectedPersonaId = edited.id
                } else {
                    awaitingNewPersona = true
                }
                onSavePersona(edited?.id, name, gender, desc, style, photo, avatar, isDefault)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PersonaEditorSheet(
    initial: Persona?,
    hasAnyPersonas: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String?, String?, Boolean) -> Unit,
) {
    val extra = LocalLoreColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var gender by remember(initial) { mutableStateOf(initial?.gender.orEmpty()) }
    var description by remember(initial) { mutableStateOf(initial?.description.orEmpty()) }
    var style by remember(initial) { mutableStateOf(initial?.portraitStyle ?: "INDIGO") }
    var photoData by remember(initial) { mutableStateOf(initial?.portraitData) }
    var avatarData by remember(initial) { mutableStateOf(initial?.avatarData) }
    var isDefault by remember(initial, hasAnyPersonas) { mutableStateOf(initial?.defaultSelected ?: !hasAnyPersonas) }
    var pendingCropBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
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
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                text = if (initial == null) "New Persona" else "Edit Persona",
                style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(Modifier.height(16.dp))

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PortraitArt(
                    name = name.ifBlank { "P" },
                    portraitStyle = style,
                    portraitData = photoData,
                    letterSize = 28.sp,
                    modifier = Modifier
                        .width(66.dp)
                        .height(88.dp)
                        .clip(RoundedCornerShape(16.dp)),
                )
                PortraitArt(
                    name = name.ifBlank { "P" },
                    portraitStyle = style,
                    portraitData = avatarData ?: photoData,
                    letterSize = 18.sp,
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, extra.accent.copy(alpha = 0.6f), CircleShape),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinePillChip(
                        onClick = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    ) {
                        Icon(Icons.Rounded.CloudUpload, null, tint = extra.textSecondary, modifier = Modifier.size(18.dp))
                        Text("Upload & Crop", style = MaterialTheme.typography.labelLarge)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(PortraitStyle.EMBER, PortraitStyle.TEAL, PortraitStyle.GOLD, PortraitStyle.INDIGO).forEach { p ->
                            val (top, bottom) = portraitGradientColors(p.key)
                            val sel = style == p.key && photoData == null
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
                                        style = p.key
                                        photoData = null
                                        avatarData = null
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(p.letter, color = Color.White, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(80) },
                label = { Text("Persona Name *") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = extra.accent,
                    unfocusedBorderColor = extra.cardBorder,
                ),
                modifier = Modifier.fillMaxWidth().testTag("persona_name_input"),
            )

            Spacer(Modifier.height(14.dp))
            Text("Gender", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            GenderSelectorRow(selectedGender = gender, onSelect = { gender = it })

            Spacer(Modifier.height(14.dp))

            OutlinedTextField(
                value = description,
                onValueChange = { description = it.take(4000) },
                label = { Text("Appearance & Backstory") },
                minLines = 3,
                maxLines = 8,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = extra.accent,
                    unfocusedBorderColor = extra.cardBorder,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("persona_description_input"),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${description.length} / 4000",
                style = MaterialTheme.typography.labelSmall,
                color = extra.textSecondary,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Set as Default Persona", style = MaterialTheme.typography.titleSmall)
                    Text("Auto-selected when starting new chats", style = MaterialTheme.typography.bodySmall, color = extra.textSecondary)
                }
                Switch(
                    checked = isDefault,
                    onCheckedChange = { isDefault = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = extra.accent),
                )
            }

            Spacer(Modifier.height(18.dp))

            GlowPillButton(
                text = "Save Persona",
                enabled = name.isNotBlank(),
                modifier = Modifier.fillMaxWidth().testTag("save_persona_button"),
                onClick = { onSave(name, gender, description, style, photoData, avatarData, isDefault) },
            )
        }
    }

    pendingCropBitmap?.let { bmp ->
        ImageCropperDialog(
            sourceBitmap = bmp,
            onDismiss = { pendingCropBitmap = null },
            onCropped = { portraitUri, avatarUri ->
                photoData = portraitUri
                avatarData = avatarUri
                style = "CUSTOM"
                pendingCropBitmap = null
            },
        )
    }
}
