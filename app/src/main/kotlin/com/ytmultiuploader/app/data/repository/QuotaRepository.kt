package com.ytmultiuploader.app.data.repository

import com.ytmultiuploader.app.data.local.db.dao.QuotaUsageDao
import com.ytmultiuploader.app.data.local.prefs.AppPreferences
import com.ytmultiuploader.app.domain.model.QuotaSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tracks estimated daily YouTube Data API v3 quota usage.
 * YouTube API daily quota resets at midnight Pacific Time (America/Los_Angeles).
 */
@Singleton
class QuotaRepository @Inject constructor(
    private val quotaUsageDao: QuotaUsageDao,
    private val preferences: AppPreferences
) {
    fun currentDayKey(): String = LocalDate.now(YOUTUBE_QUOTA_ZONE).toString()

    fun observeTodayQuota(): Flow<QuotaSnapshot> = combine(
        quotaUsageDao.observeDay(currentDayKey()),
        preferences.settingsFlow
    ) { day, settings ->
        QuotaSnapshot(
            dateKeyUtc = currentDayKey(),
            unitsUsed = day?.unitsUsed ?: 0,
            dailyLimit = settings.dailyQuotaLimit,
            videosInsertedToday = day?.videosInsertedCount ?: 0
        )
    }

    suspend fun getTodayQuota(): QuotaSnapshot {
        val key = currentDayKey()
        val day = quotaUsageDao.getDay(key)
        val settings = preferences.current()
        return QuotaSnapshot(
            dateKeyUtc = key,
            unitsUsed = day?.unitsUsed ?: 0,
            dailyLimit = settings.dailyQuotaLimit,
            videosInsertedToday = day?.videosInsertedCount ?: 0
        )
    }

    suspend fun recordApiUnits(units: Int, videoInsertCount: Int = 0) {
        quotaUsageDao.recordUsage(
            dateKeyUtc = currentDayKey(),
            unitsDelta = units,
            videoInsertDelta = videoInsertCount
        )
    }

    companion object {
        val YOUTUBE_QUOTA_ZONE: ZoneId = ZoneId.of("America/Los_Angeles")
        const val COST_VIDEOS_INSERT = 1_600
        const val COST_THUMBNAILS_SET = 50
        const val COST_VIDEOS_UPDATE = 50
        const val COST_PLAYLIST_ITEM_INSERT = 50
        const val COST_CAPTIONS_INSERT = 400
        const val COST_CHANNELS_LIST = 1
        const val COST_CATEGORIES_LIST = 1
        const val COST_LANGUAGES_LIST = 1
        const val COST_PLAYLISTS_LIST = 1
        const val COST_VIDEOS_LIST = 1
    }
}
