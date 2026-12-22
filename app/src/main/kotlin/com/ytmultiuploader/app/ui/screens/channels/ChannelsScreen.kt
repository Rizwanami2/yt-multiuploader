package com.ytmultiuploader.app.ui.screens.channels

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.ytmultiuploader.app.R
import com.ytmultiuploader.app.domain.model.ChannelAuthState
import com.ytmultiuploader.app.domain.model.ChannelInfo
import com.ytmultiuploader.app.ui.components.ChannelAvatar
import com.ytmultiuploader.app.ui.components.EmptyStatePanel
import com.ytmultiuploader.app.ui.components.GradientPrimaryButton
import com.ytmultiuploader.app.ui.components.SectionEyebrow
import com.ytmultiuploader.app.ui.components.StatusPill
import com.ytmultiuploader.app.ui.components.StudioCard
import com.ytmultiuploader.app.ui.components.StudioTextFieldColors
import com.ytmultiuploader.app.ui.theme.StatusAmber
import com.ytmultiuploader.app.ui.theme.StatusEmerald
import com.ytmultiuploader.app.ui.theme.StatusRose
import com.ytmultiuploader.app.ui.theme.StatusViolet
import com.ytmultiuploader.app.ui.theme.StudioTheme
import java.util.Locale

@Composable
fun ChannelsScreen(
    viewModel: ChannelsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    var showManualPaste by remember { mutableStateOf(false) }
    var manualClientId by remember { mutableStateOf("") }
    var manualClientSecret by remember { mutableStateOf("") }
    var channelToRemove by remember { mutableStateOf<ChannelInfo?>(null) }

    val jsonPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(viewModel::importClientSecretJson) }

    val authLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { activityResult ->
        viewModel.onAuthorizationResult(
            activity = activity,
            data = activityResult.data,
            resultCode = activityResult.resultCode
        )
    }

    LaunchedEffect(state.pendingResolution) {
        val pending = state.pendingResolution ?: return@LaunchedEffect
        viewModel.consumePendingResolution()
        runCatching {
            authLauncher.launch(IntentSenderRequest.Builder(pending).build())
        }.onFailure { err ->
            viewModel.onLaunchFailed(err.message)
        }
    }

    channelToRemove?.let { ch ->
        AlertDialog(
            onDismissRequest = { channelToRemove = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Remove ${ch.title}?", fontWeight = FontWeight.Bold) },
            text = { Text("Removes this channel and its queued items from the app.") },
            dismissButton = {
                TextButton(onClick = { channelToRemove = null }) { Text(stringResource(R.string.action_cancel)) }
            },
            confirmButton = {
                TextButton(onClick = {
                    channelToRemove = null
                    viewModel.removeChannel(ch.channelId)
                }) {
                    Text(stringResource(R.string.action_remove), color = StatusRose, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.nav_channels),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "${state.channels.size} connected • Unlimited",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusPill(
                    text = if (state.isLocalServerOnline) "LOCAL :${state.localServerPort}" else "OFFLINE",
                    color = if (state.isLocalServerOnline) StatusEmerald else StatusAmber,
                    leadingDot = true,
                    pulseDot = state.isLocalServerOnline
                )
            }
        }

        // VidIQ-Style 1-Tap Connect Card
        item {
            val isReady = state.isBrowserPkceConfigured || state.hasDesktopOAuthConfig
            StudioCard(
                borderColor = if (isReady) StatusEmerald.copy(alpha = 0.35f)
                else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            ) {
                if (isReady) {
                    SectionEyebrow("Connect YouTube (VidIQ Style)", accent = StatusEmerald)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "1 tap opens Google sign-in & Brand Account channel picker directly in Chrome. Auto-refreshes forever.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    GradientPrimaryButton(
                        text = if (state.isAuthorizing) "Waiting for Google…" else "Connect YouTube Channel",
                        icon = Icons.Default.Add,
                        enabled = !state.isAuthorizing,
                        height = 50.dp,
                        onClick = { viewModel.connectSimple(activity) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (state.hasDesktopOAuthConfig && !state.isBrowserPkceConfigured) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Client: ${state.desktopClientIdPreview}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = viewModel::clearDesktopCredentials) {
                                Text("Change JSON", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                } else {
                    SectionEyebrow("1-Time OAuth Client Missing")
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Add ANDROID_OAUTH_CLIENT_ID when building the APK for pure 1-tap VidIQ-style connect (zero setup in app), OR import Desktop client_secret.json below:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    GradientPrimaryButton(
                        text = "Import client_secret.json",
                        icon = Icons.Default.UploadFile,
                        height = 50.dp,
                        onClick = { jsonPicker.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(6.dp))
                    TextButton(
                        onClick = { showManualPaste = !showManualPaste },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text(if (showManualPaste) "Hide manual paste" else "Or paste Client ID & Secret")
                    }
                    if (showManualPaste) {
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = manualClientId,
                            onValueChange = { manualClientId = it },
                            label = { Text("Desktop Client ID (.apps.googleusercontent.com)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = StudioTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = manualClientSecret,
                            onValueChange = { manualClientSecret = it },
                            label = { Text("Client Secret (GOCSPX-...)") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = StudioTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                viewModel.saveManualDesktopCredentials(manualClientId, manualClientSecret)
                                manualClientId = ""
                                manualClientSecret = ""
                                showManualPaste = false
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Save & Ready to Connect", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        state.message?.let { msg ->
            item {
                val accent = if (state.isError) StatusRose else StatusEmerald
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = viewModel::clearMessage) { Text("OK") }
                    }
                }
            }
        }

        if (state.channels.isNotEmpty()) {
            item {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::updateSearch,
                    placeholder = { Text("Search name, @handle, email…") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(999.dp),
                    colors = StudioTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (state.channels.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Default.Groups,
                    title = stringResource(R.string.empty_channels_title),
                    description = "Import your Desktop client_secret.json once above, then connect unlimited channels in 1 tap."
                )
            }
        } else {
            items(state.channels, key = { it.channelId }) { ch ->
                val isDefault = ch.channelId == state.defaultChannelId
                val isActive = ch.authState == ChannelAuthState.ACTIVE
                StudioCard(
                    borderColor = if (isDefault) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                    else StudioTheme.tokens.cardBorder,
                    contentPadding = 14.dp
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ChannelAvatar(
                            avatarUrl = ch.avatarUrl,
                            title = ch.title,
                            sizeDp = 46,
                            ringColor = if (isActive) StatusEmerald else StatusAmber
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ch.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = listOfNotNull(
                                    ch.handle,
                                    ch.subscriberCount?.let { "${formatCompactCount(it)} subs" },
                                    ch.googleAccountEmail.takeIf { it.isNotBlank() }
                                ).joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPill(
                                    text = if (isActive) "ONLINE" else "RECONNECT",
                                    color = if (isActive) StatusEmerald else StatusAmber,
                                    leadingDot = true,
                                    pulseDot = !isActive
                                )
                                if (ch.isBrandAccount) StatusPill("BRAND", StatusViolet)
                                if (ch.hasRefreshToken) StatusPill("AUTO-REFRESH", MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.setDefaultChannel(ch.channelId) },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isDefault) StatusAmber.copy(alpha = 0.55f) else StudioTheme.tokens.cardBorderStrong
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f).height(36.dp)
                        ) {
                            Icon(
                                if (isDefault) Icons.Default.Star else Icons.Default.StarBorder,
                                null,
                                tint = if (isDefault) StatusAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (isDefault) "Default" else "Set Default", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { viewModel.connectSimple(activity, ch.googleAccountEmail) },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, StudioTheme.tokens.cardBorderStrong),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f).height(36.dp)
                        ) {
                            Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reconnect", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { channelToRemove = ch },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, StatusRose.copy(alpha = 0.4f)),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Icon(Icons.Default.Delete, null, tint = StatusRose, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

private fun formatCompactCount(count: Long): String = when {
    count >= 1_000_000L -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
    count >= 1_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0)
    else -> count.toString()
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
