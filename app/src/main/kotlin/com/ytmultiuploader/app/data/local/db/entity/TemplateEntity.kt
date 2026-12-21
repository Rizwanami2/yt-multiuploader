package com.ytmultiuploader.app.data.local.db.entity

import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import com.ytmultiuploader.app.domain.model.VideoLicense

@Keep
@Entity(
    tableName = "upload_templates",
    foreignKeys = [
        ForeignKey(
            entity = ChannelEntity::class,
            parentColumns = ["channel_id"],
            childColumns = ["channel_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["channel_id"])]
)
data class TemplateEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,

    @ColumnInfo(name = "channel_id")
    val channelId: String,

    @ColumnInfo(name = "template_name")
    val templateName: String,

    @ColumnInfo(name = "default_description")
    val defaultDescription: String,

    @ColumnInfo(name = "default_tags")
    val defaultTags: List<String>,

    @ColumnInfo(name = "default_category_id")
    val defaultCategoryId: String,

    @ColumnInfo(name = "default_language")
    val defaultLanguage: String?,

    @ColumnInfo(name = "default_playlist_id")
    val defaultPlaylistId: String?,

    @ColumnInfo(name = "default_privacy")
    val defaultPrivacy: PrivacyStatus,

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

    @ColumnInfo(name = "is_default_for_channel")
    val isDefaultForChannel: Boolean = false,

    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)
