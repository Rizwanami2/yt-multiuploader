package com.ytmultiuploader.app.data.local.db.entity

import androidx.annotation.Keep
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Keep
@Entity(
    tableName = "cached_categories",
    primaryKeys = ["region_code", "category_id"]
)
data class CachedCategoryEntity(
    @ColumnInfo(name = "region_code")
    val regionCode: String,

    @ColumnInfo(name = "category_id")
    val categoryId: String,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "assignable")
    val assignable: Boolean,

    @ColumnInfo(name = "cached_at_epoch_ms")
    val cachedAtEpochMs: Long
)

@Keep
@Entity(tableName = "cached_languages")
data class CachedLanguageEntity(
    @PrimaryKey
    @ColumnInfo(name = "code")
    val code: String,

    @ColumnInfo(name = "name")
    val name: String,

    @ColumnInfo(name = "cached_at_epoch_ms")
    val cachedAtEpochMs: Long
)

@Keep
@Entity(
    tableName = "cached_playlists",
    indices = [Index(value = ["channel_id"])]
)
data class CachedPlaylistEntity(
    @PrimaryKey
    @ColumnInfo(name = "playlist_id")
    val playlistId: String,

    @ColumnInfo(name = "channel_id")
    val channelId: String,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "item_count")
    val itemCount: Int,

    @ColumnInfo(name = "cached_at_epoch_ms")
    val cachedAtEpochMs: Long
)
