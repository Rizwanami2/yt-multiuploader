package com.ytmultiuploader.app.ui.screens.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ytmultiuploader.app.data.local.prefs.AppPreferences
import com.ytmultiuploader.app.data.local.prefs.UserSettings
import com.ytmultiuploader.app.data.repository.ChannelRepository
import com.ytmultiuploader.app.data.repository.QuotaRepository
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
    val quota: QuotaSnapshot = QuotaSnapshot("", 0, 10_000, 0)
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferences: AppPreferences,
    private val channelRepository: ChannelRepository,
    private val quotaRepository: QuotaRepository
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = combine(
        preferences.settingsFlow,
        channelRepository.observeChannels(),
        quotaRepository.observeTodayQuota()
    ) { settings, channels, quota ->
        SettingsUiState(settings = settings, channels = channels, quota = quota)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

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
}
