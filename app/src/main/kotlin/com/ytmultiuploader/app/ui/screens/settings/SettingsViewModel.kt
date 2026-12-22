package com.ytmultiuploader.app.ui.screens.settings

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ytmultiuploader.app.data.local.prefs.AppPreferences
import com.ytmultiuploader.app.data.local.prefs.UserSettings
import com.ytmultiuploader.app.data.repository.ChannelRepository
import com.ytmultiuploader.app.data.repository.QuotaRepository
import com.ytmultiuploader.app.data.update.AppUpdateManager
import com.ytmultiuploader.app.data.update.AppUpdateState
import com.ytmultiuploader.app.data.update.AvailableAppUpdate
import com.ytmultiuploader.app.domain.model.AppLanguage
import com.ytmultiuploader.app.domain.model.ChannelInfo
import com.ytmultiuploader.app.domain.model.DarkThemeMode
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import com.ytmultiuploader.app.domain.model.QuotaSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val settings: UserSettings = UserSettings(),
    val channels: List<ChannelInfo> = emptyList(),
    val quota: QuotaSnapshot = QuotaSnapshot("", 0, 10_000, 0),
    val updateState: AppUpdateState = AppUpdateState.Idle,
    val installedCertSha256: String = "",
    val repoPath: String = ""
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferences: AppPreferences,
    private val channelRepository: ChannelRepository,
    private val quotaRepository: QuotaRepository,
    private val appUpdateManager: AppUpdateManager
) : ViewModel() {

    private val installedCert = runCatching {
        appUpdateManager.verifier.getInstalledSigningCertSha256s().firstOrNull().orEmpty()
    }.getOrDefault("")

    val uiState: StateFlow<SettingsUiState> = combine(
        preferences.settingsFlow,
        channelRepository.observeChannels(),
        quotaRepository.observeTodayQuota(),
        appUpdateManager.state
    ) { settings, channels, quota, updateState ->
        SettingsUiState(
            settings = settings,
            channels = channels,
            quota = quota,
            updateState = updateState,
            installedCertSha256 = installedCert,
            repoPath = appUpdateManager.repoPath
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState(installedCertSha256 = installedCert, repoPath = appUpdateManager.repoPath))

    fun setDefaultChannel(channelId: String?) {
        viewModelScope.launch { preferences.setDefaultChannelId(channelId) }
    }

    fun setDefaultPrivacy(privacy: PrivacyStatus) {
        viewModelScope.launch { preferences.setDefaultPrivacy(privacy) }
    }

    fun setWifiOnlyDefault(wifiOnly: Boolean) {
        viewModelScope.launch { preferences.setWifiOnlyDefault(wifiOnly) }
    }

    fun setChunkSizeMb(mb: Int) {
        viewModelScope.launch { preferences.setChunkSizeMb(mb) }
    }

    fun setDarkThemeMode(mode: DarkThemeMode) {
        viewModelScope.launch { preferences.setDarkThemeMode(mode) }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            preferences.setLanguage(language)
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language.tag))
        }
    }

    fun setOfflineProxyConfig(webClientId: String, endpoint: String) {
        viewModelScope.launch { preferences.setOfflineProxyConfig(webClientId, endpoint) }
    }

    fun setAutoUpdateCheckEnabled(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoUpdateCheckEnabled(enabled) }
    }

    fun setKeepScreenAwakeWhileOpen(enabled: Boolean) {
        viewModelScope.launch { preferences.setKeepScreenAwakeWhileOpen(enabled) }
    }

    fun saveGithubPat(rawPat: String) {
        viewModelScope.launch { appUpdateManager.saveGithubPat(rawPat) }
    }

    fun checkForUpdateNow() {
        viewModelScope.launch { appUpdateManager.checkForUpdate(silent = false) }
    }

    fun downloadAndVerify(update: AvailableAppUpdate) {
        viewModelScope.launch { appUpdateManager.downloadAndVerifyUpdate(update) }
    }

    fun installVerifiedUpdate(activityContext: Context, ready: AppUpdateState.ReadyToInstall) {
        appUpdateManager.launchInstaller(activityContext, ready)
    }

    fun dismissUpdateState() {
        appUpdateManager.dismissState()
    }
}
