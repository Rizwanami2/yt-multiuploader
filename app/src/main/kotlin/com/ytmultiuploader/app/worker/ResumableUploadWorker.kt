package com.ytmultiuploader.app.worker

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ytmultiuploader.app.data.local.db.dao.UploadQueueDao
import com.ytmultiuploader.app.data.local.db.entity.UploadQueueEntity
import com.ytmultiuploader.app.data.local.prefs.AppPreferences
import com.ytmultiuploader.app.data.media.MediaUriHelper
import com.ytmultiuploader.app.data.media.ThumbnailProcessor
import com.ytmultiuploader.app.data.remote.api.ChunkUploadResult
import com.ytmultiuploader.app.data.remote.api.RangeQueryResult
import com.ytmultiuploader.app.data.remote.api.ResumableUploadClient
import com.ytmultiuploader.app.data.remote.api.SessionInitResult
import com.ytmultiuploader.app.data.remote.api.SimpleUploadResult
import com.ytmultiuploader.app.data.remote.api.YouTubeApiService
import com.ytmultiuploader.app.data.remote.dto.CaptionInsertMetadataDto
import com.ytmultiuploader.app.data.remote.dto.CaptionSnippetWriteDto
import com.ytmultiuploader.app.data.remote.dto.PaidProductPlacementDetailsDto
import com.ytmultiuploader.app.data.remote.dto.PaidProductPlacementUpdateDto
import com.ytmultiuploader.app.data.remote.dto.PlaylistItemInsertRequestDto
import com.ytmultiuploader.app.data.remote.dto.PlaylistItemSnippetWriteDto
import com.ytmultiuploader.app.data.remote.dto.PlaylistResourceIdDto
import com.ytmultiuploader.app.data.remote.dto.VideoInsertRequestDto
import com.ytmultiuploader.app.data.remote.dto.VideoSnippetWriteDto
import com.ytmultiuploader.app.data.remote.dto.VideoStatusWriteDto
import com.ytmultiuploader.app.data.repository.ChannelRepository
import com.ytmultiuploader.app.data.repository.QuotaRepository
import com.ytmultiuploader.app.data.repository.UploadErrorMapper
import com.ytmultiuploader.app.data.repository.UploadRepository
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import com.ytmultiuploader.app.domain.model.ProcessingStatus
import com.ytmultiuploader.app.domain.model.UploadErrorType
import com.ytmultiuploader.app.domain.model.UploadStatus
import com.ytmultiuploader.app.domain.usecase.EstimateUploadTimeUseCase
import com.ytmultiuploader.app.domain.usecase.PreflightCheckUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.min

/**
 * Production resumable upload worker for YouTube Data API v3.
 *
 * Guarantees:
 * - Streams directly from content URI in 256 KB-aligned chunks (default 8 MB); never buffers whole file in RAM/cache.
 * - Persists Session URI and exact confirmed byte offset in Room DB for seamless resume across network drops, kills, and reboots.
 * - Sends `X-Upload-Content-Length` & `X-Upload-Content-Type` on session init.
 * - Handles HTTP 308 byte queries, HTTP 401 silent token refresh, HTTP 404/410 session re-creation, and exponential backoff.
 * - Android 14/15 `dataSync` foreground service safe timeout handling (saves chunk progress & re-enqueues cleanly).
 * - Holds partial WakeLock during streaming and runs post-upload thumbnail, caption, paid-promotion, playlist & processing poll.
 */
@HiltWorker
class ResumableUploadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val queueDao: UploadQueueDao,
    private val channelRepository: ChannelRepository,
    private val uploadRepository: UploadRepository,
    private val quotaRepository: QuotaRepository,
    private val youTubeApi: YouTubeApiService,
    private val resumableClient: ResumableUploadClient,
    private val mediaUriHelper: MediaUriHelper,
    private val thumbnailProcessor: ThumbnailProcessor,
    private val preflightCheck: PreflightCheckUseCase,
    private val estimator: EstimateUploadTimeUseCase,
    private val errorMapper: UploadErrorMapper,
    private val notificationHelper: UploadNotificationHelper,
    private val uploadScheduler: UploadScheduler,
    private val preferences: AppPreferences
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val queueId = inputData.getLong(KEY_QUEUE_ID, -1L)
        val item = if (queueId > 0L) queueDao.getById(queueId) else null
        return buildForegroundInfo(
            queueId = queueId.coerceAtLeast(1L),
            title = item?.title ?: "Uploading video…",
            progressPercent = ((item?.progressFraction ?: 0f) * 100f).toInt(),
            speedBytesPerSec = 0L,
            etaText = "--",
            stageText = "Preparing upload…"
        )
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val queueId = inputData.getLong(KEY_QUEUE_ID, -1L)
        if (queueId <= 0L) return@withContext Result.failure()

        val initialItem = queueDao.getById(queueId) ?: return@withContext Result.success()
        if (initialItem.status == UploadStatus.CANCELLED || initialItem.status == UploadStatus.COMPLETED) {
            return@withContext Result.success()
        }
        if (initialItem.status == UploadStatus.PAUSED) {
            return@withContext Result.success()
        }

        val sessionStartMs = System.currentTimeMillis()
        val powerManager = applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager
        val wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "YTMultiUploader::ResumableUpload_$queueId"
        ).apply {
            setReferenceCounted(false)
            acquire(MAX_WORKER_RUNTIME_MS + 60_000L)
        }

        var usedForeground = false
        try {
            // Safely promote to Foreground Service (Android 15 guards against exhausted 6h dataSync budget).
            usedForeground = tryPromoteToForeground(
                queueId = queueId,
                title = initialItem.title,
                progressPercent = (initialItem.progressFraction * 100f).toInt(),
                speed = 0L,
                eta = "--",
                stage = "Checking device & network…"
            )

            // Pre-flight checks: battery + storage headroom + network.
            val preflight = preflightCheck.inspect(initialItem.totalBytes)
            if (!preflight.isBatteryOk) {
                return@withContext failNonRetryable(
                    item = initialItem,
                    type = UploadErrorType.BATTERY_LOW,
                    message = "Battery too low (${preflight.batteryPercent}%). Charge above 15% or plug in before uploading."
                )
            }
            if (!preflight.isStorageOk) {
                return@withContext failNonRetryable(
                    item = initialItem,
                    type = UploadErrorType.STORAGE_LOW,
                    message = "Low free storage (${estimator.formatBytes(preflight.freeStorageBytes)} free). Free at least 100 MB before uploading."
                )
            }

            // Re-check if already uploaded video body and only post-upload steps remain.
            var item = queueDao.getById(queueId) ?: return@withContext Result.success()
            var accessToken = channelRepository.getValidAccessToken(item.channelId)
                ?: return@withContext handleMissingAuth(item)

            if (item.youtubeVideoId.isNullOrBlank()) {
                val uploadOutcome = performResumableVideoUpload(
                    itemId = queueId,
                    initialAccessToken = accessToken,
                    sessionStartMs = sessionStartMs,
                    onProgress = { title, pct, speed, eta, stage ->
                        if (usedForeground) {
                            tryPromoteToForeground(queueId, title, pct, speed, eta, stage)
                        }
                    }
                )

                when (uploadOutcome) {
                    is VideoUploadOutcome.Uploaded -> {
                        accessToken = uploadOutcome.activeAccessToken
                        queueDao.markVideoUploaded(queueId, uploadOutcome.videoId)
                        item = queueDao.getById(queueId) ?: return@withContext Result.success()
                    }
                    is VideoUploadOutcome.RetryScheduled -> {
                        return@withContext Result.retry()
                    }
                    is VideoUploadOutcome.TimeoutRescheduled -> {
                        val settings = preferences.current()
                        val requireWifi = settings.wifiOnlyDefault && !item.overrideWifiOnly
                        uploadScheduler.enqueueUpload(
                            queueId = queueId,
                            requireUnmeteredWifi = requireWifi,
                            expedited = false,
                            replaceExisting = true,
                            initialDelaySeconds = 10L
                        )
                        return@withContext Result.success()
                    }
                    is VideoUploadOutcome.PausedOrCancelled -> {
                        return@withContext Result.success()
                    }
                    is VideoUploadOutcome.Failed -> {
                        return@withContext failNonRetryable(item, uploadOutcome.type, uploadOutcome.message)
                    }
                }
            }

            // Post-upload tasks: Paid Promotion, Thumbnail, Caption, Playlist
            item = queueDao.getById(queueId) ?: return@withContext Result.success()
            val videoId = item.youtubeVideoId ?: return@withContext Result.failure()

            if (usedForeground) {
                tryPromoteToForeground(queueId, item.title, 100, 0L, "--", "Applying thumbnail & metadata…")
            }

            executePostUploadTasks(item, videoId, accessToken)

            uploadRepository.recordCompletedUpload(item, videoId, ProcessingStatus.PROCESSING)
            notificationHelper.notifyCompleted(queueId, item.title, videoId)
            uploadScheduler.scheduleProcessingPoll(videoId)

            Result.success()
        } catch (ce: CancellationException) {
            // Preserve sessionUri & exact uploadedBytes in DB so resume continues seamlessly.
            val current = queueDao.getById(queueId)
            if (current != null && current.status == UploadStatus.UPLOADING) {
                queueDao.updateStatus(queueId, UploadStatus.PAUSED)
            }
            throw ce
        } catch (t: Throwable) {
            val current = queueDao.getById(queueId) ?: return@withContext Result.failure()
            val mapped = errorMapper.mapException(t)
            if (mapped.isRetryable && current.retryCount < MAX_RETRIES) {
                queueDao.updateRetryCount(queueId, current.retryCount + 1)
                queueDao.updateStatus(queueId, UploadStatus.RETRY_WAITING, mapped.type, mapped.userMessage)
                Result.retry()
            } else {
                failNonRetryable(current, mapped.type, mapped.userMessage)
            }
        } finally {
            if (usedForeground) {
                val elapsed = (System.currentTimeMillis() - sessionStartMs).coerceAtLeast(0L)
                runCatching { preferences.recordDataSyncDuration(quotaRepository.currentDayKey(), elapsed) }
            }
            if (wakeLock.isHeld) runCatching { wakeLock.release() }
        }
    }

    private sealed interface VideoUploadOutcome {
        data class Uploaded(val videoId: String, val activeAccessToken: String) : VideoUploadOutcome
        data object RetryScheduled : VideoUploadOutcome
        data object TimeoutRescheduled : VideoUploadOutcome
        data object PausedOrCancelled : VideoUploadOutcome
        data class Failed(val type: UploadErrorType, val message: String) : VideoUploadOutcome
    }

    private suspend fun performResumableVideoUpload(
        itemId: Long,
        initialAccessToken: String,
        sessionStartMs: Long,
        onProgress: suspend (title: String, pct: Int, speed: Long, eta: String, stage: String) -> Unit
    ): VideoUploadOutcome {
        var item = queueDao.getById(itemId) ?: return VideoUploadOutcome.PausedOrCancelled
        var token = initialAccessToken
        var sessionUri = item.sessionUri
        var currentOffset = item.uploadedBytes.coerceAtLeast(0L)
        var didRefresh401Once = false

        // Align chunk size to 256 KB multiple (default 8 MB).
        val rawChunkSize = item.chunkSizeBytes.coerceIn(
            UploadQueueEntity.CHUNK_UNIT_BYTES,
            32 * 1024 * 1024
        )
        val chunkSize = (rawChunkSize / UploadQueueEntity.CHUNK_UNIT_BYTES) * UploadQueueEntity.CHUNK_UNIT_BYTES

        queueDao.updateStatus(itemId, UploadStatus.PREPARING)

        // 1. Validate or initiate resumable upload session.
        if (!sessionUri.isNullOrBlank()) {
            when (val range = resumableClient.queryConfirmedOffset(token, sessionUri, item.totalBytes)) {
                is RangeQueryResult.Completed -> {
                    quotaRepository.recordApiUnits(QuotaRepository.COST_VIDEOS_INSERT, videoInsertCount = 1)
                    return VideoUploadOutcome.Uploaded(range.video.id, token)
                }
                is RangeQueryResult.Incomplete -> {
                    currentOffset = range.confirmedBytes.coerceIn(0L, item.totalBytes)
                    queueDao.updateSession(itemId, sessionUri, currentOffset)
                }
                is RangeQueryResult.Unauthorized -> {
                    token = channelRepository.getValidAccessToken(item.channelId, forceRefresh = true)
                        ?: return handleMissingAuthOutcome(item)
                    didRefresh401Once = true
                    val retryRange = resumableClient.queryConfirmedOffset(token, sessionUri, item.totalBytes)
                    when (retryRange) {
                        is RangeQueryResult.Completed -> {
                            quotaRepository.recordApiUnits(QuotaRepository.COST_VIDEOS_INSERT, videoInsertCount = 1)
                            return VideoUploadOutcome.Uploaded(retryRange.video.id, token)
                        }
                        is RangeQueryResult.Incomplete -> {
                            currentOffset = retryRange.confirmedBytes.coerceIn(0L, item.totalBytes)
                            queueDao.updateSession(itemId, sessionUri, currentOffset)
                        }
                        is RangeQueryResult.SessionExpired -> {
                            sessionUri = null
                            currentOffset = 0L
                        }
                        is RangeQueryResult.Unauthorized -> return handleMissingAuthOutcome(item)
                        is RangeQueryResult.HttpFailure -> {
                            val mapped = errorMapper.mapHttpError(retryRange.code, retryRange.body, item.durationMs)
                            return if (mapped.isRetryable) VideoUploadOutcome.RetryScheduled
                            else VideoUploadOutcome.Failed(mapped.type, mapped.userMessage)
                        }
                    }
                }
                is RangeQueryResult.SessionExpired -> {
                    // Cleanly initiate a new session when 404/410 returned.
                    sessionUri = null
                    currentOffset = 0L
                    queueDao.updateSession(itemId, null, 0L)
                }
                is RangeQueryResult.HttpFailure -> {
                    val mapped = errorMapper.mapHttpError(range.code, range.body, item.durationMs)
                    if (mapped.isRetryable) {
                        queueDao.updateStatus(itemId, UploadStatus.RETRY_WAITING, mapped.type, mapped.userMessage)
                        return VideoUploadOutcome.RetryScheduled
                    }
                    return VideoUploadOutcome.Failed(mapped.type, mapped.userMessage)
                }
            }
        }

        // Initiate new resumable session if none exists (or previous expired).
        if (sessionUri.isNullOrBlank()) {
            val initResult = initiateWithOptional401Refresh(item, token) { newToken -> token = newToken }
            when (initResult) {
                is SessionInitResult.Created -> {
                    sessionUri = initResult.sessionUri
                    currentOffset = 0L
                    queueDao.updateSession(itemId, sessionUri, 0L)
                    quotaRepository.recordApiUnits(QuotaRepository.COST_VIDEOS_INSERT, videoInsertCount = 1)
                }
                is SessionInitResult.Unauthorized -> return handleMissingAuthOutcome(item)
                is SessionInitResult.HttpFailure -> {
                    val mapped = errorMapper.mapHttpError(initResult.code, initResult.body, item.durationMs)
                    return if (mapped.isRetryable && item.retryCount < MAX_RETRIES) {
                        queueDao.updateRetryCount(itemId, item.retryCount + 1)
                        queueDao.updateStatus(itemId, UploadStatus.RETRY_WAITING, mapped.type, mapped.userMessage)
                        VideoUploadOutcome.RetryScheduled
                    } else {
                        VideoUploadOutcome.Failed(mapped.type, mapped.userMessage)
                    }
                }
            }
        }

        if (item.totalBytes <= 0L) {
            return VideoUploadOutcome.Failed(
                UploadErrorType.INVALID_METADATA,
                "Could not determine a valid video file size (0 bytes). Re-select the video file."
            )
        }

        // 2. Stream chunk-by-chunk directly from content URI.
        val activeSessionUri = sessionUri
        val buffer = ByteArray(chunkSize)
        var consecutiveChunkFailures = 0

        mediaUriHelper.openVideoStreamAtOffset(item.videoUri, currentOffset).use { stream ->
            while (currentOffset < item.totalBytes) {
                // Honor pause/cancel requested from UI.
                val latest = queueDao.getById(itemId) ?: return VideoUploadOutcome.PausedOrCancelled
                if (latest.status == UploadStatus.PAUSED || latest.status == UploadStatus.CANCELLED) {
                    return VideoUploadOutcome.PausedOrCancelled
                }

                // Android 14/15 dataSync FGS timeout protection: stop gracefully and re-enqueue new worker.
                val elapsedSessionMs = System.currentTimeMillis() - sessionStartMs
                if (elapsedSessionMs >= MAX_WORKER_RUNTIME_MS || isNearDailyDataSyncLimit()) {
                    queueDao.updateStatus(
                        itemId,
                        UploadStatus.QUEUED,
                        UploadErrorType.TIMEOUT_RESCHEDULED,
                        "Re-scheduling worker cleanly before Android dataSync foreground limit."
                    )
                    return VideoUploadOutcome.TimeoutRescheduled
                }

                val remaining = item.totalBytes - currentOffset
                val bytesToRead = min(chunkSize.toLong(), remaining).toInt()
                val readBuffer = if (bytesToRead == buffer.size) buffer else ByteArray(bytesToRead)
                val actuallyRead = ResumableUploadClient.readExactOrEof(stream, readBuffer)
                if (actuallyRead <= 0) {
                    return VideoUploadOutcome.Failed(
                        UploadErrorType.UNKNOWN,
                        "Unexpected end of video file at byte $currentOffset of ${item.totalBytes}."
                    )
                }

                val chunkStartWallMs = System.currentTimeMillis()
                val result = resumableClient.uploadChunk(
                    accessToken = token,
                    sessionUri = activeSessionUri,
                    mimeType = item.mimeType,
                    totalBytes = item.totalBytes,
                    startByte = currentOffset,
                    chunkLength = actuallyRead,
                    chunkBytes = readBuffer
                )

                when (result) {
                    is ChunkUploadResult.Completed -> {
                        val elapsedChunkSec = ((System.currentTimeMillis() - chunkStartWallMs).coerceAtLeast(1L)) / 1000.0
                        val speed = (actuallyRead / elapsedChunkSec).toLong()
                        queueDao.updateProgress(itemId, item.totalBytes, speed, 0, UploadStatus.POST_PROCESSING)
                        return VideoUploadOutcome.Uploaded(result.video.id, token)
                    }

                    is ChunkUploadResult.Incomplete -> {
                        consecutiveChunkFailures = 0
                        didRefresh401Once = false
                        val elapsedChunkSec = ((System.currentTimeMillis() - chunkStartWallMs).coerceAtLeast(1L)) / 1000.0
                        val speed = (actuallyRead / elapsedChunkSec).toLong()
                        val confirmed = result.confirmedBytes.coerceIn(0L, item.totalBytes)

                        if (confirmed != currentOffset + actuallyRead) {
                            // Server acknowledged a different byte offset (or stalled). Bound retries to prevent infinite loop.
                            val nextRetry = latest.retryCount + 1
                            if (nextRetry > MAX_RETRIES) {
                                return VideoUploadOutcome.Failed(
                                    UploadErrorType.HTTP_ERROR,
                                    "Upload stalled after $MAX_RETRIES offset-recovery attempts (last confirmed byte: $confirmed)."
                                )
                            }
                            queueDao.updateProgress(itemId, confirmed, speed, nextRetry, UploadStatus.RETRY_WAITING)
                            return VideoUploadOutcome.RetryScheduled
                        }

                        currentOffset = confirmed
                        queueDao.updateProgress(itemId, currentOffset, speed, 0, UploadStatus.UPLOADING)

                        val pct = ((currentOffset.toDouble() / item.totalBytes) * 100.0).toInt().coerceIn(0, 99)
                        val etaSec = estimator.estimateSeconds(item.totalBytes - currentOffset, speed.toDouble())
                        onProgress(item.title, pct, speed, estimator.formatDuration(etaSec), "Uploading…")
                    }

                    is ChunkUploadResult.Unauthorized -> {
                        if (didRefresh401Once) {
                            return handleMissingAuthOutcome(item)
                        }
                        didRefresh401Once = true
                        val refreshed = channelRepository.getValidAccessToken(item.channelId, forceRefresh = true)
                            ?: return handleMissingAuthOutcome(item)
                        token = refreshed
                        // Retry from exact confirmed byte via a clean restart/re-seek.
                        queueDao.updateProgress(itemId, currentOffset, item.lastSpeedBytesPerSec, 0, UploadStatus.RETRY_WAITING)
                        return VideoUploadOutcome.RetryScheduled
                    }

                    is ChunkUploadResult.SessionExpired -> {
                        queueDao.updateSession(itemId, null, 0L)
                        queueDao.updateStatus(
                            itemId,
                            UploadStatus.RETRY_WAITING,
                            UploadErrorType.SESSION_EXPIRED,
                            "Upload session expired; initiating a new session."
                        )
                        return VideoUploadOutcome.RetryScheduled
                    }

                    is ChunkUploadResult.HttpFailure -> {
                        val mapped = errorMapper.mapHttpError(result.code, result.body, item.durationMs)
                        if (!mapped.isRetryable) {
                            return VideoUploadOutcome.Failed(mapped.type, mapped.userMessage)
                        }
                        consecutiveChunkFailures++
                        if (consecutiveChunkFailures > MAX_INLINE_CHUNK_RETRIES) {
                            queueDao.updateRetryCount(itemId, item.retryCount + 1)
                            queueDao.updateStatus(itemId, UploadStatus.RETRY_WAITING, mapped.type, mapped.userMessage)
                            return VideoUploadOutcome.RetryScheduled
                        }
                        val backoffMs = (1_500L shl (consecutiveChunkFailures - 1)).coerceAtMost(30_000L)
                        delay(backoffMs)
                        // Re-seek via WorkManager retry so stream position always matches server offset.
                        queueDao.updateStatus(itemId, UploadStatus.RETRY_WAITING, mapped.type, mapped.userMessage)
                        return VideoUploadOutcome.RetryScheduled
                    }
                }
            }
        }

        // Loop exited without 200/201 -> query final server status to confirm video ID.
        return when (val finalCheck = resumableClient.queryConfirmedOffset(token, activeSessionUri, item.totalBytes)) {
            is RangeQueryResult.Completed -> VideoUploadOutcome.Uploaded(finalCheck.video.id, token)
            else -> VideoUploadOutcome.RetryScheduled
        }
    }

    private suspend fun initiateWithOptional401Refresh(
        item: UploadQueueEntity,
        currentToken: String,
        onTokenUpdated: (String) -> Unit
    ): SessionInitResult {
        val privacyForInsert = if (!item.publishAtIsoUtc.isNullOrBlank()) {
            PrivacyStatus.PRIVATE.apiValue
        } else {
            item.privacyStatus.apiValue
        }
        val metadata = VideoInsertRequestDto(
            snippet = VideoSnippetWriteDto(
                title = item.title.trim(),
                description = item.description,
                tags = item.tags,
                categoryId = item.categoryId,
                defaultLanguage = item.defaultLanguage,
                defaultAudioLanguage = item.defaultLanguage
            ),
            status = VideoStatusWriteDto(
                privacyStatus = privacyForInsert,
                publishAt = if (privacyForInsert == PrivacyStatus.PRIVATE.apiValue) item.publishAtIsoUtc else null,
                selfDeclaredMadeForKids = item.madeForKids,
                license = item.license.apiValue,
                embeddable = item.embeddable,
                publicStatsViewable = item.publicStatsViewable,
                containsSyntheticMedia = item.containsSyntheticMedia
            )
        )

        val firstAttempt = resumableClient.initiateVideoSession(
            accessToken = currentToken,
            metadata = metadata,
            totalBytes = item.totalBytes,
            mimeType = item.mimeType,
            notifySubscribers = item.notifySubscribers
        )
        if (firstAttempt !is SessionInitResult.Unauthorized) return firstAttempt

        val refreshed = channelRepository.getValidAccessToken(item.channelId, forceRefresh = true)
            ?: return SessionInitResult.Unauthorized
        onTokenUpdated(refreshed)
        return resumableClient.initiateVideoSession(
            accessToken = refreshed,
            metadata = metadata,
            totalBytes = item.totalBytes,
            mimeType = item.mimeType,
            notifySubscribers = item.notifySubscribers
        )
    }

    private suspend fun executePostUploadTasks(
        item: UploadQueueEntity,
        videoId: String,
        initialToken: String
    ) {
        var token = initialToken
        var thumbDone = item.thumbnailUploaded
        var captionDone = item.captionUploaded
        var playlistDone = item.playlistAdded

        // Optional paid product placement disclosure (best effort)
        if (item.hasPaidPromotion) {
            runCatching {
                youTubeApi.updatePaidProductPlacement(
                    authHeader = "Bearer $token",
                    body = PaidProductPlacementUpdateDto(
                        id = videoId,
                        paidProductPlacementDetails = PaidProductPlacementDetailsDto(hasPaidProductPlacement = true)
                    )
                )
                quotaRepository.recordApiUnits(QuotaRepository.COST_VIDEOS_UPDATE)
            }
        }

        // Custom thumbnail (note: Shorts 9:16 custom thumbnail behavior differs on YouTube)
        if (!thumbDone && !item.thumbnailUri.isNullOrBlank()) {
            runCatching {
                val bytes = thumbnailProcessor.readCompressedBytes(item.thumbnailUri)
                var res = resumableClient.uploadThumbnail(token, videoId, bytes)
                if (res is SimpleUploadResult.Unauthorized) {
                    token = channelRepository.getValidAccessToken(item.channelId, forceRefresh = true) ?: token
                    res = resumableClient.uploadThumbnail(token, videoId, bytes)
                }
                if (res is SimpleUploadResult.Success) {
                    thumbDone = true
                    quotaRepository.recordApiUnits(QuotaRepository.COST_THUMBNAILS_SET)
                }
            }
        }

        // Optional caption file (.srt / .vtt)
        if (!captionDone && !item.captionUri.isNullOrBlank()) {
            runCatching {
                val captionBytes = mediaUriHelper.readSmallBytes(item.captionUri)
                val meta = CaptionInsertMetadataDto(
                    snippet = CaptionSnippetWriteDto(
                        videoId = videoId,
                        language = item.captionLanguage ?: item.defaultLanguage ?: "en",
                        name = "Uploaded Captions"
                    )
                )
                var res = resumableClient.uploadCaption(token, meta, captionBytes)
                if (res is SimpleUploadResult.Unauthorized) {
                    token = channelRepository.getValidAccessToken(item.channelId, forceRefresh = true) ?: token
                    res = resumableClient.uploadCaption(token, meta, captionBytes)
                }
                if (res is SimpleUploadResult.Success) {
                    captionDone = true
                    quotaRepository.recordApiUnits(QuotaRepository.COST_CAPTIONS_INSERT)
                }
            }
        }

        // Optional playlist assignment
        if (!playlistDone && !item.playlistId.isNullOrBlank()) {
            runCatching {
                val resp = youTubeApi.addVideoToPlaylist(
                    authHeader = "Bearer $token",
                    body = PlaylistItemInsertRequestDto(
                        snippet = PlaylistItemSnippetWriteDto(
                            playlistId = item.playlistId,
                            resourceId = PlaylistResourceIdDto(videoId = videoId)
                        )
                    )
                )
                if (resp.isSuccessful) {
                    playlistDone = true
                    quotaRepository.recordApiUnits(QuotaRepository.COST_PLAYLIST_ITEM_INSERT)
                }
            }
        }

        queueDao.updatePostUploadFlags(item.id, thumbDone, captionDone, playlistDone)
    }

    private suspend fun isNearDailyDataSyncLimit(): Boolean {
        val settings = preferences.current()
        val sameDay = settings.dataSyncWindowDateKey == quotaRepository.currentDayKey()
        return sameDay && settings.dataSyncAccumulatedMs >= SAFE_DAILY_DATASYNC_BUDGET_MS
    }

    private suspend fun tryPromoteToForeground(
        queueId: Long,
        title: String,
        progressPercent: Int,
        speed: Long,
        eta: String,
        stage: String
    ): Boolean = runCatching {
        setForeground(buildForegroundInfo(queueId, title, progressPercent, speed, eta, stage))
        true
    }.getOrDefault(false)

    private fun buildForegroundInfo(
        queueId: Long,
        title: String,
        progressPercent: Int,
        speedBytesPerSec: Long,
        etaText: String,
        stageText: String
    ): ForegroundInfo {
        val cancelPendingIntent = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
        val notification = notificationHelper.buildProgressNotification(
            title = title,
            progressPercent = progressPercent,
            speedBytesPerSec = speedBytesPerSec,
            etaText = etaText,
            stageText = stageText,
            cancelIntent = cancelPendingIntent
        )
        val notifId = UploadNotificationHelper.FOREGROUND_NOTIFICATION_BASE_ID + queueId.toInt()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notifId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notifId, notification)
        }
    }

    private suspend fun handleMissingAuth(item: UploadQueueEntity): Result {
        val outcome = handleMissingAuthOutcome(item)
        return failNonRetryable(item, outcome.type, outcome.message)
    }

    private suspend fun handleMissingAuthOutcome(item: UploadQueueEntity): VideoUploadOutcome.Failed {
        channelRepository.markChannelNeedsReauth(item.channelId)
        val channelTitle = channelRepository.getChannelInfo(item.channelId)?.title ?: item.channelId
        notificationHelper.notifyReauthRequired(channelTitle)
        return VideoUploadOutcome.Failed(
            UploadErrorType.TOKEN_EXPIRED,
            "Token expired or revoked for $channelTitle. Open Channels and re-authenticate."
        )
    }

    private suspend fun failNonRetryable(
        item: UploadQueueEntity,
        type: UploadErrorType,
        message: String
    ): Result {
        queueDao.updateStatus(item.id, UploadStatus.FAILED, type, message)
        notificationHelper.notifyFailed(item.id, item.title, message)
        return Result.failure()
    }

    companion object {
        const val KEY_QUEUE_ID = "queue_id"
        private const val MAX_RETRIES = 6
        private const val MAX_INLINE_CHUNK_RETRIES = 3
        // Re-enqueue cleanly at 45 minutes to stay well clear of Android 14/15 dataSync timeouts.
        private const val MAX_WORKER_RUNTIME_MS = 45L * 60L * 1000L
        // Conservative 5h 30m daily budget below Android 15's 6-hour hard limit.
        private const val SAFE_DAILY_DATASYNC_BUDGET_MS = 5L * 60L * 60L * 1000L + 30L * 60L * 1000L
    }
}
