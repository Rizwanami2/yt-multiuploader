package com.ytmultiuploader.app.data.local.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.ytmultiuploader.app.BuildConfig
import com.ytmultiuploader.app.domain.model.AppLanguage
import com.ytmultiuploader.app.domain.model.DarkThemeMode
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.appDataStore by preferencesDataStore(name = "yt_multiuploader_prefs")

data class UserSettings(
    val defaultChannelId: String? = null,
    val defaultPrivacy: PrivacyStatus = PrivacyStatus.PRIVATE,
    val wifiOnlyDefault: Boolean = true,
    val chunkSizeMb: Int = 16,
    val darkThemeMode: DarkThemeMode = DarkThemeMode.SYSTEM,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val dailyQuotaLimit: Int = 10_000,
    val defaultRegionCode: String = "US",
    val webClientId: String = BuildConfig.DEFAULT_WEB_CLIENT_ID,
    val tokenExchangeEndpoint: String = BuildConfig.DEFAULT_TOKEN_EXCHANGE_ENDPOINT,
    val dataSyncWindowDateKey: String = "",
    val dataSyncAccumulatedMs: Long = 0L,
    val autoUpdateCheckEnabled: Boolean = true,
    val lastUpdateCheckEpochMs: Long = 0L,
    val encryptedGithubPat: String = "",
    val pendingPkceState: String = "",
    val pendingPkceVerifier: String = "",
    val pendingPkceEmailHint: String = "",
    val pendingPkceRedirectUri: String = "",
    val desktopClientId: String = "",
    val encryptedDesktopClientSecret: String = "",
    val keepScreenAwakeWhileOpen: Boolean = false
)

@Singleton
class AppPreferences @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private object Keys {
        val DEFAULT_CHANNEL_ID = stringPreferencesKey("default_channel_id")
        val DEFAULT_PRIVACY = stringPreferencesKey("default_privacy")
        val WIFI_ONLY_DEFAULT = booleanPreferencesKey("wifi_only_default")
        val CHUNK_SIZE_MB = intPreferencesKey("chunk_size_mb")
        val DARK_THEME_MODE = stringPreferencesKey("dark_theme_mode")
        val LANGUAGE_TAG = stringPreferencesKey("language_tag")
        val DAILY_QUOTA_LIMIT = intPreferencesKey("daily_quota_limit")
        val DEFAULT_REGION_CODE = stringPreferencesKey("default_region_code")
        val WEB_CLIENT_ID = stringPreferencesKey("web_client_id")
        val TOKEN_EXCHANGE_ENDPOINT = stringPreferencesKey("token_exchange_endpoint")
        val DATASYNC_WINDOW_DATE = stringPreferencesKey("datasync_window_date")
        val DATASYNC_ACCUMULATED_MS = longPreferencesKey("datasync_accumulated_ms")
        val AUTO_UPDATE_CHECK_ENABLED = booleanPreferencesKey("auto_update_check_enabled")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val ENCRYPTED_GITHUB_PAT = stringPreferencesKey("encrypted_github_pat")
        val PENDING_PKCE_STATE = stringPreferencesKey("pending_pkce_state")
        val PENDING_PKCE_VERIFIER = stringPreferencesKey("pending_pkce_verifier")
        val PENDING_PKCE_EMAIL_HINT = stringPreferencesKey("pending_pkce_email_hint")
        val PENDING_PKCE_REDIRECT_URI = stringPreferencesKey("pending_pkce_redirect_uri")
        val DESKTOP_CLIENT_ID = stringPreferencesKey("desktop_client_id")
        val ENCRYPTED_DESKTOP_CLIENT_SECRET = stringPreferencesKey("encrypted_desktop_client_secret")
        val KEEP_SCREEN_AWAKE = booleanPreferencesKey("keep_screen_awake_while_open")
    }

    val settingsFlow: Flow<UserSettings> = context.appDataStore.data.map { prefs ->
        UserSettings(
            defaultChannelId = prefs[Keys.DEFAULT_CHANNEL_ID],
            defaultPrivacy = PrivacyStatus.fromApi(prefs[Keys.DEFAULT_PRIVACY] ?: PrivacyStatus.PRIVATE.apiValue),
            wifiOnlyDefault = prefs[Keys.WIFI_ONLY_DEFAULT] ?: true,
            chunkSizeMb = (prefs[Keys.CHUNK_SIZE_MB] ?: 16).coerceIn(4, 32),
            darkThemeMode = runCatching {
                DarkThemeMode.valueOf(prefs[Keys.DARK_THEME_MODE] ?: DarkThemeMode.SYSTEM.name)
            }.getOrDefault(DarkThemeMode.SYSTEM),
            language = AppLanguage.fromTag(prefs[Keys.LANGUAGE_TAG]),
            dailyQuotaLimit = (prefs[Keys.DAILY_QUOTA_LIMIT] ?: 10_000).coerceAtLeast(1_600),
            defaultRegionCode = prefs[Keys.DEFAULT_REGION_CODE] ?: "US",
            webClientId = prefs[Keys.WEB_CLIENT_ID]?.ifBlank { BuildConfig.DEFAULT_WEB_CLIENT_ID }
                ?: BuildConfig.DEFAULT_WEB_CLIENT_ID,
            tokenExchangeEndpoint = prefs[Keys.TOKEN_EXCHANGE_ENDPOINT]?.ifBlank { BuildConfig.DEFAULT_TOKEN_EXCHANGE_ENDPOINT }
                ?: BuildConfig.DEFAULT_TOKEN_EXCHANGE_ENDPOINT,
            dataSyncWindowDateKey = prefs[Keys.DATASYNC_WINDOW_DATE] ?: "",
            dataSyncAccumulatedMs = prefs[Keys.DATASYNC_ACCUMULATED_MS] ?: 0L,
            autoUpdateCheckEnabled = prefs[Keys.AUTO_UPDATE_CHECK_ENABLED] ?: true,
            lastUpdateCheckEpochMs = prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L,
            encryptedGithubPat = prefs[Keys.ENCRYPTED_GITHUB_PAT] ?: "",
            pendingPkceState = prefs[Keys.PENDING_PKCE_STATE] ?: "",
            pendingPkceVerifier = prefs[Keys.PENDING_PKCE_VERIFIER] ?: "",
            pendingPkceEmailHint = prefs[Keys.PENDING_PKCE_EMAIL_HINT] ?: "",
            pendingPkceRedirectUri = prefs[Keys.PENDING_PKCE_REDIRECT_URI] ?: "",
            desktopClientId = prefs[Keys.DESKTOP_CLIENT_ID] ?: "",
            encryptedDesktopClientSecret = prefs[Keys.ENCRYPTED_DESKTOP_CLIENT_SECRET] ?: "",
            keepScreenAwakeWhileOpen = prefs[Keys.KEEP_SCREEN_AWAKE] ?: false
        )
    }

    suspend fun current(): UserSettings = settingsFlow.first()

    suspend fun setDefaultChannelId(channelId: String?) {
        context.appDataStore.edit { prefs ->
            if (channelId.isNullOrBlank()) prefs.remove(Keys.DEFAULT_CHANNEL_ID)
            else prefs[Keys.DEFAULT_CHANNEL_ID] = channelId
        }
    }

    suspend fun setDefaultPrivacy(privacy: PrivacyStatus) {
        context.appDataStore.edit { it[Keys.DEFAULT_PRIVACY] = privacy.apiValue }
    }

    suspend fun setWifiOnlyDefault(wifiOnly: Boolean) {
        context.appDataStore.edit { it[Keys.WIFI_ONLY_DEFAULT] = wifiOnly }
    }

    suspend fun setChunkSizeMb(mb: Int) {
        // Clamp to 1..32 MB (always a multiple of 1 MB = 4 * 256 KB).
        context.appDataStore.edit { it[Keys.CHUNK_SIZE_MB] = mb.coerceIn(1, 32) }
    }

    suspend fun setDarkThemeMode(mode: DarkThemeMode) {
        context.appDataStore.edit { it[Keys.DARK_THEME_MODE] = mode.name }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.appDataStore.edit { it[Keys.LANGUAGE_TAG] = language.tag }
    }

    suspend fun setDailyQuotaLimit(limit: Int) {
        context.appDataStore.edit { it[Keys.DAILY_QUOTA_LIMIT] = limit.coerceAtLeast(1_600) }
    }

    suspend fun setDefaultRegionCode(regionCode: String) {
        context.appDataStore.edit { it[Keys.DEFAULT_REGION_CODE] = regionCode.uppercase().take(2) }
    }

    suspend fun setOfflineProxyConfig(webClientId: String, endpoint: String) {
        context.appDataStore.edit { prefs ->
            prefs[Keys.WEB_CLIENT_ID] = webClientId.trim()
            prefs[Keys.TOKEN_EXCHANGE_ENDPOINT] = endpoint.trim()
        }
    }

    suspend fun recordDataSyncDuration(dateKeyUtc: String, elapsedDeltaMs: Long) {
        context.appDataStore.edit { prefs ->
            val currentKey = prefs[Keys.DATASYNC_WINDOW_DATE] ?: ""
            val base = if (currentKey == dateKeyUtc) prefs[Keys.DATASYNC_ACCUMULATED_MS] ?: 0L else 0L
            prefs[Keys.DATASYNC_WINDOW_DATE] = dateKeyUtc
            prefs[Keys.DATASYNC_ACCUMULATED_MS] = base + elapsedDeltaMs.coerceAtLeast(0L)
        }
    }

    suspend fun setAutoUpdateCheckEnabled(enabled: Boolean) {
        context.appDataStore.edit { it[Keys.AUTO_UPDATE_CHECK_ENABLED] = enabled }
    }

    suspend fun setLastUpdateCheckEpochMs(epochMs: Long) {
        context.appDataStore.edit { it[Keys.LAST_UPDATE_CHECK_MS] = epochMs }
    }

    suspend fun setEncryptedGithubPat(encrypted: String) {
        context.appDataStore.edit { prefs ->
            if (encrypted.isBlank()) prefs.remove(Keys.ENCRYPTED_GITHUB_PAT)
            else prefs[Keys.ENCRYPTED_GITHUB_PAT] = encrypted
        }
    }

    suspend fun savePendingPkceSession(
        state: String,
        verifier: String,
        emailHint: String,
        redirectUri: String = ""
    ) {
        context.appDataStore.edit { prefs ->
            prefs[Keys.PENDING_PKCE_STATE] = state
            prefs[Keys.PENDING_PKCE_VERIFIER] = verifier
            prefs[Keys.PENDING_PKCE_EMAIL_HINT] = emailHint
            prefs[Keys.PENDING_PKCE_REDIRECT_URI] = redirectUri
        }
    }

    suspend fun clearPendingPkceSession() {
        context.appDataStore.edit { prefs ->
            prefs.remove(Keys.PENDING_PKCE_STATE)
            prefs.remove(Keys.PENDING_PKCE_VERIFIER)
            prefs.remove(Keys.PENDING_PKCE_EMAIL_HINT)
            prefs.remove(Keys.PENDING_PKCE_REDIRECT_URI)
        }
    }

    suspend fun saveDesktopOAuthConfig(clientId: String, encryptedClientSecret: String) {
        context.appDataStore.edit { prefs ->
            prefs[Keys.DESKTOP_CLIENT_ID] = clientId.trim()
            if (encryptedClientSecret.isBlank()) prefs.remove(Keys.ENCRYPTED_DESKTOP_CLIENT_SECRET)
            else prefs[Keys.ENCRYPTED_DESKTOP_CLIENT_SECRET] = encryptedClientSecret
        }
    }

    suspend fun clearDesktopOAuthConfig() {
        context.appDataStore.edit { prefs ->
            prefs.remove(Keys.DESKTOP_CLIENT_ID)
            prefs.remove(Keys.ENCRYPTED_DESKTOP_CLIENT_SECRET)
        }
    }

    suspend fun setKeepScreenAwakeWhileOpen(enabled: Boolean) {
        context.appDataStore.edit { it[Keys.KEEP_SCREEN_AWAKE] = enabled }
    }
}
