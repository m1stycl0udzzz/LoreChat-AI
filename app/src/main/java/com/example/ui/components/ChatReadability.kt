package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import com.example.data.PortraitUtils
import com.example.ui.theme.portraitGradientColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.pow

@Immutable
data class AdaptiveChatTextPalette(
    val isLightBackground: Boolean,
    val effectiveLuminance: Float,
    val dialogueColor: Color,
    val actionAndPlainColor: Color,
    val headerNameColor: Color,
    val headerSubColor: Color,
    val iconTint: Color,
    val accentOnSurface: Color,
    val avatarRingColor: Color,
    val textShadow: Shadow?,
)

private fun srgbToLinear(c: Float): Float =
    if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

fun relativeLuminance(color: Color): Float =
    (0.2126f * srgbToLinear(color.red)) +
        (0.7152f * srgbToLinear(color.green)) +
        (0.0722f * srgbToLinear(color.blue))

private fun compositeOver(foreground: Color, foregroundAlpha: Float, background: Color): Color {
    val a = foregroundAlpha.coerceIn(0f, 1f)
    return Color(
        red = foreground.red * a + background.red * (1f - a),
        green = foreground.green * a + background.green * (1f - a),
        blue = foreground.blue * a + background.blue * (1f - a),
        alpha = 1f,
    )
}

private data class BackgroundLuminanceStats(
    val meanLuminance: Float,
    val spread: Float,
)

private fun sampleGradientStats(portraitStyle: String): BackgroundLuminanceStats {
    val (top, bottom) = portraitGradientColors(portraitStyle)
    val lTop = relativeLuminance(top)
    val lBot = relativeLuminance(bottom)
    return BackgroundLuminanceStats(
        meanLuminance = (lTop + lBot) / 2f,
        spread = kotlin.math.abs(lTop - lBot),
    )
}

private fun sampleBitmapStats(bitmap: Bitmap): BackgroundLuminanceStats {
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
        return BackgroundLuminanceStats(0.08f, 0f)
    }
    val cols = 20
    val rows = 28
    val startY = (bitmap.height * 0.14f).toInt().coerceIn(0, bitmap.height - 1)
    val endY = (bitmap.height * 0.88f).toInt().coerceIn(startY + 1, bitmap.height)
    val spanY = (endY - startY).coerceAtLeast(1)

    val luminances = FloatArray(cols * rows)
    var idx = 0
    var sum = 0f

    for (r in 0 until rows) {
        val y = (startY + (r + 0.5f) * spanY / rows).toInt().coerceIn(0, bitmap.height - 1)
        for (c in 0 until cols) {
            val x = ((c + 0.5f) * bitmap.width / cols).toInt().coerceIn(0, bitmap.width - 1)
            val pixel = bitmap.getPixel(x, y)
            val red = ((pixel shr 16) and 0xFF) / 255f
            val green = ((pixel shr 8) and 0xFF) / 255f
            val blue = (pixel and 0xFF) / 255f
            val lum = 0.2126f * srgbToLinear(red) + 0.7152f * srgbToLinear(green) + 0.0722f * srgbToLinear(blue)
            luminances[idx++] = lum
            sum += lum
        }
    }

    val mean = sum / idx.coerceAtLeast(1)
    luminances.sort()
    val p10 = luminances[(idx * 0.10f).toInt().coerceIn(0, idx - 1)]
    val p90 = luminances[(idx * 0.90f).toInt().coerceIn(0, idx - 1)]
    return BackgroundLuminanceStats(
        meanLuminance = mean,
        spread = (p90 - p10).coerceAtLeast(0f),
    )
}

/**
 * Computes effective luminance after blending the ChatScreen scrim gradient over raw background luminance.
 */
private fun applyScrimLuminance(
    rawStats: BackgroundLuminanceStats,
    immersionMode: Boolean,
    hudHidden: Boolean,
): BackgroundLuminanceStats {
    val (scrimColor, scrimAlpha) = when {
        immersionMode && hudHidden -> Color(0xFF0A0815) to 0.28f
        immersionMode -> Color(0xFF140E26) to 0.46f
        else -> Color(0xFF0C0B16) to 0.87f
    }
    val scrimLum = relativeLuminance(scrimColor)
    val effectiveMean = scrimLum * scrimAlpha + rawStats.meanLuminance * (1f - scrimAlpha)
    val effectiveSpread = rawStats.spread * (1f - scrimAlpha)
    return BackgroundLuminanceStats(effectiveMean, effectiveSpread)
}

fun buildAdaptiveChatTextPalette(
    effectiveLuminance: Float,
    spread: Float,
    accent: Color,
    useShadow: Boolean,
): AdaptiveChatTextPalette {
    val highVariance = spread > 0.36f
    return when {
        // Bright / pastel / white backgrounds: switch cleanly to deep ink while preserving
        // bold crisp "dialogue" vs softer *action*/plain narration contrast.
        effectiveLuminance >= 0.44f -> {
            val darkerAccent = lerp(accent, Color(0xFF1E133A), 0.48f)
            val shadow = if (useShadow) {
                Shadow(
                    color = Color.White.copy(alpha = if (highVariance) 0.92f else 0.74f),
                    offset = Offset(0f, 1f),
                    blurRadius = if (highVariance) 10f else 7f,
                )
            } else {
                null
            }
            AdaptiveChatTextPalette(
                isLightBackground = true,
                effectiveLuminance = effectiveLuminance,
                dialogueColor = Color(0xFF090711),
                actionAndPlainColor = if (highVariance) Color(0xFF2B2442) else Color(0xFF393154),
                headerNameColor = Color(0xFF0B0816),
                headerSubColor = Color(0xFF3E365C),
                iconTint = Color(0xFF1C1630),
                accentOnSurface = darkerAccent,
                avatarRingColor = darkerAccent.copy(alpha = 0.78f),
                textShadow = shadow,
            )
        }

        // Mid-tone / colorful / vibrant backgrounds: crisp white dialogue with stronger dark halo
        // and slightly brighter (but still clearly distinct) action/plain text.
        effectiveLuminance >= 0.22f -> {
            val liftedAccent = lerp(accent, Color.White, 0.28f)
            val shadow = if (useShadow) {
                Shadow(
                    color = Color.Black.copy(alpha = if (highVariance) 0.98f else 0.92f),
                    offset = Offset(0f, 1.5f),
                    blurRadius = if (highVariance) 12f else 9f,
                )
            } else {
                null
            }
            AdaptiveChatTextPalette(
                isLightBackground = false,
                effectiveLuminance = effectiveLuminance,
                dialogueColor = Color.White,
                actionAndPlainColor = if (highVariance) Color(0xFFEBE6FA).copy(alpha = 0.88f) else Color(0xFFE2DCF7).copy(alpha = 0.84f),
                headerNameColor = Color.White,
                headerSubColor = Color.White.copy(alpha = 0.84f),
                iconTint = Color.White.copy(alpha = 0.92f),
                accentOnSurface = liftedAccent,
                avatarRingColor = accent.copy(alpha = 0.84f),
                textShadow = shadow,
            )
        }

        // Dark / moody backgrounds: balanced cosmic white dialogue vs softer lavender-tinted actions/plain text.
        else -> {
            val shadow = if (useShadow) {
                Shadow(
                    color = Color.Black.copy(alpha = if (highVariance) 0.95f else 0.82f),
                    offset = Offset(0f, 1.5f),
                    blurRadius = if (highVariance) 11f else 6f,
                )
            } else {
                null
            }
            AdaptiveChatTextPalette(
                isLightBackground = false,
                effectiveLuminance = effectiveLuminance,
                dialogueColor = Color.White,
                actionAndPlainColor = if (highVariance) Color(0xFFE3DDF8).copy(alpha = 0.84f) else Color(0xFFD8D2F2).copy(alpha = 0.78f),
                headerNameColor = Color.White,
                headerSubColor = Color.White.copy(alpha = 0.72f),
                iconTint = Color.White.copy(alpha = 0.84f),
                accentOnSurface = accent,
                avatarRingColor = accent.copy(alpha = 0.72f),
                textShadow = shadow,
            )
        }
    }
}

/**
 * Samples the active bot's background portrait/gradient off the main thread and produces
 * an adaptive readability palette tuned for the current immersion/HUD scrim level.
 */
@Composable
fun rememberAdaptiveChatTextPalette(
    portraitData: String?,
    portraitStyle: String,
    immersionMode: Boolean,
    hudHidden: Boolean,
    accent: Color,
): AdaptiveChatTextPalette {
    val fallbackStats = remember(portraitStyle) { sampleGradientStats(portraitStyle) }
    val rawStats by produceState(
        initialValue = fallbackStats,
        key1 = portraitData,
        key2 = portraitStyle,
    ) {
        value = if (portraitData.isNullOrBlank()) {
            sampleGradientStats(portraitStyle)
        } else {
            withContext(Dispatchers.Default) {
                val bmp = PortraitUtils.decodeDataUriToBitmap(portraitData)
                if (bmp != null) {
                    try {
                        sampleBitmapStats(bmp)
                    } finally {
                        bmp.recycle()
                    }
                } else {
                    sampleGradientStats(portraitStyle)
                }
            }
        }
    }

    return remember(rawStats, immersionMode, hudHidden, accent) {
        val eff = applyScrimLuminance(rawStats, immersionMode, hudHidden)
        buildAdaptiveChatTextPalette(
            effectiveLuminance = eff.meanLuminance,
            spread = eff.spread,
            accent = accent,
            useShadow = immersionMode,
        )
    }
}

/**
 * Computes a readability palette for a solid translucent chat bubble layered over a dark base.
 */
fun solidBubbleTextPalette(
    bubbleColor: Color,
    backdropBase: Color = Color(0xFF0C0B16),
    accent: Color,
): AdaptiveChatTextPalette {
    val blended = compositeOver(bubbleColor, bubbleColor.alpha, backdropBase)
    val lum = relativeLuminance(blended)
    return buildAdaptiveChatTextPalette(
        effectiveLuminance = lum,
        spread = 0f,
        accent = accent,
        useShadow = false,
    )
}
