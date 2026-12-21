package com.ytmultiuploader.app.data.local.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.ytmultiuploader.app.data.local.db.dao.ChannelDao
import com.ytmultiuploader.app.data.local.db.dao.DraftDao
import com.ytmultiuploader.app.data.local.db.dao.MetadataCacheDao
import com.ytmultiuploader.app.data.local.db.dao.QuotaUsageDao
import com.ytmultiuploader.app.data.local.db.dao.TemplateDao
import com.ytmultiuploader.app.data.local.db.dao.UploadHistoryDao
import com.ytmultiuploader.app.data.local.db.dao.UploadQueueDao
import com.ytmultiuploader.app.data.local.db.entity.CachedCategoryEntity
import com.ytmultiuploader.app.data.local.db.entity.CachedLanguageEntity
import com.ytmultiuploader.app.data.local.db.entity.CachedPlaylistEntity
import com.ytmultiuploader.app.data.local.db.entity.ChannelEntity
import com.ytmultiuploader.app.data.local.db.entity.DraftEntity
import com.ytmultiuploader.app.data.local.db.entity.QuotaUsageEntity
import com.ytmultiuploader.app.data.local.db.entity.TemplateEntity
import com.ytmultiuploader.app.data.local.db.entity.UploadHistoryEntity
import com.ytmultiuploader.app.data.local.db.entity.UploadQueueEntity

@Database(
    entities = [
        ChannelEntity::class,
        UploadQueueEntity::class,
        DraftEntity::class,
        TemplateEntity::class,
        CachedCategoryEntity::class,
        CachedLanguageEntity::class,
        CachedPlaylistEntity::class,
        UploadHistoryEntity::class,
        QuotaUsageEntity::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun channelDao(): ChannelDao
    abstract fun uploadQueueDao(): UploadQueueDao
    abstract fun draftDao(): DraftDao
    abstract fun templateDao(): TemplateDao
    abstract fun metadataCacheDao(): MetadataCacheDao
    abstract fun uploadHistoryDao(): UploadHistoryDao
    abstract fun quotaUsageDao(): QuotaUsageDao

    companion object {
        const val DATABASE_NAME = "yt_multiuploader.db"
    }
}
