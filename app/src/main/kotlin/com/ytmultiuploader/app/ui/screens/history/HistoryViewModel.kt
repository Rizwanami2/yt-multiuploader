package com.ytmultiuploader.app.ui.screens.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ytmultiuploader.app.data.local.db.entity.UploadHistoryEntity
import com.ytmultiuploader.app.data.repository.ChannelRepository
import com.ytmultiuploader.app.data.repository.UploadRepository
import com.ytmultiuploader.app.domain.model.ChannelInfo
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HistoryUiState(
    val entries: List<UploadHistoryEntity> = emptyList(),
    val channels: List<ChannelInfo> = emptyList(),
    val selectedChannelFilterId: String = "",
    val searchQuery: String = "",
    val statusMessage: String? = null
)

@HiltViewModel
class HistoryViewModel @Inject constructor(
    private val uploadRepository: UploadRepository,
    private val channelRepository: ChannelRepository
) : ViewModel() {

    private val _channelFilter = MutableStateFlow("")
    private val _query = MutableStateFlow("")
    private val _message = MutableStateFlow<String?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val entriesFlow = combine(_channelFilter, _query) { ch, q -> ch to q }
        .flatMapLatest { (ch, q) -> uploadRepository.observeHistory(ch, q) }

    val uiState: StateFlow<HistoryUiState> = combine(
        entriesFlow,
        channelRepository.observeChannels(),
        _channelFilter,
        _query,
        _message
    ) { entries, channels, chFilter, q, msg ->
        HistoryUiState(
            entries = entries,
            channels = channels,
            selectedChannelFilterId = chFilter,
            searchQuery = q,
            statusMessage = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())

    fun setChannelFilter(channelId: String) { _channelFilter.value = channelId }
    fun setSearchQuery(q: String) { _query.value = q }
    fun clearMessage() { _message.value = null }

    fun refreshProcessing(videoId: String) {
        viewModelScope.launch {
            val res = uploadRepository.refreshProcessingStatus(videoId)
            _message.value = res.fold(
                onSuccess = { "Processing status: ${it.name}" },
                onFailure = { it.message ?: "Status check failed." }
            )
        }
    }
}
