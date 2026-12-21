package com.ytmultiuploader.app.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ytmultiuploader.app.data.local.db.entity.CachedCategoryEntity
import com.ytmultiuploader.app.data.local.db.entity.CachedLanguageEntity
import com.ytmultiuploader.app.data.local.db.entity.CachedPlaylistEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MetadataCacheDao {
    @Query("SELECT * FROM cached_categories WHERE region_code = :regionCode AND assignable = 1 ORDER BY title COLLATE NOCASE ASC")
    fun observeCategories(regionCode: String): Flow<List<CachedCategoryEntity>>

    @Query("SELECT * FROM cached_categories WHERE region_code = :regionCode AND assignable = 1 ORDER BY title COLLATE NOCASE ASC")
    suspend fun getCategories(regionCode: String): List<CachedCategoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCategories(items: List<CachedCategoryEntity>)

    @Query("SELECT * FROM cached_languages ORDER BY name COLLATE NOCASE ASC")
    fun observeLanguages(): Flow<List<CachedLanguageEntity>>

    @Query("SELECT * FROM cached_languages ORDER BY name COLLATE NOCASE ASC")
    suspend fun getLanguages(): List<CachedLanguageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLanguages(items: List<CachedLanguageEntity>)

    @Query("SELECT * FROM cached_playlists WHERE channel_id = :channelId ORDER BY title COLLATE NOCASE ASC")
    fun observePlaylists(channelId: String): Flow<List<CachedPlaylistEntity>>

    @Query("DELETE FROM cached_playlists WHERE channel_id = :channelId")
    suspend fun clearPlaylistsForChannel(channelId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylists(items: List<CachedPlaylistEntity>)
}
