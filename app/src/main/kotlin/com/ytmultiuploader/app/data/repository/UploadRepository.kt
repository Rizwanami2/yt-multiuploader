package com.ytmultiuploader.app.data.repository

import com.ytmultiuploader.app.data.local.db.dao.UploadHistoryDao
import com.ytmultiuploader.app.data.local.db.dao.UploadQueueDao
import com.ytmultiuploader.app.data.local.db.entity.UploadHistoryEntity
import com.ytmultiuploader.app.data.local.db.entity.UploadQueueEntity
import com.ytmultiuploader.app.data.media.MediaUriHelper
import com.ytmultiuploader.app.data.media.ThumbnailProcessor
import com.ytmultiuploader.app.data.remote.api.ResumableUploadClient
import com.ytmultiuploader.app.data.remote.api.SimpleUploadResult
import com.ytmultiuploader.app.data.remote.api.YouTubeApiService
import com.ytmultiuploader.app.data.remote.dto.VideoSnippetWriteDto
import com.ytmultiuploader.app.data.remote.dto.VideoStatusWriteDto
import com.ytmultiuploader.app.data.remote.dto.VideoUpdateRequestDto
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import com.ytmultiuploader.app.domain.model.ProcessingStatus
import com.ytmultiuploader.app.domain.model.UploadErrorType
import com.ytmultiuploader.app.domain.model.UploadStatus
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

data class DuplicateMatch(
    val source: String,
    val title: String,
    val uploadedAtEpochMs: Long
)

@Singleton
class UploadRepository @Inject constructor(
    private val queueDao: UploadQueueDao,
    private val historyDao: UploadHistoryDao,
    private val channelRepository: ChannelRepository,
    private val youTubeApi: YouTubeApiService,
    private val resumableUploadClient: ResumableUploadClient,
    private val thumbnailProcessor: ThumbnailProcessor,
    private val mediaUriHelper: MediaUriHelper,
    private val quotaRepository: QuotaRepository
) {
    fun observeQueue(): Flow<List<UploadQueueEntity>> = queueDao.observeAll()
    fun observeHistory(channelId: String = "", query: String = ""): Flow<List<UploadHistoryEntity>> =
        historyDao.search(channelId.trim(), query.trim())

    suspend fun getQueueItem(id: Long): UploadQueueEntity? = queueDao.getById(id)
    suspend fun getHistoryItem(videoId: String): UploadHistoryEntity? = historyDao.getById(videoId)

    suspend fun findDuplicateByHash(partialHash: String): DuplicateMatch? {
        if (partialHash.isBlank()) return null
        historyDao.findByPartialHash(partialHash)?.let {
            return DuplicateMatch("Upload History", it.title, it.uploadedAtEpochMs)
        }
        queueDao.findByPartialHash(partialHash)?.let {
            return DuplicateMatch("Upload Queue (${it.status.name})", it.title, it.createdAtEpochMs)
        }
        return null
    }

    suspend fun enqueueItem(item: UploadQueueEntity): Long = queueDao.insert(item)

    suspend fun markPaused(id: Long) {
        queueDao.updateStatus(id, UploadStatus.PAUSED)
    }

    suspend fun markCancelled(id: Long) {
        val item = queueDao.getById(id)
        queueDao.updateStatus(id, UploadStatus.CANCELLED)
        if (item != null) {
            mediaUriHelper.cleanupTempFileIfNeeded(item.videoUri, item.isCopiedTempFile)
        }
    }

    suspend fun deleteQueueItem(id: Long) {
        val item = queueDao.getById(id)
        if (item != null) {
            mediaUriHelper.cleanupTempFileIfNeeded(item.videoUri, item.isCopiedTempFile)
        }
        queueDao.deleteById(id)
    }

    suspend fun clearFinished() = queueDao.clearFinished()

    suspend fun prepareRetry(id: Long, overrideWifiOnly: Boolean? = null) {
        if (overrideWifiOnly != null) {
            queueDao.updateOverrideWifiOnly(id, overrideWifiOnly)
        }
        queueDao.updateRetryCount(id, 0)
        queueDao.updateStatus(id, UploadStatus.QUEUED, UploadErrorType.NONE, null)
    }

    suspend fun recordCompletedUpload(item: UploadQueueEntity, videoId: String, processingStatus: ProcessingStatus) {
        val channel = channelRepository.getChannelInfo(item.channelId)
        val now = System.currentTimeMillis()
        historyDao.upsert(
            UploadHistoryEntity(
                youtubeVideoId = videoId,
                channelId = item.channelId,
                channelTitle = channel?.title ?: item.channelId,
                title = item.title,
                description = item.description,
                tags = item.tags,
                categoryId = item.categoryId,
                privacyStatus = item.privacyStatus,
                publishAtIsoUtc = item.publishAtIsoUtc,
                madeForKids = item.madeForKids,
                containsSyntheticMedia = item.containsSyntheticMedia,
                license = item.license,
                thumbnailUrl = null,
                localThumbnailUri = item.thumbnailUri,
                fileName = item.fileName,
                fileSizeBytes = item.totalBytes,
                partialHash = item.partialHash,
                processingStatus = processingStatus,
                uploadedAtEpochMs = now
            )
        )
        queueDao.markCompleted(item.id, processingStatus, now)
        mediaUriHelper.cleanupTempFileIfNeeded(item.videoUri, item.isCopiedTempFile)
    }

    /**
     * Post-upload edit of title, description, tags, privacy, and optional replacement thumbnail.
     */
    suspend fun updateUploadedVideo(
        videoId: String,
        title: String,
        description: String,
        tags: List<String>,
        privacyStatus: PrivacyStatus,
        newThumbnailUri: String?
    ): Result<Unit> = runCatching {
        val history = historyDao.getById(videoId) ?: error("Video not found in local history.")
        var token = channelRepository.getValidAccessToken(history.channelId)
            ?: error("Channel requires re-authentication.")

        val body = VideoUpdateRequestDto(
            id = videoId,
            snippet = VideoSnippetWriteDto(
                title = title.trim(),
                description = description,
                tags = tags,
                categoryId = history.categoryId
            ),
            status = VideoStatusWriteDto(
                privacyStatus = privacyStatus.apiValue,
                publishAt = if (privacyStatus == PrivacyStatus.PRIVATE) history.publishAtIsoUtc else null,
                selfDeclaredMadeForKids = history.madeForKids,
                license = history.license.apiValue,
                containsSyntheticMedia = history.containsSyntheticMedia
            )
        )

        var response = youTubeApi.updateVideo("Bearer $token", body = body)
        if (response.code() == 401) {
            token = channelRepository.getValidAccessToken(history.channelId, forceRefresh = true)
                ?: error("Channel requires re-authentication.")
            response = youTubeApi.updateVideo("Bearer $token", body = body)
        }
        quotaRepository.recordApiUnits(QuotaRepository.COST_VIDEOS_UPDATE)
        if (!response.isSuccessful) {
            error("Failed to update video metadata (${response.code()}): ${response.errorBody()?.string().orEmpty().take(180)}")
        }

        if (!newThumbnailUri.isNullOrBlank()) {
            val jpegBytes = thumbnailProcessor.readCompressedBytes(newThumbnailUri)
            when (val thumbResult = resumableUploadClient.uploadThumbnail(token, videoId, jpegBytes)) {
                is SimpleUploadResult.Success -> quotaRepository.recordApiUnits(QuotaRepository.COST_THUMBNAILS_SET)
                is SimpleUploadResult.Unauthorized -> error("Token expired while uploading new thumbnail.")
                is SimpleUploadResult.HttpFailure -> error("Metadata saved, but thumbnail update failed (${thumbResult.code}).")
            }
        }

        historyDao.updateEditedMetadata(
            videoId = videoId,
            title = title.trim(),
            description = description,
            tags = tags,
            privacyStatus = privacyStatus,
            localThumbnailUri = newThumbnailUri
        )
    }

    suspend fun refreshProcessingStatus(videoId: String): Result<ProcessingStatus> = runCatching {
        val history = historyDao.getById(videoId) ?: error("Video not found.")
        val token = channelRepository.getValidAccessToken(history.channelId)
            ?: error("Channel requires re-authentication.")
        val response = youTubeApi.getVideoDetails("Bearer $token", part = "processingDetails,status", videoId = videoId)
        quotaRepository.recordApiUnits(QuotaRepository.COST_VIDEOS_LIST)
        if (!response.isSuccessful) error("Status check failed (${response.code()}).")
        val statusStr = response.body()?.items?.firstOrNull()?.processingDetails?.processingStatus
        val status = ProcessingStatus.fromApi(statusStr)
        historyDao.updateProcessingStatus(videoId, status)
        queueDao.updateProcessingStatusByVideoId(videoId, status)
        status
    }
}
