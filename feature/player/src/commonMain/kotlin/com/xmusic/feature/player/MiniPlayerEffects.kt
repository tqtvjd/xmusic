package com.xmusic.feature.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.xmusic.core.designsystem.theme.LocalSceneMotionGate
import com.xmusic.core.designsystem.theme.SkinFrameRate
import com.xmusic.core.designsystem.theme.isReducedMotionOrPowerSave
import com.xmusic.core.designsystem.theme.rememberSkinAnimationClock
import com.xmusic.core.model.MiniPlayerTexture
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * 计算迷你播放器在精简模式折叠过程中材质层的渐变透明因子（对齐 H5 `mini-texture.css`）。
 */
internal fun computeMiniTextureFoldAlpha(fold: Float): Float =
    (1f - 3f * fold).coerceIn(0f, 1f)

/**
 * 迷你播放器低功耗背景材质层（支持 `VINYL` 黑胶流光与 `WAVE` 流动声波，`PLAIN` 零节点零帧率）。
 */
@Composable
internal fun MiniPlayerTextureOverlay(
    texture: MiniPlayerTexture,
    playing: Boolean,
    tintColor: Color,
    foldProvider: (() -> Float)?,
    modifier: Modifier = Modifier
) {
    if (texture == MiniPlayerTexture.PLAIN) return
    val gate = LocalSceneMotionGate.current
    val clock = rememberSkinAnimationClock(
        active = playing && gate.animationsAllowed,
        frameRate = SkinFrameRate.AMBIENT_30
    )

    Spacer(
        modifier = modifier
            .clipToBounds()
            .graphicsLayer {
                alpha = computeMiniTextureFoldAlpha(foldProvider?.invoke() ?: 0f)
            }
            .drawWithCache {
                when (texture) {
                    MiniPlayerTexture.VINYL -> {
                        val center = Offset(29.dp.toPx(), size.height / 2f)
                        val grooveStroke = Stroke(width = 0.8.dp.toPx())
                        val sweepColors = listOf(
                            Color.Transparent,
                            tintColor.copy(alpha = 0.14f),
                            Color.Transparent,
                            Color.Transparent,
                            tintColor.copy(alpha = 0.11f),
                            Color.Transparent
                        )
                        val sweepBrush = Brush.sweepGradient(sweepColors, center)
                        onDrawBehind {
                            val angle = (clock.elapsedSeconds * 30f) % 360f
                            val maxR = size.width * 0.52f
                            var r = 24.dp.toPx()
                            val step = 4.dp.toPx()
                            while (r < maxR) {
                                val fade = (1f - (r / maxR)).coerceIn(0f, 1f)
                                drawCircle(
                                    color = tintColor,
                                    radius = r,
                                    center = center,
                                    alpha = 0.12f * fade,
                                    style = grooveStroke
                                )
                                r += step
                            }
                            rotate(degrees = angle, pivot = center) {
                                drawCircle(
                                    brush = sweepBrush,
                                    radius = maxR,
                                    center = center
                                )
                            }
                        }
                    }
                    MiniPlayerTexture.WAVE -> {
                        val periodPx = 180.dp.toPx()
                        val totalW = size.width + periodPx * 2f
                        val midY = size.height * 0.54f
                        val amp1 = 5.5.dp.toPx()
                        val amp2 = 4.0.dp.toPx()
                        val path1 = buildWaveCyclePath(totalW, periodPx, midY, amp1)
                        val path2 = buildWaveCyclePath(totalW, periodPx, midY + 2.dp.toPx(), amp2)
                        val stroke1 = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
                        val stroke2 = Stroke(width = 1.1.dp.toPx(), cap = StrokeCap.Round)
                        onDrawBehind {
                            val t = clock.elapsedSeconds
                            val shift1 = -((t / 10f) % 1f) * periodPx
                            val shift2 = -periodPx + ((t / 14f) % 1f) * periodPx
                            translate(left = shift1) {
                                drawPath(path1, tintColor, alpha = 0.14f, style = stroke1)
                            }
                            translate(left = shift2) {
                                drawPath(path2, tintColor, alpha = 0.09f, style = stroke2)
                            }
                        }
                    }
                    MiniPlayerTexture.PLAIN -> onDrawBehind {}
                }
            }
    )
}

private fun buildWaveCyclePath(totalW: Float, periodPx: Float, midY: Float, amp: Float): Path {
    val path = Path()
    val step = (periodPx / 24f).coerceAtLeast(4f)
    var x = 0f
    var first = true
    while (x <= totalW) {
        val y = midY + sin((x / periodPx) * 2f * PI.toFloat()) * amp
        if (first) {
            path.moveTo(x, y)
            first = false
        } else {
            path.lineTo(x, y)
        }
        x += step
    }
    return path
}

private data class FloatingNoteSlot(
    var active: Boolean = false,
    var birthSec: Float = 0f,
    var durationSec: Float = 2.6f,
    var xStartDp: Float = 0f,
    var driftDp: Float = 0f,
    var heightDp: Float = 64f,
    var sizeDp: Float = 14f,
    var shapeIdx: Int = 0
)

/**
 * 迷你播放器唱片上方飘动音符（固定 3 槽位原地复用，暂停仅停止发射，在途音符自然消散后停帧）。
 */
@Composable
internal fun MiniFloatingNotesOverlay(
    enabled: Boolean,
    playing: Boolean,
    tintColor: Color,
    modifier: Modifier = Modifier
) {
    if (!enabled || isReducedMotionOrPowerSave()) return
    val gate = LocalSceneMotionGate.current
    if (gate.isTransitioning || !gate.homeVisible) return
    val slots = remember { Array(3) { FloatingNoteSlot() } }
    var activeCount by remember { mutableIntStateOf(0) }
    val running = gate.animationsAllowed && (playing || activeCount > 0)
    val clock = rememberSkinAnimationClock(active = running, frameRate = SkinFrameRate.SMOOTH_60)

    LaunchedEffect(playing, gate.animationsAllowed) {
        if (!playing || !gate.animationsAllowed) return@LaunchedEffect
        var lastShape = 0
        while (true) {
            val free = slots.firstOrNull { !it.active }
            if (free != null) {
                lastShape = (lastShape + Random.nextInt(1, 4)) % 4
                free.active = true
                free.birthSec = clock.elapsedSeconds
                free.durationSec = 2.3f + Random.nextFloat() * 0.7f
                free.xStartDp = -9f + Random.nextFloat() * 18f
                free.driftDp = -22f + Random.nextFloat() * 46f
                free.heightDp = 52f + Random.nextFloat() * 28f
                free.sizeDp = 12f + Random.nextFloat() * 5f
                free.shapeIdx = lastShape
                activeCount = slots.count { it.active }
            }
            kotlinx.coroutines.delay(1200L + Random.nextLong(900L))
        }
    }

    val paths = remember {
        listOf(
            "M15 2h2v14a5 4 -20 1 1 -2 -3z",
            "M12 2h2c1 5 9 4 6 13-1-5-4-5-6-6v8a5 4 -20 1 1 -2 -3z",
            "M7 6l15-4v14a4 3.5 -20 1 1 -2-3V7L9 10v9a4 3.5 -20 1 1 -2-3z",
            "M7 6l15-4v14a4 3.5 -20 1 1 -2-3v-3L9 13v6a4 3.5 -20 1 1 -2-3z M9 8v2l11-3V5z"
        ).map { PathParser().parsePathString(it).toPath() }
    }
    val easing = remember { CubicBezierEasing(0f, 0f, .58f, 1f) }
    Canvas(modifier = modifier) {
        val now = clock.elapsedSeconds
        val originX = 29.dp.toPx()
        val originY = 4.dp.toPx()
        var alive = 0
        for (slot in slots) {
            if (!slot.active) continue
            val u = (now - slot.birthSec) / slot.durationSec
            if (u >= 1f || u < 0f) {
                slot.active = false
                continue
            }
            alive++
            val time = easing.transform(u) * 3f
            val drift = slot.driftDp
            val bend = if (drift > 0f) -10f else 10f
            val dx = noteFrame(time, 0f, bend, drift / 2f, drift)
            val rise = noteFrame(time, 0f, .32f, .7f, 1f)
            val tilt = noteFrame(time, -12f, 8f, -8f, drift)
            val zoom = noteFrame(time, .45f, 1f, .96f, .7f)
            val alpha = noteFrame(time, 0f, .7f, .55f, 0f).coerceIn(0f, 1f)
            val px = density
            val unit = slot.sizeDp * px / 24f
            withTransform({
                translate(originX + (slot.xStartDp + dx) * px, originY - slot.heightDp * rise * px + 12 * unit)
                rotate(tilt, Offset.Zero)
                scale(unit * zoom, unit * zoom, Offset.Zero)
                translate(-12f, -12f)
            }) {
                drawPath(paths[slot.shapeIdx], tintColor, alpha)
            }
        }
        if (alive != activeCount) {
            activeCount = alive
        }
    }
}

internal fun noteFrame(t: Float, a: Float, b: Float, c: Float, d: Float): Float = when {
    t < 1f -> a + (b - a) * t
    t < 2f -> b + (c - b) * (t - 1f)
    else -> c + (d - c) * (t - 2f)
}
