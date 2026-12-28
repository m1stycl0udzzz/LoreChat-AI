package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Immutable
data class LoreExtraColors(
    val isDark: Boolean,
    val accent: Color,
    val accentSecondary: Color,
    val accentGlow: Color,
    val card: Color,
    val cardBorder: Color,
    val subtleBorder: Color,
    val textSecondary: Color,
    val starColor: Color,
    val danger: Color,
    val success: Color,
)

val LocalLoreColors = staticCompositionLocalOf {
    LoreExtraColors(
        isDark = true,
        accent = Color(0xFFC77DFF),
        accentSecondary = Color(0xFF9D4EDD),
        accentGlow = Color(0x55C77DFF),
        card = CosmicCardDark,
        cardBorder = CosmicOutlineDark,
        subtleBorder = CosmicOutlineSubtleDark,
        textSecondary = CosmicTextSecondaryDark,
        starColor = Color(0xFFE0B8FF),
        danger = Color(0xFFFF6B81),
        success = Color(0xFF52D69A),
    )
}

val LoreShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun LoreChatTheme(
    darkTheme: Boolean = true,
    accentHex: String = DefaultAccentHex,
    content: @Composable () -> Unit,
) {
    val preset = findAccentPreset(accentHex)

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = preset.primary,
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = preset.primary.copy(alpha = 0.2f),
            onPrimaryContainer = preset.primary,
            secondary = preset.secondary,
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = CosmicSurfaceVariantDark,
            onSecondaryContainer = CosmicTextPrimaryDark,
            background = CosmicBgDark,
            onBackground = CosmicTextPrimaryDark,
            surface = CosmicSurfaceDark,
            onSurface = CosmicTextPrimaryDark,
            surfaceVariant = CosmicSurfaceVariantDark,
            onSurfaceVariant = CosmicTextSecondaryDark,
            outline = CosmicOutlineDark,
            outlineVariant = CosmicOutlineSubtleDark,
            error = Color(0xFFFF6B81),
            onError = Color(0xFF1A070B),
        )
    } else {
        lightColorScheme(
            primary = preset.secondary,
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = preset.primary.copy(alpha = 0.16f),
            onPrimaryContainer = preset.secondary,
            secondary = preset.primary,
            onSecondary = Color(0xFF1A1026),
            secondaryContainer = CosmicSurfaceVariantLight,
            onSecondaryContainer = CosmicTextPrimaryLight,
            background = CosmicBgLight,
            onBackground = CosmicTextPrimaryLight,
            surface = CosmicSurfaceLight,
            onSurface = CosmicTextPrimaryLight,
            surfaceVariant = CosmicSurfaceVariantLight,
            onSurfaceVariant = CosmicTextSecondaryLight,
            outline = CosmicOutlineLight,
            outlineVariant = CosmicOutlineSubtleLight,
            error = Color(0xFFD63852),
            onError = Color(0xFFFFFFFF),
        )
    }

    val extra = LoreExtraColors(
        isDark = darkTheme,
        accent = if (darkTheme) preset.primary else preset.secondary,
        accentSecondary = preset.secondary,
        accentGlow = preset.glow,
        card = if (darkTheme) CosmicCardDark else CosmicCardLight,
        cardBorder = if (darkTheme) CosmicOutlineDark else CosmicOutlineLight,
        subtleBorder = if (darkTheme) CosmicOutlineSubtleDark else CosmicOutlineSubtleLight,
        textSecondary = if (darkTheme) CosmicTextSecondaryDark else CosmicTextSecondaryLight,
        starColor = if (darkTheme) Color(0xFFE0B8FF) else preset.secondary,
        danger = if (darkTheme) Color(0xFFFF6B81) else Color(0xFFD63852),
        success = if (darkTheme) Color(0xFF52D69A) else Color(0xFF1B8A5A),
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(
        LocalLoreColors provides extra,
        LocalContentColor provides colorScheme.onBackground,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LoreTypography,
            shapes = LoreShapes,
            content = content,
        )
    }
}
