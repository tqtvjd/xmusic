package com.xmusic.feature.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track

/**
 * 全屏播放详情页（柔和氛围渐变 + 旋转黑胶唱片 / 沉浸式歌词双态 + 5 键主控栏）。
 */
@Composable
fun FullPlayerScreen(
    state: PlayerUiState,
    vinylRotationDegrees: Float = 0f,
    isFavorite: Boolean = false,
    coverModifier: Modifier = Modifier,
    controlsModifier: Modifier = Modifier,
    onCollapse: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipToNext: () -> Unit,
    onSkipToPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onCyclePlaybackMode: () -> Unit,
    onSelectQuality: (AudioQuality) -> Unit,
    onToggleLyricsView: () -> Unit,
    onToggleFavorite: (Track) -> Unit = {},
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playback = state.playback
    val track = playback.currentTrack ?: return
    val isPlaying = playback.status == PlaybackStatus.PLAYING
    var showQualityDialog by remember { mutableStateOf(false) }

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
                    .height(44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onCollapse) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "收起播放页",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Text(
                    text = "${track.platform.displayName} · ${playback.currentQuality.displayName}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .height(28.dp)
                        .clip(CircleShape)
                        .clickable { showQualityDialog = true }
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${playback.currentQuality.shortLabel()} ▾",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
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
                            isLyricLoading = state.isLyricLoading,
                            lyricError = state.lyricError,
                            onSeekToLine = onSeekTo,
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
                            onSwitchToLyrics = onToggleLyricsView
                        )
                    }
                }
            }

            // 底部 5 键主控栏
            PlayerControlsSection(
                playback = playback,
                onTogglePlayPause = onTogglePlayPause,
                onSkipToNext = onSkipToNext,
                onSkipToPrevious = onSkipToPrevious,
                onSeekTo = onSeekTo,
                onCyclePlaybackMode = onCyclePlaybackMode,
                onOpenQueue = onOpenQueue,
                modifier = controlsModifier.padding(top = 6.dp, bottom = 8.dp)
            )
        }
    }

    if (showQualityDialog) {
        val availableQualities = track.availableQualities.ifEmpty { AudioQuality.entries }
        AlertDialog(
            onDismissRequest = { showQualityDialog = false },
            title = { Text("选择音质") },
            text = {
                Column {
                    availableQualities.forEach { quality ->
                        val selected = quality == playback.currentQuality
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onSelectQuality(quality)
                                    showQualityDialog = false
                                }
                                .padding(horizontal = 6.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    onSelectQuality(quality)
                                    showQualityDialog = false
                                }
                            )
                            Text(
                                text = quality.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQualityDialog = false }) {
                    Text("关闭")
                }
            }
        )
    }
}

private fun AudioQuality.shortLabel(): String = when (this) {
    AudioQuality.FLAC_24BIT -> "24bit"
    AudioQuality.FLAC -> "SQ"
    AudioQuality.HIGH_320K -> "HQ"
    AudioQuality.STANDARD_128K -> "128k"
}
