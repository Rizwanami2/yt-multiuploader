package com.ytmultiuploader.app.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.ytmultiuploader.app.data.local.db.entity.UploadQueueEntity
import com.ytmultiuploader.app.domain.model.ProcessingStatus
import com.ytmultiuploader.app.domain.model.UploadErrorType
import com.ytmultiuploader.app.domain.model.UploadStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface UploadQueueDao {
    @Query("SELECT * FROM upload_queue ORDER BY CASE status WHEN 'UPLOADING' THEN 0 WHEN 'PREPARING' THEN 1 WHEN 'POST_PROCESSING' THEN 2 WHEN 'RETRY_WAITING' THEN 3 WHEN 'QUEUED' THEN 4 WHEN 'PAUSED' THEN 5 WHEN 'FAILED' THEN 6 ELSE 7 END, queue_order ASC, id DESC")
    fun observeAll(): Flow<List<UploadQueueEntity>>

    @Query("SELECT * FROM upload_queue WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<UploadQueueEntity?>

    @Query("SELECT * FROM upload_queue WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): UploadQueueEntity?

    @Query("SELECT * FROM upload_queue WHERE status IN ('QUEUED', 'RETRY_WAITING') ORDER BY queue_order ASC LIMIT 1")
    suspend fun getNextRunnable(): UploadQueueEntity?

    @Query("SELECT * FROM upload_queue WHERE partial_hash = :partialHash AND status != 'CANCELLED' ORDER BY id DESC LIMIT 1")
    suspend fun findByPartialHash(partialHash: String): UploadQueueEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: UploadQueueEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<UploadQueueEntity>): List<Long>

    @Update
    suspend fun update(item: UploadQueueEntity)

    @Query(
        """
        UPDATE upload_queue
        SET status = :status,
            error_type = :errorType,
            error_message = :errorMessage,
            updated_at_epoch_ms = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateStatus(
        id: Long,
        status: UploadStatus,
        errorType: UploadErrorType = UploadErrorType.NONE,
        errorMessage: String? = null,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE upload_queue
        SET session_uri = :sessionUri,
            uploaded_bytes = :uploadedBytes,
            updated_at_epoch_ms = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateSession(
        id: Long,
        sessionUri: String?,
        uploadedBytes: Long,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE upload_queue
        SET uploaded_bytes = :uploadedBytes,
            last_speed_bytes_per_sec = :speedBytesPerSec,
            retry_count = :retryCount,
            status = :status,
            updated_at_epoch_ms = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updateProgress(
        id: Long,
        uploadedBytes: Long,
        speedBytesPerSec: Long,
        retryCount: Int,
        status: UploadStatus = UploadStatus.UPLOADING,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE upload_queue
        SET youtube_video_id = :videoId,
            uploaded_bytes = total_bytes,
            status = 'POST_PROCESSING',
            error_type = 'NONE',
            error_message = NULL,
            updated_at_epoch_ms = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun markVideoUploaded(
        id: Long,
        videoId: String,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE upload_queue
        SET thumbnail_uploaded = :thumbUploaded,
            caption_uploaded = :captionUploaded,
            playlist_added = :playlistAdded,
            updated_at_epoch_ms = :updatedAt
        WHERE id = :id
        """
    )
    suspend fun updatePostUploadFlags(
        id: Long,
        thumbUploaded: Boolean,
        captionUploaded: Boolean,
        playlistAdded: Boolean,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE upload_queue
        SET status = 'COMPLETED',
            processing_status = :processingStatus,
            completed_at_epoch_ms = :completedAt,
            updated_at_epoch_ms = :completedAt
        WHERE id = :id
        """
    )
    suspend fun markCompleted(
        id: Long,
        processingStatus: ProcessingStatus = ProcessingStatus.PROCESSING,
        completedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE upload_queue
        SET processing_status = :processingStatus,
            updated_at_epoch_ms = :updatedAt
        WHERE youtube_video_id = :videoId
        """
    )
    suspend fun updateProcessingStatusByVideoId(
        videoId: String,
        processingStatus: ProcessingStatus,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE upload_queue SET work_request_id = :workId, updated_at_epoch_ms = :updatedAt WHERE id = :id")
    suspend fun updateWorkRequestId(id: Long, workId: String?, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE upload_queue SET override_wifi_only = :override, updated_at_epoch_ms = :updatedAt WHERE id = :id")
    suspend fun updateOverrideWifiOnly(id: Long, override: Boolean, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE upload_queue SET retry_count = :retryCount, updated_at_epoch_ms = :updatedAt WHERE id = :id")
    suspend fun updateRetryCount(id: Long, retryCount: Int, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM upload_queue WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM upload_queue WHERE status IN ('COMPLETED', 'CANCELLED')")
    suspend fun clearFinished()
}
