package com.ytmultiuploader.app.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.ytmultiuploader.app.R
import com.ytmultiuploader.app.domain.model.SharePayload
import com.ytmultiuploader.app.ui.screens.channels.ChannelsScreen
import com.ytmultiuploader.app.ui.screens.edit.EditVideoScreen
import com.ytmultiuploader.app.ui.screens.history.HistoryScreen
import com.ytmultiuploader.app.ui.screens.queue.QueueScreen
import com.ytmultiuploader.app.ui.screens.settings.SettingsScreen
import com.ytmultiuploader.app.ui.screens.upload.UploadFormScreen
import com.ytmultiuploader.app.ui.screens.upload.UploadFormViewModel
import com.ytmultiuploader.app.ui.theme.StudioTheme

enum class MainTab(
    @param:StringRes val labelRes: Int,
    val icon: ImageVector
) {
    QUEUE(R.string.nav_queue, Icons.Default.Layers),
    CHANNELS(R.string.nav_channels, Icons.Default.Groups),
    UPLOAD(R.string.nav_upload, Icons.Default.Add),
    HISTORY(R.string.nav_history, Icons.Default.History),
    SETTINGS(R.string.nav_settings, Icons.Default.Tune)
}

@Composable
fun AppNavigation(
    incomingSharePayload: SharePayload?,
    onShareConsumed: () -> Unit
) {
    var activeTab by rememberSaveable { mutableStateOf(MainTab.QUEUE) }
    var editingVideoId by rememberSaveable { mutableStateOf<String?>(null) }
    val uploadViewModel: UploadFormViewModel = hiltViewModel()

    LaunchedEffect(incomingSharePayload) {
        if (incomingSharePayload != null && incomingSharePayload.videoUris.isNotEmpty()) {
            editingVideoId = null
            activeTab = MainTab.UPLOAD
            uploadViewModel.ingestSharePayload(incomingSharePayload)
            onShareConsumed()
        }
    }

    val currentEditId = editingVideoId
    if (currentEditId != null) {
        EditVideoScreen(
            videoId = currentEditId,
            onBack = { editingVideoId = null }
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        AnimatedContent(
            targetState = activeTab,
            transitionSpec = {
                (fadeIn(animationSpec = tween(220)) + slideInVertically(tween(220)) { it / 28 }) togetherWith
                    fadeOut(animationSpec = tween(150))
            },
            label = "tabTransition",
            modifier = Modifier.fillMaxSize()
        ) { tab ->
            when (tab) {
                MainTab.QUEUE -> QueueScreen(onGoToUpload = { activeTab = MainTab.UPLOAD })
                MainTab.CHANNELS -> ChannelsScreen()
                MainTab.UPLOAD -> UploadFormScreen(
                    onQueuedNavigateToQueue = { activeTab = MainTab.QUEUE },
                    viewModel = uploadViewModel
                )
                MainTab.HISTORY -> HistoryScreen(onEditVideo = { editingVideoId = it })
                MainTab.SETTINGS -> SettingsScreen()
            }
        }

        FloatingStudioDock(
            activeTab = activeTab,
            onSelectTab = { activeTab = it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        )
    }
}

@Composable
private fun FloatingStudioDock(
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = StudioTheme.tokens
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(68.dp),
        shape = RoundedCornerShape(34.dp),
        color = tokens.dockSurface,
        border = BorderStroke(1.dp, tokens.cardBorderStrong),
        shadowElevation = if (tokens.isDark) 18.dp else 12.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            MainTab.entries.forEach { tab ->
                val isSelected = tab == activeTab
                val isUpload = tab == MainTab.UPLOAD
                val scale by animateFloatAsState(
                    targetValue = if (isSelected) 1.06f else 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    ),
                    label = "dockScale"
                )
                val interaction = remember { MutableInteractionSource() }

                if (isUpload) {
                    Box(
                        modifier = Modifier
                            .scale(if (isSelected) 1.08f else 1f)
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(tokens.brandGradient)
                            .clickable(interactionSource = interaction, indication = null) {
                                onSelectTab(tab)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = stringResource(tab.labelRes),
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .scale(scale)
                            .clip(RoundedCornerShape(22.dp))
                            .clickable(interactionSource = interaction, indication = null) {
                                onSelectTab(tab)
                            }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    else Color.Transparent
                                )
                                .padding(horizontal = 14.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = stringResource(tab.labelRes),
                                tint = if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(tab.labelRes),
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
