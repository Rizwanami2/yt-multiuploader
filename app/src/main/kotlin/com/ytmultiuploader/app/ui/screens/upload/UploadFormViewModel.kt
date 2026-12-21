package com.ytmultiuploader.app.ui.screens.upload

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ytmultiuploader.app.data.local.db.entity.CachedCategoryEntity
import com.ytmultiuploader.app.data.local.db.entity.CachedLanguageEntity
import com.ytmultiuploader.app.data.local.db.entity.CachedPlaylistEntity
import com.ytmultiuploader.app.data.local.db.entity.DraftEntity
import com.ytmultiuploader.app.data.local.db.entity.TemplateEntity
import com.ytmultiuploader.app.data.local.db.entity.UploadQueueEntity
import com.ytmultiuploader.app.data.local.prefs.AppPreferences
import com.ytmultiuploader.app.data.media.MediaUriHelper
import com.ytmultiuploader.app.data.media.PartialFileHasher
import com.ytmultiuploader.app.data.media.ThumbnailProcessor
import com.ytmultiuploader.app.data.media.VideoFileMetadata
import com.ytmultiuploader.app.data.repository.ChannelRepository
import com.ytmultiuploader.app.data.repository.DuplicateMatch
import com.ytmultiuploader.app.data.repository.MetadataRepository
import com.ytmultiuploader.app.data.repository.QuotaRepository
import com.ytmultiuploader.app.data.repository.UploadRepository
import com.ytmultiuploader.app.domain.model.ChannelInfo
import com.ytmultiuploader.app.domain.model.MetadataValidationResult
import com.ytmultiuploader.app.domain.model.PreflightReport
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import com.ytmultiuploader.app.domain.model.QuotaSnapshot
import com.ytmultiuploader.app.domain.model.SharePayload
import com.ytmultiuploader.app.domain.model.UploadStatus
import com.ytmultiuploader.app.domain.model.VideoLicense
import com.ytmultiuploader.app.domain.usecase.EstimateUploadTimeUseCase
import com.ytmultiuploader.app.domain.usecase.PreflightCheckUseCase
import com.ytmultiuploader.app.domain.validator.UploadMetadataValidator
import com.ytmultiuploader.app.worker.UploadScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SelectedVideo(
    val meta: VideoFileMetadata,
    val partialHash: String
)

data class UploadFormUiState(
    val channels: List<ChannelInfo> = emptyList(),
    val selectedChannelId: String? = null,
    val selectedVideos: List<SelectedVideo> = emptyList(),
    val thumbnailUri: String? = null,
    val captionUri: String? = null,
    val captionLanguage: String = "en",
    val title: String = "",
    val description: String = "",
    val tagsText: String = "",
    val categoryId: String = "22",
    val defaultLanguage: String = "en",
    val playlistId: String? = null,
    val privacyStatus: PrivacyStatus = PrivacyStatus.PRIVATE,
    val publishAtIsoUtc: String? = null,
    val madeForKids: Boolean = false,
    val notifySubscribers: Boolean = true,
    val containsSyntheticMedia: Boolean = false,
    val hasPaidPromotion: Boolean = false,
    val license: VideoLicense = VideoLicense.YOUTUBE,
    val embeddable: Boolean = true,
    val publicStatsViewable: Boolean = true,
    val categories: List<CachedCategoryEntity> = emptyList(),
    val languages: List<CachedLanguageEntity> = emptyList(),
    val playlists: List<CachedPlaylistEntity> = emptyList(),
    val drafts: List<DraftEntity> = emptyList(),
    val templates: List<TemplateEntity> = emptyList(),
    val activeDraftId: Long? = null,
    val quota: QuotaSnapshot = QuotaSnapshot("", 0, 10_000, 0),
    val validation: MetadataValidationResult = MetadataValidationResult(),
    val duplicateWarning: DuplicateMatch? = null,
    val mobileDataWarning: PreflightReport? = null,
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val isError: Boolean = false,
    val queuedSuccessCount: Int = 0
) {
    val selectedChannel: ChannelInfo? get() = channels.firstOrNull { it.channelId == selectedChannelId }
    val hasShortsVideo: Boolean get() = selectedVideos.any { it.meta.isShortAspectRatio }
    val hasOver15MinVideo: Boolean get() = selectedVideos.any { it.meta.isLongerThan15Minutes }
    val showUnverifiedLongVideoWarning: Boolean
        get() = hasOver15MinVideo && selectedChannel?.isLongUploadsAllowed == false
}

@HiltViewModel
class UploadFormViewModel @Inject constructor(
    private val channelRepository: ChannelRepository,
    private val metadataRepository: MetadataRepository,
    private val uploadRepository: UploadRepository,
    private val quotaRepository: QuotaRepository,
    private val mediaUriHelper: MediaUriHelper,
    private val thumbnailProcessor: ThumbnailProcessor,
    private val partialFileHasher: PartialFileHasher,
    private val preflightCheck: PreflightCheckUseCase,
    val estimator: EstimateUploadTimeUseCase,
    private val uploadScheduler: UploadScheduler,
    private val preferences: AppPreferences
) : ViewModel() {

    private val _state = MutableStateFlow(UploadFormUiState())
    val uiState: StateFlow<UploadFormUiState> = _state.asStateFlow()

    val draftsFlow: StateFlow<List<DraftEntity>> = metadataRepository.observeDrafts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            val settings = preferences.current()
            _state.update {
                it.copy(
                    privacyStatus = settings.defaultPrivacy,
                    selectedChannelId = settings.defaultChannelId
                )
            }
            launch {
                channelRepository.observeChannels().collectLatest { list ->
                    _state.update { cur ->
                        val nextId = cur.selectedChannelId?.takeIf { id -> list.any { it.channelId == id } }
                            ?: preferences.current().defaultChannelId?.takeIf { id -> list.any { it.channelId == id } }
                            ?: list.firstOrNull()?.channelId
                        cur.copy(channels = list, selectedChannelId = nextId)
                    }
                    _state.value.selectedChannelId?.let { chId ->
                        loadChannelContext(chId, settings.defaultRegionCode)
                    }
                }
            }
            launch {
                quotaRepository.observeTodayQuota().collectLatest { q ->
                    _state.update { it.copy(quota = q) }
                }
            }
            launch {
                metadataRepository.observeCategories(settings.defaultRegionCode).collectLatest { cats ->
                    _state.update { it.copy(categories = cats) }
                }
            }
            launch {
                metadataRepository.observeLanguages().collectLatest { langs ->
                    _state.update { it.copy(languages = langs) }
                }
            }
            launch {
                metadataRepository.observeDrafts().collectLatest { drafts ->
                    _state.update { it.copy(drafts = drafts) }
                }
            }
        }
    }

    private fun loadChannelContext(channelId: String, regionCode: String) {
        viewModelScope.launch {
            metadataRepository.ensureCategoriesLoaded(channelId, regionCode)
            metadataRepository.ensureLanguagesLoaded(channelId)
        }
        viewModelScope.launch {
            metadataRepository.observePlaylists(channelId).collectLatest { list ->
                if (_state.value.selectedChannelId == channelId) {
                    _state.update { it.copy(playlists = list) }
                }
            }
        }
        viewModelScope.launch {
            metadataRepository.observeTemplates(channelId).collectLatest { list ->
                if (_state.value.selectedChannelId == channelId) {
                    _state.update { it.copy(templates = list) }
                }
            }
        }
    }

    fun selectChannel(channelId: String, applyDefaultTemplate: Boolean = true) {
        viewModelScope.launch {
            _state.update { it.copy(selectedChannelId = channelId, playlistId = null) }
            val region = preferences.current().defaultRegionCode
            loadChannelContext(channelId, region)
            if (applyDefaultTemplate) {
                metadataRepository.getDefaultTemplate(channelId)?.let { tpl ->
                    applyTemplate(tpl)
                }
            }
        }
    }

    fun refreshPlaylists() {
        val chId = _state.value.selectedChannelId ?: return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true) }
            val res = metadataRepository.refreshPlaylists(chId)
            _state.update {
                it.copy(
                    isBusy = false,
                    statusMessage = res.fold(
                        onSuccess = { n -> "Loaded $n playlist(s)." },
                        onFailure = { err -> err.message ?: "Failed to refresh playlists." }
                    ),
                    isError = res.isFailure
                )
            }
        }
    }

    fun onVideosPicked(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, statusMessage = null) }
            val added = mutableListOf<SelectedVideo>()
            for (uri in uris) {
                mediaUriHelper.takePersistableReadPermission(uri)
                val meta = mediaUriHelper.inspectVideo(uri, isCopiedTempFile = false)
                val hash = runCatching {
                    partialFileHasher.computeHash(meta.uriString, meta.fileName, meta.sizeBytes)
                }.getOrDefault("")
                added += SelectedVideo(meta, hash)
            }
            _state.update { cur ->
                val combined = (cur.selectedVideos + added).distinctBy { it.meta.uriString }
                val suggestedTitle = cur.title.ifBlank {
                    added.firstOrNull()?.meta?.fileName?.substringBeforeLast('.')?.take(100).orEmpty()
                }
                cur.copy(
                    selectedVideos = combined,
                    title = suggestedTitle,
                    isBusy = false,
                    statusMessage = "${combined.size} video(s) selected."
                )
            }
            revalidate()
        }
    }

    fun ingestSharePayload(payload: SharePayload) {
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true, statusMessage = "Securing shared video(s)…") }
            val imported = mutableListOf<SelectedVideo>()
            for (uriStr in payload.videoUris) {
                runCatching {
                    val (safeUri, isCopied) = mediaUriHelper.persistSharedVideoUri(Uri.parse(uriStr))
                    val meta = mediaUriHelper.inspectVideo(safeUri, isCopiedTempFile = isCopied)
                    val hash = runCatching {
                        partialFileHasher.computeHash(meta.uriString, meta.fileName, meta.sizeBytes)
                    }.getOrDefault("")
                    imported += SelectedVideo(meta, hash)
                }
            }
            _state.update { cur ->
                cur.copy(
                    selectedVideos = (cur.selectedVideos + imported).distinctBy { it.meta.uriString },
                    title = cur.title.ifBlank {
                        payload.suggestedTitle ?: imported.firstOrNull()?.meta?.fileName?.substringBeforeLast('.')?.take(100).orEmpty()
                    },
                    description = cur.description.ifBlank { payload.suggestedDescription.orEmpty() },
                    isBusy = false,
                    statusMessage = if (imported.isNotEmpty()) "Imported ${imported.size} shared video(s)." else "Could not read shared video.",
                    isError = imported.isEmpty()
                )
            }
            revalidate()
        }
    }

    fun removeSelectedVideo(uriString: String) {
        _state.update { cur ->
            val target = cur.selectedVideos.firstOrNull { it.meta.uriString == uriString }
            if (target != null && target.meta.isCopiedTempFile) {
                mediaUriHelper.cleanupTempFileIfNeeded(target.meta.uriString, true)
            }
            cur.copy(selectedVideos = cur.selectedVideos.filterNot { it.meta.uriString == uriString })
        }
    }

    fun onThumbnailPicked(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true) }
            runCatching { thumbnailProcessor.prepareAndCompressToFile(uri) }
                .onSuccess { compressedUri ->
                    _state.update {
                        it.copy(
                            thumbnailUri = compressedUri.toString(),
                            isBusy = false,
                            statusMessage = "Thumbnail compressed under 2 MB.",
                            isError = false
                        )
                    }
                }
                .onFailure { err ->
                    _state.update {
                        it.copy(isBusy = false, statusMessage = err.message ?: "Thumbnail error.", isError = true)
                    }
                }
        }
    }

    fun extractThumbnailFromFirstVideo() {
        val first = _state.value.selectedVideos.firstOrNull() ?: return
        viewModelScope.launch {
            _state.update { it.copy(isBusy = true) }
            runCatching {
                thumbnailProcessor.extractFrameFromVideo(Uri.parse(first.meta.uriString), positionMs = 1_500L)
            }.onSuccess { frameUri ->
                _state.update {
                    it.copy(
                        thumbnailUri = frameUri.toString(),
                        isBusy = false,
                        statusMessage = "Extracted video frame as thumbnail (<2 MB).",
                        isError = false
                    )
                }
            }.onFailure { err ->
                _state.update {
                    it.copy(isBusy = false, statusMessage = err.message ?: "Could not extract frame.", isError = true)
                }
            }
        }
    }

    fun onCaptionPicked(uri: Uri) {
        viewModelScope.launch {
            runCatching { mediaUriHelper.persistSmallAttachment(uri, "caption", "srt") }
                .onSuccess { safeUri ->
                    _state.update {
                        it.copy(
                            captionUri = safeUri.toString(),
                            statusMessage = "Caption file attached.",
                            isError = false
                        )
                    }
                }
                .onFailure { err ->
                    _state.update { it.copy(statusMessage = err.message ?: "Caption error.", isError = true) }
                }
        }
    }

    fun updateTitle(v: String) { _state.update { it.copy(title = v) }; revalidate() }
    fun updateDescription(v: String) { _state.update { it.copy(description = v) }; revalidate() }
    fun updateTagsText(v: String) { _state.update { it.copy(tagsText = v) }; revalidate() }
    fun updateCategoryId(v: String) = _state.update { it.copy(categoryId = v) }
    fun updateLanguage(v: String) = _state.update { it.copy(defaultLanguage = v, captionLanguage = v) }
    fun updatePlaylistId(v: String?) = _state.update { it.copy(playlistId = v) }
    fun updateMadeForKids(v: Boolean) = _state.update { it.copy(madeForKids = v) }
    fun updateNotifySubscribers(v: Boolean) = _state.update { it.copy(notifySubscribers = v) }
    fun updateSyntheticMedia(v: Boolean) = _state.update { it.copy(containsSyntheticMedia = v) }
    fun updatePaidPromotion(v: Boolean) = _state.update { it.copy(hasPaidPromotion = v) }
    fun updateLicense(v: VideoLicense) = _state.update { it.copy(license = v) }
    fun updateEmbeddable(v: Boolean) = _state.update { it.copy(embeddable = v) }
    fun updatePublicStats(v: Boolean) = _state.update { it.copy(publicStatsViewable = v) }

    fun updatePrivacy(v: PrivacyStatus) {
        _state.update {
            it.copy(
                privacyStatus = v,
                publishAtIsoUtc = if (v != PrivacyStatus.PRIVATE) null else it.publishAtIsoUtc
            )
        }
        revalidate()
    }

    fun setScheduleIsoUtc(isoUtc: String?) {
        _state.update {
            it.copy(
                privacyStatus = if (!isoUtc.isNullOrBlank()) PrivacyStatus.PRIVATE else it.privacyStatus,
                publishAtIsoUtc = isoUtc
            )
        }
        revalidate()
    }

    private fun revalidate(): MetadataValidationResult {
        val s = _state.value
        val result = UploadMetadataValidator.validate(
            title = s.title,
            description = s.description,
            rawTags = UploadMetadataValidator.parseTagsFromText(s.tagsText),
            privacyStatus = s.privacyStatus,
            publishAtIsoUtc = s.publishAtIsoUtc
        )
        _state.update { it.copy(validation = result) }
        return result
    }

    fun saveAsDraft() {
        viewModelScope.launch {
            val s = _state.value
            val id = metadataRepository.saveDraft(
                DraftEntity(
                    id = s.activeDraftId ?: 0L,
                    channelId = s.selectedChannelId,
                    videoUri = s.selectedVideos.firstOrNull()?.meta?.uriString,
                    thumbnailUri = s.thumbnailUri,
                    captionUri = s.captionUri,
                    captionLanguage = s.captionLanguage,
                    title = s.title,
                    description = s.description,
                    tags = UploadMetadataValidator.parseTagsFromText(s.tagsText),
                    categoryId = s.categoryId,
                    defaultLanguage = s.defaultLanguage,
                    playlistId = s.playlistId,
                    privacyStatus = s.privacyStatus,
                    publishAtIsoUtc = s.publishAtIsoUtc,
                    madeForKids = s.madeForKids,
                    notifySubscribers = s.notifySubscribers,
                    containsSyntheticMedia = s.containsSyntheticMedia,
                    hasPaidPromotion = s.hasPaidPromotion,
                    license = s.license,
                    embeddable = s.embeddable,
                    publicStatsViewable = s.publicStatsViewable
                )
            )
            _state.update {
                it.copy(activeDraftId = id, statusMessage = "Draft saved locally.", isError = false)
            }
        }
    }

    fun loadDraft(draft: DraftEntity) {
        viewModelScope.launch {
            _state.update {
                it.copy(
                    activeDraftId = draft.id,
                    selectedChannelId = draft.channelId ?: it.selectedChannelId,
                    thumbnailUri = draft.thumbnailUri,
                    captionUri = draft.captionUri,
                    captionLanguage = draft.captionLanguage ?: "en",
                    title = draft.title,
                    description = draft.description,
                    tagsText = draft.tags.joinToString(", "),
                    categoryId = draft.categoryId,
                    defaultLanguage = draft.defaultLanguage ?: "en",
                    playlistId = draft.playlistId,
                    privacyStatus = draft.privacyStatus,
                    publishAtIsoUtc = draft.publishAtIsoUtc,
                    madeForKids = draft.madeForKids,
                    notifySubscribers = draft.notifySubscribers,
                    containsSyntheticMedia = draft.containsSyntheticMedia,
                    hasPaidPromotion = draft.hasPaidPromotion,
                    license = draft.license,
                    embeddable = draft.embeddable,
                    publicStatsViewable = draft.publicStatsViewable,
                    statusMessage = "Loaded draft."
                )
            }
            if (!draft.videoUri.isNullOrBlank()) {
                runCatching {
                    val uri = Uri.parse(draft.videoUri)
                    val meta = mediaUriHelper.inspectVideo(uri, isCopiedTempFile = uri.scheme == "file")
                    val hash = partialFileHasher.computeHash(meta.uriString, meta.fileName, meta.sizeBytes)
                    _state.update { it.copy(selectedVideos = listOf(SelectedVideo(meta, hash))) }
                }
            }
            revalidate()
        }
    }

    fun deleteDraft(id: Long) {
        viewModelScope.launch {
            metadataRepository.deleteDraft(id)
            if (_state.value.activeDraftId == id) _state.update { it.copy(activeDraftId = null) }
        }
    }

    fun saveCurrentAsTemplate(templateName: String, setAsDefault: Boolean) {
        val s = _state.value
        val chId = s.selectedChannelId ?: return
        viewModelScope.launch {
            metadataRepository.saveTemplate(
                TemplateEntity(
                    channelId = chId,
                    templateName = templateName.trim().ifBlank { "Default Template" },
                    defaultDescription = s.description,
                    defaultTags = UploadMetadataValidator.parseTagsFromText(s.tagsText),
                    defaultCategoryId = s.categoryId,
                    defaultLanguage = s.defaultLanguage,
                    defaultPlaylistId = s.playlistId,
                    defaultPrivacy = s.privacyStatus,
                    madeForKids = s.madeForKids,
                    notifySubscribers = s.notifySubscribers,
                    containsSyntheticMedia = s.containsSyntheticMedia,
                    hasPaidPromotion = s.hasPaidPromotion,
                    license = s.license,
                    embeddable = s.embeddable,
                    publicStatsViewable = s.publicStatsViewable,
                    isDefaultForChannel = setAsDefault
                )
            )
            _state.update { it.copy(statusMessage = "Template saved for channel.", isError = false) }
        }
    }

    fun applyTemplate(tpl: TemplateEntity) {
        _state.update {
            it.copy(
                description = tpl.defaultDescription,
                tagsText = tpl.defaultTags.joinToString(", "),
                categoryId = tpl.defaultCategoryId,
                defaultLanguage = tpl.defaultLanguage ?: "en",
                playlistId = tpl.defaultPlaylistId,
                privacyStatus = tpl.defaultPrivacy,
                madeForKids = tpl.madeForKids,
                notifySubscribers = tpl.notifySubscribers,
                containsSyntheticMedia = tpl.containsSyntheticMedia,
                hasPaidPromotion = tpl.hasPaidPromotion,
                license = tpl.license,
                embeddable = tpl.embeddable,
                publicStatsViewable = tpl.publicStatsViewable,
                statusMessage = "Applied template \"${tpl.templateName}\"."
            )
        }
        revalidate()
    }

    fun attemptQueueUpload(ignoreDuplicate: Boolean = false, overrideMobileData: Boolean = false) {
        viewModelScope.launch {
            val s = _state.value
            val channelId = s.selectedChannelId
            if (channelId.isNullOrBlank()) {
                _state.update { it.copy(statusMessage = "Connect and select a channel first.", isError = true) }
                return@launch
            }
            if (s.selectedVideos.isEmpty()) {
                _state.update { it.copy(statusMessage = "Select at least one video.", isError = true) }
                return@launch
            }
            if (s.selectedVideos.any { it.meta.sizeBytes <= 0L }) {
                _state.update { it.copy(statusMessage = "One or more selected videos report 0 bytes. Please re-select.", isError = true) }
                return@launch
            }
            val valResult = revalidate()
            if (!valResult.isValid) {
                val firstErr = valResult.titleError ?: valResult.descriptionError ?: valResult.tagsError ?: valResult.scheduleError
                _state.update { it.copy(statusMessage = firstErr, isError = true) }
                return@launch
            }

            // Duplicate partial-hash check
            if (!ignoreDuplicate) {
                for (sv in s.selectedVideos) {
                    val dup = uploadRepository.findDuplicateByHash(sv.partialHash)
                    if (dup != null) {
                        _state.update { it.copy(duplicateWarning = dup) }
                        return@launch
                    }
                }
            }

            // Network / Wi-Fi preflight warning with ETA
            val settings = preferences.current()
            val totalBytes = s.selectedVideos.sumOf { it.meta.sizeBytes }
            val preflight = preflightCheck.inspect(totalBytes)
            if (!overrideMobileData && settings.wifiOnlyDefault && !preflight.isWifiOrUnmetered && preflight.isOnline) {
                _state.update { it.copy(mobileDataWarning = preflight) }
                return@launch
            }

            // Enqueue all selected videos cleanly
            val tags = UploadMetadataValidator.parseTagsFromText(s.tagsText)
            val chunkSizeBytes = settings.chunkSizeMb * 1024 * 1024
            var queuedCount = 0

            for ((idx, sv) in s.selectedVideos.withIndex()) {
                val videoTitle = if (s.selectedVideos.size == 1) {
                    s.title.trim()
                } else {
                    val suffix = " (${idx + 1})"
                    s.title.trim().take(100 - suffix.length) + suffix
                }
                val entity = UploadQueueEntity(
                    channelId = channelId,
                    videoUri = sv.meta.uriString,
                    isCopiedTempFile = sv.meta.isCopiedTempFile,
                    fileName = sv.meta.fileName,
                    mimeType = sv.meta.mimeType,
                    totalBytes = sv.meta.sizeBytes,
                    durationMs = sv.meta.durationMs,
                    videoWidth = sv.meta.width,
                    videoHeight = sv.meta.height,
                    partialHash = sv.partialHash,
                    title = videoTitle,
                    description = s.description,
                    tags = tags,
                    categoryId = s.categoryId,
                    defaultLanguage = s.defaultLanguage,
                    privacyStatus = if (!s.publishAtIsoUtc.isNullOrBlank()) PrivacyStatus.PRIVATE else s.privacyStatus,
                    publishAtIsoUtc = s.publishAtIsoUtc,
                    madeForKids = s.madeForKids,
                    notifySubscribers = s.notifySubscribers,
                    containsSyntheticMedia = s.containsSyntheticMedia,
                    hasPaidPromotion = s.hasPaidPromotion,
                    license = s.license,
                    embeddable = s.embeddable,
                    publicStatsViewable = s.publicStatsViewable,
                    playlistId = s.playlistId,
                    thumbnailUri = s.thumbnailUri,
                    captionUri = s.captionUri,
                    captionLanguage = s.captionLanguage,
                    status = UploadStatus.QUEUED,
                    chunkSizeBytes = chunkSizeBytes,
                    overrideWifiOnly = overrideMobileData
                )
                val queueId = uploadRepository.enqueueItem(entity)
                uploadScheduler.enqueueUpload(
                    queueId = queueId,
                    requireUnmeteredWifi = settings.wifiOnlyDefault && !overrideMobileData,
                    expedited = true
                )
                queuedCount++
            }

            s.activeDraftId?.let { metadataRepository.deleteDraft(it) }
            _state.update {
                it.copy(
                    selectedVideos = emptyList(),
                    title = "",
                    thumbnailUri = null,
                    captionUri = null,
                    publishAtIsoUtc = null,
                    activeDraftId = null,
                    duplicateWarning = null,
                    mobileDataWarning = null,
                    isError = false,
                    statusMessage = "Queued $queuedCount upload(s)!",
                    queuedSuccessCount = it.queuedSuccessCount + queuedCount
                )
            }
        }
    }

    fun dismissDuplicateWarning() = _state.update { it.copy(duplicateWarning = null) }
    fun dismissMobileDataWarning() = _state.update { it.copy(mobileDataWarning = null) }
    fun clearMessage() = _state.update { it.copy(statusMessage = null) }
}
