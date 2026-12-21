package com.ytmultiuploader.app.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Handles custom thumbnail compression (strictly < 2 MB, target 1280x720 JPEG)
 * and extracting a frame directly from a selected video.
 */
@Singleton
class ThumbnailProcessor @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    /**
     * Loads and compresses a JPG/PNG thumbnail image strictly under 2,000,000 bytes.
     * Saves the processed JPEG into `filesDir/thumbnails/` so background workers can always read it.
     */
    suspend fun prepareAndCompressToFile(sourceUri: Uri): Uri = withContext(Dispatchers.IO) {
        val rawBytes = context.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
            ?: error("Could not read selected thumbnail.")

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        val sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_WIDTH, MAX_HEIGHT)

        val decoded = BitmapFactory.decodeByteArray(
            rawBytes,
            0,
            rawBytes.size,
            BitmapFactory.Options().apply { inSampleSize = sampleSize }
        ) ?: error("Selected file is not a valid image.")

        val compressed = compressBitmapUnderLimit(decoded, MAX_THUMBNAIL_BYTES)
        if (!decoded.isRecycled) decoded.recycle()

        saveThumbnailBytes(compressed)
    }

    /**
     * Extracts a frame at [positionMs] from the selected video and compresses it under 2 MB.
     */
    suspend fun extractFrameFromVideo(videoUri: Uri, positionMs: Long = 1_000L): Uri =
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                if (videoUri.scheme == "file") {
                    retriever.setDataSource(videoUri.path)
                } else {
                    retriever.setDataSource(context, videoUri)
                }
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                val safeMs = if (durationMs > 0L) positionMs.coerceIn(0L, durationMs) else positionMs
                val frame = retriever.getFrameAtTime(safeMs * 1_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
                    ?: error("Could not extract frame from video.")

                val compressed = compressBitmapUnderLimit(frame, MAX_THUMBNAIL_BYTES)
                if (!frame.isRecycled) frame.recycle()
                saveThumbnailBytes(compressed)
            } finally {
                runCatching { retriever.release() }
            }
        }

    fun readCompressedBytes(thumbnailUriString: String): ByteArray {
        val uri = Uri.parse(thumbnailUriString)
        val bytes = if (uri.scheme == "file") {
            File(requireNotNull(uri.path)).readBytes()
        } else {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Could not read thumbnail URI: $thumbnailUriString")
        }
        if (bytes.size <= MAX_THUMBNAIL_BYTES) return bytes
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: error("Corrupt thumbnail image.")
        val result = compressBitmapUnderLimit(bitmap, MAX_THUMBNAIL_BYTES)
        if (!bitmap.isRecycled) bitmap.recycle()
        return result
    }

    private fun saveThumbnailBytes(bytes: ByteArray): Uri {
        val dir = File(context.filesDir, THUMBNAIL_DIR).apply { mkdirs() }
        val file = File(dir, "thumb_${UUID.randomUUID()}.jpg")
        file.writeBytes(bytes)
        return Uri.fromFile(file)
    }

    companion object {
        const val MAX_THUMBNAIL_BYTES = 1_950_000 // Strictly under YouTube's 2 MB cap
        const val MAX_WIDTH = 1280
        const val MAX_HEIGHT = 720
        private const val THUMBNAIL_DIR = "thumbnails"

        fun compressBitmapUnderLimit(source: Bitmap, maxBytes: Int = MAX_THUMBNAIL_BYTES): ByteArray {
            var current = scaleDownIfNeeded(source, MAX_WIDTH, MAX_HEIGHT)
            var ownsCurrent = current !== source

            try {
                // First try JPEG quality binary/step reduction.
                var quality = 92
                var lastBytes: ByteArray
                while (true) {
                    val out = ByteArrayOutputStream()
                    current.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    lastBytes = out.toByteArray()
                    if (lastBytes.size <= maxBytes || quality <= 30) break
                    quality -= 8
                }
                if (lastBytes.size <= maxBytes) return lastBytes

                // Fallback: progressively scale down dimensions if still above limit.
                var scaleFactor = 0.8f
                while (lastBytes.size > maxBytes && current.width > 320 && current.height > 180) {
                    val nextW = (current.width * scaleFactor).roundToInt().coerceAtLeast(320)
                    val nextH = (current.height * scaleFactor).roundToInt().coerceAtLeast(180)
                    val scaled = Bitmap.createScaledBitmap(current, nextW, nextH, true)
                    if (ownsCurrent && !current.isRecycled) current.recycle()
                    current = scaled
                    ownsCurrent = true

                    val out = ByteArrayOutputStream()
                    current.compress(Bitmap.CompressFormat.JPEG, 70, out)
                    lastBytes = out.toByteArray()
                    scaleFactor = 0.8f
                }
                return lastBytes
            } finally {
                if (ownsCurrent && !current.isRecycled) current.recycle()
            }
        }

        private fun scaleDownIfNeeded(src: Bitmap, maxW: Int, maxH: Int): Bitmap {
            val w = src.width
            val h = src.height
            if (w <= maxW && h <= maxH) return src
            val ratio = minOf(maxW.toFloat() / w, maxH.toFloat() / h)
            val targetW = (w * ratio).roundToInt().coerceAtLeast(1)
            val targetH = (h * ratio).roundToInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(src, targetW, targetH, true)
        }

        private fun computeInSampleSize(srcW: Int, srcH: Int, reqW: Int, reqH: Int): Int {
            var sample = 1
            if (srcW > reqW || srcH > reqH) {
                val halfW = srcW / 2
                val halfH = srcH / 2
                while ((halfW / sample) >= reqW && (halfH / sample) >= reqH) {
                    sample *= 2
                }
            }
            return max(1, sample)
        }
    }
}
