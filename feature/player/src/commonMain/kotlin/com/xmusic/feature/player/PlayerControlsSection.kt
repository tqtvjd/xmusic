package com.xmusic.feature.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.XMusicQueueIcon
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.LocalSceneMotionGate
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.player.actions
import kotlin.math.roundToLong

/**
 * 全屏播放页底部播控区：Canvas 精准垂直居中进度条 + 紧凑起止时间 + 5 键均分主控栏。
 */
@Composable
fun PlayerControlsSection(
    playback: PlaybackState,
    transition: PlayerTransition,
    onTogglePlayPause: () -> Unit,
    onSkipToNext: () -> Unit,
    onSkipToPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onCyclePlaybackMode: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isPlaying = playback.status == PlaybackStatus.PLAYING
    val isLoading = playback.status == PlaybackStatus.LOADING ||
        playback.status == PlaybackStatus.BUFFERING

    val durationMs = playback.durationMs.coerceAtLeast(0L)
    val canSeek = durationMs > 0
    val trackKey = playback.currentTrack?.let { it.platform to it.id }
    val currentPosition = playback.positionMs.coerceAtLeast(0L)
        .let { if (canSeek) it.coerceAtMost(durationMs) else it }
    val seekTo by rememberUpdatedState(onSeekTo)
    var dragFraction by remember(trackKey, durationMs) { mutableStateOf<Float?>(null) }
    var progressFocused by remember { mutableStateOf(false) }
    var modeFocused by remember { mutableStateOf(false) }
    val displayPosMs = dragFraction?.let { (it * durationMs).roundToLong() } ?: currentPosition
    val displayFraction = if (canSeek) {
        (displayPosMs.toDouble() / durationMs).toFloat()
    } else {
        0f
    }

    // 右侧时间显示模式：仅本次进入全屏期间有效，不持久化、不随切歌重置。
    // 已知偏差 BUG-2（待真机 D2 验证）：退出动画未结束即重进时全屏子树尚未销毁，模式会保留；
    // 原型在 showPlayer 里显式复位，Compose 端不为此扩展 PlayerTransition 接口。
    var showRemaining by remember { mutableStateOf(false) }
    val transitioning = LocalSceneMotionGate.current.isTransitioning
    val panelTransferring = transition.panelTransferring
    val remainingMs = remainingTimeMs(durationMs, displayPosMs)
    val durationText = when {
        !canSeek -> "--:--"
        // 面板↔全屏飞行中固定展示总时长，避免剩余模式的负号漏进面板，也避免飞行文本宽度跳变。
        showRemaining && !panelTransferring -> formatRemainingTimeMs(durationMs, displayPosMs)
        else -> formatTimeMs(durationMs)
    }
    // 48dp 时间切换热区：只承载语义与几何，不接管指针，指针一律由进度画布按“拖动优先”分流。
    var toggleZone by remember { mutableStateOf(Rect.Zero) }
    var canvasBounds by remember { mutableStateOf(Rect.Zero) }
    // 热区跟随时间文本的实际测量尺寸（下限 48dp）：大字号下文本会超出固定 48dp，
    // 固定尺寸会让文本下半/左半落到 seek。这里只在测量结果变化时重组，不读取任何逐帧动画状态。
    var durationTextBounds by remember { mutableStateOf(Rect.Zero) }
    var timeFieldBounds by remember { mutableStateOf(Rect.Zero) }
    val density = LocalDensity.current
    val toggleZoneWidth = with(density) { maxOf(48.dp, durationTextBounds.width.toDp() + 12.dp) }
    val toggleZoneHeight = with(density) {
        maxOf(48.dp, (durationTextBounds.bottom - timeFieldBounds.top).toDp())
    }
    val toggleZoneNow by rememberUpdatedState(toggleZone)
    val canvasBoundsNow by rememberUpdatedState(canvasBounds)
    val canSeekNow by rememberUpdatedState(canSeek)
    val transitioningNow by rememberUpdatedState(transitioning)

    val colors = playerColors()
    val skin = LocalFestivalSkin.current
    val trackColor = colors.surfaceContainerHigh
    val primaryColor = colors.primary
    val highlight = skin?.color("lyrics.activeColor") ?: primaryColor
    val progressInput = if (canSeek) {
        Modifier
            .onKeyEvent { event ->
                val target = when (event.key) {
                    Key.DirectionLeft, Key.DirectionDown -> (currentPosition - 1_000L).coerceAtLeast(0L)
                    Key.DirectionRight, Key.DirectionUp -> currentPosition + (durationMs - currentPosition).coerceAtMost(1_000L)
                    Key.MoveHome -> 0L
                    Key.MoveEnd -> durationMs
                    else -> return@onKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown && target != currentPosition) seekTo(target)
                true
            }
            .onFocusChanged { progressFocused = it.isFocused }
            .focusable()
            .pointerInput(trackKey, durationMs) {
                detectTapGestures { offset ->
                    val inToggleZone = canSeekNow && !transitioningNow &&
                        toggleZoneNow.contains(canvasBoundsNow.topLeft + offset)
                    if (inToggleZone) {
                        // 重叠窄带内：按下未移动即抬起 = 切换时间显示（移动由横拖分支接管，仍按拖动跳转）。
                        showRemaining = !showRemaining
                    } else if (size.width > 0) {
                        val fraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        seekTo((fraction * durationMs).roundToLong())
                    }
                }
            }
            .pointerInput(trackKey, durationMs) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        if (size.width > 0) {
                            dragFraction = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        }
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        if (size.width > 0) {
                            dragFraction = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        }
                    },
                    onDragEnd = {
                        val target = dragFraction
                        dragFraction = null
                        target?.let { seekTo((it * durationMs).roundToLong()) }
                    },
                    onDragCancel = { dragFraction = null }
                )
            }
    } else {
        Modifier
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // 保持 48.dp 触摸热区，同时将轨道置于 18.dp 处，使轨底至时长文字顶部严格保持 8.dp（圆点底至时长 4.dp），对齐 H5 设计。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { timeFieldBounds = it.boundsInRoot() }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 28.dp)
                    .clearAndSetSemantics {},
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    modifier = transition.panelTarget(PlayerSlot.PanelElapsed, PlayerSlot.FullElapsed, PlayerFade.Toolbar),
                    text = formatTimeMs(displayPosMs),
                    fontSize = 11.sp,
                    color = colors.onSurfaceVariant
                )
                Text(
                    // 测量回调必须放在 panelTarget 外侧：面板展开路径下 panelTarget 用 placeWithLayer
                    // 逐帧位移，挂在它内侧会每帧触发 onGloballyPositioned。外侧读到的是未变换的最终布局，
                    // 转场期间保持不变；且 Rect 为值类型，相同值写入不会引起重组（OBS-7）。
                    modifier = Modifier
                        .onGloballyPositioned { durationTextBounds = it.boundsInRoot() }
                        .then(
                            transition.panelTarget(
                                PlayerSlot.PanelDuration,
                                PlayerSlot.FullDuration,
                                PlayerFade.Toolbar
                            )
                        ),
                    text = durationText,
                    fontSize = 11.sp,
                    color = colors.onSurfaceVariant
                )
            }

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .onGloballyPositioned { canvasBounds = it.boundsInRoot() }
                    .then(transition.panelTarget(PlayerSlot.PanelTimeline, PlayerSlot.FullTimeline, PlayerFade.Progress))
                    .semantics {
                        contentDescription = "播放进度"
                        val elapsed = spokenPlaybackTime(displayPosMs)
                        if (canSeek) {
                            stateDescription = "$elapsed，共 ${spokenPlaybackTime(durationMs)}"
                            val durationSeconds = durationMs / 1_000f
                            progressBarRangeInfo = ProgressBarRangeInfo(displayPosMs / 1_000f, 0f..durationSeconds)
                            setProgress { seconds ->
                                if (!seconds.isFinite()) return@setProgress false
                                val target = (seconds.coerceIn(0f, durationSeconds).toDouble() * 1_000).roundToLong()
                                    .coerceAtMost(durationMs)
                                if (target == currentPosition) return@setProgress false
                                seekTo(target)
                                true
                            }
                        } else {
                            stateDescription = "当前 $elapsed，总时长未知，无法调整"
                            disabled()
                        }
                    }
                    .then(progressInput)
            ) {
                val cy = 18.dp.toPx()
                val strokePx = 4.dp.toPx()
                val thumbRadius = 6.dp.toPx()
                val usableWidth = (size.width - thumbRadius * 2f).coerceAtLeast(1f)
                val startX = thumbRadius
                val endX = size.width - thumbRadius
                val thumbX = startX + usableWidth * displayFraction

                drawLine(
                    color = trackColor,
                    start = Offset(startX, cy),
                    end = Offset(endX, cy),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
                if (thumbX > startX) {
                    drawLine(
                        brush = Brush.horizontalGradient(listOf(primaryColor, highlight), startX, thumbX),
                        start = Offset(startX, cy),
                        end = Offset(thumbX, cy),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round
                    )
                }
                drawCircle(
                    color = if (canSeek) highlight else trackColor,
                    radius = thumbRadius,
                    center = Offset(thumbX, cy)
                )
                if (canSeek && progressFocused) {
                    val focusStroke = 2.dp.toPx()
                    val half = focusStroke / 2f
                    drawRoundRect(
                        color = primaryColor,
                        topLeft = Offset(half, 4.dp.toPx()),
                        size = Size(size.width - focusStroke, 26.dp.toPx()),
                        cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                        style = Stroke(width = focusStroke)
                    )
                }
            }

            // 48dp 时间切换热区：只承载几何与无障碍语义，不接管指针，
            // 指针统一由上方进度画布分流（拖动优先，按下未移动即抬起才切换）。
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .width(toggleZoneWidth)
                    .height(toggleZoneHeight)
                    .then(transition.fade(PlayerFade.Toolbar))
                    .onGloballyPositioned { toggleZone = it.boundsInRoot() }
                    .semantics {
                        if (transitioning) {
                            // 转场期间把热区移出语义树，避免读屏聚焦到不可见控件。
                            invisibleToUser()
                        } else {
                            contentDescription = "播放时间"
                            stateDescription = when {
                                !canSeek -> "总时长未知"
                                showRemaining -> "剩余时长 ${spokenPlaybackTime(remainingMs)}"
                                else -> "总时长 ${spokenPlaybackTime(durationMs)}"
                            }
                            role = Role.Button
                            if (canSeek) {
                                onClick(label = if (showRemaining) "切换为总时长" else "切换为剩余时长") {
                                    showRemaining = !showRemaining
                                    true
                                }
                            } else {
                                disabled()
                            }
                        }
                    }
            )
        }

        Spacer(modifier = Modifier.height(9.dp))

        // 5 键均分主控栏：循环模式 / 上一曲 / 64.dp 播放暂停 / 下一曲 / 播放队列
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onCyclePlaybackMode,
                modifier = Modifier
                    .then(transition.fade(PlayerFade.Toolbar))
                    .onFocusChanged { modeFocused = it.isFocused }
                    .then(if (modeFocused) Modifier.border(2.dp, primaryColor, CircleShape) else Modifier)
                    .semantics {
                        contentDescription = "播放模式"
                        stateDescription = when (playback.playbackMode) {
                            PlaybackMode.ORDER -> "顺序播放"
                            PlaybackMode.REPEAT_ALL -> "列表循环"
                            PlaybackMode.REPEAT_ONE -> "单曲循环"
                            PlaybackMode.SHUFFLE -> "随机播放"
                        }
                    }
            ) {
                val modeIcon = when (playback.playbackMode) {
                    PlaybackMode.REPEAT_ONE -> XMusicIcons.RepeatOne
                    PlaybackMode.SHUFFLE -> XMusicIcons.Shuffle
                    PlaybackMode.ORDER,
                    PlaybackMode.REPEAT_ALL -> XMusicIcons.Repeat
                }
                Icon(
                    imageVector = modeIcon,
                    contentDescription = null,
                    tint = if (playback.playbackMode == PlaybackMode.ORDER) {
                        colors.onSurfaceVariant
                    } else {
                        colors.primary
                    },
                    modifier = Modifier.size(22.dp)
                )
            }

            IconButton(
                enabled = playback.actions().previous,
                onClick = onSkipToPrevious,
                modifier = Modifier.size(48.dp).then(
                    transition.panelTarget(PlayerSlot.PanelPrevious, PlayerSlot.FullPrevious, PlayerFade.Toolbar)
                )
            ) {
                Icon(
                    imageVector = XMusicIcons.SkipPrevious,
                    contentDescription = "上一曲",
                    tint = colors.onSurface,
                    modifier = Modifier.size(30.dp)
                )
            }

            FilledIconButton(
                enabled = playback.actions().toggle,
                onClick = onTogglePlayPause,
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                ),
                modifier = Modifier.size(64.dp).then(transition.anchor(PlayerSlot.Play))
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        color = colors.onPrimary,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(24.dp)
                    )
                } else {
                    Icon(
                        imageVector = if (isPlaying) XMusicIcons.Pause else XMusicIcons.PlayArrow,
                        contentDescription = if (isPlaying) "暂停" else "播放",
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            IconButton(
                enabled = playback.actions().next,
                onClick = onSkipToNext,
                modifier = Modifier.size(48.dp).then(transition.anchor(PlayerSlot.Next))
            ) {
                Icon(
                    imageVector = XMusicIcons.SkipNext,
                    contentDescription = "下一曲",
                    tint = colors.onSurface,
                    modifier = Modifier.size(30.dp)
                )
            }

            IconButton(onClick = onOpenQueue, modifier = transition.anchor(PlayerSlot.Queue)) {
                XMusicQueueIcon(
                    size = 22.dp,
                    tint = colors.onSurface
                )
            }
        }
    }
}

private fun spokenPlaybackTime(positionMs: Long): String {
    val seconds = positionMs / 1_000
    return if (seconds < 60) "$seconds 秒" else "${seconds / 60} 分 ${seconds % 60} 秒"
}
