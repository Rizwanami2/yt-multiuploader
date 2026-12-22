package com.ytmultiuploader.app.ui.screens.settings

import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Wifi
import com.ytmultiuploader.app.BuildConfig
import com.ytmultiuploader.app.data.update.AppUpdateState
import com.ytmultiuploader.app.ui.components.ModernProgressBar
import com.ytmultiuploader.app.ui.theme.ActiveProgressGradient
import com.ytmultiuploader.app.ui.theme.StatusRose
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.ytmultiuploader.app.R
import com.ytmultiuploader.app.domain.model.AppLanguage
import com.ytmultiuploader.app.domain.model.DarkThemeMode
import com.ytmultiuploader.app.domain.model.PrivacyStatus
import com.ytmultiuploader.app.ui.components.GradientPrimaryButton
import com.ytmultiuploader.app.ui.components.QuotaUsageBanner
import com.ytmultiuploader.app.ui.components.SearchableChannelPickerDialog
import com.ytmultiuploader.app.ui.components.SectionEyebrow
import com.ytmultiuploader.app.ui.components.StatusPill
import com.ytmultiuploader.app.ui.components.StudioCard
import com.ytmultiuploader.app.ui.components.StudioTextFieldColors
import com.ytmultiuploader.app.ui.components.TintedIconBadge
import com.ytmultiuploader.app.ui.theme.StatusAmber
import com.ytmultiuploader.app.ui.theme.StatusEmerald
import com.ytmultiuploader.app.ui.theme.StatusSky
import com.ytmultiuploader.app.ui.theme.StatusViolet
import com.ytmultiuploader.app.ui.theme.StudioTheme

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var showDefaultChannelPicker by remember { mutableStateOf(false) }
    var webClientIdInput by remember(state.settings.webClientId) { mutableStateOf(state.settings.webClientId) }
    var proxyUrlInput by remember(state.settings.tokenExchangeEndpoint) { mutableStateOf(state.settings.tokenExchangeEndpoint) }
    var githubPatInput by remember { mutableStateOf("") }

    val pm = remember { context.getSystemService(PowerManager::class.java) }
    val isBatteryExempt = pm?.isIgnoringBatteryOptimizations(context.packageName) == true

    if (showDefaultChannelPicker) {
        SearchableChannelPickerDialog(
            channels = state.channels,
            selectedChannelId = state.settings.defaultChannelId,
            onSelect = { viewModel.setDefaultChannel(it.channelId) },
            onDismiss = { showDefaultChannelPicker = false }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text(
                    text = stringResource(R.string.nav_settings),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Studio preferences, language & security",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item { QuotaUsageBanner(quota = state.quota) }

        // Safe GitHub Auto-Update & Signing Integrity Card
        item {
            StudioCard {
                SectionEyebrow("Safe GitHub Auto-Update", icon = Icons.Default.SystemUpdate)
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Source: github.com/${state.repoPath}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusPill("CERT LOCKED", StatusEmerald)
                }

                if (state.installedCertSha256.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = StudioTheme.tokens.inputSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.VerifiedUser, null, tint = StatusEmerald)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    "Pinned Signing Cert SHA-256",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = StatusEmerald
                                )
                                Text(
                                    state.installedCertSha256.take(35) + "…",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-check GitHub Releases", fontWeight = FontWeight.SemiBold)
                        Text(
                            "Verifies SHA-256 & exact signing key before install",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.settings.autoUpdateCheckEnabled,
                        onCheckedChange = viewModel::setAutoUpdateCheckEnabled
                    )
                }

                Spacer(Modifier.height(10.dp))
                when (val upd = state.updateState) {
                    AppUpdateState.Idle -> {
                        OutlinedButton(
                            onClick = viewModel::checkForUpdateNow,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, StudioTheme.tokens.cardBorderStrong),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Check for Updates", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    AppUpdateState.Checking -> {
                        ModernProgressBar(progress = 0.5f, brush = ActiveProgressGradient, height = 6.dp)
                        Spacer(Modifier.height(6.dp))
                        Text("Checking GitHub Releases…", style = MaterialTheme.typography.bodySmall)
                    }
                    AppUpdateState.UpToDate -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = StatusEmerald.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "You are on the latest release (v${BuildConfig.VERSION_NAME}).",
                                color = StatusEmerald,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = viewModel::checkForUpdateNow, modifier = Modifier.fillMaxWidth()) {
                            Text("Check Again")
                        }
                    }
                    is AppUpdateState.UpdateAvailable -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = StatusSky.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, StatusSky.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("New version: ${upd.update.tagName}", fontWeight = FontWeight.Bold, color = StatusSky)
                                if (upd.update.releaseNotes.isNotBlank()) {
                                    Text(
                                        upd.update.releaseNotes.take(240),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                GradientPrimaryButton(
                                    text = "Download & Verify ${upd.update.tagName}",
                                    height = 44.dp,
                                    onClick = { viewModel.downloadAndVerify(upd.update) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                    is AppUpdateState.Downloading -> {
                        ModernProgressBar(
                            progress = upd.progressPercent / 100f,
                            brush = ActiveProgressGradient,
                            height = 8.dp
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Downloading ${upd.update.tagName}: ${upd.progressPercent}%",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    is AppUpdateState.Verifying -> {
                        ModernProgressBar(progress = 1f, brush = ActiveProgressGradient, height = 6.dp)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Verifying SHA-256 & signing certificate match…",
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusSky
                        )
                    }
                    is AppUpdateState.ReadyToInstall -> {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = StatusEmerald.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, StatusEmerald.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "Verified Safe Update Ready (${upd.update.tagName})",
                                    fontWeight = FontWeight.Bold,
                                    color = StatusEmerald
                                )
                                Text(
                                    "Signing cert & SHA-256 matched 100%. Local DB & tokens stay intact.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                GradientPrimaryButton(
                                    text = "Install Safe Update",
                                    height = 44.dp,
                                    onClick = { viewModel.installVerifiedUpdate(context, upd) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                    is AppUpdateState.Error -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = StatusRose.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, StatusRose.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                upd.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusRose,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = viewModel::checkForUpdateNow, modifier = Modifier.fillMaxWidth()) {
                            Text("Retry Check")
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = githubPatInput,
                    onValueChange = { githubPatInput = it },
                    label = { Text("GitHub read-only token (only if repo is private)") },
                    placeholder = {
                        Text(if (state.settings.encryptedGithubPat.isNotBlank()) "Saved (encrypted)" else "github_pat_...")
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = StudioTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        viewModel.saveGithubPat(githubPatInput)
                        githubPatInput = ""
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (githubPatInput.isBlank()) "Clear Saved Token" else "Save Encrypted Token")
                }
            }
        }

        // Upload Defaults Group
        item {
            StudioCard {
                SectionEyebrow("Upload Engine Defaults", icon = Icons.Default.Speed)
                Spacer(Modifier.height(10.dp))

                val defaultChName = state.channels.firstOrNull { it.channelId == state.settings.defaultChannelId }?.title ?: "None"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = state.channels.isNotEmpty()) { showDefaultChannelPicker = true }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TintedIconBadge(Icons.Default.Lock, StatusViolet)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Default Channel", fontWeight = FontWeight.SemiBold)
                        Text(defaultChName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Spacer(Modifier.height(6.dp))
                Text("Default Visibility", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                SegmentedOptionRow(
                    options = PrivacyStatus.entries.map { it.name },
                    selectedIndex = PrivacyStatus.entries.indexOf(state.settings.defaultPrivacy),
                    onSelect = { viewModel.setDefaultPrivacy(PrivacyStatus.entries[it]) }
                )

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TintedIconBadge(Icons.Default.Wifi, StatusSky)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Wi-Fi Only Default", fontWeight = FontWeight.SemiBold)
                        Text("Warns with ETA on mobile data", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = state.settings.wifiOnlyDefault, onCheckedChange = viewModel::setWifiOnlyDefault)
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TintedIconBadge(Icons.Default.BatteryChargingFull, StatusEmerald)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Keep App Awake & Online", fontWeight = FontWeight.SemiBold)
                        Text("Keeps screen & local server active while app is open", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = state.settings.keepScreenAwakeWhileOpen,
                        onCheckedChange = viewModel::setKeepScreenAwakeWhileOpen
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Chunk Size", fontWeight = FontWeight.SemiBold)
                    StatusPill("${state.settings.chunkSizeMb} MB", StatusSky)
                }
                Slider(
                    value = state.settings.chunkSizeMb.toFloat(),
                    onValueChange = { viewModel.setChunkSizeMb(((it.toInt() + 2) / 4) * 4) },
                    valueRange = 4f..32f,
                    steps = 6
                )
            }
        }

        // Appearance & Localization
        item {
            StudioCard {
                SectionEyebrow("Appearance & Language", icon = Icons.Default.DarkMode)
                Spacer(Modifier.height(10.dp))
                SegmentedOptionRow(
                    options = DarkThemeMode.entries.map { it.name },
                    selectedIndex = DarkThemeMode.entries.indexOf(state.settings.darkThemeMode),
                    onSelect = { viewModel.setDarkThemeMode(DarkThemeMode.entries[it]) }
                )
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TintedIconBadge(Icons.Default.Language, StatusEmerald, size = 32.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("App Language", fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(8.dp))
                SegmentedOptionRow(
                    options = listOf("English", "বাংলা (Bangla)"),
                    selectedIndex = if (state.settings.language == AppLanguage.ENGLISH) 0 else 1,
                    onSelect = {
                        viewModel.setLanguage(if (it == 0) AppLanguage.ENGLISH else AppLanguage.BANGLA)
                    }
                )
            }
        }

        // Background Reliability Card
        item {
            val accent = if (isBatteryExempt) StatusEmerald else StatusAmber
            StudioCard(borderColor = accent.copy(alpha = 0.35f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TintedIconBadge(Icons.Default.BatteryChargingFull, accent)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.battery_opt_title), fontWeight = FontWeight.Bold)
                        Text(
                            if (isBatteryExempt) "Battery optimization disabled (Optimal)"
                            else stringResource(R.string.battery_opt_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!isBatteryExempt) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            val intent = Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}")
                            )
                            runCatching { context.startActivity(intent) }
                                .onFailure {
                                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                }
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.action_disable_battery_opt), color = accent, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Optional Offline Proxy & Security Summary
        item {
            StudioCard {
                SectionEyebrow("Security & Optional Proxy", icon = Icons.Default.Security)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Leave blank for direct Android GIS AuthorizationClient (zero backend, zero secrets). Fill only if using your own HTTPS token-exchange proxy for raw refresh tokens.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = webClientIdInput,
                    onValueChange = { webClientIdInput = it },
                    label = { Text("Web OAuth Client ID (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = StudioTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = proxyUrlInput,
                    onValueChange = { proxyUrlInput = it },
                    label = { Text("HTTPS Exchange Endpoint (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = StudioTextFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                GradientPrimaryButton(
                    text = stringResource(R.string.action_save),
                    height = 46.dp,
                    onClick = { viewModel.setOfflineProxyConfig(webClientIdInput, proxyUrlInput) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StudioTheme.tokens.inputSurface
                ) {
                    Text(
                        "allowBackup=\"false\" • DB excluded from backup • Keystore AES-256-GCM tokens. Back up your release keystore in Google Drive/Email!",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SegmentedOptionRow(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = StudioTheme.tokens.inputSurface,
        border = BorderStroke(1.dp, StudioTheme.tokens.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEachIndexed { idx, label ->
                val selected = idx == selectedIndex
                Surface(
                    modifier = Modifier.weight(1f).clickable { onSelect(idx) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
    }
}
