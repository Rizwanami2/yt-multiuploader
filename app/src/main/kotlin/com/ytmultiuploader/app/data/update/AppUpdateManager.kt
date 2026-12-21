package com.ytmultiuploader.app.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.ytmultiuploader.app.BuildConfig
import com.ytmultiuploader.app.data.local.prefs.AppPreferences
import com.ytmultiuploader.app.data.security.TokenCipher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/**
 * Checks GitHub Releases (`repos/<owner>/<repo>/releases/latest`), downloads the release APK,
 * verifies SHA-256 integrity + exact signing certificate match via [ApkSafetyVerifier],
 * and launches Android's PackageInstaller via FileProvider for guaranteed safe in-place updates.
 */
@Singleton
class AppUpdateManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:Named("upload") private val okHttpClient: OkHttpClient,
    private val json: Json,
    private val preferences: AppPreferences,
    private val tokenCipher: TokenCipher,
    val verifier: ApkSafetyVerifier
) {
    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    val repoPath: String = "${BuildConfig.GITHUB_REPO_OWNER}/${BuildConfig.GITHUB_REPO_NAME}"

    fun cleanupOldDownloads() {
        runCatching {
            val dir = File(context.cacheDir, UPDATES_DIR)
            if (dir.exists()) dir.listFiles()?.forEach { it.delete() }
        }
    }

    suspend fun saveGithubPat(rawPat: String) {
        val trimmed = rawPat.trim()
        val encrypted = if (trimmed.isEmpty()) "" else tokenCipher.encrypt(trimmed)
        preferences.setEncryptedGithubPat(encrypted)
    }

    private suspend fun getDecryptedPat(): String? {
        val enc = preferences.current().encryptedGithubPat
        if (enc.isBlank()) return null
        return runCatching { tokenCipher.decrypt(enc) }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    suspend fun checkIfDue(): AvailableAppUpdate? {
        val settings = preferences.current()
        if (!settings.autoUpdateCheckEnabled) return null
        val elapsed = System.currentTimeMillis() - settings.lastUpdateCheckEpochMs
        if (elapsed < AUTO_CHECK_INTERVAL_MS) return null
        return checkForUpdate(silent = true)
    }

    suspend fun checkForUpdate(silent: Boolean = false): AvailableAppUpdate? =
        withContext(Dispatchers.IO) {
            if (!silent) _state.value = AppUpdateState.Checking
            try {
                val pat = getDecryptedPat()
                val url = "https://api.github.com/repos/$repoPath/releases/latest"
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("Accept", "application/vnd.github+json")
                    .header("X-GitHub-Api-Version", "2022-11-28")
                if (pat != null) {
                    reqBuilder.header("Authorization", "Bearer $pat")
                }

                okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    preferences.setLastUpdateCheckEpochMs(System.currentTimeMillis())

                    if (resp.code == 404 || resp.code == 401) {
                        if (!silent) {
                            _state.value = AppUpdateState.Error(
                                message = if (resp.code == 404) {
                                    "No published release found (or repo is private). If private, add a read-only GitHub token in Settings or make repo public."
                                } else {
                                    "GitHub token unauthorized. Check your read-only token in Settings."
                                },
                                isAuthRequired = true
                            )
                        }
                        return@withContext null
                    }
                    if (!resp.isSuccessful) {
                        if (!silent) {
                            _state.value = AppUpdateState.Error("GitHub update check failed (HTTP ${resp.code}).")
                        }
                        return@withContext null
                    }

                    val body = resp.body?.string().orEmpty()
                    val release = json.decodeFromString<GitHubReleaseDto>(body)
                    if (release.draft || release.prerelease) {
                        if (!silent) _state.value = AppUpdateState.UpToDate
                        return@withContext null
                    }

                    val apkAsset = release.assets.firstOrNull {
                        it.name.endsWith(".apk", ignoreCase = true)
                    }
                    if (apkAsset == null) {
                        if (!silent) _state.value = AppUpdateState.UpToDate
                        return@withContext null
                    }

                    val checksumAsset = release.assets.firstOrNull {
                        it.name.contains("sha256", ignoreCase = true)
                    }

                    val newer = ApkSafetyVerifier.compareSemver(BuildConfig.VERSION_NAME, release.tagName) > 0
                    if (!newer) {
                        if (!silent) _state.value = AppUpdateState.UpToDate
                        return@withContext null
                    }

                    val update = AvailableAppUpdate(
                        versionName = release.tagName.removePrefix("v").removePrefix("V"),
                        tagName = release.tagName,
                        releaseTitle = release.name.ifBlank { release.tagName },
                        releaseNotes = release.body,
                        releaseHtmlUrl = release.htmlUrl,
                        apkAsset = apkAsset,
                        checksumAsset = checksumAsset,
                        publishedAt = release.publishedAt
                    )
                    _state.value = AppUpdateState.UpdateAvailable(update)
                    update
                }
            } catch (e: Exception) {
                if (!silent) {
                    _state.value = AppUpdateState.Error(e.message ?: "Could not check GitHub for updates.")
                }
                null
            }
        }

    suspend fun downloadAndVerifyUpdate(update: AvailableAppUpdate): Boolean =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, UPDATES_DIR).apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val destFile = File(dir, update.apkAsset.name.replace(Regex("[^a-zA-Z0-9._-]"), "_"))

            try {
                val pat = getDecryptedPat()
                _state.value = AppUpdateState.Downloading(update, 0, 0L, update.apkAsset.size)

                // 1. Resolve expected SHA-256 from GitHub asset digest or published checksums.sha256 file.
                val expectedSha256 = resolveExpectedSha256(update, pat)

                // 2. Download APK (use asset API URL with Accept: application/octet-stream when using PAT on private repo).
                val downloadUrl = if (pat != null && update.apkAsset.apiUrl.isNotBlank()) {
                    update.apkAsset.apiUrl
                } else {
                    update.apkAsset.browserDownloadUrl
                }
                val reqBuilder = Request.Builder()
                    .url(downloadUrl)
                    .header("Accept", "application/octet-stream")
                if (pat != null) {
                    reqBuilder.header("Authorization", "Bearer $pat")
                }

                okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        _state.value = AppUpdateState.Error("APK download failed (HTTP ${resp.code}).")
                        return@withContext false
                    }
                    val body = resp.body ?: run {
                        _state.value = AppUpdateState.Error("Empty APK download response.")
                        return@withContext false
                    }
                    val total = body.contentLength().takeIf { it > 0L } ?: update.apkAsset.size
                    var downloaded = 0L
                    var lastReportedPct = -1

                    body.byteStream().use { input ->
                        FileOutputStream(destFile).use { output ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buf)
                                if (read == -1) break
                                output.write(buf, 0, read)
                                downloaded += read
                                val pct = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
                                if (pct != lastReportedPct) {
                                    lastReportedPct = pct
                                    _state.value = AppUpdateState.Downloading(update, pct, downloaded, total)
                                }
                            }
                        }
                    }
                }

                // 3. Mandatory cryptographic verification before installing!
                _state.value = AppUpdateState.Verifying(update)
                when (val result = verifier.verifyDownloadedApk(destFile, expectedSha256)) {
                    is ApkVerificationResult.Verified -> {
                        _state.value = AppUpdateState.ReadyToInstall(
                            update = update,
                            apkFilePath = destFile.absolutePath,
                            sha256 = result.apkSha256,
                            certSha256 = result.signingCertSha256
                        )
                        true
                    }
                    is ApkVerificationResult.Rejected -> {
                        destFile.delete()
                        _state.value = AppUpdateState.Error(result.reason)
                        false
                    }
                }
            } catch (e: Exception) {
                destFile.delete()
                _state.value = AppUpdateState.Error("Update failed: ${e.message}")
                false
            }
        }

    fun canInstallPackages(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    fun openInstallUnknownAppsSettings(activityContext: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { activityContext.startActivity(intent) }
        }
    }

    /**
     * Re-verifies the staged APK right before handing off to Android's PackageInstaller via FileProvider.
     */
    fun launchInstaller(activityContext: Context, ready: AppUpdateState.ReadyToInstall): Boolean {
        val file = File(ready.apkFilePath)
        val recheck = verifier.verifyDownloadedApk(file, ready.sha256)
        if (recheck is ApkVerificationResult.Rejected) {
            file.delete()
            _state.value = AppUpdateState.Error(recheck.reason)
            return false
        }

        if (!canInstallPackages()) {
            openInstallUnknownAppsSettings(activityContext)
            return false
        }

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            activityContext.startActivity(intent)
            true
        }.getOrElse { err ->
            _state.value = AppUpdateState.Error("Could not launch installer: ${err.message}")
            false
        }
    }

    fun dismissState() {
        _state.value = AppUpdateState.Idle
    }

    private fun resolveExpectedSha256(update: AvailableAppUpdate, pat: String?): String? {
        // GitHub Releases API natively returns `digest: "sha256:<hex>"` on newer releases.
        update.apkAsset.digest
            ?.takeIf { it.startsWith("sha256:", ignoreCase = true) }
            ?.let { return it }

        val checksumAsset = update.checksumAsset ?: return null
        val url = if (pat != null && checksumAsset.apiUrl.isNotBlank()) checksumAsset.apiUrl
        else checksumAsset.browserDownloadUrl

        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/octet-stream")
            .apply { if (pat != null) header("Authorization", "Bearer $pat") }
            .build()

        return runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val text = resp.body?.string() ?: return null
                ApkSafetyVerifier.parseChecksumForAsset(text, update.apkAsset.name)
            }
        }.getOrNull()
    }

    companion object {
        private const val UPDATES_DIR = "updates"
        private const val AUTO_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1000L // Every 6 hours
    }
}
