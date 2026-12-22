package com.ytmultiuploader.app.domain.model

import androidx.annotation.Keep
import kotlinx.serialization.Serializable

@Keep
@Serializable
enum class PrivacyStatus(val apiValue: String) {
    PUBLIC("public"),
    UNLISTED("unlisted"),
    PRIVATE("private");

    companion object {
        fun fromApi(value: String?): PrivacyStatus =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: PRIVATE
    }
}

@Keep
@Serializable
enum class VideoLicense(val apiValue: String) {
    YOUTUBE("youtube"),
    CREATIVE_COMMONS("creativeCommon");

    companion object {
        fun fromApi(value: String?): VideoLicense =
            entries.firstOrNull { it.apiValue.equals(value, ignoreCase = true) } ?: YOUTUBE
    }
}

@Keep
@Serializable
enum class UploadStatus {
    QUEUED,
    PREPARING,
    UPLOADING,
    PAUSED,
    RETRY_WAITING,
    POST_PROCESSING,
    COMPLETED,
    FAILED,
    CANCELLED;

    val isActive: Boolean
        get() = this == PREPARING || this == UPLOADING || this == POST_PROCESSING || this == RETRY_WAITING

    val isTerminal: Boolean
        get() = this == COMPLETED || this == CANCELLED
}

@Keep
@Serializable
enum class ProcessingStatus {
    UNKNOWN,
    PROCESSING,
    SUCCEEDED,
    FAILED,
    TERMINATED;

    companion object {
        fun fromApi(value: String?): ProcessingStatus = when (value?.lowercase()) {
            "processing" -> PROCESSING
            "succeeded" -> SUCCEEDED
            "failed" -> FAILED
            "terminated" -> TERMINATED
            else -> UNKNOWN
        }
    }
}

@Keep
@Serializable
enum class AuthMode {
    /** Simple Desktop-app OAuth 2.0 via local 127.0.0.1 loopback server (no SHA-1, no rebuilds, full Brand Accounts + refresh_token). */
    LOCAL_LOOPBACK,

    /** VidIQ-style Chrome Custom Tab OAuth 2.0 + PKCE (Android Client ID, zero secrets, real refresh_token + Brand Accounts). */
    BROWSER_PKCE,

    /** Pure Android OAuth Client ID via GIS AuthorizationClient (zero backend, zero secrets). */
    GIS_DIRECT,

    /** Optional user-configured backend exchange proxy for raw offline refresh tokens. */
    OFFLINE_PROXY
}

@Keep
@Serializable
enum class ChannelAuthState {
    ACTIVE,
    NEEDS_REAUTH,
    REVOKED
}

@Keep
@Serializable
enum class UploadErrorType {
    NONE,
    QUOTA_EXCEEDED,
    DAILY_UPLOAD_LIMIT,
    TOKEN_EXPIRED,
    NO_INTERNET,
    UNVERIFIED_CHANNEL_LONG_VIDEO,
    SESSION_EXPIRED,
    TIMEOUT_RESCHEDULED,
    URI_PERMISSION_LOST,
    STORAGE_LOW,
    BATTERY_LOW,
    INVALID_METADATA,
    HTTP_ERROR,
    UNKNOWN
}

@Keep
@Serializable
enum class AppLanguage(val tag: String) {
    ENGLISH("en"),
    BANGLA("bn");

    companion object {
        fun fromTag(tag: String?): AppLanguage =
            entries.firstOrNull { it.tag.equals(tag, ignoreCase = true) } ?: ENGLISH
    }
}

@Keep
@Serializable
enum class DarkThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

data class ChannelInfo(
    val channelId: String,
    val title: String,
    val handle: String?,
    val avatarUrl: String?,
    val googleAccountEmail: String,
    val isBrandAccount: Boolean,
    val authMode: AuthMode,
    val authState: ChannelAuthState,
    val tokenExpiryEpochMs: Long,
    val hasRefreshToken: Boolean,
    val subscriberCount: Long?,
    val isLongUploadsAllowed: Boolean?,
    val addedAtEpochMs: Long
)

data class PreflightReport(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val isBatteryOk: Boolean,
    val freeStorageBytes: Long,
    val requiredTempBytes: Long,
    val isStorageOk: Boolean,
    val isWifiOrUnmetered: Boolean,
    val isOnline: Boolean,
    val estimatedSecondsMobile: Long,
    val estimatedSecondsWifi: Long
) {
    val canStartAutomatically: Boolean
        get() = isOnline && isBatteryOk && isStorageOk
}

data class MetadataValidationResult(
    val titleError: String? = null,
    val descriptionError: String? = null,
    val tagsError: String? = null,
    val scheduleError: String? = null,
    val descriptionBytes: Int = 0,
    val tagsTotalChars: Int = 0
) {
    val isValid: Boolean
        get() = titleError == null && descriptionError == null && tagsError == null && scheduleError == null
}

data class QuotaSnapshot(
    val dateKeyUtc: String,
    val unitsUsed: Int,
    val dailyLimit: Int,
    val videosInsertedToday: Int
) {
    val remainingUnits: Int get() = (dailyLimit - unitsUsed).coerceAtLeast(0)
    val usageFraction: Float get() = if (dailyLimit <= 0) 1f else (unitsUsed.toFloat() / dailyLimit).coerceIn(0f, 1f)
    val isNearLimit: Boolean get() = remainingUnits < 3200
    val cannotInsertVideo: Boolean get() = remainingUnits < 1600
}

data class VideoMetadataInput(
    val title: String,
    val description: String,
    val tags: List<String>,
    val categoryId: String,
    val defaultLanguage: String?,
    val privacyStatus: PrivacyStatus,
    val publishAtIsoUtc: String?,
    val madeForKids: Boolean,
    val notifySubscribers: Boolean,
    val containsSyntheticMedia: Boolean,
    val hasPaidPromotion: Boolean,
    val license: VideoLicense,
    val embeddable: Boolean,
    val publicStatsViewable: Boolean,
    val playlistId: String?
)

data class SharePayload(
    val videoUris: List<String>,
    val suggestedTitle: String? = null,
    val suggestedDescription: String? = null
)
