package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.PortraitUtils
import com.example.ui.theme.LocalLoreColors
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.portraitGradientColors

/**
 * Signature starry dot-matrix and faint orbital arc backdrop matching the LoreChat screenshots.
 */
@Composable
fun CosmicBackdrop(
    modifier: Modifier = Modifier,
    watermarkLetter: String? = null,
    content: @Composable () -> Unit,
) {
    val extra = LocalLoreColors.current
    val bgColor = MaterialTheme.colorScheme.background
    val gridColor = if (extra.isDark) Color.White.copy(alpha = 0.032f) else extra.accent.copy(alpha = 0.06f)
    val arcColor = if (extra.isDark) extra.accent.copy(alpha = 0.10f) else extra.accent.copy(alpha = 0.08f)
    val starColor = if (extra.isDark) Color(0xFFDCD3FF) else extra.accent

    val infinite = rememberInfiniteTransition(label = "cosmic_ambient")
    val driftPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "nebula_drift",
    )
    val twinklePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "star_twinkle",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val dx = sin(driftPhase) * w * 0.08f
            val dy = cos(driftPhase * 0.7f) * h * 0.03f

            // Living ambient top radial glow
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        extra.accent.copy(alpha = if (extra.isDark) 0.14f else 0.085f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.5f + dx, h * 0.12f + dy),
                    radius = w * 0.98f,
                )
            )
            // Soft secondary lower-corner nebula wash
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        extra.accentSecondary.copy(alpha = if (extra.isDark) 0.08f else 0.05f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.82f - dx * 0.8f, h * 0.82f - dy),
                    radius = w * 0.78f,
                )
            )

            // Faint vertical & horizontal guide grid
            val step = 54.dp.toPx()
            var x = 0f
            while (x < w) {
                drawLine(gridColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                x += step
            }
            var y = 0f
            while (y < h) {
                drawLine(gridColor, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                y += step
            }

            // Large subtle orbital circle
            drawCircle(
                color = arcColor,
                radius = w * 0.62f,
                center = Offset(w * 0.5f, h * 0.36f + dy * 0.4f),
                style = Stroke(width = 1.5f),
            )

            // Gently twinkling dust particles (deterministic layout)
            val points = listOf(
                0.12f to 0.09f, 0.31f to 0.18f, 0.78f to 0.14f, 0.88f to 0.27f,
                0.08f to 0.39f, 0.65f to 0.31f, 0.22f to 0.48f, 0.73f to 0.54f,
                0.16f to 0.67f, 0.85f to 0.72f, 0.41f to 0.81f, 0.58f to 0.22f,
                0.92f to 0.45f, 0.36f to 0.61f, 0.62f to 0.88f, 0.19f to 0.25f,
            )
            points.forEachIndexed { idx, (px, py) ->
                val radius = if (idx % 3 == 0) 2.6f else 1.7f
                val pulse = 0.55f + 0.45f * sin(twinklePhase + idx * 0.9f)
                val baseAlpha = if (idx % 2 == 0) 0.34f else 0.20f
                drawCircle(
                    color = starColor.copy(alpha = (baseAlpha * pulse).coerceIn(0.06f, 0.42f)),
                    radius = radius,
                    center = Offset(w * px, h * py),
                )
            }
        }

        if (!watermarkLetter.isNullOrBlank()) {
            Text(
                text = watermarkLetter.take(1).uppercase(),
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 180.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = if (extra.isDark) 0.055f else 0.045f),
                modifier = Modifier.align(Alignment.Center),
            )
        }

        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onBackground
        ) {
            content()
        }
    }
}

@Composable
fun CosmicCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    borderColor: Color? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val extra = LocalLoreColors.current
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.975f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "card_press_scale",
    )
    val resolvedBorder by animateColorAsState(
        targetValue = borderColor ?: extra.cardBorder.copy(alpha = 0.80f),
        animationSpec = tween(180),
        label = "card_border_color",
    )
    Surface(
        modifier = modifier
            .scale(scale)
            .clip(shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = androidx.compose.foundation.LocalIndication.current,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                }
            ),
        shape = shape,
        color = extra.card.copy(alpha = if (extra.isDark) 0.56f else 0.74f),
        border = BorderStroke(if (borderColor != null) 1.3.dp else 1.dp, resolvedBorder),
    ) {
        Box(
            modifier = Modifier.background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = if (extra.isDark) 0.06f else 0.30f),
                        Color.Transparent,
                    )
                )
            )
        ) {
            content()
        }
    }
}

@Composable
fun GlowPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    leadingContent: (@Composable () -> Unit)? = null,
) {
    val extra = LocalLoreColors.current
    val shape = RoundedCornerShape(999.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !loading) 0.96f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "glow_btn_scale",
    )
    Box(
        modifier = modifier
            .scale(scale)
            .heightIn(min = 52.dp)
            .shadow(
                elevation = if (enabled) 18.dp else 0.dp,
                shape = shape,
                ambientColor = extra.accentGlow,
                spotColor = extra.accentGlow,
            )
            .clip(shape)
            .background(
                brush = if (enabled) {
                    Brush.horizontalGradient(
                        listOf(
                            extra.accent.copy(alpha = 0.92f),
                            extra.accent,
                            extra.accentSecondary.copy(alpha = 0.95f),
                        )
                    )
                } else {
                    Brush.horizontalGradient(
                        listOf(
                            extra.cardBorder,
                            extra.cardBorder,
                        )
                    )
                }
            )
            .background(
                brush = if (enabled) {
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.22f),
                            Color.Transparent,
                        )
                    )
                } else {
                    Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                }
            )
            .border(
                width = 1.dp,
                color = if (enabled) Color.White.copy(alpha = 0.32f) else Color.Transparent,
                shape = shape,
            )
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.foundation.LocalIndication.current,
                enabled = enabled && !loading,
                onClick = onClick,
            )
            .padding(horizontal = 24.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.2.dp,
                color = Color.White,
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                leadingContent?.invoke()
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = if (enabled) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
            }
        }
    }
}

@Composable
fun PortraitArt(
    name: String,
    portraitStyle: String,
    portraitData: String?,
    modifier: Modifier = Modifier,
    letterSize: TextUnit = 42.sp,
) {
    val (topColor, bottomColor) = portraitGradientColors(portraitStyle)
    val bitmap = remember(portraitData) { PortraitUtils.decodeDataUriToBitmap(portraitData) }
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(listOf(topColor, bottomColor))
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = name,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.High,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = name.trim().firstOrNull()?.uppercase() ?: "?",
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = letterSize,
                color = Color.White.copy(alpha = 0.85f),
            )
        }
    }
}

@Composable
fun FadeInEntrance(
    modifier: Modifier = Modifier,
    delayMillis: Int = 0,
    durationMillis: Int = 280,
    content: @Composable () -> Unit,
) {
    val state = remember {
        MutableTransitionState(false).apply { targetState = true }
    }
    AnimatedVisibility(
        visibleState = state,
        modifier = modifier,
        enter = fadeIn(
            animationSpec = tween(durationMillis = durationMillis, delayMillis = delayMillis, easing = FastOutSlowInEasing)
        ) + slideInVertically(
            animationSpec = tween(durationMillis = durationMillis + 40, delayMillis = delayMillis, easing = FastOutSlowInEasing),
            initialOffsetY = { (it * 0.12f).toInt().coerceIn(8, 28) },
        ),
    ) {
        content()
    }
}

/**
 * Formats *action beats* in softer italics (Normal 400), "spoken dialogue" (straight or curly quotes)
 * in crisp SemiBold (600), and plain unformatted text in heavier Black (900) weight using the same [dialogueColor].
 * Uses [FontFamily.SansSerif] so all three font weights render with distinct native strokes on Android.
 * Parses line-by-line so an unclosed delimiter never scrambles subsequent paragraphs.
 */
@Composable
fun RoleplayFormattedText(
    text: String,
    modifier: Modifier = Modifier,
    baseColor: Color = MaterialTheme.colorScheme.onSurface,
    actionColor: Color = LocalLoreColors.current.textSecondary,
    dialogueColor: Color = baseColor,
    textShadow: Shadow? = null,
) {
    val paragraphs = remember(text) {
        text.replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
            .split("\n")
    }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        paragraphs.forEach { rawLine ->
            if (rawLine.isBlank()) {
                Box(modifier = Modifier.size(6.dp))
            } else {
                val annotated = remember(rawLine, baseColor, actionColor, dialogueColor) {
                    buildRoleplayAnnotatedLine(rawLine, actionColor, dialogueColor)
                }
                Text(
                    text = annotated,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = FontFamily.SansSerif,
                        color = actionColor,
                        lineHeight = 23.sp,
                        shadow = textShadow,
                    ),
                )
            }
        }
    }
}

private fun AnnotatedString.Builder.appendQuotedDialogueSegment(
    segment: String,
    dialogueColor: Color,
) {
    val plainDialogueStyle = SpanStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontStyle = FontStyle.Normal,
        color = dialogueColor,
    )
    val italicDialogueStyle = SpanStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontStyle = FontStyle.Italic,
        color = dialogueColor,
    )
    var k = 0
    val len = segment.length
    while (k < len) {
        if (segment[k] == '*') {
            val endStar = segment.indexOf('*', k + 1)
            if (endStar != -1 && endStar > k + 1) {
                withStyle(italicDialogueStyle) {
                    append(segment.substring(k + 1, endStar))
                }
                k = endStar + 1
            } else {
                withStyle(plainDialogueStyle) { append('*') }
                k++
            }
        } else {
            val nextStar = segment.indexOf('*', k)
            val runEnd = if (nextStar == -1) len else nextStar
            withStyle(plainDialogueStyle) {
                append(segment.substring(k, runEnd))
            }
            k = runEnd
        }
    }
}

private fun buildRoleplayAnnotatedLine(
    line: String,
    plainAndActionColor: Color,
    dialogueColor: Color,
) = buildAnnotatedString {
    val plainStyle = SpanStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Black,
        fontStyle = FontStyle.Normal,
        color = dialogueColor,
    )
    var i = 0
    val n = line.length
    while (i < n) {
        val ch = line[i]
        when {
            ch == '*' -> {
                val end = line.indexOf('*', i + 1)
                if (end != -1 && end > i + 1) {
                    val inner = line.substring(i + 1, end)
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.SansSerif,
                            fontStyle = FontStyle.Italic,
                            fontWeight = FontWeight.Normal,
                            color = plainAndActionColor,
                        )
                    ) {
                        append(inner)
                    }
                    i = end + 1
                } else {
                    withStyle(plainStyle) { append(ch) }
                    i++
                }
            }
            ch == '"' || ch == '\u201C' -> {
                val closingChar = if (ch == '\u201C') '\u201D' else '"'
                val end = line.indexOf(closingChar, i + 1)
                if (end != -1) {
                    appendQuotedDialogueSegment(line.substring(i, end + 1), dialogueColor)
                    i = end + 1
                } else {
                    // Unclosed quote within line: style remainder as dialogue only on this line
                    appendQuotedDialogueSegment(line.substring(i), dialogueColor)
                    i = n
                }
            }
            else -> {
                var end = i + 1
                while (end < n && line[end] != '*' && line[end] != '"' && line[end] != '\u201C') {
                    end++
                }
                withStyle(plainStyle) {
                    append(line.substring(i, end))
                }
                i = end
            }
        }
    }
}

@Composable
fun OutlinePillChip(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val extra = LocalLoreColors.current
    val shape = RoundedCornerShape(999.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.94f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium, dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "chip_scale",
    )
    val bgColor by animateColorAsState(
        targetValue = if (selected) extra.accent.copy(alpha = 0.24f) else extra.card.copy(alpha = if (extra.isDark) 0.48f else 0.68f),
        animationSpec = tween(180),
        label = "chip_bg",
    )
    val strokeColor by animateColorAsState(
        targetValue = if (selected) extra.accent.copy(alpha = 0.88f) else extra.cardBorder.copy(alpha = 0.82f),
        animationSpec = tween(180),
        label = "chip_border",
    )
    Surface(
        modifier = modifier
            .scale(scale)
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.foundation.LocalIndication.current,
                enabled = enabled,
                onClick = onClick,
            ),
        shape = shape,
        color = bgColor,
        border = BorderStroke(
            width = if (selected) 1.3.dp else 1.dp,
            color = strokeColor,
        ),
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            content = content,
        )
    }
}
