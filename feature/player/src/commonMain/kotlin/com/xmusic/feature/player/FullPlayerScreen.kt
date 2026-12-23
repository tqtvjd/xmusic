package com.xmusic.feature.player

import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.component.XMusicQualityPickerDialog
import com.xmusic.core.designsystem.theme.xmusicChoice
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.CoverEffects
import com.xmusic.core.model.LyricFontSize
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
    lyricFontSize: LyricFontSize = LyricFontSize.NORMAL,
    showLyricTranslation: Boolean = true,
    showLyricRomaji: Boolean = false,
    desktopLyricEnabled: Boolean = false,
    desktopLyricLocked: Boolean = false,
    showOriginalPlatformName: Boolean = false,
    coverEffects: CoverEffects,
    onCoverEffectsChange: (CoverEffects) -> Unit,
    onSelectLyricTextAlign: (LyricTextAlign) -> Unit = {},
    onSelectLyricFontSize: (LyricFontSize) -> Unit = {},
    onToggleLyricTranslation: (Boolean) -> Unit = {},
    onToggleLyricRomaji: (Boolean) -> Unit = {},
    onToggleDesktopLyric: (Boolean) -> Unit = {},
    estimatedPositionProvider: () -> Long = { state.playback.positionMs },
    onCyclePlaybackMode: () -> Unit,
    onSelectQuality: (AudioQuality) -> Unit,
    onSelectPlaybackSpeed: (Float) -> Unit = {},
    onOpenSwitchSource: (Track) -> Unit = {},
    onToggleLyricsView: () -> Unit,
    onRetryLyric: () -> Unit = {},
    onToggleFavorite: (Track) -> Unit = {},
    onOpenFavoriteCategories: (Track) -> Unit = {},
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playback = state.playback
    val track = playback.currentTrack ?: return
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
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
            // 透明工具栏与封面共用背景。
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
                        modifier = Modifier.size(22.dp)
                    )
                }

                val switched = playback.isSourceSwitched
                val sourceLabel = if (switched) {
                    "已换源 · ${track.platform.resolveShortName(showOriginalPlatformName)}"
                } else {
                    track.platform.resolveDisplayName(showOriginalPlatformName)
                }
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Transparent,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .clickable { onOpenSwitchSource(track) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = sourceLabel,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (switched) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Icon(
                                imageVector = XMusicIcons.SwitchSource,
                                contentDescription = "换源播放",
                                tint = if (switched) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    PlayerTopBarIconButton(
                        icon = XMusicIcons.Alarm,
                        contentDescription = "睡眠定时，$sleepTimerStatus",
                        active = sleepTimerState.isActive,
                        onClick = { showSleepTimerDialog = true }
                    )
                    SpeedPill(
                        speed = playback.playbackSpeed,
                        onClick = { showSpeedDialog = true }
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
                val lyricDisplayStyle = remember(
                    lyricTextAlign,
                    lyricFontSize,
                    showLyricTranslation,
                    showLyricRomaji,
                    desktopLyricEnabled,
                    desktopLyricLocked
                ) {
                    LyricDisplayStyle(
                        textAlign = lyricTextAlign,
                        fontSize = lyricFontSize,
                        showTranslation = showLyricTranslation,
                        showRomaji = showLyricRomaji,
                        desktopLyricEnabled = desktopLyricEnabled,
                        desktopLyricLocked = desktopLyricLocked
                    )
                }
                val lyricCallbacks = remember(
                    onSeekToLyricLine,
                    onNudgeLyricOffset,
                    onResetLyricOffset,
                    onSelectLyricTextAlign,
                    onSelectLyricFontSize,
                    onToggleLyricTranslation,
                    onToggleLyricRomaji,
                    onToggleDesktopLyric,
                    onRetryLyric,
                    onToggleLyricsView
                ) {
                    LyricInteractionCallbacks(
                        onSeekToLyricLine = onSeekToLyricLine,
                        onNudgeLyricOffset = onNudgeLyricOffset,
                        onResetLyricOffset = onResetLyricOffset,
                        onSelectLyricTextAlign = onSelectLyricTextAlign,
                        onSelectLyricFontSize = onSelectLyricFontSize,
                        onToggleLyricTranslation = onToggleLyricTranslation,
                        onToggleLyricRomaji = onToggleLyricRomaji,
                        onToggleDesktopLyric = onToggleDesktopLyric,
                        onRetryLyric = onRetryLyric,
                        onSwitchToVinyl = onToggleLyricsView
                    )
                }
                PlayerLyricsSection(
                    track = track,
                    transition = transition,
                    selected = state.showLyrics,
                    lyricLines = state.lyricLines,
                    activeLyricIndex = state.activeLyricIndex,
                    lyricOffsetMs = state.lyricOffsetMs,
                    displayStyle = lyricDisplayStyle,
                    isLyricLoading = state.isLyricLoading,
                    lyricError = state.lyricError,
                    callbacks = lyricCallbacks,
                    isPlaying = state.playback.status == PlaybackStatus.PLAYING,
                    positionMs = state.playback.positionMs,
                    estimatedPositionProvider = estimatedPositionProvider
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
    if (showSpeedDialog) {
        val speedOptions = remember {
            listOf(
                Triple(0.5f, "0.5x", "慢速练歌 / 扒谱"),
                Triple(0.75f, "0.75x", "舒缓节奏"),
                Triple(1.0f, "1.0x", "正常语速（默认）"),
                Triple(1.25f, "1.25x", "轻快收听"),
                Triple(1.5f, "1.5x", "高效听播客/长音频"),
                Triple(2.0f, "2.0x", "极速浏览")
            )
        }
        AlertDialog(
            onDismissRequest = { showSpeedDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(22.dp),
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("播放倍速", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    IconButton(
                        onClick = { showSpeedDialog = false },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = XMusicIcons.Close,
                            contentDescription = "关闭",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "实时调整当前播放速度，切歌时保持所选倍速",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(
                        modifier = Modifier.selectableGroup(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        speedOptions.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { (speed, label, desc) ->
                                    SpeedOptionCard(
                                        label = label,
                                        description = desc,
                                        selected = kotlin.math.abs(playback.playbackSpeed - speed) < 0.01f,
                                        onClick = {
                                            onSelectPlaybackSpeed(speed)
                                            showSpeedDialog = false
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {}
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
 * 顶栏图标入口：48dp 触摸热区，激活时以主题色高亮图标。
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
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) colors.primary else colors.onSurface,
            modifier = Modifier.size(19.dp)
        )
    }
}

/**
 * 非默认倍速仅以主题色高亮。
 */
@Composable
private fun SpeedPill(speed: Float, onClick: () -> Unit) {
    val active = kotlin.math.abs(speed - 1.0f) >= 0.01f
    val label = formatPlaybackSpeed(speed)
    Box(
        modifier = Modifier
            .height(48.dp)
            .widthIn(min = 48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "播放倍速，当前 $label" },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.14).sp,
            color = if (active) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1
        )
    }
}

private fun formatPlaybackSpeed(speed: Float): String {
    return when {
        kotlin.math.abs(speed - 0.5f) < 0.01f -> "0.5x"
        kotlin.math.abs(speed - 0.75f) < 0.01f -> "0.75x"
        kotlin.math.abs(speed - 1.0f) < 0.01f -> "1.0x"
        kotlin.math.abs(speed - 1.25f) < 0.01f -> "1.25x"
        kotlin.math.abs(speed - 1.5f) < 0.01f -> "1.5x"
        kotlin.math.abs(speed - 2.0f) < 0.01f -> "2.0x"
        else -> "${((speed * 100).toInt() / 100.0)}x"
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
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "音质，当前 $label" },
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
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.14).sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            QualityCaret(color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** 音质胶囊的下箭头：5.5dp 方框只留右下两条边，旋转 45° 后上移 2dp。 */
@Composable
private fun QualityCaret(color: Color) {
    Canvas(modifier = Modifier.size(5.5.dp).offset(y = (-2).dp).rotate(45f)) {
        val stroke = 1.9.dp.toPx()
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
private fun SpeedOptionCard(
    label: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .heightIn(min = 54.dp)
            .xmusicChoice(selected, shape, colors)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                maxLines = 1
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = colors.onSurfaceVariant,
                maxLines = 1
            )
        }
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
            .xmusicChoice(selected, shape, colors)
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
