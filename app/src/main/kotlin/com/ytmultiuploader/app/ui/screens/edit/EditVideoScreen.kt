package com.ytmultiuploader.app.ui.screens.edit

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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil3.compose.AsyncImage
import com.ytmultiuploader.app.R
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import com.ytmultiuploader.app.domain.validator.UploadMetadataValidator
import com.ytmultiuploader.app.ui.components.GradientPrimaryButton
import com.ytmultiuploader.app.ui.components.ModernProgressBar
import com.ytmultiuploader.app.ui.components.SectionEyebrow
import com.ytmultiuploader.app.ui.components.StudioCard
import com.ytmultiuploader.app.ui.components.StudioTextFieldColors
import com.ytmultiuploader.app.ui.theme.ErrorProgressGradient
import com.ytmultiuploader.app.ui.theme.StatusAmber
import com.ytmultiuploader.app.ui.theme.StatusEmerald
import com.ytmultiuploader.app.ui.theme.StatusRose
import com.ytmultiuploader.app.ui.theme.StatusViolet
import com.ytmultiuploader.app.ui.theme.StudioTheme
import com.ytmultiuploader.app.ui.theme.SuccessProgressGradient

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditVideoScreen(
    videoId: String,
    onBack: () -> Unit,
    viewModel: EditVideoViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(videoId) { viewModel.loadVideo(videoId) }

    val thumbPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> uri?.let(viewModel::onNewThumbnailPicked) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Column {
                        Text("Edit Video", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                        Text(
                            "${state.channelTitle} • ${state.videoId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            state.message?.let { msg ->
                val accent = if (state.isError) StatusRose else StatusEmerald
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                }
            }

            // Thumbnail Studio Card
            StudioCard(contentPadding = 12.dp) {
                SectionEyebrow("Thumbnail • < 2 MB", icon = Icons.Default.AddPhotoAlternate)
                Spacer(Modifier.height(10.dp))
                val previewUri = state.newThumbnailUri ?: state.existingThumbnailUri
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(StudioTheme.tokens.inputSurface)
                        .border(1.dp, StudioTheme.tokens.cardBorder, RoundedCornerShape(16.dp))
                        .clickable {
                            thumbPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (!previewUri.isNullOrBlank()) {
                        AsyncImage(
                            model = previewUri,
                            contentDescription = "Thumbnail",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Default.AddPhotoAlternate, null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Surface(
                        color = Color.Black.copy(alpha = 0.62f),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)
                    ) {
                        Text(
                            "Replace Thumbnail",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            StudioCard {
                SectionEyebrow("Metadata")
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
                    minLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    colors = StudioTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = state.tagsText,
                    onValueChange = viewModel::updateTagsText,
                    label = { Text("Tags (${state.validation.tagsTotalChars}/${UploadMetadataValidator.MAX_TAGS_TOTAL_CHARS})") },
                    isError = state.validation.tagsError != null,
                    supportingText = { state.validation.tagsError?.let { Text(it) } },
                    shape = RoundedCornerShape(14.dp),
                    colors = StudioTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            StudioCard {
                SectionEyebrow("Visibility")
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Triple(PrivacyStatus.PUBLIC, Icons.Default.Public, StatusEmerald),
                        Triple(PrivacyStatus.UNLISTED, Icons.Default.VisibilityOff, StatusAmber),
                        Triple(PrivacyStatus.PRIVATE, Icons.Default.Lock, StatusViolet)
                    ).forEach { (status, icon, accent) ->
                        val selected = state.privacyStatus == status
                        Surface(
                            modifier = Modifier.weight(1f).clickable { viewModel.updatePrivacy(status) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) accent.copy(alpha = 0.16f) else StudioTheme.tokens.inputSurface,
                            border = BorderStroke(1.dp, if (selected) accent else StudioTheme.tokens.cardBorder)
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(icon, null, tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    status.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            GradientPrimaryButton(
                text = if (state.isSaving) "Saving to YouTube…" else stringResource(R.string.action_save),
                icon = Icons.Default.Save,
                enabled = !state.isSaving,
                height = 54.dp,
                onClick = viewModel::saveChanges,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
