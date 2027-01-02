package com.xmusic.feature.player

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.xmusic.core.designsystem.theme.LocalSceneMotionGate
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.xmusic.core.designsystem.component.LocalPlaybackWaveVisible
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import kotlinx.coroutines.flow.first
import kotlin.math.pow

/** 页面只上报未裁剪的锚点，旋转角和过渡进度仅在绘制阶段读取。 */
internal class AndroidPlayerTransition(initial: PlayerPage) : PlayerTransition {
    private val engine = PlayerMotionEngine(initial)
    private val bounds = mutableStateMapOf<PlayerSlot, Rect>()
    var root by mutableStateOf(Offset.Zero)
    var height = 0f
    var frame by mutableStateOf(engine.frame)
        private set
    var angle by mutableFloatStateOf(0f)
    var present by mutableStateOf(initial != PlayerPage.Mini)
        private set
    var moving by mutableStateOf(false)
        private set
    var dragging by mutableStateOf(false)
        private set
    var detail by mutableStateOf(PlayerPage.Cover)
    var compactDockSplit by mutableStateOf(false)
    var dockPanelExpanded by mutableStateOf(false)
    var miniSurfaceCornerDp by mutableStateOf(27.dp)
    var compactFold by mutableStateOf<(() -> Float)?>(null)
    val routeExpansion get() = 1f - (compactFold?.invoke() ?: 0f)
    fun configureOrigin() {
        engine.origin = when {
            !compactDockSplit -> MiniOrigin.Bar
            dockPanelExpanded -> MiniOrigin.Panel
            else -> MiniOrigin.Capsule
        }
    }
    var miniVisible = false
    var onExpanded: (Boolean) -> Unit = {}
    var scale by mutableFloatStateOf(1f)

    override fun rect(slot: PlayerSlot): Rect? = bounds[slot]?.translate(-root)

    override fun surfaceAnchor(cornerRadius: Dp): Modifier =
        Modifier.onGloballyPositioned {
            miniSurfaceCornerDp = cornerRadius
            bounds[PlayerSlot.MiniSurface] = Rect(it.positionInRoot(), it.size.toSize())
        }

    override fun anchor(slot: PlayerSlot, description: String?): Modifier {
        val semantics = if (description == null) Modifier else Modifier.semantics {
            contentDescription = description
        }
        return semantics.onGloballyPositioned {
            bounds[slot] = Rect(it.positionInRoot(), it.size.toSize())
        }.drawWithContent { /* 只留命中区域，图像和文字由共享层绘制。 */ }
    }

    // 静止时由面板本身绘制，保留面板独有的裁切、按压及下拉手势。
    override fun panelSource(slot: PlayerSlot) = Modifier.onGloballyPositioned {
        bounds[slot] = Rect(it.positionInRoot(), it.size.toSize())
    }.graphicsLayer {
        alpha = if (dockPanelExpanded) 1f - panelTransfer() else 1f
    }

    fun panelTransfer() = smooth(0f, .1f, 1f - frame.position.mini)

    /**
     * 面板↔全屏飞行判定：由面板展开态与动画/拖动标志派生的粗粒度布尔，逐帧动画进度不参与。
     * 仅供可见文案保持总时长，避免剩余模式的负号漏进面板与飞行文本。
     */
    override val panelTransferring: Boolean
        get() = dockPanelExpanded && (moving || dragging)

    /** 按真实布局换算 dp 间距。交叉时仅淡出播控，避免覆盖唱片、进度与时间。 */
    fun panelVisibility(center: Offset, density: Float, queue: Boolean = false): Float {
        val t = 1f - frame.position.mini
        if (t <= 0f || t >= 1f || center == Offset.Unspecified) return 1f
        fun point(a: PlayerSlot, b: PlayerSlot): Offset? {
            val start = rect(a)?.center ?: return null
            val end = rect(b)?.center ?: return null
            return start + (end - start) * t
        }
        val line = point(PlayerSlot.PanelTimeline, PlayerSlot.FullTimeline)
        val time = if (queue) point(PlayerSlot.PanelDuration, PlayerSlot.FullDuration) else null
        val play = point(PlayerSlot.MiniPlay, PlayerSlot.Play)
        val disc = record(density)
        return panelClearance(
            line?.let { kotlin.math.abs(center.y - it.y + 6f * density * t) / density } ?: 100f,
            time?.let { kotlin.math.abs(center.y - it.y) / density } ?: 100f,
            play?.let { (center - it).getDistance() / density - 16f * (1f + t) } ?: 100f,
            disc?.let { ((center - it.center).getDistance() - it.diameter / 2f) / density } ?: 100f
        )
    }

    // 在未变换的外层测量目标，子图层根据同一可反向进度接手，避免位移反馈到测量。
    override fun panelTarget(source: PlayerSlot, target: PlayerSlot, fallback: PlayerFade): Modifier {
        if (!dockPanelExpanded) return fade(fallback)
        return Modifier.onGloballyPositioned {
            bounds[target] = Rect(it.positionInRoot(), it.size.toSize())
        }.layout { measurable, constraints ->
            val child = measurable.measure(constraints)
            layout(child.width, child.height) {
                child.placeWithLayer(0, 0) {
                    val from = rect(source)
                    val to = rect(target)
                    val mini = frame.position.mini
                    alpha = if (target == PlayerSlot.FullFavorite) {
                        panelTransfer() * smooth(0f, .15f, frame.position.cover)
                    } else panelTransfer()
                    if (from != null && to != null && to.width > 0f && mini > 0f) {
                        translationX = (from.center.x - to.center.x) * mini
                        translationY = (from.center.y - to.center.y) * mini
                        val t = 1f - mini
                        when (source) {
                            PlayerSlot.PanelPrevious -> {
                                translationY = (from.center.y - to.center.y) * (1f - panelButtonTravel(t))
                                alpha *= panelVisibility(to.center + Offset(translationX, translationY), density)
                            }
                            PlayerSlot.PanelFavorite -> translationY += 88.dp.toPx() * frame.position.cover * mini
                            PlayerSlot.PanelTimeline -> translationY += 6.dp.toPx() * mini
                            else -> Unit
                        }
                        scaleX = 1f + (from.width / to.width - 1f) * mini
                        scaleY = if (source == PlayerSlot.PanelTimeline) 1f else scaleX
                    }
                }
            }
        }
    }

    private val windowShape = SurfaceWindowShape(this)
    override val surfaceWindow = Modifier.graphicsLayer {
        val open = 1f - frame.position.mini
        val hasOrigin = rect(PlayerSlot.MiniSurface) != null
        alpha = smooth(0f, if (hasOrigin) .08f else .16f, open)
        clip = hasOrigin && open < .999f
        if (clip) shape = windowShape
    }

    override fun fade(part: PlayerFade) = Modifier.graphicsLayer {
        val p = frame.position
        val open = 1f - p.mini
        alpha = when (part) {
            PlayerFade.SurfaceDepth -> smooth(.12f, .86f, open)
            PlayerFade.Wave -> smooth(.56f, .94f, open)
            PlayerFade.Toolbar -> smooth(.32f, .94f, open)
            PlayerFade.Progress -> {
                val t = smooth(.2f, .88f, open)
                scaleX = .35f + .65f * t
                translationY = 28.dp.toPx() * (1f - t)
                smooth(.2f, .82f, open)
            }
            PlayerFade.Preview -> smooth(.74f, 1f, p.cover)
            PlayerFade.Favorite -> smooth(.52f, 1f, p.cover)
            PlayerFade.LyricTools -> smooth(.56f, 1f, p.lyrics)
            PlayerFade.Lyrics -> smooth(.35f, .98f, p.lyrics)
            PlayerFade.DockNav -> {
                val visible = 1f - smooth(0f, .19f, open)
                translationY = 9.dp.toPx() * (1f - visible)
                visible
            }
            PlayerFade.DockShell -> 1f - smooth(.04f, .21f, open)
        }
    }.then(if (part == PlayerFade.Lyrics) Modifier.drawWithContent {
        val p = frame.position
        val top = size.height * (p.mini * 1.26f + p.cover * .86f).coerceIn(0f, 1f)
        clipRect(top = top) { this@drawWithContent.drawContent() }
    } else Modifier)

    override fun stage(lyrics: Boolean): Modifier {
        val active = lyrics == (detail == PlayerPage.Lyrics)
        val target = if (active) Modifier.zIndex(1f) else Modifier.clearAndSetSemantics {}
        return target.layout { measurable, constraints ->
            val child = measurable.measure(constraints)
            layout(child.width, child.height) {
                // 预测布局必须先放置两页，普通布局才能在转场中启用原先隐藏的页面。
                if (isLookingAhead || active || moving || dragging) child.place(0, 0)
            }
        }
    }

    fun move(page: PlayerPage, instant: Boolean) {
        engine.moveTo(page, instant || scale == 0f)
        publish()
    }

    fun advance(ms: Float) {
        if (scale == 0f) engine.finish() else engine.advance(ms / scale)
        publish()
    }

    private fun publish() {
        frame = engine.frame
        present = engine.frame.position.mini < 1f || engine.target != PlayerPage.Mini
        moving = engine.animating
        dragging = engine.dragging
    }

    override val drag = Modifier.pointerInput(this) {
        val tracker = VelocityTracker()
        var distance = 1f
        fun release(cancel: Boolean) {
            if (!engine.dragging) return
            val speed = if (cancel) 0f else tracker.calculateVelocity().y / density / 1000f
            val destination = engine.release(speed, distance / density, cancel)
            if (scale == 0f) engine.finish()
            publish()
            if (!cancel) onExpanded(destination != PlayerPage.Mini)
        }
        try {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!miniVisible) return@awaitEachGesture
                val isDocked = !engine.dragging && engine.frame.position.mini > 0.99f
                var upOrFullscreenStarted = false
                val slop = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
                    // 停靠态仅向上滑（over < 0）触发全屏转场，向下滑放行给精简控制面板下拉收起。
                    if (!isDocked || over < 0f) {
                        upOrFullscreenStarted = true
                        change.consume()
                    }
                }
                if (slop == null || !upOrFullscreenStarted) return@awaitEachGesture
                tracker.resetTracking()
                distance = maxOf(220.dp.toPx(), height * .48f)
                engine.startDrag(detail)
                val initialDelta = slop.position.y - down.position.y
                tracker.addPosition(slop.uptimeMillis, slop.position)
                engine.dragBy(initialDelta / distance)
                publish()
                val completed = verticalDrag(slop.id) { change ->
                    if (engine.dragging) {
                        tracker.addPosition(change.uptimeMillis, change.position)
                        engine.dragBy(change.positionChange().y / distance)
                        change.consume()
                        publish()
                    }
                }
                release(!completed)
            }
        } finally {
            release(true)
        }
    }
}

@Composable
actual fun PlayerTransitionHost(
    playback: PlaybackState,
    expanded: Boolean,
    lyrics: Boolean,
    miniVisible: Boolean,
    compactDockSplit: Boolean,
    compactFold: (() -> Float)?,
    dockPanelExpanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    home: @Composable (PlayerTransition) -> Unit,
    detail: @Composable (PlayerTransition) -> Unit
) {
    val stage = if (lyrics) PlayerPage.Lyrics else PlayerPage.Cover
    val target = if (expanded) stage else PlayerPage.Mini
    val motion = remember { AndroidPlayerTransition(target) }
    val hasTrack = playback.currentTrack != null
    val playing = playback.status == PlaybackStatus.PLAYING
    SideEffect {
        motion.miniVisible = miniVisible
        motion.compactDockSplit = compactDockSplit
        motion.compactFold = compactFold
        motion.dockPanelExpanded = dockPanelExpanded && compactDockSplit
        motion.configureOrigin()
        motion.onExpanded = onExpandedChange
    }
    LaunchedEffect(motion) {
        val durationScale = coroutineContext[MotionDurationScale]
        snapshotFlow { durationScale?.scaleFactor ?: 1f }.collect { motion.scale = it }
    }
    LaunchedEffect(target, stage, miniVisible, hasTrack) {
        motion.scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        motion.detail = stage
        motion.move(target, !hasTrack || !miniVisible)
    }
    LaunchedEffect(motion) {
        while (true) {
            snapshotFlow { motion.moving }.first { it }
            var previous = 0L
            while (motion.moving) {
                withFrameNanos { now ->
                    if (previous != 0L) motion.advance((now - previous) / 1_000_000f)
                    previous = now
                }
            }
        }
    }
    // 与目标页、拖拽、播放进度刷新解耦；后台或静止歌词页停止旋转请求帧，暂停时保留最后绘制的相位。
    val lifecycleOwner = LocalLifecycleOwner.current
    val waveVisible = LocalPlaybackWaveVisible.current
    val discVisible = hasTrack && (miniVisible || expanded || motion.present || motion.moving || motion.dragging)
    val shouldSpin = playing && motion.scale > 0f && waveVisible && discVisible && !(expanded && lyrics && !motion.moving && !motion.dragging)
    val isMiniOnly = !expanded && !motion.moving && !motion.dragging
    // 90 Hz 的单帧约 11.1 ms，固定等待 16.7 ms 会退到 45 帧。
    // 留出时钟抖动余量，60/90 Hz 每帧更新，120 Hz 隔帧更新。角速度仍按实际时间计算。
    val spinFrameIntervalNs = if (isMiniOnly) 33_333_333L else 10_000_000L
    LaunchedEffect(shouldSpin, lifecycleOwner, spinFrameIntervalNs) {
        if (!shouldSpin) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastRenderedNs = 0L
            while (true) {
                withFrameNanos { now ->
                    if (lastRenderedNs == 0L) {
                        lastRenderedNs = now
                    } else {
                        val elapsedNs = now - lastRenderedNs
                        if (elapsedNs >= spinFrameIntervalNs) {
                            motion.angle = advanceVinyl(motion.angle, elapsedNs / 1_000_000f)
                            lastRenderedNs = now
                        }
                    }
                }
            }
        }
    }
    val showDetail = hasTrack && (expanded || motion.present || motion.moving || motion.dragging)
    val homeWaveVisible = waveVisible && (!showDetail || motion.moving || motion.dragging)
    val palette = rememberPlayerPalette(playback.currentTrack?.coverUrl)
    CompositionLocalProvider(
        LocalPlayerPalette provides palette,
        LocalSceneMotionGate provides LocalSceneMotionGate.current.copy(
            isTransitioning = motion.moving || motion.dragging
        )
    ) {
        Box(Modifier.fillMaxSize().onGloballyPositioned {
            motion.root = it.positionInRoot()
            motion.height = it.size.height.toFloat()
        }) {
            CompositionLocalProvider(LocalPlaybackWaveVisible provides homeWaveVisible) {
                Box(if (showDetail) Modifier.clearAndSetSemantics {} else Modifier) {
                    home(motion)
                }
            }
            if (showDetail) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val open = 1f - motion.frame.position.mini
                            val shade = 0.42f * smooth(0f, 0.4f, open)
                            if (shade > 0f) {
                                drawRect(Color.Black.copy(alpha = shade))
                            }
                        }
                        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                ) {
                    detail(motion)
                }
            }
            if (hasTrack && (miniVisible || showDetail)) {
                PlayerArtwork(motion, playback)
            }
        }
    }
}

/**
 * 在绘制阶段按当前展开进度裁剪全屏播放器曲面窗口（对应 H5 `player-surface.js`），
 * 在绘制阶段读取进度，不随拖动重组内容。
 */
private class SurfaceWindowShape(
    private val motion: AndroidPlayerTransition
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val origin = motion.rect(PlayerSlot.MiniSurface)
            ?: return Outline.Rectangle(Rect(0f, 0f, size.width, size.height))
        val open = (1f - motion.frame.position.mini).coerceIn(0f, 1f)
        val top = origin.top * (1f - open / 0.78f).coerceAtLeast(0f).pow(1.45f)
        val sideEnd = if (motion.compactDockSplit && !motion.dockPanelExpanded) 0.52f else 0.38f
        val sides = 1f - smooth(0f, sideEnd, open)
        val left = origin.left * sides
        val right = (size.width - origin.right).coerceAtLeast(0f) * sides
        val bottomEnd = if (motion.dockPanelExpanded) 0.18f else 0.26f
        val bottom = (size.height - origin.bottom).coerceAtLeast(0f) * (1f - smooth(0f, bottomEnd, open))
        val radiusPx = with(density) { motion.miniSurfaceCornerDp.toPx() } * (1f - smooth(0.12f, 0.62f, open))
        val rectRight = (size.width - right).coerceAtLeast(left + 1f)
        val rectBottom = (size.height - bottom).coerceAtLeast(top + 1f)
        return Outline.Rounded(
            RoundRect(
                left = left,
                top = top,
                right = rectRight,
                bottom = rectBottom,
                cornerRadius = CornerRadius(radiusPx, radiusPx)
            )
        )
    }
}
