package com.ytmultiuploader.app.data.repository

import com.ytmultiuploader.app.data.local.db.dao.DraftDao
import com.ytmultiuploader.app.data.local.db.dao.MetadataCacheDao
import com.ytmultiuploader.app.data.local.db.dao.TemplateDao
import com.ytmultiuploader.app.data.local.db.entity.CachedCategoryEntity
import com.ytmultiuploader.app.data.local.db.entity.CachedLanguageEntity
import com.ytmultiuploader.app.data.local.db.entity.CachedPlaylistEntity
import com.ytmultiuploader.app.data.local.db.entity.DraftEntity
import com.ytmultiuploader.app.data.local.db.entity.TemplateEntity
import com.ytmultiuploader.app.data.remote.api.YouTubeApiService
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MetadataRepository @Inject constructor(
    private val cacheDao: MetadataCacheDao,
    private val draftDao: DraftDao,
    private val templateDao: TemplateDao,
    private val youTubeApi: YouTubeApiService,
    private val channelRepository: ChannelRepository,
    private val quotaRepository: QuotaRepository
) {
    fun observeCategories(regionCode: String): Flow<List<CachedCategoryEntity>> =
        cacheDao.observeCategories(regionCode.uppercase())

    fun observeLanguages(): Flow<List<CachedLanguageEntity>> =
        cacheDao.observeLanguages()

    fun observePlaylists(channelId: String): Flow<List<CachedPlaylistEntity>> =
        cacheDao.observePlaylists(channelId)

    fun observeDrafts(): Flow<List<DraftEntity>> = draftDao.observeAll()
    fun observeTemplates(channelId: String): Flow<List<TemplateEntity>> =
        templateDao.observeForChannel(channelId)

    suspend fun getDraft(id: Long): DraftEntity? = draftDao.getById(id)
    suspend fun saveDraft(draft: DraftEntity): Long = draftDao.upsert(draft)
    suspend fun deleteDraft(id: Long) = draftDao.deleteById(id)

    suspend fun getDefaultTemplate(channelId: String): TemplateEntity? =
        templateDao.getDefaultForChannel(channelId)

    suspend fun saveTemplate(template: TemplateEntity): Long {
        if (template.isDefaultForChannel) {
            templateDao.clearDefaultForChannel(template.channelId)
        }
        return templateDao.upsert(template)
    }

    suspend fun deleteTemplate(id: Long) = templateDao.deleteById(id)

    suspend fun ensureCategoriesLoaded(channelId: String, regionCode: String, forceRefresh: Boolean = false) {
        val region = regionCode.uppercase()
        val cached = cacheDao.getCategories(region)
        val isFresh = cached.isNotEmpty() &&
            (System.currentTimeMillis() - cached.first().cachedAtEpochMs) < CACHE_TTL_MS
        if (isFresh && !forceRefresh) return

        val token = channelRepository.getValidAccessToken(channelId) ?: return
        val response = runCatching {
            youTubeApi.getVideoCategories(authHeader = "Bearer $token", regionCode = region)
        }.getOrNull() ?: return
        quotaRepository.recordApiUnits(QuotaRepository.COST_CATEGORIES_LIST)
        if (response.isSuccessful) {
            val now = System.currentTimeMillis()
            val entities = response.body()?.items.orEmpty().mapNotNull { dto ->
                val snippet = dto.snippet ?: return@mapNotNull null
                CachedCategoryEntity(
                    regionCode = region,
                    categoryId = dto.id,
                    title = snippet.title,
                    assignable = snippet.assignable,
                    cachedAtEpochMs = now
                )
            }
            if (entities.isNotEmpty()) cacheDao.upsertCategories(entities)
        }
    }

    suspend fun ensureLanguagesLoaded(channelId: String, forceRefresh: Boolean = false) {
        val cached = cacheDao.getLanguages()
        val isFresh = cached.isNotEmpty() &&
            (System.currentTimeMillis() - cached.first().cachedAtEpochMs) < CACHE_TTL_MS
        if (isFresh && !forceRefresh) return

        val token = channelRepository.getValidAccessToken(channelId) ?: return
        val response = runCatching {
            youTubeApi.getI18nLanguages(authHeader = "Bearer $token")
        }.getOrNull() ?: return
        quotaRepository.recordApiUnits(QuotaRepository.COST_LANGUAGES_LIST)
        if (response.isSuccessful) {
            val now = System.currentTimeMillis()
            val entities = response.body()?.items.orEmpty().map { dto ->
                CachedLanguageEntity(
                    code = dto.id,
                    name = dto.snippet?.name?.ifBlank { dto.id } ?: dto.id,
                    cachedAtEpochMs = now
                )
            }
            if (entities.isNotEmpty()) cacheDao.upsertLanguages(entities)
        }
    }

    suspend fun refreshPlaylists(channelId: String): Result<Int> = runCatching {
        val token = channelRepository.getValidAccessToken(channelId)
            ?: error("Channel requires re-authentication.")
        val all = mutableListOf<CachedPlaylistEntity>()
        var pageToken: String? = null
        val now = System.currentTimeMillis()
        do {
            val resp = youTubeApi.getMyPlaylists(
                authHeader = "Bearer $token",
                pageToken = pageToken
            )
            quotaRepository.recordApiUnits(QuotaRepository.COST_PLAYLISTS_LIST)
            if (!resp.isSuccessful) {
                error("Could not load playlists (${resp.code()}).")
            }
            val body = resp.body() ?: break
            body.items.forEach { dto ->
                all += CachedPlaylistEntity(
                    playlistId = dto.id,
                    channelId = channelId,
                    title = dto.snippet?.title?.ifBlank { dto.id } ?: dto.id,
                    itemCount = dto.contentDetails?.itemCount ?: 0,
                    cachedAtEpochMs = now
                )
            }
            pageToken = body.nextPageToken
        } while (!pageToken.isNullOrBlank())

        cacheDao.clearPlaylistsForChannel(channelId)
        if (all.isNotEmpty()) cacheDao.upsertPlaylists(all)
        all.size
    }

    companion object {
        private const val CACHE_TTL_MS = 7L * 24L * 60L * 60L * 1000L // 7 days

        val FALLBACK_CATEGORIES = listOf(
            "22" to "People & Blogs",
            "27" to "Education",
            "28" to "Science & Technology",
            "24" to "Entertainment",
            "20" to "Gaming",
            "10" to "Music",
            "26" to "Howto & Style",
            "25" to "News & Politics",
            "19" to "Travel & Events",
            "1" to "Film & Animation",
            "17" to "Sports",
            "23" to "Comedy"
        )
    }
}
