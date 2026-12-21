package com.ytmultiuploader.app.data.local.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.ytmultiuploader.app.data.local.db.entity.ChannelEntity
import com.ytmultiuploader.app.domain.model.ChannelAuthState
import kotlinx.coroutines.flow.Flow

@Dao
interface ChannelDao {
    @Query("SELECT * FROM channels ORDER BY title COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<ChannelEntity>>

    @Query(
        """
        SELECT * FROM channels
        WHERE (:query = '' OR title LIKE '%' || :query || '%' OR handle LIKE '%' || :query || '%' OR google_account_email LIKE '%' || :query || '%')
        ORDER BY title COLLATE NOCASE ASC
        """
    )
    fun search(query: String): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM channels WHERE channel_id = :channelId LIMIT 1")
    suspend fun getById(channelId: String): ChannelEntity?

    @Query("SELECT * FROM channels ORDER BY title COLLATE NOCASE ASC")
    suspend fun getAll(): List<ChannelEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(channel: ChannelEntity)

    @Query(
        """
        UPDATE channels
        SET encrypted_access_token = :encryptedAccessToken,
            encrypted_refresh_token = CASE
                WHEN :encryptedRefreshToken IS NOT NULL THEN :encryptedRefreshToken
                ELSE encrypted_refresh_token
            END,
            token_expiry_epoch_ms = :expiryEpochMs,
            auth_state = :authState,
            updated_at_epoch_ms = :updatedAt
        WHERE channel_id = :channelId
        """
    )
    suspend fun updateTokens(
        channelId: String,
        encryptedAccessToken: String,
        encryptedRefreshToken: String?,
        expiryEpochMs: Long,
        authState: ChannelAuthState = ChannelAuthState.ACTIVE,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE channels
        SET auth_state = :authState,
            updated_at_epoch_ms = :updatedAt
        WHERE channel_id = :channelId
        """
    )
    suspend fun updateAuthState(
        channelId: String,
        authState: ChannelAuthState,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM channels WHERE channel_id = :channelId")
    suspend fun deleteById(channelId: String)
}
