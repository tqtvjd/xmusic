package com.xmusic.feature.player

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.xmusic.core.model.CoverEffects
import com.xmusic.core.model.LyricTextAlign
import com.xmusic.core.model.Track
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.designsystem.component.WaveStyle
import com.xmusic.core.designsystem.component.XMusicPlaybackWave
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
    transition: PlayerTransition,
    isFavorite: Boolean = false,
    onCollapse: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipToNext: () -> Unit,
    onSkipToPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSeekToLyricLine: (Int) -> Unit,
    onNudgeLyricOffset: (Long) -> Unit,
    onResetLyricOffset: () -> Unit,
    lyricTextAlign: LyricTextAlign = LyricTextAlign.LEFT,
    coverEffects: CoverEffects,
    onCoverEffectsChange: (CoverEffects) -> Unit,
    onSelectLyricTextAlign: (LyricTextAlign) -> Unit = {},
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
    ) {
        if (!state.showLyrics && coverEffects.ambient) {
            XMusicPlaybackWave(
                active = playback.status == PlaybackStatus.PLAYING,
                style = WaveStyle.Background,
                modifier = Modifier.matchParentSize()
            )
        }
        Column(
            modifier = Modifier.fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 10.dp)
        ) {
            // 顶部 44.dp 收起与音质栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .then(transition.drag)
                    .then(transition.fade(PlayerFade.Toolbar)),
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
                    PlayerTopBarIconButton(
                        icon = XMusicIcons.Bedtime,
                        contentDescription = "睡眠定时，$sleepTimerStatus",
                        active = sleepTimerState.isActive,
                        onClick = { showSleepTimerDialog = true }
                    )
                    QualityPill(
                        label = playback.currentQuality.shortLabel(),
                        onClick = { showQualityDialog = true }
                    )
                }
            }

            // 中央主舞台：黑胶唱盘态 <-> 歌词态平滑切换
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                PlayerVinylSection(
                    selected = !state.showLyrics,
                    playing = playback.status == PlaybackStatus.PLAYING,
                    effects = coverEffects,
                    onEffectsChange = onCoverEffectsChange,
                    track = track,
                    isFavorite = isFavorite,
                    lyricLines = state.lyricLines,
                    activeLyricIndex = state.activeLyricIndex,
                    transition = transition,
                    onToggleFavorite = { onToggleFavorite(track) },
                    onLongClickFavorite = { onOpenFavoriteCategories(track) },
                    onSwitchToLyrics = onToggleLyricsView
                )
                PlayerLyricsSection(
                    track = track,
                    transition = transition,
                    selected = state.showLyrics,
                    lyricLines = state.lyricLines,
                    activeLyricIndex = state.activeLyricIndex,
                    lyricOffsetMs = state.lyricOffsetMs,
                    lyricTextAlign = lyricTextAlign,
                    isLyricLoading = state.isLyricLoading,
                    lyricError = state.lyricError,
                    onSeekToLyricLine = onSeekToLyricLine,
                    onNudgeLyricOffset = onNudgeLyricOffset,
                    onResetLyricOffset = onResetLyricOffset,
                    onSelectLyricTextAlign = onSelectLyricTextAlign,
                    onSwitchToVinyl = onToggleLyricsView
                )
            }

            // 底部 5 键主控栏
            Box(modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)) {
                PlayerControlsSection(
                    playback = playback,
                    transition = transition,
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

/**
 * 顶栏图标入口：视觉 40dp、热区补到 48dp；激活时铺 primaryContainer 圆底。
 */
@Composable
private fun PlayerTopBarIconButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { selected = active },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (active) colors.primaryContainer else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (active) colors.onPrimaryContainer else colors.onSurface,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

/**
 * 音质入口：无底无描边的文字按钮，尾部是 5dp 绘制的下箭头。
 */
@Composable
private fun QualityPill(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .height(48.dp)
            .widthIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .height(40.dp)
                .widthIn(min = 44.dp)
                .padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            QualityCaret(color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** 音质胶囊的下箭头：5dp 方框只留右下两条边，旋转 45° 后上移 2dp。 */
@Composable
private fun QualityCaret(color: Color) {
    Canvas(modifier = Modifier.size(5.dp).offset(y = (-2).dp).rotate(45f)) {
        val stroke = 1.6.dp.toPx()
        drawLine(
            color = color,
            start = Offset(size.width - stroke / 2, 0f),
            end = Offset(size.width - stroke / 2, size.height),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(size.width - stroke / 2, size.height - stroke / 2),
            end = Offset(0f, size.height - stroke / 2),
            strokeWidth = stroke,
            cap = StrokeCap.Round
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
