package com.ytmultiuploader.app.data.local.db.entity

import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import com.ytmultiuploader.app.domain.model.ProcessingStatus
import com.ytmultiuploader.app.domain.model.UploadErrorType
import com.ytmultiuploader.app.domain.model.UploadStatus
import com.ytmultiuploader.app.domain.model.VideoLicense

/**
 * Persistent queue item for resumable chunked uploads. Survives network loss, app force-kill,
 * device reboots, and Android 14/15 `dataSync` foreground service timeouts.
 */
@Keep
@Entity(
    tableName = "upload_queue",
    foreignKeys = [
        ForeignKey(
            entity = ChannelEntity::class,
            parentColumns = ["channel_id"],
            childColumns = ["channel_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["channel_id"]),
        Index(value = ["status"]),
        Index(value = ["partial_hash"])
    ]
)
data class UploadQueueEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,

    @ColumnInfo(name = "channel_id")
    val channelId: String,

    @ColumnInfo(name = "video_uri")
    val videoUri: String,

    @ColumnInfo(name = "is_copied_temp_file")
    val isCopiedTempFile: Boolean = false,

    @ColumnInfo(name = "file_name")
    val fileName: String,

    @ColumnInfo(name = "mime_type")
    val mimeType: String,

    @ColumnInfo(name = "total_bytes")
    val totalBytes: Long,

    @ColumnInfo(name = "duration_ms")
    val durationMs: Long,

    @ColumnInfo(name = "video_width")
    val videoWidth: Int,

    @ColumnInfo(name = "video_height")
    val videoHeight: Int,

    @ColumnInfo(name = "partial_hash")
    val partialHash: String,

    // Metadata
    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "description")
    val description: String,

    @ColumnInfo(name = "tags")
    val tags: List<String>,

    @ColumnInfo(name = "category_id")
    val categoryId: String,

    @ColumnInfo(name = "default_language")
    val defaultLanguage: String?,

    @ColumnInfo(name = "privacy_status")
    val privacyStatus: PrivacyStatus,

    @ColumnInfo(name = "publish_at_iso_utc")
    val publishAtIsoUtc: String?,

    @ColumnInfo(name = "made_for_kids")
    val madeForKids: Boolean,

    @ColumnInfo(name = "notify_subscribers")
    val notifySubscribers: Boolean,

    @ColumnInfo(name = "contains_synthetic_media")
    val containsSyntheticMedia: Boolean,

    @ColumnInfo(name = "has_paid_promotion")
    val hasPaidPromotion: Boolean,

    @ColumnInfo(name = "license")
    val license: VideoLicense,

    @ColumnInfo(name = "embeddable")
    val embeddable: Boolean,

    @ColumnInfo(name = "public_stats_viewable")
    val publicStatsViewable: Boolean,

    @ColumnInfo(name = "playlist_id")
    val playlistId: String?,

    // Optional attachments
    @ColumnInfo(name = "thumbnail_uri")
    val thumbnailUri: String?,

    @ColumnInfo(name = "caption_uri")
    val captionUri: String?,

    @ColumnInfo(name = "caption_language")
    val captionLanguage: String?,

    // Resumable Upload Engine State
    @ColumnInfo(name = "status")
    val status: UploadStatus = UploadStatus.QUEUED,

    @ColumnInfo(name = "session_uri")
    val sessionUri: String? = null,

    @ColumnInfo(name = "uploaded_bytes")
    val uploadedBytes: Long = 0L,

    @ColumnInfo(name = "chunk_size_bytes")
    val chunkSizeBytes: Int = DEFAULT_CHUNK_SIZE_BYTES,

    @ColumnInfo(name = "override_wifi_only")
    val overrideWifiOnly: Boolean = false,

    @ColumnInfo(name = "retry_count")
    val retryCount: Int = 0,

    @ColumnInfo(name = "last_speed_bytes_per_sec")
    val lastSpeedBytesPerSec: Long = 0L,

    @ColumnInfo(name = "youtube_video_id")
    val youtubeVideoId: String? = null,

    @ColumnInfo(name = "thumbnail_uploaded")
    val thumbnailUploaded: Boolean = false,

    @ColumnInfo(name = "caption_uploaded")
    val captionUploaded: Boolean = false,

    @ColumnInfo(name = "playlist_added")
    val playlistAdded: Boolean = false,

    @ColumnInfo(name = "processing_status")
    val processingStatus: ProcessingStatus = ProcessingStatus.UNKNOWN,

    @ColumnInfo(name = "error_type")
    val errorType: UploadErrorType = UploadErrorType.NONE,

    @ColumnInfo(name = "error_message")
    val errorMessage: String? = null,

    @ColumnInfo(name = "work_request_id")
    val workRequestId: String? = null,

    @ColumnInfo(name = "queue_order")
    val queueOrder: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "completed_at_epoch_ms")
    val completedAtEpochMs: Long? = null
) {
    val isShortAspectRatio: Boolean
        get() = videoWidth > 0 && videoHeight > 0 && videoHeight > videoWidth

    val progressFraction: Float
        get() = if (totalBytes <= 0L) 0f else (uploadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)

    companion object {
        const val CHUNK_UNIT_BYTES = 256 * 1024 // 256 KB mandatory YouTube multiple
        const val DEFAULT_CHUNK_SIZE_BYTES = 16 * 1024 * 1024 // 16 MB fast default (halves HTTP round-trips)
    }
}
