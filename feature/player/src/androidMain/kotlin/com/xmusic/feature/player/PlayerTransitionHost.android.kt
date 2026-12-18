package com.xmusic.feature.player

import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.xmusic.core.designsystem.component.LocalPlaybackWaveVisible
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import kotlinx.coroutines.flow.first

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
    var miniVisible = false
    var onExpanded: (Boolean) -> Unit = {}
    var scale = 1f

    fun rect(slot: PlayerSlot): Rect? = bounds[slot]?.translate(-root)

    override fun anchor(slot: PlayerSlot, description: String?): Modifier {
        val semantics = if (description == null) Modifier else Modifier.semantics {
            contentDescription = description
        }
        return semantics.onGloballyPositioned {
            bounds[slot] = Rect(it.positionInRoot(), it.size.toSize())
        }.drawWithContent { /* 只留命中区域，图像和文字由共享层绘制。 */ }
    }

    override fun fade(part: PlayerFade) = Modifier.graphicsLayer {
        val p = frame.position
        val open = 1f - p.mini
        alpha = when (part) {
            PlayerFade.Toolbar -> smooth(.32f, .94f, open)
            PlayerFade.Progress -> {
                scaleX = .35f + .65f * smooth(.2f, 1f, open)
                smooth(.32f, .87f, open)
            }
            PlayerFade.Preview -> smooth(.74f, 1f, p.cover)
            PlayerFade.Favorite -> smooth(.52f, 1f, p.cover)
            PlayerFade.LyricTools -> smooth(.56f, 1f, p.lyrics)
            PlayerFade.Lyrics -> smooth(.35f, .98f, p.lyrics)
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
            publish()
            if (!cancel) onExpanded(destination != PlayerPage.Mini)
        }
        try {
            detectVerticalDragGestures(
                onDragStart = {
                    if (miniVisible && scale > 0f) {
                        tracker.resetTracking()
                        distance = maxOf(220.dp.toPx(), height * .48f)
                        engine.startDrag(detail)
                        publish()
                    }
                },
                onVerticalDrag = { change, delta ->
                    if (engine.dragging) {
                        tracker.addPosition(change.uptimeMillis, change.position)
                        engine.dragBy(delta / distance)
                        publish()
                    }
                },
                onDragEnd = { release(false) },
                onDragCancel = { release(true) }
            )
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
        motion.onExpanded = onExpandedChange
    }
    LaunchedEffect(target, miniVisible, hasTrack) {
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
    val shouldSpin = playing && waveVisible && discVisible && !(expanded && lyrics && !motion.moving && !motion.dragging)
    val isMiniOnly = !expanded && !motion.moving && !motion.dragging
    val spinFrameIntervalNs = if (isMiniOnly) 33_333_333L else 16_666_666L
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
            Box(Modifier.fillMaxSize().graphicsLayer {
                alpha = smooth(0f, .16f, 1f - motion.frame.position.mini)
            }.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }) {
                detail(motion)
            }
        }
        if (hasTrack && (miniVisible || showDetail)) {
            PlayerArtwork(motion, playback)
        }
    }
}
