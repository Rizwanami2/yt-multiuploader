package com.ytmultiuploader.app.ui.screens.queue

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.ytmultiuploader.app.R
import com.ytmultiuploader.app.data.local.db.entity.UploadQueueEntity
import com.ytmultiuploader.app.domain.model.UploadErrorType
import com.ytmultiuploader.app.domain.model.UploadStatus
import com.ytmultiuploader.app.domain.usecase.EstimateUploadTimeUseCase
import com.ytmultiuploader.app.ui.components.EmptyStatePanel
import com.ytmultiuploader.app.ui.components.ModernProgressBar
import com.ytmultiuploader.app.ui.components.QuotaUsageBanner
import com.ytmultiuploader.app.ui.components.SectionEyebrow
import com.ytmultiuploader.app.ui.components.StatusPill
import com.ytmultiuploader.app.ui.components.StudioCard
import com.ytmultiuploader.app.ui.theme.ActiveProgressGradient
import com.ytmultiuploader.app.ui.theme.ErrorProgressGradient
import com.ytmultiuploader.app.ui.theme.StatusAmber
import com.ytmultiuploader.app.ui.theme.StatusEmerald
import com.ytmultiuploader.app.ui.theme.StatusRose
import com.ytmultiuploader.app.ui.theme.StatusSky
import com.ytmultiuploader.app.ui.theme.StudioTheme
import com.ytmultiuploader.app.ui.theme.SuccessProgressGradient
import com.ytmultiuploader.app.ui.theme.WarningProgressGradient
import java.util.Locale

@Composable
fun QueueScreen(
    onGoToUpload: () -> Unit,
    viewModel: QueueViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val activeCount = state.items.count { it.status.isActive }
    val pendingCount = state.items.count { it.status == UploadStatus.QUEUED || it.status == UploadStatus.PAUSED }
    val doneCount = state.items.count { it.status == UploadStatus.COMPLETED }

    state.mobileDataPrompt?.let { prompt ->
        val remainingBytes = (prompt.item.totalBytes - prompt.item.uploadedBytes).coerceAtLeast(0L)
        AlertDialog(
            onDismissRequest = viewModel::dismissMobileDataPrompt,
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Upload on Mobile Data?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Wi-Fi Only mode is enabled, and you are on a metered connection.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    StudioCard(
                        cornerRadius = 14.dp,
                        containerColor = StudioTheme.tokens.inputSurface,
                        contentPadding = 12.dp
                    ) {
                        Text(
                            "Remaining: ${viewModel.estimator.formatBytes(remainingBytes)}",
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Mobile (~12 Mbps): ${viewModel.estimator.formatDuration(prompt.preflight.estimatedSecondsMobile)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "Wi-Fi (~40 Mbps): ${viewModel.estimator.formatDuration(prompt.preflight.estimatedSecondsWifi)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissMobileDataPrompt) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.resumeOrRetry(prompt.item, forceMobileOverride = true) }) {
                    Text(stringResource(R.string.action_use_mobile_data), fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Studio Hero Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(StudioTheme.tokens.brandGradient),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = stringResource(R.string.nav_queue),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "${state.channelsById.size} channels linked",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (activeCount > 0) {
                    StatusPill(
                        text = "$activeCount LIVE",
                        color = StatusSky,
                        leadingDot = true,
                        pulseDot = true
                    )
                } else if (state.items.any { it.status.isTerminal }) {
                    TextButton(onClick = viewModel::clearFinished) {
                        Text(stringResource(R.string.action_clear_finished), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // Bento KPI Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                KpiMiniTile(
                    label = "Active",
                    value = activeCount.toString(),
                    accent = StatusSky,
                    icon = Icons.Default.CloudUpload,
                    modifier = Modifier.weight(1f)
                )
                KpiMiniTile(
                    label = "Pending",
                    value = pendingCount.toString(),
                    accent = StatusAmber,
                    icon = Icons.Default.Schedule,
                    modifier = Modifier.weight(1f)
                )
                KpiMiniTile(
                    label = "Done",
                    value = doneCount.toString(),
                    accent = StatusEmerald,
                    icon = Icons.Default.CheckCircle,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Animated Quota Gauge Ring
        item { QuotaUsageBanner(quota = state.quota) }

        if (state.items.isNotEmpty()) {
            item {
                Spacer(Modifier.height(2.dp))
                SectionEyebrow(
                    text = "Transfer Pipeline (${state.items.size})",
                    trailing = {
                        if (state.items.any { it.status.isTerminal } && activeCount > 0) {
                            TextButton(onClick = viewModel::clearFinished) {
                                Text(stringResource(R.string.action_clear_finished))
                            }
                        }
                    }
                )
            }
        }

        if (state.items.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Default.CloudUpload,
                    title = stringResource(R.string.empty_queue_title),
                    description = stringResource(R.string.empty_queue_desc),
                    actionLabel = stringResource(R.string.nav_upload),
                    onAction = onGoToUpload
                )
            }
        } else {
            items(state.items, key = { it.id }) { item ->
                UploadQueueCard(
                    item = item,
                    channelTitle = state.channelsById[item.channelId]?.title ?: item.channelId,
                    estimator = viewModel.estimator,
                    onPause = { viewModel.pause(item) },
                    onResume = { viewModel.resumeOrRetry(item) },
                    onCancel = { viewModel.cancel(item) },
                    onDelete = { viewModel.delete(item) }
                )
            }
        }
    }
}

@Composable
private fun KpiMiniTile(
    label: String,
    value: String,
    accent: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    StudioCard(
        modifier = modifier,
        cornerRadius = 18.dp,
        contentPadding = 12.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label.uppercase(Locale.US),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun UploadQueueCard(
    item: UploadQueueEntity,
    channelTitle: String,
    estimator: EstimateUploadTimeUseCase,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    val statusColor = when (item.status) {
        UploadStatus.COMPLETED -> StatusEmerald
        UploadStatus.UPLOADING, UploadStatus.PREPARING, UploadStatus.POST_PROCESSING -> StatusSky
        UploadStatus.PAUSED, UploadStatus.RETRY_WAITING, UploadStatus.QUEUED -> StatusAmber
        UploadStatus.FAILED, UploadStatus.CANCELLED -> StatusRose
    }
    val progressBrush = when (item.status) {
        UploadStatus.COMPLETED -> SuccessProgressGradient
        UploadStatus.FAILED, UploadStatus.CANCELLED -> ErrorProgressGradient
        UploadStatus.PAUSED, UploadStatus.RETRY_WAITING, UploadStatus.QUEUED -> WarningProgressGradient
        else -> ActiveProgressGradient
    }
    val pct = (item.progressFraction * 100f).toInt()
    val speedMb = item.lastSpeedBytesPerSec / (1024.0 * 1024.0)
    val remainingBytes = (item.totalBytes - item.uploadedBytes).coerceAtLeast(0L)
    val eta = estimator.formatDuration(
        estimator.estimateSeconds(remainingBytes, item.lastSpeedBytesPerSec.toDouble())
    )

    StudioCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = if (item.status.isActive) statusColor.copy(alpha = 0.35f)
        else StudioTheme.tokens.cardBorder,
        contentPadding = 15.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "$channelTitle • ${item.privacyStatus.name}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            StatusPill(
                text = item.status.name.replace('_', ' '),
                color = statusColor,
                leadingDot = item.status.isActive,
                pulseDot = item.status == UploadStatus.UPLOADING || item.status == UploadStatus.POST_PROCESSING
            )
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ModernProgressBar(
                progress = item.progressFraction,
                brush = progressBrush,
                height = 8.dp,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "$pct%",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold,
                color = statusColor
            )
        }

        Spacer(Modifier.height(10.dp))

        // 3-Column Telemetry Strip
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = StudioTheme.tokens.inputSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TelemetryChip(
                    icon = Icons.Default.Storage,
                    text = "${estimator.formatBytes(item.uploadedBytes)} / ${estimator.formatBytes(item.totalBytes)}"
                )
                TelemetryChip(
                    icon = Icons.Default.Speed,
                    text = if (item.lastSpeedBytesPerSec > 0L) String.format(Locale.US, "%.1f MB/s", speedMb) else "--"
                )
                TelemetryChip(
                    icon = Icons.Default.Timer,
                    text = if (item.status == UploadStatus.UPLOADING && item.lastSpeedBytesPerSec > 0L) eta
                    else if (item.youtubeVideoId != null) item.processingStatus.name
                    else "--"
                )
            }
        }

        if (!item.errorMessage.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            val errColor = errorColorFor(item.errorType)
            Surface(
                color = errColor.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, errColor.copy(alpha = 0.30f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Default.ErrorOutline, null, tint = errColor, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(
                            text = item.errorType.name.replace('_', ' '),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = errColor
                        )
                        Text(
                            text = item.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (item.status) {
                UploadStatus.UPLOADING, UploadStatus.PREPARING, UploadStatus.QUEUED, UploadStatus.RETRY_WAITING -> {
                    QueueActionPill(stringResource(R.string.action_pause), Icons.Default.Pause, onPause, Modifier.weight(1f))
                    QueueActionPill(stringResource(R.string.action_cancel), Icons.Default.Cancel, onCancel, Modifier.weight(1f), StatusRose)
                }
                UploadStatus.PAUSED -> {
                    QueueActionPill(stringResource(R.string.action_resume), Icons.Default.PlayArrow, onResume, Modifier.weight(1f), StatusEmerald)
                    QueueActionPill(stringResource(R.string.action_delete), Icons.Default.Delete, onDelete, Modifier.weight(1f), StatusRose)
                }
                UploadStatus.FAILED -> {
                    QueueActionPill(stringResource(R.string.action_retry), Icons.Default.Refresh, onResume, Modifier.weight(1f), StatusSky)
                    QueueActionPill(stringResource(R.string.action_delete), Icons.Default.Delete, onDelete, Modifier.weight(1f), StatusRose)
                }
                UploadStatus.COMPLETED, UploadStatus.CANCELLED -> {
                    QueueActionPill(stringResource(R.string.action_delete), Icons.Default.Delete, onDelete, Modifier.fillMaxWidth())
                }
                UploadStatus.POST_PROCESSING -> {
                    Text(
                        text = "Finalizing thumbnail, captions & playlist…",
                        style = MaterialTheme.typography.bodySmall,
                        color = StatusSky
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetryChip(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun QueueActionPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface
) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, StudioTheme.tokens.cardBorderStrong),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        modifier = modifier.height(38.dp)
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, color = tint, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

private fun errorColorFor(type: UploadErrorType): Color = when (type) {
    UploadErrorType.TIMEOUT_RESCHEDULED, UploadErrorType.NO_INTERNET, UploadErrorType.SESSION_EXPIRED -> StatusAmber
    else -> StatusRose
}
