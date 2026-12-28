package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropPortrait
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.CropTransform
import com.example.data.PortraitUtils
import com.example.ui.theme.LocalLoreColors
import kotlinx.coroutines.launch

/**
 * Interactive dual-step cropper producing both:
 * 1) a 3:4 Portrait crop (for cards, Persona showcase, and Immersion background)
 * 2) a 1:1 Circular Avatar crop (for chat bubbles, chips, and headers)
 */
@Composable
fun ImageCropperDialog(
    sourceBitmap: Bitmap,
    avatarOnly: Boolean = false,
    onDismiss: () -> Unit,
    onCropped: (portraitDataUri: String, avatarDataUri: String) -> Unit,
) {
    val extra = LocalLoreColors.current
    val scope = rememberCoroutineScope()

    var activeStep by remember(avatarOnly) { mutableIntStateOf(if (avatarOnly) 1 else 0) } // 0 = Portrait, 1 = Circle Avatar
    var isSaving by remember { mutableStateOf(false) }
    var cropError by remember { mutableStateOf<String?>(null) }

    var portraitScale by remember { mutableFloatStateOf(1f) }
    var portraitOffsetX by remember { mutableFloatStateOf(0f) }
    var portraitOffsetY by remember { mutableFloatStateOf(0f) }
    var portraitFrameSize by remember { mutableStateOf(IntSize(300, 400)) }

    var avatarScale by remember { mutableFloatStateOf(1f) }
    var avatarOffsetX by remember { mutableFloatStateOf(0f) }
    var avatarOffsetY by remember { mutableFloatStateOf(0f) }
    var avatarFrameSize by remember { mutableStateOf(IntSize(280, 280)) }

    val imageBitmap = remember(sourceBitmap) { sourceBitmap.asImageBitmap() }

    fun clampOffset(offset: Float, scale: Float, frameDim: Float, bmpDim: Float, otherFrameDim: Float, otherBmpDim: Float): Float {
        if (frameDim <= 0f || bmpDim <= 0f || otherFrameDim <= 0f || otherBmpDim <= 0f) return 0f
        val baseScale = maxOf(frameDim / bmpDim, otherFrameDim / otherBmpDim)
        val drawn = bmpDim * baseScale * scale
        val maxShift = ((drawn - frameDim) / 2f).coerceAtLeast(0f)
        return offset.coerceIn(-maxShift, maxShift)
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0A0912))
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss, enabled = !isSaving) {
                    Icon(Icons.Rounded.Close, "Cancel crop", tint = Color.White)
                }
                Text(
                    text = if (avatarOnly) "Crop Profile Photo" else if (activeStep == 0) "Crop Portrait Photo" else "Crop Chat Profile Circle",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
            }

            // Step selector pills (hidden for avatar-only profile photo cropping)
            if (!avatarOnly) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CropStepPill(
                        label = "1. Portrait",
                        icon = Icons.Rounded.CropPortrait,
                        selected = activeStep == 0,
                        modifier = Modifier.weight(1f).testTag("crop_step_portrait"),
                        onClick = { activeStep = 0 },
                    )
                    CropStepPill(
                        label = "2. Chat Circle",
                        icon = Icons.Rounded.AccountCircle,
                        selected = activeStep == 1,
                        modifier = Modifier.weight(1f).testTag("crop_step_avatar"),
                        onClick = { activeStep = 1 },
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Crop viewport
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                val isAvatar = activeStep == 1
                val curScale = if (isAvatar) avatarScale else portraitScale
                val curOffX = if (isAvatar) avatarOffsetX else portraitOffsetX
                val curOffY = if (isAvatar) avatarOffsetY else portraitOffsetY

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(if (isAvatar) 1f else 0.75f)
                        .clip(if (isAvatar) CircleShape else RoundedCornerShape(22.dp))
                        .background(Color(0xFF141220))
                        .onSizeChanged { sz ->
                            if (isAvatar) avatarFrameSize = sz else portraitFrameSize = sz
                        }
                        .pointerInput(activeStep) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val frame = if (activeStep == 1) avatarFrameSize else portraitFrameSize
                                val prevScale = if (activeStep == 1) avatarScale else portraitScale
                                val nextScale = (prevScale * zoom).coerceIn(1f, 4f)
                                val nextX = clampOffset(
                                    offset = (if (activeStep == 1) avatarOffsetX else portraitOffsetX) + pan.x,
                                    scale = nextScale,
                                    frameDim = frame.width.toFloat(),
                                    bmpDim = sourceBitmap.width.toFloat(),
                                    otherFrameDim = frame.height.toFloat(),
                                    otherBmpDim = sourceBitmap.height.toFloat(),
                                )
                                val nextY = clampOffset(
                                    offset = (if (activeStep == 1) avatarOffsetY else portraitOffsetY) + pan.y,
                                    scale = nextScale,
                                    frameDim = frame.height.toFloat(),
                                    bmpDim = sourceBitmap.height.toFloat(),
                                    otherFrameDim = frame.width.toFloat(),
                                    otherBmpDim = sourceBitmap.width.toFloat(),
                                )
                                if (activeStep == 1) {
                                    avatarScale = nextScale
                                    avatarOffsetX = nextX
                                    avatarOffsetY = nextY
                                } else {
                                    portraitScale = nextScale
                                    portraitOffsetX = nextX
                                    portraitOffsetY = nextY
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = "Crop preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = curScale
                                scaleY = curScale
                                translationX = curOffX
                                translationY = curOffY
                            },
                    )
                    // Border overlay showing exact frame boundary
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        if (isAvatar) {
                            drawCircle(
                                color = extra.accent,
                                radius = size.minDimension / 2f - 2f,
                                style = Stroke(width = 4f),
                            )
                        } else {
                            drawRoundRect(
                                color = extra.accent,
                                cornerRadius = CornerRadius(22.dp.toPx(), 22.dp.toPx()),
                                style = Stroke(width = 4f),
                            )
                            // Subtle rule-of-thirds guides
                            val guide = Color.White.copy(alpha = 0.22f)
                            drawLine(guide, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), 1f)
                            drawLine(guide, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), 1f)
                            drawLine(guide, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), 1f)
                            drawLine(guide, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), 1f)
                        }
                    }
                }
            }

            // Zoom slider + helper
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 10.dp),
            ) {
                Text(
                    text = if (activeStep == 0) {
                        "Drag & pinch to frame the tall portrait used on cards & immersion mode."
                    } else {
                        "Drag & pinch to frame the circle shown next to messages in chat."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.7f),
                )
                Spacer(Modifier.height(6.dp))
                val sliderVal = if (activeStep == 1) avatarScale else portraitScale
                Slider(
                    value = sliderVal,
                    onValueChange = { newScale ->
                        val frame = if (activeStep == 1) avatarFrameSize else portraitFrameSize
                        if (activeStep == 1) {
                            avatarScale = newScale
                            avatarOffsetX = clampOffset(avatarOffsetX, newScale, frame.width.toFloat(), sourceBitmap.width.toFloat(), frame.height.toFloat(), sourceBitmap.height.toFloat())
                            avatarOffsetY = clampOffset(avatarOffsetY, newScale, frame.height.toFloat(), sourceBitmap.height.toFloat(), frame.width.toFloat(), sourceBitmap.width.toFloat())
                        } else {
                            portraitScale = newScale
                            portraitOffsetX = clampOffset(portraitOffsetX, newScale, frame.width.toFloat(), sourceBitmap.width.toFloat(), frame.height.toFloat(), sourceBitmap.height.toFloat())
                            portraitOffsetY = clampOffset(portraitOffsetY, newScale, frame.height.toFloat(), sourceBitmap.height.toFloat(), frame.width.toFloat(), sourceBitmap.width.toFloat())
                        }
                    },
                    valueRange = 1f..4f,
                    colors = SliderDefaults.colors(
                        thumbColor = extra.accent,
                        activeTrackColor = extra.accent,
                        inactiveTrackColor = Color.White.copy(alpha = 0.2f),
                    ),
                )
            }

            if (cropError != null) {
                Text(
                    text = cropError.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = extra.danger,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
                )
            }

            // Bottom action buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(enabled = !isSaving) {
                            if (activeStep == 1 && !avatarOnly) activeStep = 0 else onDismiss()
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (activeStep == 1 && !avatarOnly) "Back" else "Cancel",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White,
                        )
                    }
                }
                GlowPillButton(
                    text = if (avatarOnly) "Save Photo" else if (activeStep == 0) "Next: Chat Circle" else "Save Both Crops",
                    loading = isSaving,
                    modifier = Modifier.weight(1.4f).testTag("crop_confirm_button"),
                    onClick = {
                        if (activeStep == 0 && !avatarOnly) {
                            activeStep = 1
                        } else {
                            isSaving = true
                            cropError = null
                            scope.launch {
                                val aUri = PortraitUtils.cropToDataUri(
                                    source = sourceBitmap,
                                    viewportAspect = 1f,
                                    transform = CropTransform(avatarScale, avatarOffsetX, avatarOffsetY),
                                    frameWidthPx = avatarFrameSize.width.toFloat(),
                                    frameHeightPx = avatarFrameSize.height.toFloat(),
                                    isAvatar = true,
                                )
                                val pUri = if (avatarOnly) aUri else PortraitUtils.cropToDataUri(
                                    source = sourceBitmap,
                                    viewportAspect = 0.75f,
                                    transform = CropTransform(portraitScale, portraitOffsetX, portraitOffsetY),
                                    frameWidthPx = portraitFrameSize.width.toFloat(),
                                    frameHeightPx = portraitFrameSize.height.toFloat(),
                                    isAvatar = false,
                                )
                                isSaving = false
                                if (pUri != null && aUri != null) {
                                    onCropped(pUri, aUri)
                                } else {
                                    cropError = "Couldn't process this image. Please try another photo."
                                }
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun CropStepPill(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val extra = LocalLoreColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) extra.accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f),
        border = BorderStroke(1.dp, if (selected) extra.accent else Color.White.copy(alpha = 0.14f)),
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = if (selected) extra.accent else Color.White.copy(alpha = 0.7f), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) Color.White else Color.White.copy(alpha = 0.7f),
            )
        }
    }
}
