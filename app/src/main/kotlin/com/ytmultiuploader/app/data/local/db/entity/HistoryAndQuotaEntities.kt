package com.ytmultiuploader.app.data.local.db.entity

import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import com.ytmultiuploader.app.domain.model.ProcessingStatus
import com.ytmultiuploader.app.domain.model.VideoLicense

@Keep
@Entity(
    tableName = "upload_history",
    indices = [
        Index(value = ["channel_id"]),
        Index(value = ["partial_hash"]),
        Index(value = ["uploaded_at_epoch_ms"])
    ]
)
data class UploadHistoryEntity(
    @PrimaryKey
    @ColumnInfo(name = "youtube_video_id")
    val youtubeVideoId: String,

    @ColumnInfo(name = "channel_id")
    val channelId: String,

    @ColumnInfo(name = "channel_title")
    val channelTitle: String,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "description")
    val description: String,

    @ColumnInfo(name = "tags")
    val tags: List<String>,

    @ColumnInfo(name = "category_id")
    val categoryId: String,

    @ColumnInfo(name = "privacy_status")
    val privacyStatus: PrivacyStatus,

    @ColumnInfo(name = "publish_at_iso_utc")
    val publishAtIsoUtc: String?,

    @ColumnInfo(name = "made_for_kids")
    val madeForKids: Boolean,

    @ColumnInfo(name = "contains_synthetic_media")
    val containsSyntheticMedia: Boolean,

    @ColumnInfo(name = "license")
    val license: VideoLicense,

    @ColumnInfo(name = "thumbnail_url")
    val thumbnailUrl: String?,

    @ColumnInfo(name = "local_thumbnail_uri")
    val localThumbnailUri: String?,

    @ColumnInfo(name = "file_name")
    val fileName: String,

    @ColumnInfo(name = "file_size_bytes")
    val fileSizeBytes: Long,

    @ColumnInfo(name = "partial_hash")
    val partialHash: String,

    @ColumnInfo(name = "processing_status")
    val processingStatus: ProcessingStatus,

    @ColumnInfo(name = "uploaded_at_epoch_ms")
    val uploadedAtEpochMs: Long,

    @ColumnInfo(name = "last_edited_at_epoch_ms")
    val lastEditedAtEpochMs: Long? = null
)

@Keep
@Entity(tableName = "quota_usage")
data class QuotaUsageEntity(
    @PrimaryKey
    @ColumnInfo(name = "date_key_utc")
    val dateKeyUtc: String,

    @ColumnInfo(name = "units_used")
    val unitsUsed: Int = 0,

    @ColumnInfo(name = "videos_inserted_count")
    val videosInsertedCount: Int = 0,

    @ColumnInfo(name = "last_updated_epoch_ms")
    val lastUpdatedEpochMs: Long = System.currentTimeMillis()
)
