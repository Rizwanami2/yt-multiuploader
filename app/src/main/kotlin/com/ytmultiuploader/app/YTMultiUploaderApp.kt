package com.ytmultiuploader.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.ytmultiuploader.app.data.update.AppUpdateManager
import com.ytmultiuploader.app.worker.AppUpdateCheckWorker
import com.ytmultiuploader.app.worker.UploadNotificationHelper
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class YTMultiUploaderApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var notificationHelper: UploadNotificationHelper
    @Inject lateinit var appUpdateManager: AppUpdateManager

    override fun onCreate() {
        super.onCreate()
        notificationHelper.ensureChannels()
        appUpdateManager.cleanupOldDownloads()
        AppUpdateCheckWorker.scheduleDaily(this)
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()
}
