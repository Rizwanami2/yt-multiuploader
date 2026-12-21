package com.ytmultiuploader.app.data.local.db.entity

import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.ytmultiuploader.app.domain.model.AuthMode
import com.ytmultiuploader.app.domain.model.ChannelAuthState

/**
 * Stores a connected YouTube channel (including Brand Accounts under the same Google account).
 * Access and refresh tokens MUST always be encrypted with [com.ytmultiuploader.app.data.security.TokenCipher]
 * before writing to this table.
 */
@Keep
@Entity(
    tableName = "channels",
    indices = [
        Index(value = ["title"]),
        Index(value = ["google_account_email"])
    ]
)
data class ChannelEntity(
    @PrimaryKey
    @ColumnInfo(name = "channel_id")
    val channelId: String,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "handle")
    val handle: String?,

    @ColumnInfo(name = "avatar_url")
    val avatarUrl: String?,

    @ColumnInfo(name = "google_account_email")
    val googleAccountEmail: String,

    @ColumnInfo(name = "is_brand_account")
    val isBrandAccount: Boolean,

    @ColumnInfo(name = "auth_mode")
    val authMode: AuthMode,

    @ColumnInfo(name = "auth_state")
    val authState: ChannelAuthState,

    @ColumnInfo(name = "encrypted_access_token")
    val encryptedAccessToken: String,

    @ColumnInfo(name = "encrypted_refresh_token")
    val encryptedRefreshToken: String,

    @ColumnInfo(name = "token_expiry_epoch_ms")
    val tokenExpiryEpochMs: Long,

    @ColumnInfo(name = "granted_scopes")
    val grantedScopes: String,

    @ColumnInfo(name = "subscriber_count")
    val subscriberCount: Long?,

    @ColumnInfo(name = "is_long_uploads_allowed")
    val isLongUploadsAllowed: Boolean?,

    @ColumnInfo(name = "added_at_epoch_ms")
    val addedAtEpochMs: Long,

    @ColumnInfo(name = "updated_at_epoch_ms")
    val updatedAtEpochMs: Long
)
