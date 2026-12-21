package com.ytmultiuploader.app.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ytmultiuploader.app.data.repository.UploadRepository
import com.ytmultiuploader.app.domain.model.ProcessingStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class ProcessingStatusPollWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val uploadRepository: UploadRepository
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val videoId = inputData.getString(KEY_VIDEO_ID)?.takeIf { it.isNotBlank() }
            ?: return Result.failure()

        val result = uploadRepository.refreshProcessingStatus(videoId)
        val status = result.getOrNull() ?: return if (runAttemptCount < 6) Result.retry() else Result.success()

        return when (status) {
            ProcessingStatus.SUCCEEDED, ProcessingStatus.FAILED, ProcessingStatus.TERMINATED -> Result.success()
            ProcessingStatus.PROCESSING, ProcessingStatus.UNKNOWN ->
                if (runAttemptCount < 8) Result.retry() else Result.success()
        }
    }

    companion object {
        const val KEY_VIDEO_ID = "video_id"
    }
}
