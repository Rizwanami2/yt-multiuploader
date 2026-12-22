package com.ytmultiuploader.app.ui.screens.channels

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ytmultiuploader.app.data.local.prefs.AppPreferences
import com.ytmultiuploader.app.data.repository.AuthManager
import com.ytmultiuploader.app.data.repository.AuthRequestOutcome
import com.ytmultiuploader.app.data.repository.BrowserAuthEvent
import com.ytmultiuploader.app.data.repository.ChannelRepository
import com.ytmultiuploader.app.domain.model.ChannelInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ChannelsUiState(
    val channels: List<ChannelInfo> = emptyList(),
    val searchQuery: String = "",
    val defaultChannelId: String? = null,
    val isAuthorizing: Boolean = false,
    val pendingResolution: PendingIntent? = null,
    val pendingAccountEmailHint: String = "",
    val message: String? = null,
    val isError: Boolean = false,
    val installedSha1: String = "",
    val isBrowserPkceConfigured: Boolean = false
)

@HiltViewModel
class ChannelsViewModel @Inject constructor(
    private val channelRepository: ChannelRepository,
    private val authManager: AuthManager,
    private val preferences: AppPreferences
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _isAuthorizing = MutableStateFlow(false)
    private val _pendingResolution = MutableStateFlow<PendingIntent?>(null)
    private val _pendingEmail = MutableStateFlow("")
    private val _feedback = MutableStateFlow<Pair<String, Boolean>?>(null)
    private val installedSha1 = authManager.getInstalledCertSha1()

    init {
        viewModelScope.launch {
            authManager.browserAuthEvent.collectLatest { event ->
                when (event) {
                    BrowserAuthEvent.Idle -> Unit
                    BrowserAuthEvent.Processing -> {
                        _isAuthorizing.value = true
                        _feedback.value = "Connecting YouTube channel…" to false
                    }
                    is BrowserAuthEvent.Success -> {
                        authManager.consumeBrowserAuthEvent()
                        registerBundle(AuthRequestOutcome.Ready(event.bundle, event.email))
                    }
                    is BrowserAuthEvent.Error -> {
                        authManager.consumeBrowserAuthEvent()
                        _isAuthorizing.value = false
                        _feedback.value = event.message to true
                    }
                }
            }
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val channelsFlow = _searchQuery.flatMapLatest { q -> channelRepository.observeChannels(q) }

    val uiState: StateFlow<ChannelsUiState> = combine(
        channelsFlow,
        _searchQuery,
        preferences.settingsFlow,
        _isAuthorizing,
        combine(_pendingResolution, _pendingEmail, _feedback) { a, b, c -> Triple(a, b, c) }
    ) { channels, query, settings, busy, extras ->
        ChannelsUiState(
            channels = channels,
            searchQuery = query,
            defaultChannelId = settings.defaultChannelId,
            isAuthorizing = busy,
            pendingResolution = extras.first,
            pendingAccountEmailHint = extras.second,
            message = extras.third?.first,
            isError = extras.third?.second ?: false,
            installedSha1 = installedSha1,
            isBrowserPkceConfigured = authManager.isBrowserPkceConfigured
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        ChannelsUiState(
            installedSha1 = installedSha1,
            isBrowserPkceConfigured = authManager.isBrowserPkceConfigured
        )
    )

    fun updateSearch(query: String) {
        _searchQuery.value = query
    }

    /**
     * VidIQ-style direct browser OAuth 2.0 + PKCE channel connect (supports ALL Brand Accounts + offline refresh_token).
     */
    fun connectWithBrowser(activity: Activity?, loginHintEmail: String = "") {
        if (activity == null) {
            _feedback.value = "Unable to access Activity context." to true
            return
        }
        viewModelScope.launch {
            _isAuthorizing.value = true
            _feedback.value = null
            val error = authManager.startBrowserPkceAuthorization(activity, loginHintEmail)
            if (error != null) {
                _isAuthorizing.value = false
                _feedback.value = error to true
            }
        }
    }

    /**
     * Fallback Play Services AuthorizationClient sign-in.
     */
    fun startAddChannel(activity: Activity? = null, accountEmailHint: String = "") {
        viewModelScope.launch {
            _isAuthorizing.value = true
            _feedback.value = null
            _pendingEmail.value = accountEmailHint.trim()
            when (
                val outcome = authManager.startChannelAuthorization(
                    activity = activity,
                    accountEmailHint = accountEmailHint.trim().ifBlank { null }
                )
            ) {
                is AuthRequestOutcome.ResolutionRequired -> {
                    _pendingResolution.value = outcome.pendingIntent
                }
                is AuthRequestOutcome.Ready -> {
                    registerBundle(outcome)
                }
                is AuthRequestOutcome.Failed -> {
                    _isAuthorizing.value = false
                    _feedback.value = outcome.message to true
                }
            }
        }
    }

    fun consumePendingResolution() {
        _pendingResolution.value = null
    }

    fun onLaunchFailed(message: String?) {
        _isAuthorizing.value = false
        _feedback.value = (message ?: "Could not open Google authorization dialog.") to true
    }

    fun onAuthorizationResult(activity: Activity? = null, data: Intent?, resultCode: Int) {
        viewModelScope.launch {
            when (
                val outcome = authManager.handleActivityResult(
                    activity = activity,
                    data = data,
                    accountEmailHint = _pendingEmail.value.ifBlank { null },
                    resultCode = resultCode
                )
            ) {
                is AuthRequestOutcome.Ready -> registerBundle(outcome)
                is AuthRequestOutcome.Failed -> {
                    _isAuthorizing.value = false
                    _feedback.value = outcome.message to true
                }
                is AuthRequestOutcome.ResolutionRequired -> {
                    _pendingResolution.value = outcome.pendingIntent
                }
            }
        }
    }

    private suspend fun registerBundle(outcome: AuthRequestOutcome.Ready) {
        val email = outcome.accountEmailHint ?: _pendingEmail.value
        val result = channelRepository.registerAuthorizedChannel(outcome.bundle, email)
        _isAuthorizing.value = false
        result.onSuccess { ch ->
            if (preferences.current().defaultChannelId.isNullOrBlank()) {
                preferences.setDefaultChannelId(ch.channelId)
            }
            val tokenKind = if (ch.hasRefreshToken) "offline refresh token" else "access token"
            _feedback.value = "Connected \"${ch.title}\" with Keystore-encrypted $tokenKind." to false
        }.onFailure { err ->
            _feedback.value = (err.message ?: "Could not register channel.") to true
        }
    }

    fun setDefaultChannel(channelId: String) {
        viewModelScope.launch {
            preferences.setDefaultChannelId(channelId)
            _feedback.value = "Default channel updated." to false
        }
    }

    fun removeChannel(channelId: String) {
        viewModelScope.launch {
            channelRepository.removeChannel(channelId)
            if (preferences.current().defaultChannelId == channelId) {
                preferences.setDefaultChannelId(null)
            }
            _feedback.value = "Channel removed and token revocation sent." to false
        }
    }

    fun clearMessage() {
        _feedback.value = null
    }
}
