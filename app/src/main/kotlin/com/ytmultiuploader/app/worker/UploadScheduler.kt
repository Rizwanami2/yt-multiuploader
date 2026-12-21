package com.ytmultiuploader.app.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UploadScheduler @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    fun enqueueUpload(
        queueId: Long,
        requireUnmeteredWifi: Boolean,
        expedited: Boolean = true,
        replaceExisting: Boolean = true,
        initialDelaySeconds: Long = 0L
    ): String {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (requireUnmeteredWifi) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()

        val builder = OneTimeWorkRequestBuilder<ResumableUploadWorker>()
            .setInputData(workDataOf(ResumableUploadWorker.KEY_QUEUE_ID to queueId))
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .addTag(TAG_UPLOAD)
            .addTag(tagForItem(queueId))

        if (initialDelaySeconds > 0L) {
            builder.setInitialDelay(initialDelaySeconds, TimeUnit.SECONDS)
        } else if (expedited) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }

        val request = builder.build()
        workManager.enqueueUniqueWork(
            uniqueWorkName(queueId),
            if (replaceExisting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            request
        )
        return request.id.toString()
    }

    fun cancelUploadWork(queueId: Long) {
        workManager.cancelUniqueWork(uniqueWorkName(queueId))
    }

    fun scheduleProcessingPoll(videoId: String, initialDelaySeconds: Long = 20L) {
        val request = OneTimeWorkRequestBuilder<ProcessingStatusPollWorker>()
            .setInputData(workDataOf(ProcessingStatusPollWorker.KEY_VIDEO_ID to videoId))
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .setInitialDelay(initialDelaySeconds, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .addTag("processing_poll_$videoId")
            .build()

        workManager.enqueueUniqueWork(
            "processing_poll_$videoId",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    companion object {
        const val TAG_UPLOAD = "yt_resumable_upload"
        fun uniqueWorkName(queueId: Long) = "yt_upload_item_$queueId"
        fun tagForItem(queueId: Long) = "yt_upload_tag_$queueId"
    }
}
