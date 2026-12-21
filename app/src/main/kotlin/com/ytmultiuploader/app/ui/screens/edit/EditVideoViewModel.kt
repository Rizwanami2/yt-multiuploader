package com.ytmultiuploader.app.ui.screens.edit

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ytmultiuploader.app.data.media.ThumbnailProcessor
import com.ytmultiuploader.app.data.repository.UploadRepository
import com.ytmultiuploader.app.domain.model.MetadataValidationResult
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import com.ytmultiuploader.app.domain.validator.UploadMetadataValidator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class EditVideoUiState(
    val videoId: String = "",
    val channelTitle: String = "",
    val title: String = "",
    val description: String = "",
    val tagsText: String = "",
    val privacyStatus: PrivacyStatus = PrivacyStatus.PRIVATE,
    val existingThumbnailUri: String? = null,
    val newThumbnailUri: String? = null,
    val validation: MetadataValidationResult = MetadataValidationResult(),
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val savedDone: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false
)

@HiltViewModel
class EditVideoViewModel @Inject constructor(
    private val uploadRepository: UploadRepository,
    private val thumbnailProcessor: ThumbnailProcessor
) : ViewModel() {

    private val _state = MutableStateFlow(EditVideoUiState())
    val uiState: StateFlow<EditVideoUiState> = _state.asStateFlow()

    fun loadVideo(videoId: String) {
        if (_state.value.videoId == videoId && !_state.value.isLoading) return
        viewModelScope.launch {
            _state.update { it.copy(videoId = videoId, isLoading = true) }
            val entry = uploadRepository.getHistoryItem(videoId)
            if (entry == null) {
                _state.update { it.copy(isLoading = false, message = "Video not found.", isError = true) }
                return@launch
            }
            _state.update {
                it.copy(
                    videoId = entry.youtubeVideoId,
                    channelTitle = entry.channelTitle,
                    title = entry.title,
                    description = entry.description,
                    tagsText = entry.tags.joinToString(", "),
                    privacyStatus = entry.privacyStatus,
                    existingThumbnailUri = entry.localThumbnailUri,
                    newThumbnailUri = null,
                    isLoading = false,
                    savedDone = false
                )
            }
            revalidate()
        }
    }

    fun updateTitle(v: String) { _state.update { it.copy(title = v) }; revalidate() }
    fun updateDescription(v: String) { _state.update { it.copy(description = v) }; revalidate() }
    fun updateTagsText(v: String) { _state.update { it.copy(tagsText = v) }; revalidate() }
    fun updatePrivacy(v: PrivacyStatus) { _state.update { it.copy(privacyStatus = v) }; revalidate() }

    fun onNewThumbnailPicked(uri: Uri) {
        viewModelScope.launch {
            runCatching { thumbnailProcessor.prepareAndCompressToFile(uri) }
                .onSuccess { fileUri ->
                    _state.update {
                        it.copy(newThumbnailUri = fileUri.toString(), message = "New thumbnail compressed <2 MB.", isError = false)
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(message = err.message ?: "Thumbnail error.", isError = true) }
                }
        }
    }

    private fun revalidate(): MetadataValidationResult {
        val s = _state.value
        val result = UploadMetadataValidator.validate(
            title = s.title,
            description = s.description,
            rawTags = UploadMetadataValidator.parseTagsFromText(s.tagsText),
            privacyStatus = s.privacyStatus,
            publishAtIsoUtc = null
        )
        _state.update { it.copy(validation = result) }
        return result
    }

    fun saveChanges() {
        val s = _state.value
        val valResult = revalidate()
        if (!valResult.isValid) {
            _state.update {
                it.copy(
                    message = valResult.titleError ?: valResult.descriptionError ?: valResult.tagsError,
                    isError = true
                )
            }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isSaving = true, message = null) }
            val result = uploadRepository.updateUploadedVideo(
                videoId = s.videoId,
                title = s.title,
                description = s.description,
                tags = UploadMetadataValidator.parseTagsFromText(s.tagsText),
                privacyStatus = s.privacyStatus,
                newThumbnailUri = s.newThumbnailUri
            )
            result.onSuccess {
                _state.update { it.copy(isSaving = false, savedDone = true, message = "Updated on YouTube!", isError = false) }
            }.onFailure { err ->
                _state.update { it.copy(isSaving = false, message = err.message ?: "Update failed.", isError = true) }
            }
        }
    }
}
