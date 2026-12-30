package com.xmusic.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.LocalTrackDetailActions
import com.xmusic.core.designsystem.component.WaveStyle
import com.xmusic.core.designsystem.component.XMusicPlaybackWave
import com.xmusic.core.designsystem.component.XMusicQualityPickerDialog
import com.xmusic.core.designsystem.component.festivalSelection
import com.xmusic.core.designsystem.component.parseHexColorOrDefault
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.usesCoverPalette
import com.xmusic.core.designsystem.theme.xmusicChoice
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.CoverEffects
import com.xmusic.core.model.LyricFontSize
import com.xmusic.core.model.LyricTextAlign
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import com.xmusic.core.model.isLocalTrack
import com.xmusic.core.model.localFormatLabel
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
    bluetoothLyricEnabled: Boolean = false,
    audioEffectsEnabled: Boolean = false,
    showOriginalPlatformName: Boolean = false,
    showCommentEntry: Boolean = true,
    coverEffects: CoverEffects,
    onCoverEffectsChange: (CoverEffects) -> Unit,
    onSelectLyricTextAlign: (LyricTextAlign) -> Unit = {},
    onSelectLyricFontSize: (LyricFontSize) -> Unit = {},
    onToggleLyricTranslation: (Boolean) -> Unit = {},
    onToggleLyricRomaji: (Boolean) -> Unit = {},
    onToggleDesktopLyric: (Boolean) -> Unit = {},
    onToggleBluetoothLyric: (Boolean) -> Unit = {},
    onOpenAudioEffects: () -> Unit = {},
    estimatedPositionProvider: () -> Long = { state.playback.positionMs },
    onCyclePlaybackMode: () -> Unit,
    onSelectQuality: (AudioQuality) -> Unit,
    onDowngradeQuality: () -> Unit = {},
    onDismissWeakQualityHint: () -> Unit = {},
    onSelectPlaybackSpeed: (Float) -> Unit = {},
    onOpenSwitchSource: (Track) -> Unit = {},
    onToggleLyricsView: () -> Unit,
    onRetryLyric: () -> Unit = {},
    onToggleFavorite: (Track) -> Unit = {},
    onOpenFavoriteCategories: (Track) -> Unit = {},
    onOpenComments: (Track) -> Unit = {},
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val skin = LocalFestivalSkin.current
    val ink = playerColors()
    val playback = state.playback
    val track = playback.currentTrack ?: return
    val detailActions = LocalTrackDetailActions.current
    val lyricDimAlpha by animateFloatAsState(
        targetValue = if (state.showLyrics && skin.usesCoverPalette("player")) 0.27f else 0f,
        animationSpec = tween(240),
        label = "fp_lyric_dim"
    )
    var showQualityDialog by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    val sleepTimerStatus = sleepTimerState.displayStatus()

    Box(modifier = modifier.fillMaxSize()) {
        // 只裁切两层背景，避免移动中的文字、时间和播控被曲面边缘截断。
        Box(Modifier.matchParentSize().then(transition.surfaceWindow)) {
            Box(Modifier.matchParentSize().then(playerBackground(mini = true)))
            Box(
                Modifier.matchParentSize()
                    .then(transition.fade(PlayerFade.SurfaceDepth))
                    .then(playerBackground(mini = false))
            ) {
                val playerScene = skin?.scenes?.player
                val independentDecor = if (playerScene?.backdropMode == "independent") {
                    skin.image("playerDecor")
                } else null
                val stack = skin?.scenes?.layers?.get("playerBackdrop")
                if (stack != null) {
                    com.xmusic.core.designsystem.component.SkinSceneRenderer(
                        stack, !state.showLyrics, Modifier.matchParentSize()
                    )
                } else if (independentDecor != null) {
                    PlayerIndependentBackdropDecor(
                        decor = independentDecor,
                        transition = transition,
                        modifier = Modifier.matchParentSize()
                    )
                }
                Canvas(Modifier.matchParentSize()) {
                    if (lyricDimAlpha > 0f) drawRect(Color.Black.copy(alpha = lyricDimAlpha))
                }
                if (!state.showLyrics && coverEffects.ambient) {
                    if (playerScene?.ambientPreset == "warm_glow") {
                        PlayerWarmGlowAmbient(
                            active = playback.status == PlaybackStatus.PLAYING,
                            accentColor = parseHexColorOrDefault(playerScene.accentColor, Color(0xFFFFD78A)),
                            modifier = Modifier.matchParentSize().then(transition.fade(PlayerFade.Wave))
                        )
                    } else {
                        XMusicPlaybackWave(
                            active = playback.status == PlaybackStatus.PLAYING,
                            style = WaveStyle.Background,
                            modifier = Modifier.matchParentSize().then(transition.fade(PlayerFade.Wave))
                                .alpha(if (skin == null) 1f else .48f)
                        )
                    }
                }
            }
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
                    .then(transition.drag),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onCollapse, modifier = transition.fade(PlayerFade.Toolbar)) {
                    Icon(
                        imageVector = XMusicIcons.KeyboardArrowDown,
                        contentDescription = "收起播放页",
                        tint = ink.onSurface,
                        modifier = Modifier.size(22.dp)
                    )
                }

                val isLocal = track.isLocalTrack
                val switched = !isLocal && playback.isSourceSwitched
                val activePlatform = playback.activeSourcePlatform ?: track.platform
                val sourceLabel = when {
                    isLocal -> "本地音乐 · ${track.localFormatLabel}"
                    switched -> "已换源 · ${activePlatform.resolveShortName(showOriginalPlatformName)}"
                    else -> activePlatform.resolveDisplayName(showOriginalPlatformName)
                }
                Box(
                    modifier = Modifier.weight(1f).then(transition.fade(PlayerFade.Toolbar)),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Transparent,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .let { mod ->
                                if (isLocal) mod else mod.clickable { onOpenSwitchSource(track) }
                            }
                    ) {
                        // 32dp 的玻璃胶囊位于 48dp 点击区内。
                        val glassBg = skin?.colorOrNull("header.glass")
                        val glassOutline = skin?.colorOrNull("header.outline")
                        val pill = if (glassBg == null) Modifier.padding(horizontal = 4.dp, vertical = 6.dp)
                        else Modifier.padding(vertical = 8.dp)
                            .background(glassBg, CircleShape)
                            .let { if (glassOutline != null) it.border(1.dp, glassOutline, CircleShape) else it }
                            .padding(horizontal = 10.dp)
                        Row(
                            modifier = pill,
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (skin == null) 6.dp else 4.dp)
                        ) {
                            Text(
                                text = sourceLabel,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (switched) {
                                    ink.primary
                                } else {
                                    ink.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (!isLocal) {
                                Icon(
                                    imageVector = XMusicIcons.SwitchSource,
                                    contentDescription = "换源播放",
                                    tint = if (switched) {
                                        ink.primary
                                    } else {
                                        ink.onSurface
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier.size(44.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (state.showLyrics) {
                        AnimatedFavoriteHeartButton(
                            isFavorite = isFavorite,
                            enableGhostFloat = false,
                            modifier = transition.panelTarget(
                                PlayerSlot.PanelFavorite, PlayerSlot.LyricFavorite, PlayerFade.Toolbar
                            ),
                            onClick = { onToggleFavorite(track) },
                            onLongClick = { onOpenFavoriteCategories(track) }
                        )
                    }
                }
            }

            if (skin != null) Spacer(Modifier.size(0.dp).then(transition.anchor(PlayerSlot.ToolbarEdge)))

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
                    onSwitchToLyrics = onToggleLyricsView,
                    onArtistClick = {
                        if (detailActions != null && track.artist.isNotBlank()) {
                            detailActions.onViewArtist(track)
                        }
                    }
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

            // 底部：弱网无损降级轻提示 + 封面态 5 槽位辅助栏（紧贴进度条正上方） + 进度条 + 5 键主控栏
            Box(modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    AnimatedVisibility(
                        visible = state.showWeakNetworkQualityHint && state.playbackNotice == null,
                        enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                        exit = fadeOut(tween(150)) + shrinkVertically(tween(180))
                    ) {
                        WeakNetworkQualityHintBar(
                            onDowngrade = onDowngradeQuality,
                            onDismiss = onDismissWeakQualityHint,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                                .then(transition.fade(PlayerFade.Favorite))
                        )
                    }
                    if (!state.showLyrics) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .padding(bottom = 10.dp)
                                .then(transition.fade(PlayerFade.Favorite)),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AudioEffectsToolbarButton(
                                active = audioEffectsEnabled,
                                onClick = onOpenAudioEffects
                            )
                            CoverEffectsButton(
                                effects = coverEffects,
                                onChange = onCoverEffectsChange,
                                modifier = Modifier
                            )
                            BorderedQualityBadgeButton(
                                label = (playback.activeQuality ?: playback.currentQuality).shortLabel(),
                                onClick = { showQualityDialog = true }
                            )
                            PlayerTopBarIconButton(
                                icon = XMusicIcons.Alarm,
                                contentDescription = "睡眠定时，$sleepTimerStatus",
                                active = sleepTimerState.isActive,
                                onClick = { showSleepTimerDialog = true }
                            )
                            if (showCommentEntry) {
                                PlayerTopBarIconButton(
                                    icon = XMusicIcons.Comment,
                                    contentDescription = "歌曲评论",
                                    active = false,
                                    onClick = { onOpenComments(track) }
                                )
                            }
                            PlayerTopBarIconButton(
                                icon = XMusicIcons.MoreVert,
                                contentDescription = "更多操作",
                                active = false,
                                onClick = { showMoreSheet = true }
                            )
                        }
                    }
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
                }
                PlaybackErrorBar(state.playbackNotice)
            }
        }
    }

    if (showMoreSheet) {
        PlayerMoreBottomSheet(
            trackName = track.name,
            playbackSpeed = playback.playbackSpeed,
            desktopLyricEnabled = desktopLyricEnabled,
            bluetoothLyricEnabled = bluetoothLyricEnabled,
            onDismiss = { showMoreSheet = false },
            onAddToPlaylist = {
                showMoreSheet = false
                onOpenFavoriteCategories(track)
            },
            onOpenSpeed = {
                showMoreSheet = false
                showSpeedDialog = true
            },
            onToggleDesktopLyric = {
                showMoreSheet = false
                onToggleDesktopLyric(!desktopLyricEnabled)
            },
            onToggleBluetoothLyric = {
                showMoreSheet = false
                onToggleBluetoothLyric(!bluetoothLyricEnabled)
            },
            onViewArtist = if (detailActions != null && track.artist.isNotBlank()) {
                {
                    showMoreSheet = false
                    detailActions.onViewArtist(track)
                }
            } else null,
            onViewAlbum = if (detailActions != null && track.album.isNotBlank()) {
                {
                    showMoreSheet = false
                    detailActions.onViewAlbum(track)
                }
            } else null
        )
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
    val colors = playerColors()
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
            tint = when {
                LocalFestivalSkin.current != null -> if (active) colors.onSurface else colors.onSurfaceVariant
                active -> colors.primary
                else -> colors.onSurface
            },
            modifier = Modifier.size(19.dp)
        )
    }
}

/**
 * 进度条上方槽位 1：播放音效入口（全圆头 3 竖线滑竿 + 左侧圆环滑块 + 右下角 ON/OFF 微标）。
 */
@Composable
private fun AudioEffectsToolbarButton(
    active: Boolean,
    onClick: () -> Unit
) {
    val colors = playerColors()
    val tint = when {
        LocalFestivalSkin.current != null -> if (active) colors.onSurface else colors.onSurfaceVariant
        active -> colors.primary
        else -> colors.onSurface
    }
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = if (active) "播放音效，已开启" else "播放音效，未开启"
            },
        contentAlignment = Alignment.Center
    ) {
        Box(modifier = Modifier.size(24.dp)) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val scale = size.width / 24f
                val stroke = 2.0f * scale
                // 左侧带圆环滑块的竖线
                drawLine(
                    color = tint,
                    start = Offset(6.2f * scale, 5.5f * scale),
                    end = Offset(6.2f * scale, 10.1f * scale),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = tint,
                    radius = 2.2f * scale,
                    center = Offset(6.2f * scale, 12.6f * scale),
                    style = Stroke(width = stroke)
                )
                drawLine(
                    color = tint,
                    start = Offset(6.2f * scale, 15.1f * scale),
                    end = Offset(6.2f * scale, 18.5f * scale),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                // 中、右两根圆头竖线（下方留空给 ON/OFF 微标）
                drawLine(
                    color = tint,
                    start = Offset(12f * scale, 5.5f * scale),
                    end = Offset(12f * scale, 11.1f * scale),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = tint,
                    start = Offset(17.8f * scale, 5.5f * scale),
                    end = Offset(17.8f * scale, 11.1f * scale),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }
            Text(
                text = if (active) "ON" else "OFF",
                fontSize = 6.5.sp,
                lineHeight = 7.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.2).sp,
                color = tint,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 1.dp, y = (-1.5).dp)
            )
        }
    }
}

/**
 * 进度条上方槽位 3：无下箭头、带紧贴圆角细边框的音质徽章（保留 44dp 点击热区）。
 */
/**
 * 弱网无损卡顿轻提示条：提供一键降低音质（由低到高选择严格更低的可用档位，不影响默认偏好）与本曲关闭按钮。
 */
@Composable
private fun WeakNetworkQualityHintBar(
    onDowngrade: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colorScheme.primary.copy(alpha = 0.11f).compositeOver(colorScheme.surfaceContainerHigh),
        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.22f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = XMusicIcons.WeakSignal,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "网络较慢，建议降低音质",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = colorScheme.primary,
                modifier = Modifier
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onDowngrade)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "降低音质",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = colorScheme.onPrimary,
                        maxLines = 1
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = XMusicIcons.Close,
                    contentDescription = "关闭提示",
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun BorderedQualityBadgeButton(label: String, onClick: () -> Unit) {
    val tint = LocalFestivalSkin.current?.color("player.accent") ?: playerColors().onSurface
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "音质，当前 $label" },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .border(1.6.dp, tint, RoundedCornerShape(5.dp))
                .padding(horizontal = 4.5.dp, vertical = 1.5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                lineHeight = 12.5.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.2).sp,
                color = tint,
                maxLines = 1
            )
        }
    }
}

/**
 * 全屏播放页「更多操作」4 列圆角方砖网格底部弹窗（仅保留外部无直接按钮的功能）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerMoreBottomSheet(
    trackName: String,
    playbackSpeed: Float,
    desktopLyricEnabled: Boolean,
    bluetoothLyricEnabled: Boolean,
    onDismiss: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onOpenSpeed: () -> Unit,
    onToggleDesktopLyric: () -> Unit,
    onToggleBluetoothLyric: () -> Unit,
    onViewArtist: (() -> Unit)? = null,
    onViewAlbum: (() -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val speedLabel = formatPlaybackSpeed(playbackSpeed)
    val speedActive = kotlin.math.abs(playbackSpeed - 1.0f) >= 0.01f

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 22.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "歌曲：$trackName",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = XMusicIcons.Close,
                        contentDescription = "关闭更多操作",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PlayerMoreGridTile(
                    label = "加入歌单",
                    active = false,
                    onClick = onAddToPlaylist,
                    modifier = Modifier.weight(1f)
                ) { tint ->
                    Icon(
                        imageVector = XMusicIcons.PlaylistAdd,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(22.dp)
                    )
                }
                PlayerMoreGridTile(
                    label = if (speedActive) "倍速 $speedLabel" else "播放倍速",
                    active = speedActive,
                    onClick = onOpenSpeed,
                    modifier = Modifier.weight(1f)
                ) { tint ->
                    Text(
                        text = speedLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.3).sp,
                        color = tint,
                        maxLines = 1
                    )
                }
                PlayerMoreGridTile(
                    label = "桌面歌词",
                    active = desktopLyricEnabled,
                    onClick = onToggleDesktopLyric,
                    modifier = Modifier.weight(1f)
                ) { tint ->
                    Icon(
                        imageVector = XMusicIcons.DesktopLyric,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(22.dp)
                    )
                }
                PlayerMoreGridTile(
                    label = "蓝牙歌词",
                    active = bluetoothLyricEnabled,
                    onClick = onToggleBluetoothLyric,
                    modifier = Modifier.weight(1f)
                ) { tint ->
                    Icon(
                        imageVector = XMusicIcons.BluetoothLyric,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            if (onViewArtist != null || onViewAlbum != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onViewArtist != null) {
                        PlayerMoreGridTile(
                            label = "查看歌手",
                            active = false,
                            onClick = onViewArtist,
                            modifier = Modifier.weight(1f)
                        ) { tint ->
                            Icon(
                                imageVector = XMusicIcons.Artist,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    if (onViewAlbum != null) {
                        PlayerMoreGridTile(
                            label = "查看专辑",
                            active = false,
                            onClick = onViewAlbum,
                            modifier = Modifier.weight(1f)
                        ) { tint ->
                            Icon(
                                imageVector = XMusicIcons.Album,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    val fillerCount = 4 - listOfNotNull(onViewArtist, onViewAlbum).size
                    repeat(fillerCount) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerMoreGridTile(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconContent: @Composable (Color) -> Unit
) {
    val containerColor = if (active) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentTint = if (active) {
        LocalFestivalSkin.current?.color("categorySelector.selectedText") ?: MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = containerColor,
            modifier = Modifier.size(52.dp)
        ) {
            Box(
                modifier = Modifier.festivalSelection(active, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                iconContent(contentTint)
            }
        }
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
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
