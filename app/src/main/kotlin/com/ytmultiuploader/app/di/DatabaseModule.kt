package com.ytmultiuploader.app.di

import android.content.Context
import androidx.room.Room
import com.ytmultiuploader.app.data.local.db.AppDatabase
import com.ytmultiuploader.app.data.local.db.dao.ChannelDao
import com.ytmultiuploader.app.data.local.db.dao.DraftDao
import com.ytmultiuploader.app.data.local.db.dao.MetadataCacheDao
import com.ytmultiuploader.app.data.local.db.dao.QuotaUsageDao
import com.ytmultiuploader.app.data.local.db.dao.TemplateDao
import com.ytmultiuploader.app.data.local.db.dao.UploadHistoryDao
import com.ytmultiuploader.app.data.local.db.dao.UploadQueueDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            AppDatabase.DATABASE_NAME
        )
            // Safe updates: NEVER use fallbackToDestructiveMigration — always preserve
            // channels, encrypted OAuth tokens, upload queue, drafts, and history across updates.
            // Add explicit Migration(oldVersion, newVersion) objects whenever schema version increments.
            .build()

    @Provides fun provideChannelDao(db: AppDatabase): ChannelDao = db.channelDao()
    @Provides fun provideUploadQueueDao(db: AppDatabase): UploadQueueDao = db.uploadQueueDao()
    @Provides fun provideDraftDao(db: AppDatabase): DraftDao = db.draftDao()
    @Provides fun provideTemplateDao(db: AppDatabase): TemplateDao = db.templateDao()
    @Provides fun provideMetadataCacheDao(db: AppDatabase): MetadataCacheDao = db.metadataCacheDao()
    @Provides fun provideUploadHistoryDao(db: AppDatabase): UploadHistoryDao = db.uploadHistoryDao()
    @Provides fun provideQuotaUsageDao(db: AppDatabase): QuotaUsageDao = db.quotaUsageDao()
}
