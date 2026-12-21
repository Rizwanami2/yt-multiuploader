package com.ytmultiuploader.app.data.media

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Fast duplicate detection hash without overheating the device on multi-GB files:
 * SHA-256(fileName + "|" + exactFileSize + "|" + first 1 MB + "|" + last 1 MB).
 */
@Singleton
class PartialFileHasher @Inject constructor(
    private val mediaUriHelper: MediaUriHelper
) {
    suspend fun computeHash(
        uriString: String,
        fileName: String,
        exactFileSize: Long
    ): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("$fileName|$exactFileSize|".toByteArray(Charsets.UTF_8))

        val firstChunkSize = minOf(SAMPLE_BYTES.toLong(), exactFileSize.coerceAtLeast(0L)).toInt()
        if (firstChunkSize > 0) {
            mediaUriHelper.openVideoStreamAtOffset(uriString, 0L).use { stream ->
                hashUpTo(stream, digest, firstChunkSize)
            }
        }

        digest.update("|".toByteArray(Charsets.UTF_8))

        if (exactFileSize > SAMPLE_BYTES) {
            val tailOffset = (exactFileSize - SAMPLE_BYTES).coerceAtLeast(0L)
            mediaUriHelper.openVideoStreamAtOffset(uriString, tailOffset).use { stream ->
                hashUpTo(stream, digest, SAMPLE_BYTES)
            }
        }

        digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun hashUpTo(stream: InputStream, digest: MessageDigest, maxBytes: Int) {
        val buffer = ByteArray(64 * 1024)
        var remaining = maxBytes
        while (remaining > 0) {
            val read = stream.read(buffer, 0, minOf(buffer.size, remaining))
            if (read == -1) break
            digest.update(buffer, 0, read)
            remaining -= read
        }
    }

    companion object {
        const val SAMPLE_BYTES = 1024 * 1024 // 1 MB head + 1 MB tail
    }
}
