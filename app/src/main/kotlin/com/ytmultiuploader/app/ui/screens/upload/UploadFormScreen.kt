package com.ytmultiuploader.app.ui.screens.upload

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Drafts
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.ytmultiuploader.app.R
import com.ytmultiuploader.app.data.repository.MetadataRepository
import com.ytmultiuploader.app.domain.model.ChannelAuthState
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import com.ytmultiuploader.app.domain.model.VideoLicense
import com.ytmultiuploader.app.domain.validator.UploadMetadataValidator
import com.ytmultiuploader.app.ui.components.ChannelAvatar
import com.ytmultiuploader.app.ui.components.GradientPrimaryButton
import com.ytmultiuploader.app.ui.components.ModernProgressBar
import com.ytmultiuploader.app.ui.components.ScheduleDateTimeDialog
import com.ytmultiuploader.app.ui.components.SearchableChannelPickerDialog
import com.ytmultiuploader.app.ui.components.SectionEyebrow
import com.ytmultiuploader.app.ui.components.StatusPill
import com.ytmultiuploader.app.ui.components.StudioCard
import com.ytmultiuploader.app.ui.components.StudioTextFieldColors
import com.ytmultiuploader.app.ui.components.TintedIconBadge
import com.ytmultiuploader.app.ui.theme.ErrorProgressGradient
import com.ytmultiuploader.app.ui.theme.StatusAmber
import com.ytmultiuploader.app.ui.theme.StatusEmerald
import com.ytmultiuploader.app.ui.theme.StatusRose
import com.ytmultiuploader.app.ui.theme.StatusSky
import com.ytmultiuploader.app.ui.theme.StatusViolet
import com.ytmultiuploader.app.ui.theme.StudioTheme
import com.ytmultiuploader.app.ui.theme.SuccessProgressGradient
import com.ytmultiuploader.app.ui.theme.WarningProgressGradient
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UploadFormScreen(
    onQueuedNavigateToQueue: () -> Unit,
    viewModel: UploadFormViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    var showChannelPicker by remember { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var showDraftsDialog by remember { mutableStateOf(false) }
    var showTemplateDialog by remember { mutableStateOf(false) }
    var showCategoryMenu by remember { mutableStateOf(false) }
    var showLanguageMenu by remember { mutableStateOf(false) }
    var showPlaylistMenu by remember { mutableStateOf(false) }
    var templateName by remember { mutableStateOf("") }
    var templateDefault by remember { mutableStateOf(true) }
    var lastQueuedCount by remember { mutableStateOf(state.queuedSuccessCount) }

    LaunchedEffect(state.queuedSuccessCount) {
        if (state.queuedSuccessCount > lastQueuedCount) {
            lastQueuedCount = state.queuedSuccessCount
            onQueuedNavigateToQueue()
        }
    }

    val videoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris -> viewModel.onVideosPicked(uris) }

    val thumbPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let(viewModel::onThumbnailPicked) }

    val captionPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(viewModel::onCaptionPicked) }

    if (showChannelPicker) {
        SearchableChannelPickerDialog(
            channels = state.channels,
            selectedChannelId = state.selectedChannelId,
            onSelect = { viewModel.selectChannel(it.channelId) },
            onDismiss = { showChannelPicker = false }
        )
    }

    if (showScheduleDialog) {
        ScheduleDateTimeDialog(
            initialIsoUtc = state.publishAtIsoUtc,
            onConfirmIsoUtc = { viewModel.setScheduleIsoUtc(it) },
            onClear = { viewModel.setScheduleIsoUtc(null) },
            onDismiss = { showScheduleDialog = false }
        )
    }

    if (showDraftsDialog) {
        AlertDialog(
            onDismissRequest = { showDraftsDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Saved Drafts", fontWeight = FontWeight.Bold) },
            text = {
                if (state.drafts.isEmpty()) {
                    Text("No saved drafts yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.drafts.forEach { d ->
                            StudioCard(
                                cornerRadius = 14.dp,
                                containerColor = StudioTheme.tokens.inputSurface,
                                contentPadding = 10.dp,
                                onClick = {
                                    viewModel.loadDraft(d)
                                    showDraftsDialog = false
                                }
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            d.title.ifBlank { "Untitled Draft" },
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            d.privacyStatus.name,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { viewModel.deleteDraft(d.id) }) {
                                        Icon(Icons.Default.Close, contentDescription = "Delete draft")
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showDraftsDialog = false }) { Text("Close") } }
        )
    }

    if (showTemplateDialog) {
        AlertDialog(
            onDismissRequest = { showTemplateDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text(stringResource(R.string.action_save_template), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = templateName,
                        onValueChange = { templateName = it },
                        label = { Text("Template name") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = StudioTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = templateDefault, onCheckedChange = { templateDefault = it })
                        Text("Auto-apply as default for this channel", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showTemplateDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.saveCurrentAsTemplate(templateName, templateDefault)
                    templateName = ""
                    showTemplateDialog = false
                }) {
                    Text(stringResource(R.string.action_save))
                }
            }
        )
    }

    state.duplicateWarning?.let { dup ->
        AlertDialog(
            onDismissRequest = viewModel::dismissDuplicateWarning,
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Possible Duplicate Video", fontWeight = FontWeight.Bold) },
            text = {
                Text("Fast partial hash matched \"${dup.title}\" in ${dup.source}. Queue anyway?")
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDuplicateWarning) { Text(stringResource(R.string.action_cancel)) }
            },
            confirmButton = {
                Button(onClick = { viewModel.attemptQueueUpload(ignoreDuplicate = true) }) {
                    Text(stringResource(R.string.action_upload_anyway))
                }
            }
        )
    }

    state.mobileDataWarning?.let { preflight ->
        AlertDialog(
            onDismissRequest = viewModel::dismissMobileDataWarning,
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("On Mobile Data", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Wi-Fi Only is active. Proceed over mobile data or wait for Wi-Fi?")
                    Text("Mobile (~12 Mbps): ${viewModel.estimator.formatDuration(preflight.estimatedSecondsMobile)}")
                    Text("Wi-Fi (~40 Mbps): ${viewModel.estimator.formatDuration(preflight.estimatedSecondsWifi)}")
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissMobileDataWarning) { Text(stringResource(R.string.action_cancel)) }
            },
            confirmButton = {
                Button(onClick = { viewModel.attemptQueueUpload(ignoreDuplicate = true, overrideMobileData = true) }) {
                    Text(stringResource(R.string.action_use_mobile_data))
                }
            }
        )
    }

    val categoryOptions = remember(state.categories) {
        if (state.categories.isNotEmpty()) state.categories.map { it.categoryId to it.title }
        else MetadataRepository.FALLBACK_CATEGORIES
    }
    val selectedCategoryLabel = categoryOptions.firstOrNull { it.first == state.categoryId }?.second ?: "Category ${state.categoryId}"
    val selectedPlaylistLabel = state.playlists.firstOrNull { it.playlistId == state.playlistId }?.title ?: "None"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Quick Actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "New Upload",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Resumable 256 KB-aligned stream",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HeaderIconPill(Icons.Default.Drafts, "Drafts (${state.drafts.size})") { showDraftsDialog = true }
                    HeaderIconPill(Icons.Default.Save, stringResource(R.string.action_save_draft)) { viewModel.saveAsDraft() }
                    HeaderIconPill(
                        Icons.Default.BookmarkAdd,
                        stringResource(R.string.action_save_template),
                        enabled = state.selectedChannelId != null
                    ) { showTemplateDialog = true }
                }
            }
        }

        if (state.isBusy) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp))) }
        }

        state.statusMessage?.let { msg ->
            item {
                val accent = if (state.isError) StatusRose else StatusEmerald
                Surface(
                    color = accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = viewModel::clearMessage) { Text("OK", fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }

        // Destination Channel Selector
        item {
            StudioCard(
                onClick = if (state.channels.isNotEmpty()) { { showChannelPicker = true } } else null,
                contentPadding = 14.dp
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val ch = state.selectedChannel
                    ChannelAvatar(
                        avatarUrl = ch?.avatarUrl,
                        title = ch?.title ?: "?",
                        sizeDp = 42,
                        ringColor = when {
                            ch == null -> null
                            ch.authState == ChannelAuthState.ACTIVE -> StatusEmerald
                            else -> StatusAmber
                        }
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "DESTINATION CHANNEL",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = ch?.title ?: "Connect a channel first",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (ch?.isBrandAccount == true) {
                        StatusPill("Brand", StatusViolet)
                        Spacer(Modifier.width(6.dp))
                    }
                    Icon(Icons.Default.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        if (state.templates.isNotEmpty()) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.templates.forEach { tpl ->
                        FilterChip(
                            selected = false,
                            onClick = { viewModel.applyTemplate(tpl) },
                            label = { Text(tpl.templateName, style = MaterialTheme.typography.labelMedium) },
                            leadingIcon = { Icon(Icons.Default.AutoAwesome, null, Modifier.size(15.dp)) },
                            shape = RoundedCornerShape(999.dp)
                        )
                    }
                }
            }
        }

        // Video Drop-Zone Card
        item {
            val tokens = StudioTheme.tokens
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                tokens.brandStart.copy(alpha = 0.12f),
                                StatusViolet.copy(alpha = 0.08f)
                            )
                        )
                    )
                    .border(1.2.dp, tokens.brandStart.copy(alpha = 0.35f), RoundedCornerShape(22.dp))
                    .clickable {
                        videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    }
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(tokens.brandGradient),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.VideoCall, null, tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (state.selectedVideos.isEmpty()) stringResource(R.string.action_pick_video)
                            else "Add more videos (${state.selectedVideos.size} selected)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Photo Picker multi-select • Zero full-file copy",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (state.selectedVideos.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.selectedVideos.forEach { sv ->
                        StudioCard(cornerRadius = 16.dp, contentPadding = 12.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TintedIconBadge(Icons.Default.Movie, StatusSky, size = 38.dp)
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sv.meta.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "${viewModel.estimator.formatBytes(sv.meta.sizeBytes)} • ${sv.meta.width}×${sv.meta.height}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (sv.meta.isShortAspectRatio) StatusPill("SHORT 9:16", StatusViolet)
                                        if (sv.meta.isLongerThan15Minutes) StatusPill(">15m", StatusAmber)
                                    }
                                }
                                IconButton(onClick = { viewModel.removeSelectedVideo(sv.meta.uriString) }) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove")
                                }
                            }
                        }
                    }
                    if (state.hasShortsVideo) {
                        StatusPill(stringResource(R.string.shorts_thumb_notice), StatusAmber)
                    }
                    if (state.showUnverifiedLongVideoWarning) {
                        Surface(
                            color = StatusRose.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, StatusRose.copy(alpha = 0.35f)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Warning, null, tint = StatusRose)
                                Spacer(Modifier.width(8.dp))
                                Text("Video >15 min and channel may not be phone-verified.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }

        // 16:9 Thumbnail Studio Card
        item {
            StudioCard(contentPadding = 12.dp) {
                SectionEyebrow("Thumbnail • < 2 MB Auto-Compress", icon = Icons.Default.AddPhotoAlternate)
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(StudioTheme.tokens.inputSurface)
                        .border(1.dp, StudioTheme.tokens.cardBorder, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (!state.thumbnailUri.isNullOrBlank()) {
                        AsyncImage(
                            model = state.thumbnailUri,
                            contentDescription = "Thumbnail preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.AddPhotoAlternate, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(34.dp))
                            Spacer(Modifier.height(4.dp))
                            Text("1280 × 720 recommended", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.56f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = Color.White.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    thumbPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                        ) {
                            Text(
                                text = stringResource(R.string.action_pick_thumbnail),
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                        Surface(
                            color = Color.White.copy(alpha = if (state.selectedVideos.isNotEmpty()) 0.2f else 0.08f),
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = state.selectedVideos.isNotEmpty()) {
                                    viewModel.extractThumbnailFromFirstVideo()
                                }
                        ) {
                            Text(
                                text = stringResource(R.string.action_extract_frame),
                                color = if (state.selectedVideos.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.45f),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }

        // Basics & SEO Card with Live Meters
        item {
            StudioCard {
                SectionEyebrow("Basics & SEO")
                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = state.title,
                    onValueChange = viewModel::updateTitle,
                    label = { Text("Title (${state.title.length}/${UploadMetadataValidator.MAX_TITLE_CHARS})") },
                    isError = state.validation.titleError != null,
                    supportingText = { state.validation.titleError?.let { Text(it) } },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = StudioTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                ModernProgressBar(
                    progress = state.title.length.toFloat() / UploadMetadataValidator.MAX_TITLE_CHARS,
                    brush = if (state.validation.titleError != null) ErrorProgressGradient else SuccessProgressGradient,
                    height = 4.dp
                )

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = state.description,
                    onValueChange = viewModel::updateDescription,
                    label = { Text("Description (${state.validation.descriptionBytes}/${UploadMetadataValidator.MAX_DESCRIPTION_BYTES} B)") },
                    isError = state.validation.descriptionError != null,
                    supportingText = { state.validation.descriptionError?.let { Text(it) } },
                    minLines = 3,
                    maxLines = 8,
                    shape = RoundedCornerShape(14.dp),
                    colors = StudioTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                ModernProgressBar(
                    progress = state.validation.descriptionBytes.toFloat() / UploadMetadataValidator.MAX_DESCRIPTION_BYTES,
                    brush = when {
                        state.validation.descriptionError != null -> ErrorProgressGradient
                        state.validation.descriptionBytes > 4000 -> WarningProgressGradient
                        else -> SuccessProgressGradient
                    },
                    height = 4.dp
                )

                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = state.tagsText,
                    onValueChange = viewModel::updateTagsText,
                    label = { Text("Tags comma-separated (${state.validation.tagsTotalChars}/${UploadMetadataValidator.MAX_TAGS_TOTAL_CHARS})") },
                    isError = state.validation.tagsError != null,
                    supportingText = { state.validation.tagsError?.let { Text(it) } },
                    shape = RoundedCornerShape(14.dp),
                    colors = StudioTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Category, Language, Playlist & Caption
        item {
            StudioCard {
                SectionEyebrow("Distribution & Captions")
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = StudioTheme.tokens.inputSurface,
                        border = BorderStroke(1.dp, StudioTheme.tokens.cardBorder),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).clickable { showCategoryMenu = true }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("CATEGORY", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(selectedCategoryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        }
                        DropdownMenu(expanded = showCategoryMenu, onDismissRequest = { showCategoryMenu = false }) {
                            categoryOptions.forEach { (id, title) ->
                                DropdownMenuItem(
                                    text = { Text(title) },
                                    onClick = { viewModel.updateCategoryId(id); showCategoryMenu = false }
                                )
                            }
                        }
                    }
                    Surface(
                        color = StudioTheme.tokens.inputSurface,
                        border = BorderStroke(1.dp, StudioTheme.tokens.cardBorder),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(0.65f).clickable { showLanguageMenu = true }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("LANGUAGE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(state.defaultLanguage.uppercase(), maxLines = 1, fontWeight = FontWeight.SemiBold)
                        }
                        DropdownMenu(expanded = showLanguageMenu, onDismissRequest = { showLanguageMenu = false }) {
                            val langs = if (state.languages.isNotEmpty()) state.languages.map { it.code to it.name }
                            else listOf("en" to "English", "bn" to "Bangla", "hi" to "Hindi", "es" to "Spanish")
                            langs.forEach { (code, name) ->
                                DropdownMenuItem(
                                    text = { Text("$name ($code)") },
                                    onClick = { viewModel.updateLanguage(code); showLanguageMenu = false }
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = StudioTheme.tokens.inputSurface,
                    border = BorderStroke(1.dp, StudioTheme.tokens.cardBorder),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().clickable { showPlaylistMenu = true }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("PLAYLIST", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(selectedPlaylistLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        }
                        IconButton(onClick = viewModel::refreshPlaylists) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh playlists")
                        }
                    }
                    DropdownMenu(expanded = showPlaylistMenu, onDismissRequest = { showPlaylistMenu = false }) {
                        DropdownMenuItem(text = { Text("None") }, onClick = { viewModel.updatePlaylistId(null); showPlaylistMenu = false })
                        state.playlists.forEach { pl ->
                            DropdownMenuItem(
                                text = { Text("${pl.title} (${pl.itemCount})") },
                                onClick = { viewModel.updatePlaylistId(pl.playlistId); showPlaylistMenu = false }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = if (state.captionUri != null) StatusEmerald.copy(alpha = 0.12f) else StudioTheme.tokens.inputSurface,
                    border = BorderStroke(
                        1.dp,
                        if (state.captionUri != null) StatusEmerald.copy(alpha = 0.35f) else StudioTheme.tokens.cardBorder
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().clickable { captionPicker.launch(arrayOf("*/*")) }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Subtitles,
                            null,
                            tint = if (state.captionUri != null) StatusEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (state.captionUri != null) "Caption Attached — tap to replace"
                            else stringResource(R.string.action_pick_caption),
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }

        // Visibility & Schedule Segmented Selector
        item {
            StudioCard {
                SectionEyebrow("Visibility & Schedule", icon = Icons.Default.CalendarMonth)
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrivacyOptionTile(
                        label = "Public",
                        icon = Icons.Default.Public,
                        selected = state.privacyStatus == PrivacyStatus.PUBLIC,
                        accent = StatusEmerald,
                        onClick = { viewModel.updatePrivacy(PrivacyStatus.PUBLIC) },
                        modifier = Modifier.weight(1f)
                    )
                    PrivacyOptionTile(
                        label = "Unlisted",
                        icon = Icons.Default.VisibilityOff,
                        selected = state.privacyStatus == PrivacyStatus.UNLISTED,
                        accent = StatusAmber,
                        onClick = { viewModel.updatePrivacy(PrivacyStatus.UNLISTED) },
                        modifier = Modifier.weight(1f)
                    )
                    PrivacyOptionTile(
                        label = "Private",
                        icon = Icons.Default.Lock,
                        selected = state.privacyStatus == PrivacyStatus.PRIVATE,
                        accent = StatusViolet,
                        onClick = { viewModel.updatePrivacy(PrivacyStatus.PRIVATE) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = if (!state.publishAtIsoUtc.isNullOrBlank()) StatusViolet.copy(alpha = 0.14f)
                    else StudioTheme.tokens.inputSurface,
                    border = BorderStroke(
                        1.dp,
                        if (!state.publishAtIsoUtc.isNullOrBlank()) StatusViolet.copy(alpha = 0.4f)
                        else StudioTheme.tokens.cardBorder
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().clickable { showScheduleDialog = true }
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CalendarMonth, null, tint = StatusViolet)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (state.publishAtIsoUtc.isNullOrBlank()) "Schedule publish date & time (optional)"
                            else "Scheduled: ${formatLocalSchedule(state.publishAtIsoUtc!!)}",
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                state.validation.scheduleError?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        }

        // Compliance & Disclosures Card
        item {
            StudioCard {
                SectionEyebrow("Compliance & Disclosures", icon = Icons.Default.Shield)
                Spacer(Modifier.height(6.dp))
                ToggleRow("Made for Kids (required)", state.madeForKids, viewModel::updateMadeForKids)
                ToggleRow("Notify subscribers", state.notifySubscribers, viewModel::updateNotifySubscribers)
                ToggleRow("AI / Altered content", state.containsSyntheticMedia, viewModel::updateSyntheticMedia)
                ToggleRow("Paid promotion disclosure", state.hasPaidPromotion, viewModel::updatePaidPromotion)
                ToggleRow("Allow embedding", state.embeddable, viewModel::updateEmbeddable)
                ToggleRow("Show public statistics", state.publicStatsViewable, viewModel::updatePublicStats)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.license == VideoLicense.YOUTUBE,
                        onClick = { viewModel.updateLicense(VideoLicense.YOUTUBE) },
                        label = { Text("Standard") },
                        shape = RoundedCornerShape(999.dp)
                    )
                    FilterChip(
                        selected = state.license == VideoLicense.CREATIVE_COMMONS,
                        onClick = { viewModel.updateLicense(VideoLicense.CREATIVE_COMMONS) },
                        label = { Text("Creative Commons") },
                        shape = RoundedCornerShape(999.dp)
                    )
                }
            }
        }

        // Gradient CTA
        item {
            GradientPrimaryButton(
                text = stringResource(R.string.action_queue_upload),
                icon = Icons.Default.CloudUpload,
                enabled = !state.isBusy,
                height = 56.dp,
                onClick = { viewModel.attemptQueueUpload() },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun HeaderIconPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, StudioTheme.tokens.cardBorder),
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = contentDescription,
                tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun PrivacyOptionTile(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accent.copy(alpha = 0.16f) else StudioTheme.tokens.inputSurface,
        border = BorderStroke(1.dp, if (selected) accent else StudioTheme.tokens.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                icon,
                null,
                tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun formatLocalSchedule(isoUtc: String): String = runCatching {
    Instant.parse(isoUtc)
        .atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z"))
}.getOrDefault(isoUtc)
