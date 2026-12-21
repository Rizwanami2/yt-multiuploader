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
import androidx.compose.material.icons.filled.Wifi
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
                    onValueChange = { viewModel.setChunkSizeMb(it.toInt()) },
                    valueRange = 4f..16f,
                    steps = 11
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
