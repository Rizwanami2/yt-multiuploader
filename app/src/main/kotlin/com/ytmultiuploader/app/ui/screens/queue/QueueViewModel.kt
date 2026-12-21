package com.ytmultiuploader.app.ui.screens.queue

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ytmultiuploader.app.data.local.db.entity.UploadQueueEntity
import com.ytmultiuploader.app.data.local.prefs.AppPreferences
import com.ytmultiuploader.app.data.repository.ChannelRepository
import com.ytmultiuploader.app.data.repository.QuotaRepository
import com.ytmultiuploader.app.data.repository.UploadRepository
import com.ytmultiuploader.app.domain.model.ChannelInfo
import com.ytmultiuploader.app.domain.model.PreflightReport
import com.ytmultiuploader.app.domain.model.QuotaSnapshot
import com.ytmultiuploader.app.domain.usecase.EstimateUploadTimeUseCase
import com.ytmultiuploader.app.domain.usecase.PreflightCheckUseCase
import com.ytmultiuploader.app.worker.UploadScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MobileDataPrompt(
    val item: UploadQueueEntity,
    val preflight: PreflightReport
)

data class QueueUiState(
    val items: List<UploadQueueEntity> = emptyList(),
    val channelsById: Map<String, ChannelInfo> = emptyMap(),
    val quota: QuotaSnapshot = QuotaSnapshot("", 0, 10_000, 0),
    val wifiOnlyDefault: Boolean = true,
    val mobileDataPrompt: MobileDataPrompt? = null
)

@HiltViewModel
class QueueViewModel @Inject constructor(
    private val uploadRepository: UploadRepository,
    private val channelRepository: ChannelRepository,
    private val quotaRepository: QuotaRepository,
    private val uploadScheduler: UploadScheduler,
    private val preferences: AppPreferences,
    private val preflightCheck: PreflightCheckUseCase,
    val estimator: EstimateUploadTimeUseCase
) : ViewModel() {

    private val _mobileDataPrompt = MutableStateFlow<MobileDataPrompt?>(null)

    val uiState: StateFlow<QueueUiState> = combine(
        uploadRepository.observeQueue(),
        channelRepository.observeChannels(),
        quotaRepository.observeTodayQuota(),
        preferences.settingsFlow,
        _mobileDataPrompt
    ) { items, channels, quota, settings, prompt ->
        QueueUiState(
            items = items,
            channelsById = channels.associateBy { it.channelId },
            quota = quota,
            wifiOnlyDefault = settings.wifiOnlyDefault,
            mobileDataPrompt = prompt
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), QueueUiState())

    fun pause(item: UploadQueueEntity) {
        viewModelScope.launch {
            uploadRepository.markPaused(item.id)
            uploadScheduler.cancelUploadWork(item.id)
        }
    }

    fun resumeOrRetry(item: UploadQueueEntity, forceMobileOverride: Boolean = false) {
        viewModelScope.launch {
            val settings = preferences.current()
            val preflight = preflightCheck.inspect((item.totalBytes - item.uploadedBytes).coerceAtLeast(0L))
            if (!forceMobileOverride && settings.wifiOnlyDefault && !item.overrideWifiOnly && !preflight.isWifiOrUnmetered && preflight.isOnline) {
                _mobileDataPrompt.value = MobileDataPrompt(item, preflight)
                return@launch
            }
            val override = forceMobileOverride || item.overrideWifiOnly
            uploadRepository.prepareRetry(item.id, overrideWifiOnly = override)
            uploadScheduler.enqueueUpload(
                queueId = item.id,
                requireUnmeteredWifi = settings.wifiOnlyDefault && !override,
                expedited = true
            )
            _mobileDataPrompt.value = null
        }
    }

    fun dismissMobileDataPrompt() {
        _mobileDataPrompt.value = null
    }

    fun cancel(item: UploadQueueEntity) {
        viewModelScope.launch {
            uploadScheduler.cancelUploadWork(item.id)
            uploadRepository.markCancelled(item.id)
        }
    }

    fun delete(item: UploadQueueEntity) {
        viewModelScope.launch {
            uploadScheduler.cancelUploadWork(item.id)
            uploadRepository.deleteQueueItem(item.id)
        }
    }

    fun clearFinished() {
        viewModelScope.launch {
            uploadRepository.clearFinished()
        }
    }
}
