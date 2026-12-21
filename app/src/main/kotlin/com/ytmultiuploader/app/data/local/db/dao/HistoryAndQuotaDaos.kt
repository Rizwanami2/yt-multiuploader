package com.ytmultiuploader.app.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.ytmultiuploader.app.data.local.db.entity.QuotaUsageEntity
import com.ytmultiuploader.app.data.local.db.entity.UploadHistoryEntity
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import com.ytmultiuploader.app.domain.model.ProcessingStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface UploadHistoryDao {
    @Query("SELECT * FROM upload_history ORDER BY uploaded_at_epoch_ms DESC")
    fun observeAll(): Flow<List<UploadHistoryEntity>>

    @Query(
        """
        SELECT * FROM upload_history
        WHERE (:channelId = '' OR channel_id = :channelId)
          AND (:query = '' OR title LIKE '%' || :query || '%' OR youtube_video_id LIKE '%' || :query || '%')
        ORDER BY uploaded_at_epoch_ms DESC
        """
    )
    fun search(channelId: String, query: String): Flow<List<UploadHistoryEntity>>

    @Query("SELECT * FROM upload_history WHERE youtube_video_id = :videoId LIMIT 1")
    suspend fun getById(videoId: String): UploadHistoryEntity?

    @Query("SELECT * FROM upload_history WHERE partial_hash = :partialHash LIMIT 1")
    suspend fun findByPartialHash(partialHash: String): UploadHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: UploadHistoryEntity)

    @Query(
        """
        UPDATE upload_history
        SET processing_status = :processingStatus
        WHERE youtube_video_id = :videoId
        """
    )
    suspend fun updateProcessingStatus(videoId: String, processingStatus: ProcessingStatus)

    @Query(
        """
        UPDATE upload_history
        SET title = :title,
            description = :description,
            tags = :tags,
            privacy_status = :privacyStatus,
            local_thumbnail_uri = COALESCE(:localThumbnailUri, local_thumbnail_uri),
            last_edited_at_epoch_ms = :editedAt
        WHERE youtube_video_id = :videoId
        """
    )
    suspend fun updateEditedMetadata(
        videoId: String,
        title: String,
        description: String,
        tags: List<String>,
        privacyStatus: PrivacyStatus,
        localThumbnailUri: String?,
        editedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM upload_history WHERE youtube_video_id = :videoId")
    suspend fun deleteById(videoId: String)
}

@Dao
interface QuotaUsageDao {
    @Query("SELECT * FROM quota_usage WHERE date_key_utc = :dateKeyUtc LIMIT 1")
    fun observeDay(dateKeyUtc: String): Flow<QuotaUsageEntity?>

    @Query("SELECT * FROM quota_usage WHERE date_key_utc = :dateKeyUtc LIMIT 1")
    suspend fun getDay(dateKeyUtc: String): QuotaUsageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: QuotaUsageEntity)

    @Transaction
    suspend fun recordUsage(dateKeyUtc: String, unitsDelta: Int, videoInsertDelta: Int = 0) {
        val current = getDay(dateKeyUtc) ?: QuotaUsageEntity(dateKeyUtc = dateKeyUtc)
        upsert(
            current.copy(
                unitsUsed = current.unitsUsed + unitsDelta,
                videosInsertedCount = current.videosInsertedCount + videoInsertDelta,
                lastUpdatedEpochMs = System.currentTimeMillis()
            )
        )
    }

    @Query("DELETE FROM quota_usage WHERE date_key_utc < :cutoffDateKey")
    suspend fun pruneOlderThan(cutoffDateKey: String)
}
