package com.xmusic.feature.player

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.LocalPlaybackWaveVisible
import com.xmusic.core.designsystem.component.XMusicRequestErrorState
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.model.LyricFontSize
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.LyricTextAlign
import com.xmusic.core.model.Track
import com.xmusic.core.player.LyricTimeline
import com.xmusic.core.player.findActiveLyricIndex
import com.xmusic.core.player.formatLyricOffset
import com.xmusic.core.player.lyricOffsetKey
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val LyricLineEasing = CubicBezierEasing(.22f, 1f, .36f, 1f)

/**
 * 歌词展示样式配置（对齐方式、字号档位、是否显示译文）。
 */
@Immutable
data class LyricDisplayStyle(
    val textAlign: LyricTextAlign = LyricTextAlign.LEFT,
    val fontSize: LyricFontSize = LyricFontSize.NORMAL,
    val showTranslation: Boolean = true,
    val showRomaji: Boolean = false,
    val desktopLyricEnabled: Boolean = false,
    val desktopLyricLocked: Boolean = false
)

/**
 * 歌词视图交互回调集合。
 */
@Immutable
data class LyricInteractionCallbacks(
    val onSeekToLyricLine: (Int) -> Unit,
    val onNudgeLyricOffset: (Long) -> Unit,
    val onResetLyricOffset: () -> Unit,
    val onSelectLyricTextAlign: (LyricTextAlign) -> Unit,
    val onSelectLyricFontSize: (LyricFontSize) -> Unit = {},
    val onToggleLyricTranslation: (Boolean) -> Unit = {},
    val onToggleLyricRomaji: (Boolean) -> Unit = {},
    val onToggleDesktopLyric: (Boolean) -> Unit = {},
    val onRetryLyric: () -> Unit = {},
    val onSwitchToVinyl: () -> Unit
)

/**
 * 全屏播放页沉浸式歌词视图：顶部迷你头（含歌词偏移入口与切回唱片按钮）+ 滚动高亮/逐字卡拉 OK 歌词列表。
 */
@Composable
fun PlayerLyricsSection(
    track: Track,
    transition: PlayerTransition,
    selected: Boolean,
    lyricLines: List<LyricLine>,
    activeLyricIndex: Int,
    lyricOffsetMs: Long,
    displayStyle: LyricDisplayStyle,
    isLyricLoading: Boolean,
    lyricError: String?,
    callbacks: LyricInteractionCallbacks,
    isPlaying: Boolean = false,
    positionMs: Long = 0L,
    estimatedPositionProvider: () -> Long = { positionMs },
    modifier: Modifier = Modifier
) {
    val lyricTextAlign = displayStyle.textAlign
    val lyricFontSize = displayStyle.fontSize
    val showLyricTranslation = displayStyle.showTranslation
    val showLyricRomaji = displayStyle.showRomaji
    val foregroundVisible = LocalPlaybackWaveVisible.current
    val trackKey = track.lyricOffsetKey()
    val liveActiveIndexState = remember(trackKey) { mutableIntStateOf(activeLyricIndex) }
    val pendingSeekState = remember(trackKey) { PendingLyricSeekHolder() }
    val pauseSyncState = remember(trackKey) { PauseSyncSnapshotHolder(activeLyricIndex, positionMs) }
    val karaokeSungCharsState = remember(trackKey) {
        val initialPos = if (isPlaying) estimatedPositionProvider() else positionMs
        val initialIdx = if (isPlaying && lyricLines.isNotEmpty()) {
            findActiveLyricIndex(lyricLines, initialPos, lyricOffsetMs)
        } else {
            activeLyricIndex
        }
        val initialLine = lyricLines.getOrNull(initialIdx)
        mutableFloatStateOf(
            if (initialLine?.hasWordTimings == true) {
                LyricTimeline(lyricOffsetMs)
                    .resolveLineProgress(lyricLines, initialIdx, initialPos)
                    .sungCharCount
            } else {
                initialLine?.text?.length?.toFloat() ?: 0f
            }
        )
    }
    // 调整歌词偏移或曲目歌词重新加载时，清除点击跳转临时接管并同步最新行号
    LaunchedEffect(trackKey, lyricOffsetMs, lyricLines) {
        pendingSeekState.clear()
        val pos = if (isPlaying) estimatedPositionProvider() else positionMs
        val syncedIdx = if (selected && foregroundVisible && isPlaying && lyricLines.isNotEmpty()) {
            findActiveLyricIndex(lyricLines, pos, lyricOffsetMs)
        } else {
            activeLyricIndex
        }
        liveActiveIndexState.intValue = syncedIdx
        pauseSyncState.update(activeLyricIndex, positionMs)
        val line = lyricLines.getOrNull(syncedIdx)
        karaokeSungCharsState.floatValue = if (line?.hasWordTimings == true) {
            LyricTimeline(lyricOffsetMs)
                .resolveLineProgress(lyricLines, syncedIdx, pos)
                .sungCharCount
        } else {
            line?.text?.length?.toFloat() ?: 0f
        }
    }
    // 非播放态（暂停/缓冲）下：仅当上游 positionMs 或 activeLyricIndex 真实推进时同步，
    // 避免播放态刚切行后 500ms 内点暂停或缓冲瞬间回退到上游滞后的旧行号。
    LaunchedEffect(selected, isPlaying, positionMs, activeLyricIndex, lyricOffsetMs, lyricLines) {
        if (isPlaying) {
            pauseSyncState.update(activeLyricIndex, positionMs)
            return@LaunchedEffect
        }
        val upstreamChanged = activeLyricIndex != pauseSyncState.lastUpstreamActiveIndex ||
            positionMs != pauseSyncState.lastUpstreamPositionMs
        pauseSyncState.update(activeLyricIndex, positionMs)
        if (!upstreamChanged && liveActiveIndexState.intValue in lyricLines.indices) {
            // 刚从播放切到暂停/缓冲且上游快照尚未到达，保持当前实时位置不回退
            val currentIdx = liveActiveIndexState.intValue
            val line = lyricLines.getOrNull(currentIdx)
            if (line?.hasWordTimings == true) {
                karaokeSungCharsState.floatValue = LyricTimeline(lyricOffsetMs)
                    .resolveLineProgress(lyricLines, currentIdx, estimatedPositionProvider())
                    .sungCharCount
            }
            return@LaunchedEffect
        }
        pendingSeekState.clear()
        liveActiveIndexState.intValue = activeLyricIndex
        val line = lyricLines.getOrNull(activeLyricIndex)
        karaokeSungCharsState.floatValue = if (line?.hasWordTimings == true) {
            LyricTimeline(lyricOffsetMs)
                .resolveLineProgress(lyricLines, activeLyricIndex, positionMs)
                .sungCharCount
        } else {
            line?.text?.length?.toFloat() ?: 0f
        }
    }
    // 混合调度帧循环：逐字演唱活跃区间内以 60/120fps 满帧驱动染色；
    // 普通逐行 LRC、前奏、间奏或行间停顿期精准休眠至下一事件前，兼顾 ≤16ms 切行精度与极低功耗。
    LaunchedEffect(selected, foregroundVisible, isPlaying, lyricOffsetMs, lyricLines, trackKey) {
        if (!selected || !foregroundVisible || !isPlaying || lyricLines.isEmpty()) return@LaunchedEffect
        val timeline = LyricTimeline(lyricOffsetMs)
        fun sampleFrame(frameTimeMs: Long): Long {
            val posMs = estimatedPositionProvider()
            val resolvedIdx = findActiveLyricIndex(lyricLines, posMs, lyricOffsetMs)
            val pinnedIdx = pendingSeekState.targetIndex
            val effectiveIdx = if (pinnedIdx != null) {
                if (pendingSeekState.deadlineFrameMs == 0L && frameTimeMs > 0L) {
                    pendingSeekState.deadlineFrameMs = frameTimeMs + PENDING_SEEK_HOLD_MS
                }
                val arrivedNearTarget = abs(posMs - pendingSeekState.targetPositionMs) <= PENDING_SEEK_ARRIVAL_TOLERANCE_MS
                val timedOut = frameTimeMs > 0L &&
                    pendingSeekState.deadlineFrameMs > 0L &&
                    frameTimeMs >= pendingSeekState.deadlineFrameMs
                if (arrivedNearTarget || timedOut) {
                    pendingSeekState.clear()
                    resolvedIdx
                } else {
                    pinnedIdx
                }
            } else {
                resolvedIdx
            }
            if (liveActiveIndexState.intValue != effectiveIdx) {
                liveActiveIndexState.intValue = effectiveIdx
            }
            val line = lyricLines.getOrNull(effectiveIdx)
            val holdingSeek = pendingSeekState.targetIndex != null
            karaokeSungCharsState.floatValue = if (line?.hasWordTimings == true) {
                if (holdingSeek) {
                    0f
                } else {
                    timeline.resolveLineProgress(lyricLines, effectiveIdx, posMs).sungCharCount
                }
            } else {
                line?.text?.length?.toFloat() ?: 0f
            }
            if (holdingSeek) return 0L

            val lookupMs = timeline.lookupPositionMs(posMs)
            if (line?.hasWordTimings == true) {
                val firstStart = line.words.first().startMs
                val lastEnd = line.words.last().endMs
                if (lookupMs in (firstStart - FRAME_PREWAKE_MS)..(lastEnd + FRAME_PREWAKE_MS)) {
                    return 0L
                }
                val nextEventMs = if (lookupMs < firstStart) {
                    firstStart
                } else {
                    lyricLines.getOrNull(effectiveIdx + 1)?.timeMs
                }
                return computeIdleSleepMs(nextEventMs, lookupMs)
            }
            val nextLineMs = lyricLines.getOrNull(effectiveIdx + 1)?.timeMs
            return computeIdleSleepMs(nextLineMs, lookupMs)
        }
        var nextSleepMs = sampleFrame(frameTimeMs = 0L)
        while (true) {
            if (nextSleepMs <= 0L) {
                withFrameMillis { frameTimeMs ->
                    nextSleepMs = sampleFrame(frameTimeMs)
                }
            } else {
                delay(nextSleepMs)
                nextSleepMs = sampleFrame(frameTimeMs = 0L)
            }
        }
    }
    val effectiveActiveIndex = if (selected && lyricLines.isNotEmpty()) {
        liveActiveIndexState.intValue
    } else {
        activeLyricIndex
    }
    val onSeekToLyricLine: (Int) -> Unit = { index ->
        if (index in lyricLines.indices) {
            val clickedLine = lyricLines[index]
            val targetPosMs = LyricTimeline(lyricOffsetMs).seekPositionMs(clickedLine.timeMs)
            pendingSeekState.pin(index, targetPosMs)
            liveActiveIndexState.intValue = index
            karaokeSungCharsState.floatValue = if (clickedLine.hasWordTimings) 0f else clickedLine.text.length.toFloat()
        }
        callbacks.onSeekToLyricLine(index)
    }
    val onNudgeLyricOffset = callbacks.onNudgeLyricOffset
    val onResetLyricOffset = callbacks.onResetLyricOffset
    val onSelectLyricTextAlign = callbacks.onSelectLyricTextAlign
    val onSelectLyricFontSize = callbacks.onSelectLyricFontSize
    val onToggleLyricTranslation = callbacks.onToggleLyricTranslation
    val onRetryLyric = callbacks.onRetryLyric
    val onSwitchToVinyl = callbacks.onSwitchToVinyl
    val listState = rememberLazyListState()
    // 浮层绑定到打开时的曲目键：切歌当帧即失效，不会出现「浮层还开着、读数却已换成新曲目」的中间帧
    var offsetPopupTrackKey by remember { mutableStateOf<String?>(null) }
    val showOffsetPopup = selected && offsetPopupTrackKey == trackKey
    var showAlignPopup by remember { mutableStateOf(false) }
    LaunchedEffect(selected) {
        if (!selected) {
            offsetPopupTrackKey = null
            showAlignPopup = false
        }
    }
    val offsetPopupTransition = remember { MutableTransitionState(false) }
    val alignPopupTransition = remember { MutableTransitionState(false) }
    var offsetEntryBounds by remember { mutableStateOf(Rect.Zero) }
    var alignEntryBounds by remember { mutableStateOf(Rect.Zero) }
    var sectionBounds by remember { mutableStateOf(Rect.Zero) }
    // 外层左右留白对称，用容器自身的窗口坐标反推窗口宽度，供浮层夹进屏幕安全区
    val windowWidthPx = (sectionBounds.left + sectionBounds.right).roundToInt()

    LaunchedEffect(showOffsetPopup) {
        offsetPopupTransition.targetState = showOffsetPopup
    }
    LaunchedEffect(showAlignPopup) {
        alignPopupTransition.targetState = showAlignPopup
    }

    var viewportHeight by remember { mutableIntStateOf(0) }
    val viewportDp = with(LocalDensity.current) { viewportHeight.toDp() }
    LaunchedEffect(
        selected, trackKey, effectiveActiveIndex, lyricLines, viewportHeight,
        lyricFontSize, showLyricTranslation, showLyricRomaji, isLyricLoading, lyricError
    ) {
        if (!selected || viewportHeight == 0 || lyricLines.isEmpty() || isLyricLoading || lyricError != null) {
            return@LaunchedEffect
        }
        if (effectiveActiveIndex !in lyricLines.indices) {
            listState.scrollToItem(0)
            return@LaunchedEffect
        }
        // 等新行字号和译文完成测量。远距离跳转先定位，再按实际高度对齐行中心。
        withFrameMillis { }
        fun target() = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == effectiveActiveIndex }
        val jump = target() == null
        if (jump) listState.scrollToItem(effectiveActiveIndex)
        val item = target() ?: return@LaunchedEffect
        // LazyColumn 的偏移以顶部留白结束处为零点，即视口高度的 42%。
        val distance = item.offset + item.size / 2f
        if (jump) listState.scrollBy(distance)
        else listState.animateScrollBy(distance, tween(420, easing = EaseOutCubic))
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .then(transition.stage(true))
            .onGloballyPositioned { sectionBounds = it.boundsInWindow() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(transition.drag)
                // 上 6 + 下 10 配合 48dp 热区，让 44dp 封面落在原型 8..52 的位置，整行仍为 64dp
                .padding(top = 6.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onSwitchToVinyl)
                .then(transition.anchor(PlayerSlot.LyricDisc, "返回封面")))
            Spacer(Modifier.width(8.dp))
            Spacer(Modifier.weight(1f).height(36.dp)
                .then(transition.anchor(PlayerSlot.LyricText, "${track.name} · ${track.artist}")))
            Box(
                // 记录入口的窗口坐标：浮层贴到屏幕边缘时据此把卡片推回安全区，并让箭头继续指向图标
                modifier = transition.fade(PlayerFade.LyricTools)
                    .onGloballyPositioned { alignEntryBounds = it.boundsInWindow() }
            ) {
                LyricAlignEntryButton(
                    align = lyricTextAlign,
                    expanded = showAlignPopup,
                    onClick = {
                        offsetPopupTrackKey = null
                        showAlignPopup = true
                    }
                )
                // 关闭后继续保留 Popup 组合，直到退场动画播完，避免卡片瞬间消失
                if (showAlignPopup || alignPopupTransition.currentState) {
                    LyricDisplayPopup(
                        currentAlign = lyricTextAlign,
                        currentFontSize = lyricFontSize,
                        showTranslation = showLyricTranslation,
                        showRomaji = showLyricRomaji,
                        desktopLyricEnabled = displayStyle.desktopLyricEnabled,
                        desktopLyricLocked = displayStyle.desktopLyricLocked,
                        anchorBounds = alignEntryBounds,
                        windowWidthPx = windowWidthPx,
                        visibleState = alignPopupTransition,
                        onSelectAlign = onSelectLyricTextAlign,
                        onSelectFontSize = onSelectLyricFontSize,
                        onToggleTranslation = onToggleLyricTranslation,
                        onToggleRomaji = callbacks.onToggleLyricRomaji,
                        onToggleDesktopLyric = callbacks.onToggleDesktopLyric,
                        onDismiss = { showAlignPopup = false }
                    )
                }
            }
            Box(
                // 记录入口的窗口坐标：浮层贴到屏幕左缘时据此把卡片推回安全区，并让箭头继续指向图标
                modifier = transition.fade(PlayerFade.LyricTools).onGloballyPositioned { offsetEntryBounds = it.boundsInWindow() }
            ) {
                LyricOffsetEntryButton(
                    offsetMs = lyricOffsetMs,
                    expanded = showOffsetPopup,
                    onClick = {
                        showAlignPopup = false
                        offsetPopupTrackKey = trackKey
                    }
                )
                // 关闭后继续保留 Popup 组合，直到退场动画播完，避免卡片瞬间消失
                if (showOffsetPopup || offsetPopupTransition.currentState) {
                    LyricOffsetPopup(
                        offsetMs = lyricOffsetMs,
                        anchorBounds = offsetEntryBounds,
                        windowWidthPx = windowWidthPx,
                        visibleState = offsetPopupTransition,
                        onNudge = onNudgeLyricOffset,
                        onReset = onResetLyricOffset,
                        onDismiss = { offsetPopupTrackKey = null }
                    )
                }
            }
            Box(modifier = transition.fade(PlayerFade.LyricTools)) {
                LyricBackToCoverButton(onClick = onSwitchToVinyl)
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .then(transition.fade(PlayerFade.Lyrics))
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            val skin = LocalFestivalSkin.current
            val ink = playerColors()
            val activeInk = skin?.color("lyrics.activeColor")
            val inactiveInk = skin?.color("lyrics.inactiveColor")
            when {
                isLyricLoading -> CircularProgressIndicator(color = ink.primary)
                lyricError != null -> MaterialTheme(colorScheme = ink) {
                    XMusicRequestErrorState(
                        title = "歌词加载失败",
                        description = lyricError,
                        onRetry = onRetryLyric
                    )
                }
                lyricLines.isEmpty() -> Text(
                    text = "暂无歌词",
                    style = MaterialTheme.typography.bodyMedium,
                    color = ink.onSurfaceVariant
                )
                else -> {
                    val baseSize = when (lyricFontSize) {
                        LyricFontSize.SMALL -> 15.sp
                        LyricFontSize.NORMAL -> 17.sp
                        LyricFontSize.LARGE -> 20.sp
                    }
                    val activeSize = when (lyricFontSize) {
                        LyricFontSize.SMALL -> 18.sp
                        LyricFontSize.NORMAL -> 21.sp
                        LyricFontSize.LARGE -> 24.sp
                    }
                    val baseLh = when (lyricFontSize) {
                        LyricFontSize.SMALL -> 22.sp
                        LyricFontSize.NORMAL -> 25.sp
                        LyricFontSize.LARGE -> 29.sp
                    }
                    val activeLh = when (lyricFontSize) {
                        LyricFontSize.SMALL -> 26.sp
                        LyricFontSize.NORMAL -> 29.sp
                        LyricFontSize.LARGE -> 33.sp
                    }
                    val transSize = when (lyricFontSize) {
                        LyricFontSize.SMALL -> 12.sp
                        LyricFontSize.NORMAL -> 13.sp
                        LyricFontSize.LARGE -> 15.sp
                    }
                    val transLh = when (lyricFontSize) {
                        LyricFontSize.SMALL -> 17.sp
                        LyricFontSize.NORMAL -> 19.sp
                        LyricFontSize.LARGE -> 22.sp
                    }
                    val textAlign = when (lyricTextAlign) {
                        LyricTextAlign.LEFT -> TextAlign.Start
                        LyricTextAlign.CENTER -> TextAlign.Center
                        LyricTextAlign.RIGHT -> TextAlign.End
                    }
                    val edgeFadeFraction = if (skin == null) .12f else .06f
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(top = viewportDp * .42f, bottom = viewportDp * .58f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .onSizeChanged { viewportHeight = it.height }
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithCache {
                                val mask = Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    edgeFadeFraction to Color.Black,
                                    (1f - edgeFadeFraction) to Color.Black,
                                    1f to Color.Transparent
                                )
                                onDrawWithContent {
                                    drawContent()
                                    drawRect(mask, blendMode = BlendMode.DstIn)
                                }
                            }
                    ) {
                        itemsIndexed(lyricLines) { index, line ->
                            val isActive = index == effectiveActiveIndex
                            val emphasis by animateFloatAsState(
                                targetValue = if (isActive) 1f else 0f,
                                animationSpec = tween(340, easing = LyricLineEasing)
                            )
                            val pivot = when (lyricTextAlign) {
                                LyricTextAlign.LEFT -> 0f
                                LyricTextAlign.CENTER -> .5f
                                LyricTextAlign.RIGHT -> 1f
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        transformOrigin = TransformOrigin(pivot, .5f)
                                        scaleX = .94f + .06f * emphasis
                                        scaleY = scaleX
                                        // 逐字行的未唱部分已有半透明底色，入场时减少叠加压暗。
                                        val startAlpha = if (isActive && line.hasWordTimings) .68f else .48f
                                        alpha = startAlpha + (1f - startAlpha) * emphasis
                                        translationY = if (isActive) 8.dp.toPx() * (1f - emphasis) else 0f
                                    }
                                    .clip(RoundedCornerShape(XMusicRadius.sm))
                                    .clickable { onSeekToLyricLine(index) }
                                    .padding(horizontal = 8.dp, vertical = 10.dp)
                            ) {
                                if (isActive && line.hasWordTimings) {
                                    KaraokeFullLyricText(
                                        text = line.text,
                                        fontSize = activeSize,
                                        lineHeight = activeLh,
                                        textAlign = textAlign,
                                        baseColor = inactiveInk ?: ink.onSurface.copy(alpha = 0.42f),
                                        highlightColor = activeInk ?: ink.onSurface,
                                        sungCharCountProvider = { karaokeSungCharsState.floatValue },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    Text(
                                        text = line.text,
                                        fontSize = if (isActive) activeSize else baseSize,
                                        lineHeight = if (isActive) activeLh else baseLh,
                                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                        color = (if (isActive) activeInk else inactiveInk) ?: if (isActive) {
                                            ink.onSurface
                                        } else {
                                            ink.onSurfaceVariant
                                        },
                                        textAlign = textAlign,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                val romaji = line.romaji?.takeIf { showLyricRomaji && it.isNotBlank() }
                                if (romaji != null) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = romaji,
                                        fontSize = transSize,
                                        lineHeight = transLh,
                                        fontWeight = FontWeight.Normal,
                                        color = (if (isActive) activeInk else inactiveInk) ?: if (isActive) {
                                            ink.primary.copy(alpha = 0.82f)
                                        } else {
                                            ink.onSurfaceVariant
                                        },
                                        textAlign = textAlign,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                val translation = line.translation?.takeIf { showLyricTranslation && it.isNotBlank() }
                                if (translation != null) {
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = translation,
                                        fontSize = transSize,
                                        lineHeight = transLh,
                                        fontWeight = FontWeight.Normal,
                                        color = (if (isActive) activeInk else inactiveInk) ?: if (isActive) {
                                            ink.onSurface.copy(alpha = 0.72f)
                                        } else {
                                            ink.onSurfaceVariant
                                        },
                                        textAlign = textAlign,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 歌词对齐入口：图标随当前对齐方式变化；浮层展开时铺令牌容器底色。
 */
@Composable
private fun LyricAlignEntryButton(
    align: LyricTextAlign,
    expanded: Boolean,
    onClick: () -> Unit
) {
    LyricToolsButton(
        icon = when (align) {
            LyricTextAlign.LEFT -> XMusicIcons.LyricAlignLeft
            LyricTextAlign.CENTER -> XMusicIcons.LyricAlignCenter
            LyricTextAlign.RIGHT -> XMusicIcons.LyricAlignRight
        },
        contentDescription = "歌词对齐，当前${align.displayName}",
        tint = if (expanded) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            playerColors().onSurface
        },
        expanded = expanded,
        iconSize = 20.dp,
        onClick = onClick
    )
}

/**
 * 歌词偏移入口：波形图标；偏移非零时图标使用主题色。
 */
@Composable
private fun LyricOffsetEntryButton(
    offsetMs: Long,
    expanded: Boolean,
    onClick: () -> Unit
) {
    val hasOffset = offsetMs != 0L
    LyricToolsButton(
        icon = XMusicIcons.LyricOffset,
        contentDescription = if (hasOffset) {
            "调整歌词偏移，当前 ${formatLyricOffset(offsetMs)}"
        } else {
            "调整歌词偏移，未调整"
        },
        // 偏移生效时主题色优先，与原型里 id 选择器压过展开态配色一致
        tint = when {
            hasOffset -> playerColors().primary
            expanded -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> playerColors().onSurface
        },
        expanded = expanded,
        iconSize = 21.dp,
        onClick = onClick
    )
}

/**
 * 标题行图标入口：视觉 40dp、热区补到 48dp；浮层展开时铺 primaryContainer 圆底。
 */
@Composable
private fun LyricToolsButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    expanded: Boolean,
    iconSize: Dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    if (expanded) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * 返回封面：无底色的纯文字按钮，视觉最小宽 44dp、热区 48dp。
 */
@Composable
private fun LyricBackToCoverButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .height(40.dp)
                .widthIn(min = 44.dp)
                .clip(CircleShape)
                .padding(horizontal = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "封面",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = playerColors().onSurface,
                maxLines = 1
            )
        }
    }
}

/** 点击歌词行等待播放器完成 seek 的最大保护时长（毫秒）。 */
private const val PENDING_SEEK_HOLD_MS: Long = 600L

/** 点击歌词行后判定播放器时钟已到达目标起点的容差（毫秒），防止同句重唱瞬间误解除接管。 */
private const val PENDING_SEEK_ARRIVAL_TOLERANCE_MS: Long = 350L

/** 距离逐字区间或下一行切入前的提前唤醒余量（毫秒，约 2 帧）。 */
private const val FRAME_PREWAKE_MS: Long = 36L

/** 非逐字活跃期（普通 LRC / 前奏 / 间奏）的最大休眠上限（毫秒），兼顾倍速切换与外部 seek 响应。 */
private const val IDLE_MAX_SLEEP_MS: Long = 250L

/**
 * 计算非逐字活跃期距离下一次切行/起唱的安全休眠时长：
 * 除以 2 兼容最高 2.0x 倍速播放，接近事件点前提前切回满帧采样。
 */
internal fun computeIdleSleepMs(nextEventMs: Long?, lookupMs: Long): Long {
    if (nextEventMs == null) return IDLE_MAX_SLEEP_MS
    val remaining = nextEventMs - lookupMs
    if (remaining <= FRAME_PREWAKE_MS) return 0L
    return ((remaining - FRAME_PREWAKE_MS) / 2L).coerceIn(16L, IDLE_MAX_SLEEP_MS)
}

/** 点击歌词行后的轻量临时接管句柄，防止异步 seek 生效前帧循环将高亮或进度回弹至旧位置。 */
private class PendingLyricSeekHolder {
    var targetIndex: Int? = null
    var targetPositionMs: Long = 0L
    var deadlineFrameMs: Long = 0L

    fun pin(index: Int, targetPositionMs: Long) {
        targetIndex = index
        this.targetPositionMs = targetPositionMs
        deadlineFrameMs = 0L
    }

    fun clear() {
        targetIndex = null
        targetPositionMs = 0L
        deadlineFrameMs = 0L
    }
}

/** 记录最近一次观测到的上游播控快照，避免刚暂停/缓冲时回退到尚未刷新的旧行号。 */
private class PauseSyncSnapshotHolder(
    var lastUpstreamActiveIndex: Int,
    var lastUpstreamPositionMs: Long
) {
    fun update(activeIndex: Int, positionMs: Long) {
        lastUpstreamActiveIndex = activeIndex
        lastUpstreamPositionMs = positionMs
    }
}

/** 持有同帧布局测量结果，使 `onTextLayout` 到 `drawWithContent` 零额外重组且首帧即可绘制高亮。 */
private class TextLayoutHolder(var value: TextLayoutResult? = null)

/**
 * 全屏播放页卡拉 OK 逐字染色文本：
 * 底层绘制未唱淡色，顶层在 `drawWithContent` 阶段按视觉行精确裁剪高亮色，
 * 60fps 帧循环仅触发绘制而不触发 Composable 重组，完整兼容自动换行与左/中/右对齐。
 */
@Composable
private fun KaraokeFullLyricText(
    text: String,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    textAlign: TextAlign,
    baseColor: Color,
    highlightColor: Color,
    sungCharCountProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    val layoutHolder = remember(text, fontSize, textAlign) { TextLayoutHolder() }
    Box(modifier = modifier) {
        Text(
            text = text,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = FontWeight.Bold,
            color = baseColor,
            textAlign = textAlign,
            onTextLayout = { layoutHolder.value = it },
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = text,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = FontWeight.Bold,
            color = highlightColor,
            textAlign = textAlign,
            modifier = Modifier
                .fillMaxWidth()
                .drawWithContent {
                    val layout = layoutHolder.value ?: return@drawWithContent
                    val sungChars = sungCharCountProvider()
                    if (sungChars <= 0f) return@drawWithContent
                    val textLen = text.length
                    if (textLen == 0) return@drawWithContent
                    for (lineIdx in 0 until layout.lineCount) {
                        val lineStart = layout.getLineStart(lineIdx)
                        val lineEnd = layout.getLineEnd(lineIdx, visibleEnd = true)
                        if (sungChars <= lineStart) break
                        val top = layout.getLineTop(lineIdx)
                        val bottom = layout.getLineBottom(lineIdx)
                        if (sungChars >= lineEnd) {
                            clipRect(0f, top, size.width, bottom) {
                                this@drawWithContent.drawContent()
                            }
                        } else {
                            var unitStart = sungChars.toInt().coerceIn(lineStart, (lineEnd - 1).coerceAtLeast(lineStart))
                            if (unitStart > lineStart &&
                                text[unitStart].isLowSurrogate() &&
                                text[unitStart - 1].isHighSurrogate()
                            ) {
                                unitStart -= 1
                            }
                            val unitLen = if (
                                unitStart + 1 < lineEnd &&
                                text[unitStart].isHighSurrogate() &&
                                text[unitStart + 1].isLowSurrogate()
                            ) 2 else 1
                            val unitEnd = (unitStart + unitLen).coerceAtMost(lineEnd)
                            val frac = ((sungChars - unitStart) / unitLen.toFloat()).coerceIn(0f, 1f)
                            val startX = layout.getHorizontalPosition(unitStart, usePrimaryDirection = true)
                            // 关键：折行末字 unitEnd == lineEnd 时必须取本行右边界，否则会跳到下一行行首导致倒退闪烁
                            val endX = if (unitEnd < lineEnd) {
                                layout.getHorizontalPosition(unitEnd, usePrimaryDirection = true)
                            } else {
                                layout.getLineRight(lineIdx)
                            }
                            val splitX = (startX + (endX - startX) * frac).coerceIn(0f, size.width)
                            if (splitX > 0f) {
                                clipRect(0f, top, splitX, bottom) {
                                    this@drawWithContent.drawContent()
                                }
                            }
                        }
                    }
                }
        )
    }
}
