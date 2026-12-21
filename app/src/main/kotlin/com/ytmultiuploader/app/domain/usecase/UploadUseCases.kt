package com.ytmultiuploader.app.domain.usecase

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import com.ytmultiuploader.app.domain.model.PreflightReport
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.roundToLong

@Singleton
class EstimateUploadTimeUseCase @Inject constructor() {
    /**
     * Estimates upload duration in seconds given remaining bytes and throughput in bytes/sec.
     */
    fun estimateSeconds(remainingBytes: Long, bytesPerSecond: Double): Long {
        if (remainingBytes <= 0L || bytesPerSecond <= 1.0) return 0L
        return (remainingBytes / bytesPerSecond).roundToLong().coerceAtLeast(1L)
    }

    fun formatDuration(seconds: Long): String {
        if (seconds <= 0L) return "--"
        val hrs = seconds / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60
        return when {
            hrs > 0 -> String.format(Locale.US, "%dh %02dm", hrs, mins)
            mins > 0 -> String.format(Locale.US, "%dm %02ds", mins, secs)
            else -> String.format(Locale.US, "%ds", secs)
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    companion object {
        const val ASSUMED_MOBILE_BYTES_PER_SEC = 1.5 * 1024 * 1024 // ~12 Mbps
        const val ASSUMED_WIFI_BYTES_PER_SEC = 5.0 * 1024 * 1024   // ~40 Mbps
    }
}

@Singleton
class PreflightCheckUseCase @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val estimator: EstimateUploadTimeUseCase
) {
    /**
     * Evaluates battery, free internal storage (for thumbnails/buffers/temp files, NEVER full video copy),
     * and Wi-Fi vs mobile data status before initiating or overriding an upload.
     */
    fun inspect(fileSizeBytes: Long, minBatteryPercent: Int = 15, minFreeStorageBytes: Long = 100L * 1024 * 1024): PreflightReport {
        val batteryStatus = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val statFs = runCatching { StatFs(context.filesDir.absolutePath) }
            .getOrElse { StatFs(Environment.getDataDirectory().absolutePath) }
        val freeBytes = statFs.availableBytes

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val activeNetwork = cm.activeNetwork
        val caps = activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val isOnline = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isUnmetered = caps != null && (
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            )

        // Streaming engine only needs buffer/thumbnail headroom, not full video duplication.
        val requiredHeadroom = max(minFreeStorageBytes, 32L * 1024 * 1024)

        return PreflightReport(
            batteryPercent = batteryPct,
            isCharging = isCharging,
            isBatteryOk = isCharging || batteryPct >= minBatteryPercent,
            freeStorageBytes = freeBytes,
            requiredTempBytes = requiredHeadroom,
            isStorageOk = freeBytes >= requiredHeadroom,
            isWifiOrUnmetered = isUnmetered,
            isOnline = isOnline,
            estimatedSecondsMobile = estimator.estimateSeconds(fileSizeBytes, EstimateUploadTimeUseCase.ASSUMED_MOBILE_BYTES_PER_SEC),
            estimatedSecondsWifi = estimator.estimateSeconds(fileSizeBytes, EstimateUploadTimeUseCase.ASSUMED_WIFI_BYTES_PER_SEC)
        )
    }
}
