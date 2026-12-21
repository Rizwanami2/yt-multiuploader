package com.ytmultiuploader.app.data.remote.api

import com.ytmultiuploader.app.data.remote.dto.ChannelListResponse
import com.ytmultiuploader.app.data.remote.dto.I18nLanguageListResponse
import com.ytmultiuploader.app.data.remote.dto.PaidProductPlacementUpdateDto
import com.ytmultiuploader.app.data.remote.dto.PlaylistItemInsertRequestDto
import com.ytmultiuploader.app.data.remote.dto.PlaylistListResponse
import com.ytmultiuploader.app.data.remote.dto.VideoCategoryListResponse
import com.ytmultiuploader.app.data.remote.dto.VideoListResponse
import com.ytmultiuploader.app.data.remote.dto.VideoResourceDto
import com.ytmultiuploader.app.data.remote.dto.VideoUpdateRequestDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Query

interface YouTubeApiService {
    @GET("youtube/v3/channels")
    suspend fun getMyChannels(
        @Header("Authorization") authHeader: String,
        @Query("part") part: String = "snippet,statistics,status",
        @Query("mine") mine: Boolean = true
    ): Response<ChannelListResponse>

    @GET("youtube/v3/videoCategories")
    suspend fun getVideoCategories(
        @Header("Authorization") authHeader: String,
        @Query("part") part: String = "snippet",
        @Query("regionCode") regionCode: String = "US"
    ): Response<VideoCategoryListResponse>

    @GET("youtube/v3/i18nLanguages")
    suspend fun getI18nLanguages(
        @Header("Authorization") authHeader: String,
        @Query("part") part: String = "snippet"
    ): Response<I18nLanguageListResponse>

    @GET("youtube/v3/playlists")
    suspend fun getMyPlaylists(
        @Header("Authorization") authHeader: String,
        @Query("part") part: String = "snippet,contentDetails",
        @Query("mine") mine: Boolean = true,
        @Query("maxResults") maxResults: Int = 50,
        @Query("pageToken") pageToken: String? = null
    ): Response<PlaylistListResponse>

    @POST("youtube/v3/playlistItems")
    suspend fun addVideoToPlaylist(
        @Header("Authorization") authHeader: String,
        @Query("part") part: String = "snippet",
        @Body body: PlaylistItemInsertRequestDto
    ): Response<Unit>

    @GET("youtube/v3/videos")
    suspend fun getVideoDetails(
        @Header("Authorization") authHeader: String,
        @Query("part") part: String = "snippet,status,processingDetails",
        @Query("id") videoId: String
    ): Response<VideoListResponse>

    @PUT("youtube/v3/videos")
    suspend fun updateVideo(
        @Header("Authorization") authHeader: String,
        @Query("part") part: String = "snippet,status",
        @Body body: VideoUpdateRequestDto
    ): Response<VideoResourceDto>

    @PUT("youtube/v3/videos")
    suspend fun updatePaidProductPlacement(
        @Header("Authorization") authHeader: String,
        @Query("part") part: String = "paidProductPlacementDetails",
        @Body body: PaidProductPlacementUpdateDto
    ): Response<VideoResourceDto>
}
