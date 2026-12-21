package com.ytmultiuploader.app.data.local.db

import androidx.room.TypeConverter
import com.ytmultiuploader.app.domain.model.AuthMode
import com.ytmultiuploader.app.domain.model.ChannelAuthState
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import com.ytmultiuploader.app.domain.model.ProcessingStatus
import com.ytmultiuploader.app.domain.model.UploadErrorType
import com.ytmultiuploader.app.domain.model.UploadStatus
import com.ytmultiuploader.app.domain.model.VideoLicense
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class Converters {
    private val json = Json { ignoreUnknownKeys = true }

    @TypeConverter
    fun fromStringList(value: List<String>?): String =
        json.encodeToString(value ?: emptyList())

    @TypeConverter
    fun toStringList(value: String?): List<String> =
        if (value.isNullOrBlank()) emptyList() else runCatching {
            json.decodeFromString<List<String>>(value)
        }.getOrDefault(emptyList())

    @TypeConverter fun fromPrivacyStatus(v: PrivacyStatus): String = v.name
    @TypeConverter fun toPrivacyStatus(v: String): PrivacyStatus =
        runCatching { PrivacyStatus.valueOf(v) }.getOrDefault(PrivacyStatus.PRIVATE)

    @TypeConverter fun fromVideoLicense(v: VideoLicense): String = v.name
    @TypeConverter fun toVideoLicense(v: String): VideoLicense =
        runCatching { VideoLicense.valueOf(v) }.getOrDefault(VideoLicense.YOUTUBE)

    @TypeConverter fun fromUploadStatus(v: UploadStatus): String = v.name
    @TypeConverter fun toUploadStatus(v: String): UploadStatus =
        runCatching { UploadStatus.valueOf(v) }.getOrDefault(UploadStatus.QUEUED)

    @TypeConverter fun fromProcessingStatus(v: ProcessingStatus): String = v.name
    @TypeConverter fun toProcessingStatus(v: String): ProcessingStatus =
        runCatching { ProcessingStatus.valueOf(v) }.getOrDefault(ProcessingStatus.UNKNOWN)

    @TypeConverter fun fromAuthMode(v: AuthMode): String = v.name
    @TypeConverter fun toAuthMode(v: String): AuthMode =
        runCatching { AuthMode.valueOf(v) }.getOrDefault(AuthMode.GIS_DIRECT)

    @TypeConverter fun fromChannelAuthState(v: ChannelAuthState): String = v.name
    @TypeConverter fun toChannelAuthState(v: String): ChannelAuthState =
        runCatching { ChannelAuthState.valueOf(v) }.getOrDefault(ChannelAuthState.ACTIVE)

    @TypeConverter fun fromUploadErrorType(v: UploadErrorType): String = v.name
    @TypeConverter fun toUploadErrorType(v: String): UploadErrorType =
        runCatching { UploadErrorType.valueOf(v) }.getOrDefault(UploadErrorType.NONE)
}
