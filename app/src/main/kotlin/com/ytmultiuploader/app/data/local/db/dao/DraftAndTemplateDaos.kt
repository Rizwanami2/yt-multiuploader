package com.ytmultiuploader.app.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ytmultiuploader.app.data.local.db.entity.DraftEntity
import com.ytmultiuploader.app.data.local.db.entity.TemplateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DraftDao {
    @Query("SELECT * FROM drafts ORDER BY updated_at_epoch_ms DESC")
    fun observeAll(): Flow<List<DraftEntity>>

    @Query("SELECT * FROM drafts WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): DraftEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(draft: DraftEntity): Long

    @Query("DELETE FROM drafts WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface TemplateDao {
    @Query("SELECT * FROM upload_templates WHERE channel_id = :channelId ORDER BY is_default_for_channel DESC, template_name COLLATE NOCASE ASC")
    fun observeForChannel(channelId: String): Flow<List<TemplateEntity>>

    @Query("SELECT * FROM upload_templates ORDER BY template_name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<TemplateEntity>>

    @Query("SELECT * FROM upload_templates WHERE channel_id = :channelId AND is_default_for_channel = 1 LIMIT 1")
    suspend fun getDefaultForChannel(channelId: String): TemplateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(template: TemplateEntity): Long

    @Query("UPDATE upload_templates SET is_default_for_channel = 0 WHERE channel_id = :channelId")
    suspend fun clearDefaultForChannel(channelId: String)

    @Query("DELETE FROM upload_templates WHERE id = :id")
    suspend fun deleteById(id: Long)
}
