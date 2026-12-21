package com.ytmultiuploader.app.worker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.ytmultiuploader.app.MainActivity
import com.ytmultiuploader.app.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UploadNotificationHelper @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun ensureChannels() {
        val progressChannel = NotificationChannel(
            CHANNEL_UPLOAD_PROGRESS,
            context.getString(R.string.notif_channel_progress),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notif_channel_progress_desc)
            setShowBadge(false)
        }

        val statusChannel = NotificationChannel(
            CHANNEL_UPLOAD_STATUS,
            context.getString(R.string.notif_channel_status),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notif_channel_status_desc)
        }

        manager.createNotificationChannels(listOf(progressChannel, statusChannel))
    }

    fun buildProgressNotification(
        title: String,
        progressPercent: Int,
        speedBytesPerSec: Long,
        etaText: String,
        stageText: String,
        cancelIntent: PendingIntent?
    ): Notification {
        val speedMb = speedBytesPerSec / (1024.0 * 1024.0)
        val detail = if (speedBytesPerSec > 0L) {
            String.format(Locale.US, "%d%% • %.2f MB/s • ETA %s", progressPercent, speedMb, etaText)
        } else {
            stageText
        }

        return NotificationCompat.Builder(context, CHANNEL_UPLOAD_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(title.ifBlank { context.getString(R.string.app_name) })
            .setContentText(detail)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progressPercent.coerceIn(0, 100), speedBytesPerSec <= 0L && progressPercent == 0)
            .setContentIntent(openAppIntent())
            .apply {
                if (cancelIntent != null) {
                    addAction(
                        android.R.drawable.ic_media_pause,
                        context.getString(R.string.action_pause),
                        cancelIntent
                    )
                }
            }
            .build()
    }

    fun notifyCompleted(queueId: Long, title: String, videoId: String) {
        val notification = NotificationCompat.Builder(context, CHANNEL_UPLOAD_STATUS)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle(context.getString(R.string.notif_upload_complete))
            .setContentText("$title (ID: $videoId)")
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
            .build()
        manager.notify(STATUS_NOTIFICATION_BASE_ID + queueId.toInt(), notification)
    }

    fun notifyFailed(queueId: Long, title: String, reason: String) {
        val notification = NotificationCompat.Builder(context, CHANNEL_UPLOAD_STATUS)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(context.getString(R.string.notif_upload_failed, title))
            .setContentText(reason)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reason))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
            .build()
        manager.notify(STATUS_NOTIFICATION_BASE_ID + queueId.toInt(), notification)
    }

    fun notifyReauthRequired(channelTitle: String) {
        val notification = NotificationCompat.Builder(context, CHANNEL_UPLOAD_STATUS)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(context.getString(R.string.notif_reauth_title))
            .setContentText(context.getString(R.string.notif_reauth_body, channelTitle))
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
            .build()
        manager.notify(REAUTH_NOTIFICATION_ID, notification)
    }

    fun notifyUpdateAvailable(tagName: String) {
        val notification = NotificationCompat.Builder(context, CHANNEL_UPLOAD_STATUS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("App Update Available ($tagName)")
            .setContentText("Open Settings to safely verify signing key & install the GitHub release.")
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
            .build()
        manager.notify(UPDATE_NOTIFICATION_ID, notification)
    }

    private fun openAppIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val CHANNEL_UPLOAD_PROGRESS = "yt_upload_progress"
        const val CHANNEL_UPLOAD_STATUS = "yt_upload_status"
        const val FOREGROUND_NOTIFICATION_BASE_ID = 2000
        const val STATUS_NOTIFICATION_BASE_ID = 5000
        const val REAUTH_NOTIFICATION_ID = 9001
        const val UPDATE_NOTIFICATION_ID = 9002
    }
}
