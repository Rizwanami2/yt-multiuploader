package com.ytmultiuploader.app.data.repository

import com.ytmultiuploader.app.data.remote.dto.YouTubeErrorEnvelope
import com.ytmultiuploader.app.domain.model.UploadErrorType
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.inject.Inject
import javax.inject.Singleton

data class MappedUploadError(
    val type: UploadErrorType,
    val userMessage: String,
    val isRetryable: Boolean
)

@Singleton
class UploadErrorMapper @Inject constructor(
    private val json: Json
) {
    fun mapHttpError(code: Int, rawBody: String?, durationMs: Long = 0L): MappedUploadError {
        val parsed = runCatching {
            if (rawBody.isNullOrBlank()) null else json.decodeFromString<YouTubeErrorEnvelope>(rawBody)
        }.getOrNull()
        val reasons = parsed?.error?.errors?.mapNotNull { it.reason?.lowercase() }.orEmpty()
        val message = parsed?.error?.message?.takeIf { it.isNotBlank() } ?: rawBody?.take(240) ?: "HTTP $code"
        val lowerMessage = message.lowercase()

        return when {
            code == 401 || reasons.any { it.contains("autherror") || it.contains("unauthorized") } ->
                MappedUploadError(
                    type = UploadErrorType.TOKEN_EXPIRED,
                    userMessage = "Authorization expired or revoked for this channel. Please re-authenticate.",
                    isRetryable = false
                )

            reasons.any { it.contains("quotaexceeded") || it.contains("dailylimitexceeded") } ||
                lowerMessage.contains("exceeded your") && lowerMessage.contains("quota") ->
                MappedUploadError(
                    type = UploadErrorType.QUOTA_EXCEEDED,
                    userMessage = "YouTube API daily quota exceeded. Uploads reset at midnight Pacific Time.",
                    isRetryable = false
                )

            reasons.any { it.contains("uploadlimitexceeded") } ||
                lowerMessage.contains("uploaded too many videos") ->
                MappedUploadError(
                    type = UploadErrorType.DAILY_UPLOAD_LIMIT,
                    userMessage = "Daily YouTube channel upload limit reached. Wait 24 hours before uploading again.",
                    isRetryable = false
                )

            code == 404 || code == 410 ->
                MappedUploadError(
                    type = UploadErrorType.SESSION_EXPIRED,
                    userMessage = "Resumable upload session expired. Starting a fresh session.",
                    isRetryable = true
                )

            (code == 403 || code == 400) && (
                reasons.any { it.contains("invalidlength") || it.contains("longuploads") } ||
                    lowerMessage.contains("longer than 15 minutes") ||
                    lowerMessage.contains("verify your account") ||
                    (durationMs > 15L * 60L * 1000L && lowerMessage.contains("length"))
                ) ->
                MappedUploadError(
                    type = UploadErrorType.UNVERIFIED_CHANNEL_LONG_VIDEO,
                    userMessage = "Unverified channel cannot upload videos longer than 15 minutes. Verify this channel by phone in YouTube Studio.",
                    isRetryable = false
                )

            code in 500..599 || code == 408 || code == 429 ->
                MappedUploadError(
                    type = UploadErrorType.HTTP_ERROR,
                    userMessage = "Temporary YouTube server error ($code): $message",
                    isRetryable = true
                )

            else ->
                MappedUploadError(
                    type = UploadErrorType.HTTP_ERROR,
                    userMessage = "Upload rejected ($code): $message",
                    isRetryable = false
                )
        }
    }

    fun mapException(throwable: Throwable): MappedUploadError = when (throwable) {
        is SecurityException -> MappedUploadError(
            type = UploadErrorType.URI_PERMISSION_LOST,
            userMessage = "Read permission to the selected video was lost. Please re-select the video.",
            isRetryable = false
        )
        is UnknownHostException, is ConnectException -> MappedUploadError(
            type = UploadErrorType.NO_INTERNET,
            userMessage = "No internet connection. Will resume automatically when back online.",
            isRetryable = true
        )
        is SocketTimeoutException -> MappedUploadError(
            type = UploadErrorType.NO_INTERNET,
            userMessage = "Connection timed out during chunk upload. Resuming from last confirmed byte.",
            isRetryable = true
        )
        is IOException -> MappedUploadError(
            type = UploadErrorType.NO_INTERNET,
            userMessage = "Network interrupted (${throwable.message ?: "I/O error"}). Will resume automatically.",
            isRetryable = true
        )
        else -> MappedUploadError(
            type = UploadErrorType.UNKNOWN,
            userMessage = throwable.message ?: "Unexpected upload error.",
            isRetryable = false
        )
    }
}
