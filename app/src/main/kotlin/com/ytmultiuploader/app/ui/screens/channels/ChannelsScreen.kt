package com.ytmultiuploader.app.ui.screens.channels

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
    var showAddDialog by remember { mutableStateOf(false) }
    var showSetupGuide by remember { mutableStateOf(false) }
    var channelToRemove by remember { mutableStateOf<ChannelInfo?>(null) }
    var emailHintInput by remember { mutableStateOf("") }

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

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Connect YouTube Channel", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (state.isBrowserPkceConfigured) {
                            "Opens Google's official sign-in & Brand Account channel picker in Chrome — just like VidIQ. Both access & refresh tokens are encrypted locally via Android Keystore."
                        } else {
                            "To enable VidIQ-style direct browser connect (with Brand Account picker + refresh tokens), add your Android OAuth Client ID (ANDROID_OAUTH_CLIENT_ID) to local.properties / GitHub Secrets and check 'Enable custom URI scheme' in Google Cloud Console."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = emailHintInput,
                        onValueChange = { emailHintInput = it },
                        label = { Text("Google account email (optional hint)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = StudioTextFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (state.isBrowserPkceConfigured) {
                        TextButton(
                            onClick = {
                                showAddDialog = false
                                viewModel.startAddChannel(activity = activity, accountEmailHint = emailHintInput)
                            }
                        ) {
                            Text("Use Play Services fallback instead", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
            confirmButton = {
                Button(onClick = {
                    showAddDialog = false
                    if (state.isBrowserPkceConfigured) {
                        viewModel.connectWithBrowser(activity = activity, loginHintEmail = emailHintInput)
                    } else {
                        viewModel.startAddChannel(activity = activity, accountEmailHint = emailHintInput)
                    }
                }) {
                    Text(if (state.isBrowserPkceConfigured) "Connect via Google" else "Try Play Services")
                }
            }
        )
    }

    if (showSetupGuide) {
        AlertDialog(
            onDismissRequest = { showSetupGuide = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Google Cloud OAuth Checklist", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("1. Enable YouTube Data API v3 in Google Cloud Console.", style = MaterialTheme.typography.bodySmall)
                    Text("2. Create an Android OAuth Client ID with package com.ytmultiuploader.app and this exact SHA-1:", style = MaterialTheme.typography.bodySmall)
                    if (state.installedSha1.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = StudioTheme.tokens.inputSurface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(state.installedSha1, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                TextButton(onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("SHA-1", state.installedSha1))
                                    Toast.makeText(context, "SHA-1 copied!", Toast.LENGTH_SHORT).show()
                                }) {
                                    Text("Copy SHA-1")
                                }
                            }
                        }
                    }
                    Text("3. Request scopes: youtube.upload & youtube.force-ssl.", style = MaterialTheme.typography.bodySmall)
                    Text("4. Testing mode tokens expire every 7 days (max 100 test users). Publish app for long-lived personal access.", style = MaterialTheme.typography.bodySmall)
                    Text("5. Never embed client secrets in APK. Back up your release keystore in Google Drive/Email.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { showSetupGuide = false }) { Text("Got it", fontWeight = FontWeight.Bold) }
            }
        )
    }

    channelToRemove?.let { ch ->
        AlertDialog(
            onDismissRequest = { channelToRemove = null },
            shape = RoundedCornerShape(24.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Remove ${ch.title}?", fontWeight = FontWeight.Bold) },
            text = { Text("This revokes the OAuth token with Google and removes queued items for this channel.") },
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, StudioTheme.tokens.cardBorder)
                    ) {
                        IconButton(onClick = { showSetupGuide = true }, modifier = Modifier.size(42.dp)) {
                            Icon(Icons.Default.Info, contentDescription = "OAuth guide", modifier = Modifier.size(20.dp))
                        }
                    }
                    GradientPrimaryButton(
                        text = "Add",
                        icon = Icons.Default.Add,
                        enabled = !state.isAuthorizing,
                        height = 42.dp,
                        onClick = { showAddDialog = true }
                    )
                }
            }
        }

        // Security Pill
        item {
            Surface(
                color = StatusEmerald.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, StatusEmerald.copy(alpha = 0.25f)),
                shape = RoundedCornerShape(999.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Lock, null, tint = StatusEmerald, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Tokens encrypted with Android Keystore AES-256-GCM",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusEmerald,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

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

        if (state.channels.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Default.Groups,
                    title = stringResource(R.string.empty_channels_title),
                    description = stringResource(R.string.empty_channels_desc),
                    actionLabel = stringResource(R.string.action_add_channel),
                    onAction = { showAddDialog = true }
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
                                    ch.googleAccountEmail
                                ).joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPill(
                                    text = if (isActive) "ACTIVE" else "RE-AUTH",
                                    color = if (isActive) StatusEmerald else StatusAmber,
                                    leadingDot = true,
                                    pulseDot = !isActive
                                )
                                if (ch.isBrandAccount) StatusPill("BRAND", StatusViolet)
                                if (ch.hasRefreshToken) StatusPill("OFFLINE", MaterialTheme.colorScheme.primary)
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
                            onClick = {
                                if (state.isBrowserPkceConfigured) {
                                    viewModel.connectWithBrowser(activity = activity, loginHintEmail = ch.googleAccountEmail)
                                } else {
                                    viewModel.startAddChannel(activity = activity, accountEmailHint = ch.googleAccountEmail)
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, StudioTheme.tokens.cardBorderStrong),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f).height(36.dp)
                        ) {
                            Icon(Icons.Default.Refresh, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.action_reauth), style = MaterialTheme.typography.labelSmall)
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
