package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Cosmic Dark Surfaces (matching LoreChat screenshots)
val CosmicBgDark = Color(0xFF0D0D16)
val CosmicSurfaceDark = Color(0xFF141422)
val CosmicSurfaceVariantDark = Color(0xFF1A1A2E)
val CosmicCardDark = Color(0xFF151624)
val CosmicOutlineDark = Color(0xFF2B2A42)
val CosmicOutlineSubtleDark = Color(0xFF232238)
val CosmicTextPrimaryDark = Color(0xFFF3F1FA)
val CosmicTextSecondaryDark = Color(0xFFA09DB6)

// Light Surfaces
val CosmicBgLight = Color(0xFFF6F4FB)
val CosmicSurfaceLight = Color(0xFFFFFFFF)
val CosmicSurfaceVariantLight = Color(0xFFECE8F6)
val CosmicCardLight = Color(0xFFFFFFFF)
val CosmicOutlineLight = Color(0xFFD9D3EA)
val CosmicOutlineSubtleLight = Color(0xFFE7E2F3)
val CosmicTextPrimaryLight = Color(0xFF171525)
val CosmicTextSecondaryLight = Color(0xFF615D78)

// Accent presets (default = luminous violet-lilac from screenshots)
data class AccentPreset(
    val id: String,
    val label: String,
    val hex: String,
    val primary: Color,
    val secondary: Color,
    val glow: Color,
)

val DefaultAccentHex = "#C77DFF"

val LoreAccentPresets = listOf(
    AccentPreset("violet", "Orchid", "#C77DFF", Color(0xFFC77DFF), Color(0xFF9D4EDD), Color(0x55C77DFF)),
    AccentPreset("teal", "Aether", "#4ADEDE", Color(0xFF4ADEDE), Color(0xFF1B9AAA), Color(0x554ADEDE)),
    AccentPreset("rose", "Nebula", "#FF7597", Color(0xFFFF7597), Color(0xFFD6456B), Color(0x55FF7597)),
    AccentPreset("amber", "Solar", "#FFB74D", Color(0xFFFFB74D), Color(0xFFE07A2A), Color(0x55FFB74D)),
    AccentPreset("emerald", "Verdant", "#52D69A", Color(0xFF52D69A), Color(0xFF22A06B), Color(0x5552D69A)),
    AccentPreset("indigo", "Astral", "#7B8CFF", Color(0xFF7B8CFF), Color(0xFF4C5CE6), Color(0x557B8CFF)),
)

fun findAccentPreset(hex: String): AccentPreset =
    LoreAccentPresets.firstOrNull { it.hex.equals(hex, ignoreCase = true) } ?: LoreAccentPresets.first()

// Portrait gradient palettes
fun portraitGradientColors(style: String): Pair<Color, Color> = when (style.uppercase()) {
    "EMBER" -> Color(0xFFE27C43) to Color(0xFF3E2216)
    "TEAL" -> Color(0xFF4AC3BE) to Color(0xFF103133)
    "GOLD" -> Color(0xFFD9AE48) to Color(0xFF3A2D11)
    "PLUM" -> Color(0xFFA064D8) to Color(0xFF2B1B3D)
    "ROSE" -> Color(0xFFD95F85) to Color(0xFF3A1826)
    "INDIGO" -> Color(0xFF5D76E8) to Color(0xFF192247)
    else -> Color(0xFFA064D8) to Color(0xFF2B1B3D)
}
