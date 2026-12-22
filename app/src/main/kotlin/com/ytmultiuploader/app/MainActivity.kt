package com.ytmultiuploader.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.ytmultiuploader.app.data.local.prefs.AppPreferences
import com.ytmultiuploader.app.data.repository.AuthManager
import com.ytmultiuploader.app.data.update.AppUpdateManager
import com.ytmultiuploader.app.data.update.AppUpdateState
import com.ytmultiuploader.app.domain.model.DarkThemeMode
import com.ytmultiuploader.app.domain.model.SharePayload
import com.ytmultiuploader.app.ui.navigation.AppNavigation
import com.ytmultiuploader.app.ui.theme.YTMultiUploaderTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject lateinit var appPreferences: AppPreferences
    @Inject lateinit var appUpdateManager: AppUpdateManager
    @Inject lateinit var authManager: AuthManager

    private var pendingSharePayload by mutableStateOf<SharePayload?>(null)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* User choice respected; uploads still run safely. */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        authManager.ensureLocalServerOnline()
        requestPostNotificationsIfNeeded()
        handleIncomingIntent(intent)
        lifecycleScope.launch { appUpdateManager.checkIfDue() }

        setContent {
            val settings by appPreferences.settingsFlow.collectAsState(initial = null)
            val darkTheme = when (settings?.darkThemeMode ?: DarkThemeMode.SYSTEM) {
                DarkThemeMode.SYSTEM -> isSystemInDarkTheme()
                DarkThemeMode.LIGHT -> false
                DarkThemeMode.DARK -> true
            }

            LaunchedEffect(settings?.keepScreenAwakeWhileOpen) {
                if (settings?.keepScreenAwakeWhileOpen == true) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            LaunchedEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                )
            }

            YTMultiUploaderTheme(darkTheme = darkTheme) {
                val updateState by appUpdateManager.state.collectAsState()
                when (val upd = updateState) {
                    is AppUpdateState.UpdateAvailable -> {
                        AlertDialog(
                            onDismissRequest = { appUpdateManager.dismissState() },
                            title = { Text("Update Available (${upd.update.tagName})", fontWeight = FontWeight.Bold) },
                            text = {
                                Text(
                                    upd.update.releaseNotes.take(280).ifBlank {
                                        "A newer GitHub Release is available. Download verifies SHA-256 and exact signing certificate before installing."
                                    }
                                )
                            },
                            dismissButton = {
                                TextButton(onClick = { appUpdateManager.dismissState() }) { Text("Later") }
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = {
                                        lifecycleScope.launch { appUpdateManager.downloadAndVerifyUpdate(upd.update) }
                                    }
                                ) {
                                    Text("Download & Verify", fontWeight = FontWeight.Bold)
                                }
                            }
                        )
                    }
                    is AppUpdateState.Downloading -> {
                        AlertDialog(
                            onDismissRequest = { /* Keep visible during active download */ },
                            title = { Text("Downloading ${upd.update.tagName}…", fontWeight = FontWeight.Bold) },
                            text = {
                                Column {
                                    LinearProgressIndicator(
                                        progress = { (upd.progressPercent / 100f).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text("${upd.progressPercent}% completed")
                                }
                            },
                            confirmButton = {}
                        )
                    }
                    is AppUpdateState.Verifying -> {
                        AlertDialog(
                            onDismissRequest = {},
                            title = { Text("Verifying Safe Update…", fontWeight = FontWeight.Bold) },
                            text = {
                                Column {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    Spacer(Modifier.height(8.dp))
                                    Text("Checking SHA-256 checksum & matching signing certificate…")
                                }
                            },
                            confirmButton = {}
                        )
                    }
                    is AppUpdateState.Error -> {
                        AlertDialog(
                            onDismissRequest = { appUpdateManager.dismissState() },
                            title = { Text("Update Check / Install Notice", fontWeight = FontWeight.Bold) },
                            text = { Text(upd.message) },
                            confirmButton = {
                                TextButton(onClick = { appUpdateManager.dismissState() }) { Text("OK") }
                            }
                        )
                    }
                    is AppUpdateState.ReadyToInstall -> {
                        AlertDialog(
                            onDismissRequest = { appUpdateManager.dismissState() },
                            title = { Text("Safe Update Verified", fontWeight = FontWeight.Bold) },
                            text = {
                                Text("SHA-256 & signing key matched your installed app 100%. Installing ${upd.update.tagName} keeps all channels and encrypted tokens safe.")
                            },
                            dismissButton = {
                                TextButton(onClick = { appUpdateManager.dismissState() }) { Text("Later") }
                            },
                            confirmButton = {
                                TextButton(onClick = { appUpdateManager.launchInstaller(this@MainActivity, upd) }) {
                                    Text("Install Now", fontWeight = FontWeight.Bold)
                                }
                            }
                        )
                    }
                    else -> Unit
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppNavigation(
                        incomingSharePayload = pendingSharePayload,
                        onShareConsumed = { pendingSharePayload = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val data = intent.data
        if (intent.action == Intent.ACTION_VIEW && authManager.isOAuthRedirect(data)) {
            val redirectUri = data ?: return
            lifecycleScope.launch { authManager.handleBrowserRedirect(redirectUri) }
            return
        }
        handleIncomingShareIntent(intent)
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val streamUri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                if (streamUri != null) {
                    pendingSharePayload = SharePayload(
                        videoUris = listOf(streamUri.toString()),
                        suggestedTitle = intent.getStringExtra(Intent.EXTRA_SUBJECT),
                        suggestedDescription = intent.getStringExtra(Intent.EXTRA_TEXT)
                    )
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?.map { it.toString() }
                    .orEmpty()
                if (uris.isNotEmpty()) {
                    pendingSharePayload = SharePayload(
                        videoUris = uris,
                        suggestedTitle = intent.getStringExtra(Intent.EXTRA_SUBJECT),
                        suggestedDescription = intent.getStringExtra(Intent.EXTRA_TEXT)
                    )
                }
            }
        }
    }

    private fun requestPostNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
