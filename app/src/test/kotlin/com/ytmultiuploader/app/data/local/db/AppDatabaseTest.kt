package com.ytmultiuploader.app.data.local.db

import androidx.room.Room
import com.google.common.truth.Truth.assertThat
import com.ytmultiuploader.app.data.local.db.entity.CachedCategoryEntity
import com.ytmultiuploader.app.data.local.db.entity.ChannelEntity
import com.ytmultiuploader.app.data.local.db.entity.DraftEntity
import com.ytmultiuploader.app.data.local.db.entity.TemplateEntity
import com.ytmultiuploader.app.data.local.db.entity.UploadQueueEntity
import com.ytmultiuploader.app.domain.model.AuthMode
import com.ytmultiuploader.app.domain.model.ChannelAuthState
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import com.ytmultiuploader.app.domain.model.UploadStatus
import com.ytmultiuploader.app.domain.model.VideoLicense
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppDatabaseTest {
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun channelsQueueDraftsTemplatesCategoriesQuota_roundTrip() = runTest {
        val ch = ChannelEntity(
            channelId = "UC_TEST_1",
            title = "Main Creator Channel",
            handle = "@maincreator",
            avatarUrl = null,
            googleAccountEmail = "creator@example.com",
            isBrandAccount = true,
            authMode = AuthMode.GIS_DIRECT,
            authState = ChannelAuthState.ACTIVE,
            encryptedAccessToken = "v1:iv123:cipherAccess",
            encryptedRefreshToken = "v1:iv456:cipherRefresh",
            tokenExpiryEpochMs = 999999999999L,
            grantedScopes = "youtube.upload youtube.force-ssl",
            subscriberCount = 1234L,
            isLongUploadsAllowed = true,
            addedAtEpochMs = 1L,
            updatedAtEpochMs = 1L
        )
        db.channelDao().upsert(ch)
        assertThat(db.channelDao().search("main").first()).hasSize(1)

        val queueId = db.uploadQueueDao().insert(
            UploadQueueEntity(
                channelId = ch.channelId,
                videoUri = "content://media/video/1",
                fileName = "ep1.mp4",
                mimeType = "video/mp4",
                totalBytes = 100_000_000L,
                durationMs = 60_000L,
                videoWidth = 1920,
                videoHeight = 1080,
                partialHash = "abc123hash",
                title = "Episode 1",
                description = "Desc",
                tags = listOf("kotlin", "yt"),
                categoryId = "28",
                defaultLanguage = "en",
                privacyStatus = PrivacyStatus.PRIVATE,
                publishAtIsoUtc = null,
                madeForKids = false,
                notifySubscribers = true,
                containsSyntheticMedia = false,
                hasPaidPromotion = false,
                license = VideoLicense.YOUTUBE,
                embeddable = true,
                publicStatsViewable = true,
                playlistId = null,
                thumbnailUri = null,
                captionUri = null,
                captionLanguage = null
            )
        )
        db.uploadQueueDao().updateSession(queueId, "https://www.googleapis.com/resumable/s1", 8_388_608L)
        db.uploadQueueDao().updateProgress(queueId, 16_777_216L, 4_000_000L, 0, UploadStatus.UPLOADING)

        val loaded = db.uploadQueueDao().getById(queueId)!!
        assertThat(loaded.sessionUri).isEqualTo("https://www.googleapis.com/resumable/s1")
        assertThat(loaded.uploadedBytes).isEqualTo(16_777_216L)
        assertThat(db.uploadQueueDao().findByPartialHash("abc123hash")).isNotNull()

        db.draftDao().upsert(
            DraftEntity(
                channelId = ch.channelId,
                videoUri = null,
                thumbnailUri = null,
                captionUri = null,
                captionLanguage = "en",
                title = "Draft 1",
                description = "WIP",
                tags = listOf("draft"),
                categoryId = "22",
                defaultLanguage = "en",
                playlistId = null,
                privacyStatus = PrivacyStatus.PRIVATE,
                publishAtIsoUtc = null,
                madeForKids = false,
                notifySubscribers = true,
                containsSyntheticMedia = false,
                hasPaidPromotion = false,
                license = VideoLicense.YOUTUBE,
                embeddable = true,
                publicStatsViewable = true
            )
        )
        assertThat(db.draftDao().observeAll().first()).hasSize(1)

        db.templateDao().upsert(
            TemplateEntity(
                channelId = ch.channelId,
                templateName = "Tutorial Default",
                defaultDescription = "Subscribe!",
                defaultTags = listOf("tutorial"),
                defaultCategoryId = "27",
                defaultLanguage = "en",
                defaultPlaylistId = null,
                defaultPrivacy = PrivacyStatus.UNLISTED,
                madeForKids = false,
                notifySubscribers = true,
                containsSyntheticMedia = false,
                hasPaidPromotion = false,
                license = VideoLicense.YOUTUBE,
                embeddable = true,
                publicStatsViewable = true,
                isDefaultForChannel = true
            )
        )
        assertThat(db.templateDao().getDefaultForChannel(ch.channelId)?.templateName)
            .isEqualTo("Tutorial Default")

        db.metadataCacheDao().upsertCategories(
            listOf(CachedCategoryEntity("US", "28", "Science & Technology", true, 100L))
        )
        assertThat(db.metadataCacheDao().getCategories("US")).hasSize(1)

        db.quotaUsageDao().recordUsage("2026-12-21", 1600, 1)
        db.quotaUsageDao().recordUsage("2026-12-21", 50, 0)
        val day = db.quotaUsageDao().getDay("2026-12-21")!!
        assertThat(day.unitsUsed).isEqualTo(1650)
        assertThat(day.videosInsertedCount).isEqualTo(1)
    }
}
