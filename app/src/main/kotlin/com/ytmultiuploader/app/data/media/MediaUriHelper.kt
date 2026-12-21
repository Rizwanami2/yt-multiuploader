package com.ytmultiuploader.app.data.media

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class VideoFileMetadata(
    val uriString: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val isCopiedTempFile: Boolean
) {
    val isShortAspectRatio: Boolean get() = width > 0 && height > 0 && height > width
    val isLongerThan15Minutes: Boolean get() = durationMs > 15L * 60L * 1000L
}

@Singleton
class MediaUriHelper @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    /**
     * Requests a persistable read permission for URIs returned by Android Photo Picker or SAF.
     * Safe to call even if provider does not grant persistable flags (returns false instead of crashing).
     */
    fun takePersistableReadPermission(uri: Uri): Boolean {
        if (uri.scheme != "content") return true
        return runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
            true
        }.getOrDefault(false)
    }

    /**
     * Inspects metadata (filename, MIME, exact byte size, duration, dimensions) without loading the video into RAM.
     */
    suspend fun inspectVideo(uri: Uri, isCopiedTempFile: Boolean = false): VideoFileMetadata =
        withContext(Dispatchers.IO) {
            var fileName = "video_${System.currentTimeMillis()}.mp4"
            var sizeBytes = -1L

            if (uri.scheme == "file") {
                val file = File(requireNotNull(uri.path))
                fileName = file.name
                sizeBytes = file.length()
            } else {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                            fileName = cursor.getString(nameIdx)
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            sizeBytes = cursor.getLong(sizeIdx)
                        }
                    }
                }
                if (sizeBytes <= 0L) {
                    sizeBytes = runCatching {
                        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
                    }.getOrDefault(-1L)
                }
            }

            val rawMime = if (uri.scheme == "file") {
                val ext = fileName.substringAfterLast('.', "").lowercase()
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            } else {
                context.contentResolver.getType(uri)
            }
            val mimeType = rawMime?.takeIf { it.startsWith("video/") } ?: "video/mp4"

            var durationMs = 0L
            var width = 0
            var height = 0
            val retriever = MediaMetadataRetriever()
            try {
                if (uri.scheme == "file") {
                    retriever.setDataSource(uri.path)
                } else {
                    retriever.setDataSource(context, uri)
                }
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 0
                val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 0
                val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull() ?: 0
                if (rotation == 90 || rotation == 270) {
                    width = rawH
                    height = rawW
                } else {
                    width = rawW
                    height = rawH
                }
            } catch (_: Exception) {
                // Non-fatal; upload can proceed with size/MIME alone.
            } finally {
                runCatching { retriever.release() }
            }

            VideoFileMetadata(
                uriString = uri.toString(),
                fileName = fileName,
                mimeType = mimeType,
                sizeBytes = sizeBytes.coerceAtLeast(0L),
                durationMs = durationMs,
                width = width,
                height = height,
                isCopiedTempFile = isCopiedTempFile
            )
        }

    /**
     * For videos received via ACTION_SEND / ACTION_SEND_MULTIPLE:
     * Attempts persistable permission first; if unavailable (common for third-party share senders),
     * streams the file into `filesDir/shared_media/` so background WorkManager never throws SecurityException.
     */
    suspend fun persistSharedVideoUri(uri: Uri): Pair<Uri, Boolean> = withContext(Dispatchers.IO) {
        if (takePersistableReadPermission(uri)) {
            val stillReadable = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.read(); true } ?: false
            }.getOrDefault(false)
            if (stillReadable && context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }) {
                return@withContext uri to false
            }
        }
        val dir = File(context.filesDir, SHARED_MEDIA_DIR).apply { mkdirs() }
        val ext = context.contentResolver.getType(uri)
            ?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
            ?.ifBlank { "mp4" } ?: "mp4"
        val destFile = File(dir, "shared_${UUID.randomUUID()}.$ext")
        context.contentResolver.openInputStream(uri)?.use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output, bufferSize = 256 * 1024)
            }
        } ?: error("Unable to open shared video stream.")
        Uri.fromFile(destFile) to true
    }

    /**
     * Copies small caption/subtitle files (.srt / .vtt) into internal app storage for background upload.
     */
    suspend fun persistSmallAttachment(uri: Uri, prefix: String, fallbackExt: String): Uri =
        withContext(Dispatchers.IO) {
            val dir = File(context.filesDir, SHARED_MEDIA_DIR).apply { mkdirs() }
            val ext = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0)?.substringAfterLast('.', "") else null }
                ?.takeIf { it.isNotBlank() } ?: fallbackExt
            val dest = File(dir, "${prefix}_${UUID.randomUUID()}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Unable to read attachment URI.")
            Uri.fromFile(dest)
        }

    /**
     * Opens a stream starting at [byteOffset] using `ParcelFileDescriptor` seeking when possible,
     * falling back to chunked skip so large multi-GB files remain fast and never buffer in RAM.
     */
    fun openVideoStreamAtOffset(uriString: String, byteOffset: Long): InputStream {
        val uri = Uri.parse(uriString)
        if (uri.scheme == "file") {
            val fis = FileInputStream(File(requireNotNull(uri.path)))
            if (byteOffset > 0L) fis.channel.position(byteOffset)
            return fis
        }
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw SecurityException("Lost read permission for video URI: $uriString")
        val fis = FileInputStream(pfd.fileDescriptor)
        return try {
            if (byteOffset > 0L) {
                try {
                    fis.channel.position(byteOffset)
                } catch (_: Exception) {
                    skipFully(fis, byteOffset)
                }
            }
            // Wrapper ensures the ParcelFileDescriptor is closed alongside the stream.
            object : InputStream() {
                override fun read(): Int = fis.read()
                override fun read(b: ByteArray, off: Int, len: Int): Int = fis.read(b, off, len)
                override fun close() {
                    try {
                        fis.close()
                    } finally {
                        pfd.close()
                    }
                }
            }
        } catch (t: Throwable) {
            runCatching { fis.close() }
            runCatching { pfd.close() }
            throw t
        }
    }

    fun readSmallBytes(uriString: String): ByteArray {
        val uri = Uri.parse(uriString)
        return if (uri.scheme == "file") {
            File(requireNotNull(uri.path)).readBytes()
        } else {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("Unable to open attachment: $uriString")
        }
    }

    fun cleanupTempFileIfNeeded(uriString: String?, isCopiedTempFile: Boolean) {
        if (!isCopiedTempFile || uriString.isNullOrBlank()) return
        val uri = Uri.parse(uriString)
        if (uri.scheme == "file") {
            uri.path?.let { path ->
                val file = File(path)
                if (file.canonicalPath.startsWith(File(context.filesDir, SHARED_MEDIA_DIR).canonicalPath)) {
                    file.delete()
                }
            }
        }
    }

    private fun skipFully(stream: InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        val discard = ByteArray(256 * 1024)
        while (remaining > 0L) {
            val skipped = stream.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = stream.read(discard, 0, minOf(discard.size.toLong(), remaining).toInt())
                if (read == -1) break
                remaining -= read
            }
        }
    }

    companion object {
        const val SHARED_MEDIA_DIR = "shared_media"
    }
}
