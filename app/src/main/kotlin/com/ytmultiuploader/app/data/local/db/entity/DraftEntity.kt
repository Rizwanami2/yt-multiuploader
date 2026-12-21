package com.ytmultiuploader.app.data.local.db.entity

import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import com.ytmultiuploader.app.domain.model.VideoLicense

@Keep
@Entity(
    tableName = "drafts",
    indices = [Index(value = ["channel_id"])]
)
data class DraftEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,

    @ColumnInfo(name = "channel_id")
    val channelId: String?,

    @ColumnInfo(name = "video_uri")
    val videoUri: String?,

    @ColumnInfo(name = "thumbnail_uri")
    val thumbnailUri: String?,

    @ColumnInfo(name = "caption_uri")
    val captionUri: String?,

    @ColumnInfo(name = "caption_language")
    val captionLanguage: String?,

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

    @ColumnInfo(name = "playlist_id")
    val playlistId: String?,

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

    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)
