package com.ytmultiuploader.app.data.update

import androidx.annotation.Keep
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Keep
@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    @SerialName("name") val name: String = "",
    @SerialName("body") val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    @SerialName("draft") val draft: Boolean = false,
    @SerialName("prerelease") val prerelease: Boolean = false,
    @SerialName("published_at") val publishedAt: String? = null,
    @SerialName("assets") val assets: List<GitHubAssetDto> = emptyList()
)

@Keep
@Serializable
data class GitHubAssetDto(
    @SerialName("id") val id: Long = 0L,
    @SerialName("name") val name: String = "",
    @SerialName("size") val size: Long = 0L,
    @SerialName("content_type") val contentType: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    @SerialName("url") val apiUrl: String = "",
    @SerialName("digest") val digest: String? = null
)

data class AvailableAppUpdate(
    val versionName: String,
    val tagName: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val releaseHtmlUrl: String,
    val apkAsset: GitHubAssetDto,
    val checksumAsset: GitHubAssetDto?,
    val publishedAt: String?
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data object UpToDate : AppUpdateState
    data class UpdateAvailable(val update: AvailableAppUpdate) : AppUpdateState
    data class Downloading(val update: AvailableAppUpdate, val progressPercent: Int, val downloadedBytes: Long, val totalBytes: Long) : AppUpdateState
    data class Verifying(val update: AvailableAppUpdate) : AppUpdateState
    data class ReadyToInstall(val update: AvailableAppUpdate, val apkFilePath: String, val sha256: String, val certSha256: String) : AppUpdateState
    data class Error(val message: String, val isAuthRequired: Boolean = false) : AppUpdateState
}
