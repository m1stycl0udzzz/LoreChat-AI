package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

data class CropTransform(
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
)

object PortraitUtils {
    private const val SOURCE_MAX_DIM = 1440
    const val PORTRAIT_MAX_DIM = 900
    const val AVATAR_MAX_DIM = 320
    const val PORTRAIT_MAX_CHARS = 420_000
    const val AVATAR_MAX_CHARS = 110_000

    suspend fun loadOrientedBitmap(context: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            var sampleSize = 1
            while (bounds.outWidth / (sampleSize * 2) >= SOURCE_MAX_DIM ||
                bounds.outHeight / (sampleSize * 2) >= SOURCE_MAX_DIM
            ) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return@withContext null

            val rotationDeg = try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    when (ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            } catch (_: Exception) {
                0f
            }

            if (rotationDeg == 0f) {
                decoded
            } else {
                val matrix = Matrix().apply { postRotate(rotationDeg) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                    if (it != decoded) decoded.recycle()
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Encodes a bitmap into a JPEG data URI guaranteed to stay under [maxChars] by lowering
     * JPEG quality and, if needed for very noisy/detailed images, progressively downscaling.
     */
    private fun encodeBitmapWithinBudget(
        bitmap: Bitmap,
        sourceToProtect: Bitmap?,
        maxDim: Int,
        maxChars: Int,
        startQuality: Int,
    ): String? {
        val baseRatio = minOf(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height, 1f)
        val scalePasses = floatArrayOf(1f, 0.82f, 0.67f, 0.54f, 0.42f)

        for (pass in scalePasses) {
            val ratio = (baseRatio * pass).coerceAtMost(1f)
            val outW = (bitmap.width * ratio).roundToInt().coerceAtLeast(1)
            val outH = (bitmap.height * ratio).roundToInt().coerceAtLeast(1)
            val candidateBmp = if (outW != bitmap.width || outH != bitmap.height) {
                Bitmap.createScaledBitmap(bitmap, outW, outH, true)
            } else {
                bitmap
            }
            try {
                var quality = if (pass == 1f) startQuality else minOf(startQuality, 78)
                while (quality >= 42) {
                    val baos = ByteArrayOutputStream()
                    candidateBmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                    val encoded = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                    val candidate = "data:image/jpeg;base64,$encoded"
                    if (candidate.length <= maxChars) {
                        return candidate
                    }
                    quality -= 6
                }
            } finally {
                if (candidateBmp != bitmap && candidateBmp != sourceToProtect) {
                    candidateBmp.recycle()
                }
            }
        }
        return null
    }

    /**
     * Ensures a data URI fits within [maxChars] without ever truncating base64 mid-stream.
     * Recompresses safely if an existing image exceeds [maxChars].
     */
    fun validateForUpload(dataUri: String?, maxChars: Int): String? {
        if (dataUri.isNullOrBlank()) return null
        if (dataUri.length <= maxChars) return dataUri
        val decoded = decodeDataUriToBitmap(dataUri) ?: return null
        return try {
            val isAvatar = maxChars <= AVATAR_MAX_CHARS
            encodeBitmapWithinBudget(
                bitmap = decoded,
                sourceToProtect = null,
                maxDim = if (isAvatar) AVATAR_MAX_DIM else PORTRAIT_MAX_DIM,
                maxChars = maxChars,
                startQuality = if (isAvatar) 82 else 80,
            )
        } finally {
            decoded.recycle()
        }
    }

    /**
     * Crops a source bitmap matching the exact viewport geometry shown in ImageCropperDialog.
     *
     * @param viewportAspect width / height of the crop frame (e.g. 0.75f for 3:4 portrait, 1f for circle avatar)
     * @param transform user zoom (>= 1f) and pixel pan offsets relative to the frame box size
     * @param frameWidthPx frame width in pixels used when capturing offsetX/offsetY
     * @param frameHeightPx frame height in pixels used when capturing offsetX/offsetY
     */
    suspend fun cropToDataUri(
        source: Bitmap,
        viewportAspect: Float,
        transform: CropTransform,
        frameWidthPx: Float,
        frameHeightPx: Float,
        isAvatar: Boolean,
    ): String? = withContext(Dispatchers.Default) {
        if (source.isRecycled) return@withContext null
        var cropped: Bitmap? = null
        try {
            val bmpW = source.width.toFloat()
            val bmpH = source.height.toFloat()
            if (bmpW <= 0f || bmpH <= 0f || frameWidthPx <= 0f || frameHeightPx <= 0f) return@withContext null

            val baseScale = maxOf(frameWidthPx / bmpW, frameHeightPx / bmpH)
            val totalScale = baseScale * transform.scale.coerceIn(1f, 5f)
            val drawnW = bmpW * totalScale
            val drawnH = bmpH * totalScale

            val leftDrawn = (frameWidthPx - drawnW) / 2f + transform.offsetX
            val topDrawn = (frameHeightPx - drawnH) / 2f + transform.offsetY

            val cropX = ((-leftDrawn) / totalScale).coerceIn(0f, bmpW - 1f)
            val cropY = ((-topDrawn) / totalScale).coerceIn(0f, bmpH - 1f)
            val cropW = (frameWidthPx / totalScale).coerceIn(1f, bmpW - cropX)
            val cropH = (frameHeightPx / totalScale).coerceIn(1f, bmpH - cropY)

            val intX = cropX.roundToInt().coerceIn(0, source.width - 1)
            val intY = cropY.roundToInt().coerceIn(0, source.height - 1)
            val intW = cropW.roundToInt().coerceIn(1, source.width - intX)
            val intH = cropH.roundToInt().coerceIn(1, source.height - intY)

            cropped = Bitmap.createBitmap(source, intX, intY, intW, intH)

            val maxDim = if (isAvatar) AVATAR_MAX_DIM else PORTRAIT_MAX_DIM
            val maxChars = if (isAvatar) AVATAR_MAX_CHARS else PORTRAIT_MAX_CHARS
            encodeBitmapWithinBudget(
                bitmap = cropped,
                sourceToProtect = source,
                maxDim = maxDim,
                maxChars = maxChars,
                startQuality = if (isAvatar) 88 else 86,
            )
        } catch (_: Exception) {
            null
        } finally {
            if (cropped != null && cropped != source) {
                cropped.recycle()
            }
        }
    }

    suspend fun encodeUriToDataUri(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        val bmp = loadOrientedBitmap(context, uri) ?: return@withContext null
        try {
            cropToDataUri(
                source = bmp,
                viewportAspect = 0.75f,
                transform = CropTransform(),
                frameWidthPx = 600f,
                frameHeightPx = 800f,
                isAvatar = false,
            )
        } finally {
            bmp.recycle()
        }
    }

    fun decodeDataUriToBitmap(dataUri: String?): Bitmap? {
        if (dataUri.isNullOrBlank()) return null
        return try {
            val base64 = dataUri.substringAfter("base64,", dataUri)
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (_: Exception) {
            null
        }
    }
}
