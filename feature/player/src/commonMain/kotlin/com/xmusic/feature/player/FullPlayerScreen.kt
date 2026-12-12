package com.xmusic.feature.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.component.XMusicQualityPickerDialog
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import com.xmusic.core.player.SleepTimerPreset
import com.xmusic.core.player.SleepTimerState

/**
 * 全屏播放详情页（柔和氛围渐变 + 旋转黑胶唱片 / 沉浸式歌词双态 + 5 键主控栏）。
 */
@Composable
fun FullPlayerScreen(
    state: PlayerUiState,
    sleepTimerState: SleepTimerState,
    onSleepTimerPreset: (SleepTimerPreset) -> Unit,
    onCancelSleepTimer: () -> Unit,
    vinylRotationDegrees: Float = 0f,
    isFavorite: Boolean = false,
    coverModifier: Modifier = Modifier,
    controlsModifier: Modifier = Modifier,
    onCollapse: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipToNext: () -> Unit,
    onSkipToPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekToLyricLine: (Int) -> Unit,
    onNudgeLyricOffset: (Long) -> Unit,
    onResetLyricOffset: () -> Unit,
    onCyclePlaybackMode: () -> Unit,
    onSelectQuality: (AudioQuality) -> Unit,
    onToggleLyricsView: () -> Unit,
    onToggleFavorite: (Track) -> Unit = {},
    onOpenFavoriteCategories: (Track) -> Unit = {},
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playback = state.playback
    val track = playback.currentTrack ?: return
    val isPlaying = playback.status == PlaybackStatus.PLAYING
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    val sleepTimerStatus = sleepTimerState.displayStatus()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 10.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 顶部 44.dp 收起与音质栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onCollapse) {
                    Icon(
                        imageVector = XMusicIcons.KeyboardArrowDown,
                        contentDescription = "收起播放页",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Text(
                    text = "${track.platform.displayName} · ${playback.currentQuality.displayName}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { showSleepTimerDialog = true },
                        modifier = Modifier.semantics { selected = sleepTimerState.isActive }
                    ) {
                        Icon(
                            imageVector = XMusicIcons.History,
                            contentDescription = "睡眠定时，$sleepTimerStatus",
                            tint = if (sleepTimerState.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.height(28.dp).clip(CircleShape).clickable { showQualityDialog = true }
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                            Text(
                                text = "${playback.currentQuality.shortLabel()} ▾",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // 中央主舞台：黑胶唱盘态 <-> 歌词态平滑切换
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                AnimatedContent(
                    targetState = state.showLyrics,
                    transitionSpec = {
                        (fadeIn(tween(240)) + scaleIn(initialScale = 0.98f, animationSpec = tween(240)))
                            .togetherWith(fadeOut(tween(180)))
                    },
                    label = "playerStage"
                ) { showLyrics ->
                    if (showLyrics) {
                        PlayerLyricsSection(
                            track = track,
                            lyricLines = state.lyricLines,
                            activeLyricIndex = state.activeLyricIndex,
                            lyricOffsetMs = state.lyricOffsetMs,
                            isLyricLoading = state.isLyricLoading,
                            lyricError = state.lyricError,
                            onSeekToLyricLine = onSeekToLyricLine,
                            onNudgeLyricOffset = onNudgeLyricOffset,
                            onResetLyricOffset = onResetLyricOffset,
                            onSwitchToVinyl = onToggleLyricsView
                        )
                    } else {
                        PlayerVinylSection(
                            track = track,
                            isPlaying = isPlaying,
                            isFavorite = isFavorite,
                            vinylRotationDegrees = vinylRotationDegrees,
                            lyricLines = state.lyricLines,
                            activeLyricIndex = state.activeLyricIndex,
                            coverModifier = coverModifier,
                            onToggleFavorite = { onToggleFavorite(track) },
                            onLongClickFavorite = { onOpenFavoriteCategories(track) },
                            onSwitchToLyrics = onToggleLyricsView
                        )
                    }
                }
            }

            // 底部 5 键主控栏
            Box(modifier = controlsModifier.padding(top = 6.dp, bottom = 8.dp)) {
                PlayerControlsSection(
                    playback = playback,
                    onTogglePlayPause = onTogglePlayPause,
                    onSkipToNext = onSkipToNext,
                    onSkipToPrevious = onSkipToPrevious,
                    onSeekTo = onSeekTo,
                    onCyclePlaybackMode = onCyclePlaybackMode,
                    onOpenQueue = onOpenQueue
                )
                PlaybackErrorBar(state.playbackNotice)
            }
        }
    }

    if (showQualityDialog) {
        val availableQualities = track.availableQualities.ifEmpty { AudioQuality.entries }
        XMusicQualityPickerDialog(
            currentQuality = playback.currentQuality,
            availableQualities = availableQualities,
            onSelectQuality = onSelectQuality,
            onDismiss = { showQualityDialog = false }
        )
    }
    if (showSleepTimerDialog) {
        AlertDialog(
            onDismissRequest = { showSleepTimerDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(22.dp),
            title = { Text("睡眠定时", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(sleepTimerStatus, style = MaterialTheme.typography.bodySmall)
                    Column(
                        modifier = Modifier.selectableGroup(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SleepTimerPreset.entries.chunked(2).forEach { presets ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                presets.forEach { preset ->
                                    SleepTimerOptionCard(
                                        label = preset.displayLabel(),
                                        selected = preset == sleepTimerState.preset,
                                        onClick = { onSleepTimerPreset(preset) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSleepTimerDialog = false }) { Text("完成") } },
            dismissButton = {
                if (sleepTimerState.isActive) {
                    TextButton(onClick = onCancelSleepTimer) { Text("取消定时") }
                }
            }
        )
    }
}

@Composable
private fun SleepTimerOptionCard(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(if (selected) colors.primaryContainer else colors.surfaceContainerLow)
            .border(1.dp, if (selected) colors.primary else Color.Transparent, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) colors.onPrimaryContainer else colors.onSurface
        )
        if (selected) {
            Spacer(Modifier.width(6.dp))
            Box(
                modifier = Modifier.size(16.dp).background(colors.primary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(XMusicIcons.Check, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(11.dp))
            }
        }
    }
}

private fun SleepTimerPreset.displayLabel(): String =
    duration?.let { "${it.inWholeMinutes} 分钟" } ?: "播完当前曲目"

private fun SleepTimerState.displayStatus(): String = when {
    !isActive -> "未设置"
    preset == SleepTimerPreset.END_OF_CURRENT_TRACK -> "当前曲目播完后暂停"
    else -> {
        val seconds = ((remainingMs ?: 0L) + 999L) / 1000
        "剩余 ${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
    }
}

private fun AudioQuality.shortLabel(): String = when (this) {
    AudioQuality.FLAC_24BIT -> "24bit"
    AudioQuality.FLAC -> "SQ"
    AudioQuality.HIGH_320K -> "HQ"
    AudioQuality.STANDARD_128K -> "128k"
}
