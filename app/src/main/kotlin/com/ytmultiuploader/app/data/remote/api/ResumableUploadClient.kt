package com.ytmultiuploader.app.data.remote.api

import com.ytmultiuploader.app.data.remote.dto.CaptionInsertMetadataDto
import com.ytmultiuploader.app.data.remote.dto.VideoInsertRequestDto
import com.ytmultiuploader.app.data.remote.dto.VideoResourceDto
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import java.io.IOException
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

sealed interface SessionInitResult {
    data class Created(val sessionUri: String) : SessionInitResult
    data object Unauthorized : SessionInitResult
    data class HttpFailure(val code: Int, val body: String?) : SessionInitResult
}

sealed interface RangeQueryResult {
    data class Incomplete(val confirmedBytes: Long) : RangeQueryResult
    data class Completed(val video: VideoResourceDto) : RangeQueryResult
    data object Unauthorized : RangeQueryResult
    data object SessionExpired : RangeQueryResult
    data class HttpFailure(val code: Int, val body: String?) : RangeQueryResult
}

sealed interface ChunkUploadResult {
    data class Incomplete(val confirmedBytes: Long) : ChunkUploadResult
    data class Completed(val video: VideoResourceDto) : ChunkUploadResult
    data object Unauthorized : ChunkUploadResult
    data object SessionExpired : ChunkUploadResult
    data class HttpFailure(val code: Int, val body: String?) : ChunkUploadResult
}

sealed interface SimpleUploadResult {
    data object Success : SimpleUploadResult
    data object Unauthorized : SimpleUploadResult
    data class HttpFailure(val code: Int, val body: String?) : SimpleUploadResult
}

/**
 * Pure OkHttp resumable upload engine for YouTube Data API v3.
 * Streams video chunks directly from a provided [InputStream] provider — never copies full videos into RAM or cache.
 */
@Singleton
class ResumableUploadClient @Inject constructor(
    @param:Named("upload") private val okHttpClient: OkHttpClient,
    private val json: Json,
    @param:Named("youtubeUploadBaseUrl") private val uploadBaseUrl: String = DEFAULT_UPLOAD_BASE_URL
) {

    fun initiateVideoSession(
        accessToken: String,
        metadata: VideoInsertRequestDto,
        totalBytes: Long,
        mimeType: String,
        notifySubscribers: Boolean
    ): SessionInitResult {
        val url = buildString {
            append(uploadBaseUrl.trimEnd('/'))
            append("/upload/youtube/v3/videos?uploadType=resumable&part=snippet,status")
            append("&notifySubscribers=")
            append(notifySubscribers)
        }
        val jsonBody = json.encodeToString(metadata)
            .toRequestBody("application/json; charset=UTF-8".toMediaType())

        val request = Request.Builder()
            .url(url)
            .post(jsonBody)
            .header("Authorization", "Bearer $accessToken")
            .header("X-Upload-Content-Length", totalBytes.toString())
            .header("X-Upload-Content-Type", mimeType)
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string()
            return when {
                response.code == 401 -> SessionInitResult.Unauthorized
                response.isSuccessful -> {
                    val location = response.header("Location")
                        ?: return SessionInitResult.HttpFailure(
                            response.code,
                            "Missing resumable session Location header."
                        )
                    SessionInitResult.Created(location)
                }
                else -> SessionInitResult.HttpFailure(response.code, rawBody)
            }
        }
    }

    /**
     * Queries the server for the exact last confirmed byte offset using the resumable range-check header.
     */
    fun queryConfirmedOffset(
        accessToken: String,
        sessionUri: String,
        totalBytes: Long
    ): RangeQueryResult {
        val request = Request.Builder()
            .url(sessionUri)
            .put(ByteArray(0).toRequestBody(null))
            .header("Authorization", "Bearer $accessToken")
            .header("Content-Range", "bytes */$totalBytes")
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string()
            return when (response.code) {
                200, 201 -> {
                    val dto = parseVideoResponse(rawBody)
                        ?: return RangeQueryResult.HttpFailure(response.code, "Malformed completed video response.")
                    RangeQueryResult.Completed(dto)
                }
                308 -> RangeQueryResult.Incomplete(parseRangeHeaderEndExclusive(response.header("Range")))
                401 -> RangeQueryResult.Unauthorized
                404, 410 -> RangeQueryResult.SessionExpired
                else -> RangeQueryResult.HttpFailure(response.code, rawBody)
            }
        }
    }

    /**
     * Uploads one chunk [startByte, startByte + chunkLength - 1] directly via streaming RequestBody.
     * Caller ensures `chunkLength` is a multiple of 256 KB except for the final chunk.
     */
    fun uploadChunk(
        accessToken: String,
        sessionUri: String,
        mimeType: String,
        totalBytes: Long,
        startByte: Long,
        chunkLength: Int,
        chunkBytes: ByteArray
    ): ChunkUploadResult {
        require(chunkLength > 0 && chunkLength <= chunkBytes.size) { "Invalid chunk length." }
        val endByte = startByte + chunkLength - 1
        val contentType = mimeType.toMediaType()
        val body = object : RequestBody() {
            override fun contentType() = contentType
            override fun contentLength(): Long = chunkLength.toLong()
            override fun writeTo(sink: BufferedSink) {
                var offset = 0
                val step = 256 * 1024
                while (offset < chunkLength) {
                    val toWrite = minOf(step, chunkLength - offset)
                    sink.write(chunkBytes, offset, toWrite)
                    offset += toWrite
                }
            }
        }

        val request = Request.Builder()
            .url(sessionUri)
            .put(body)
            .header("Authorization", "Bearer $accessToken")
            .header("Content-Range", "bytes $startByte-$endByte/$totalBytes")
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            val rawBody = response.body?.string()
            return when (response.code) {
                200, 201 -> {
                    val dto = parseVideoResponse(rawBody)
                        ?: return ChunkUploadResult.HttpFailure(response.code, "Malformed completed video response.")
                    ChunkUploadResult.Completed(dto)
                }
                308 -> {
                    val serverConfirmed = parseRangeHeaderEndExclusive(response.header("Range"))
                    // If server returns no Range header on 308, keep previous offset (never advance blindly).
                    ChunkUploadResult.Incomplete(
                        if (response.header("Range") != null) serverConfirmed else startByte
                    )
                }
                401 -> ChunkUploadResult.Unauthorized
                404, 410 -> ChunkUploadResult.SessionExpired
                else -> ChunkUploadResult.HttpFailure(response.code, rawBody)
            }
        }
    }

    fun uploadThumbnail(
        accessToken: String,
        videoId: String,
        jpegBytes: ByteArray,
        mimeType: String = "image/jpeg"
    ): SimpleUploadResult {
        val url = "${uploadBaseUrl.trimEnd('/')}/upload/youtube/v3/thumbnails/set?videoId=$videoId&uploadType=media"
        val request = Request.Builder()
            .url(url)
            .post(jpegBytes.toRequestBody(mimeType.toMediaType()))
            .header("Authorization", "Bearer $accessToken")
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            val body = response.body?.string()
            return when {
                response.code == 401 -> SimpleUploadResult.Unauthorized
                response.isSuccessful -> SimpleUploadResult.Success
                else -> SimpleUploadResult.HttpFailure(response.code, body)
            }
        }
    }

    fun uploadCaption(
        accessToken: String,
        metadata: CaptionInsertMetadataDto,
        captionBytes: ByteArray,
        captionMimeType: String = "application/octet-stream"
    ): SimpleUploadResult {
        val url = "${uploadBaseUrl.trimEnd('/')}/upload/youtube/v3/captions?uploadType=multipart&part=snippet"
        val metadataPart = json.encodeToString(metadata)
            .toRequestBody("application/json; charset=UTF-8".toMediaType())
        val mediaPart = captionBytes.toRequestBody(captionMimeType.toMediaType())

        val multipart = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metadataPart)
            .addPart(mediaPart)
            .build()

        val request = Request.Builder()
            .url(url)
            .post(multipart)
            .header("Authorization", "Bearer $accessToken")
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            val body = response.body?.string()
            return when {
                response.code == 401 -> SimpleUploadResult.Unauthorized
                response.isSuccessful -> SimpleUploadResult.Success
                else -> SimpleUploadResult.HttpFailure(response.code, body)
            }
        }
    }

    private fun parseVideoResponse(rawBody: String?): VideoResourceDto? {
        if (rawBody.isNullOrBlank()) return null
        return runCatching { json.decodeFromString<VideoResourceDto>(rawBody) }.getOrNull()
    }

    companion object {
        const val DEFAULT_UPLOAD_BASE_URL = "https://www.googleapis.com"

        /**
         * Parses HTTP `Range: bytes=0-8388607` into the next byte offset `8388608`.
         * Returns `0L` if header is missing or invalid.
         */
        fun parseRangeHeaderEndExclusive(rangeHeader: String?): Long {
            if (rangeHeader.isNullOrBlank()) return 0L
            val match = Regex("bytes\\s*=\\s*\\d+\\s*-\\s*(\\d+)", RegexOption.IGNORE_CASE)
                .find(rangeHeader.trim()) ?: return 0L
            val lastByte = match.groupValues[1].toLongOrNull() ?: return 0L
            return (lastByte + 1L).coerceAtLeast(0L)
        }

        /**
         * Reads up to [buffer].size bytes from [stream] handling short reads cleanly.
         */
        @Throws(IOException::class)
        fun readExactOrEof(stream: InputStream, buffer: ByteArray): Int {
            var totalRead = 0
            while (totalRead < buffer.size) {
                val read = stream.read(buffer, totalRead, buffer.size - totalRead)
                if (read == -1) break
                totalRead += read
            }
            return totalRead
        }
    }
}
