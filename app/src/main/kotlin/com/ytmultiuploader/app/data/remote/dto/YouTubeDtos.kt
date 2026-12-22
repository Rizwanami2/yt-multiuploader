package com.ytmultiuploader.app.data.remote.dto

import androidx.annotation.Keep
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ==================== Error Envelope ====================

@Keep
@Serializable
data class YouTubeErrorEnvelope(
    val error: YouTubeErrorBody? = null
)

@Keep
@Serializable
data class YouTubeErrorBody(
    val code: Int? = null,
    val message: String? = null,
    val status: String? = null,
    val errors: List<YouTubeErrorItem> = emptyList()
)

@Keep
@Serializable
data class YouTubeErrorItem(
    val message: String? = null,
    val domain: String? = null,
    val reason: String? = null
)

// ==================== Channels ====================

@Keep
@Serializable
data class ChannelListResponse(
    val items: List<ChannelResourceDto> = emptyList()
)

@Keep
@Serializable
data class ChannelResourceDto(
    val id: String,
    val snippet: ChannelSnippetDto? = null,
    val statistics: ChannelStatisticsDto? = null,
    val status: ChannelStatusDto? = null
)

@Keep
@Serializable
data class ChannelSnippetDto(
    val title: String = "",
    val customUrl: String? = null,
    val thumbnails: ThumbnailSetDto? = null
)

@Keep
@Serializable
data class ChannelStatisticsDto(
    val subscriberCount: String? = null
)

@Keep
@Serializable
data class ChannelStatusDto(
    val longUploadsStatus: String? = null,
    val isLinked: Boolean? = null
)

@Keep
@Serializable
data class ThumbnailSetDto(
    val default: ThumbnailDto? = null,
    val medium: ThumbnailDto? = null,
    val high: ThumbnailDto? = null,
    val standard: ThumbnailDto? = null,
    val maxres: ThumbnailDto? = null
) {
    fun bestUrl(): String? = maxres?.url ?: standard?.url ?: high?.url ?: medium?.url ?: default?.url
}

@Keep
@Serializable
data class ThumbnailDto(
    val url: String? = null,
    val width: Int? = null,
    val height: Int? = null
)

// ==================== Videos ====================

@Keep
@Serializable
data class VideoInsertRequestDto(
    val snippet: VideoSnippetWriteDto,
    val status: VideoStatusWriteDto
)

@Keep
@Serializable
data class VideoUpdateRequestDto(
    val id: String,
    val snippet: VideoSnippetWriteDto,
    val status: VideoStatusWriteDto
)

@Keep
@Serializable
data class VideoSnippetWriteDto(
    val title: String,
    val description: String,
    val tags: List<String> = emptyList(),
    val categoryId: String,
    val defaultLanguage: String? = null,
    val defaultAudioLanguage: String? = null
)

@Keep
@Serializable
data class VideoStatusWriteDto(
    val privacyStatus: String,
    val publishAt: String? = null,
    val selfDeclaredMadeForKids: Boolean,
    val license: String = "youtube",
    val embeddable: Boolean = true,
    val publicStatsViewable: Boolean = true,
    val containsSyntheticMedia: Boolean = false
)

@Keep
@Serializable
data class VideoListResponse(
    val items: List<VideoResourceDto> = emptyList()
)

@Keep
@Serializable
data class VideoResourceDto(
    val id: String,
    val snippet: VideoSnippetReadDto? = null,
    val status: VideoStatusReadDto? = null,
    val processingDetails: VideoProcessingDetailsDto? = null
)

@Keep
@Serializable
data class VideoSnippetReadDto(
    val channelId: String? = null,
    val title: String? = null,
    val description: String? = null,
    val tags: List<String> = emptyList(),
    val categoryId: String? = null,
    val defaultLanguage: String? = null,
    val thumbnails: ThumbnailSetDto? = null
)

@Keep
@Serializable
data class VideoStatusReadDto(
    val uploadStatus: String? = null,
    val failureReason: String? = null,
    val rejectionReason: String? = null,
    val privacyStatus: String? = null,
    val publishAt: String? = null,
    val selfDeclaredMadeForKids: Boolean? = null,
    val license: String? = null,
    val embeddable: Boolean? = null,
    val publicStatsViewable: Boolean? = null,
    val containsSyntheticMedia: Boolean? = null
)

@Keep
@Serializable
data class VideoProcessingDetailsDto(
    val processingStatus: String? = null,
    val processingFailureReason: String? = null,
    val processingProgress: VideoProcessingProgressDto? = null
)

@Keep
@Serializable
data class VideoProcessingProgressDto(
    val partsTotal: String? = null,
    val partsProcessed: String? = null,
    val timeLeftMs: String? = null
)

// ==================== Paid Product Placement ====================

@Keep
@Serializable
data class PaidProductPlacementUpdateDto(
    val id: String,
    val paidProductPlacementDetails: PaidProductPlacementDetailsDto
)

@Keep
@Serializable
data class PaidProductPlacementDetailsDto(
    val hasPaidProductPlacement: Boolean
)

// ==================== Categories, Languages, Playlists ====================

@Keep
@Serializable
data class VideoCategoryListResponse(
    val items: List<VideoCategoryDto> = emptyList()
)

@Keep
@Serializable
data class VideoCategoryDto(
    val id: String,
    val snippet: VideoCategorySnippetDto? = null
)

@Keep
@Serializable
data class VideoCategorySnippetDto(
    val title: String = "",
    val assignable: Boolean = true
)

@Keep
@Serializable
data class I18nLanguageListResponse(
    val items: List<I18nLanguageDto> = emptyList()
)

@Keep
@Serializable
data class I18nLanguageDto(
    val id: String,
    val snippet: I18nLanguageSnippetDto? = null
)

@Keep
@Serializable
data class I18nLanguageSnippetDto(
    val hl: String = "",
    val name: String = ""
)

@Keep
@Serializable
data class PlaylistListResponse(
    val nextPageToken: String? = null,
    val items: List<PlaylistDto> = emptyList()
)

@Keep
@Serializable
data class PlaylistDto(
    val id: String,
    val snippet: PlaylistSnippetDto? = null,
    val contentDetails: PlaylistContentDetailsDto? = null
)

@Keep
@Serializable
data class PlaylistSnippetDto(
    val title: String = ""
)

@Keep
@Serializable
data class PlaylistContentDetailsDto(
    val itemCount: Int = 0
)

@Keep
@Serializable
data class PlaylistItemInsertRequestDto(
    val snippet: PlaylistItemSnippetWriteDto
)

@Keep
@Serializable
data class PlaylistItemSnippetWriteDto(
    val playlistId: String,
    val resourceId: PlaylistResourceIdDto
)

@Keep
@Serializable
data class PlaylistResourceIdDto(
    val kind: String = "youtube#video",
    val videoId: String
)

// ==================== Captions ====================

@Keep
@Serializable
data class CaptionInsertMetadataDto(
    val snippet: CaptionSnippetWriteDto
)

@Keep
@Serializable
data class CaptionSnippetWriteDto(
    val videoId: String,
    val language: String,
    val name: String,
    val isDraft: Boolean = false
)

// ==================== Optional Offline Proxy Token DTOs ====================

@Keep
@Serializable
data class TokenExchangeRequestDto(
    @SerialName("server_auth_code") val serverAuthCode: String
)

@Keep
@Serializable
data class TokenRefreshRequestDto(
    @SerialName("refresh_token") val refreshToken: String
)

@Keep
@Serializable
data class TokenProxyResponseDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_in") val expiresInSeconds: Long = 3500L,
    @SerialName("scope") val scope: String? = null
)

@Keep
@Serializable
data class GoogleOAuthTokenResponseDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_in") val expiresInSeconds: Long = 3599L,
    @SerialName("scope") val scope: String? = null,
    @SerialName("token_type") val tokenType: String? = null,
    @SerialName("id_token") val idToken: String? = null
)
