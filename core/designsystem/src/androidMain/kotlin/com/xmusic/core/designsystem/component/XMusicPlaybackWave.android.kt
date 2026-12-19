package com.xmusic.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.cos
import kotlin.math.sin

/** 与原型共用模拟节奏，不读取音频。相位只在绘制阶段读取，停止或应用退后台时不再请求帧。 */
@Composable
actual fun XMusicPlaybackWave(active: Boolean, style: WaveStyle, modifier: Modifier) {
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    val lifecycleOwner = LocalLifecycleOwner.current
    val waveVisible = LocalPlaybackWaveVisible.current
    val moving = active && waveVisible && scale > 0f
    val phase = remember { mutableFloatStateOf(0f) }
    val gain = animateFloatAsState(if (moving) 1f else 0f, tween(250), label = "音波幅度")
    LaunchedEffect(moving, scale, lifecycleOwner) {
        if (!moving) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var previous = withFrameNanos { it }
            while (true) {
                withFrameNanos { now ->
                    phase.floatValue += (now - previous).coerceAtMost(50_000_000L) / 1e9f / scale
                    previous = now
                }
            }
        }
    }

    val primary = MaterialTheme.colorScheme.primary
    if (style == WaveStyle.Ring || style == WaveStyle.ColorRing) {
        val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val brushes = remember(style, primary, dark) {
            val palette = if (dark) {
                listOf(0xff5ee8ff, 0xff818dff, 0xffc08bff, 0xffff77ba, 0xffffad6b, 0xff49e5bc)
            } else {
                listOf(0xff008fc7, 0xff3658fa, 0xff9342ec, 0xffe42a86, 0xffef7727, 0xff009e82)
            }
            List(2) { line ->
                if (style == WaveStyle.Ring) SolidColor(primary)
                else Brush.sweepGradient(List(7) { Color(palette[(it + 1 - line) % 6]) })
            }
        }
        val path = remember { Path() }
        val strokeCache = remember { object { var width = -1f; var stroke = Stroke(1f) } }
        // 画布以光环为中心扩展，不改变共享唱片的布局锚点。
        Canvas(modifier.graphicsLayer { scaleX = 336f / 272f; scaleY = scaleX }) {
            val amplitude = gain.value
            if (amplitude <= 0f) return@Canvas
            val t = phase.floatValue
            val strokeWidth = size.width * .005f
            if (strokeCache.width != strokeWidth) {
                strokeCache.width = strokeWidth
                strokeCache.stroke = Stroke(width = strokeWidth, join = StrokeJoin.Round)
            }
            val stroke = strokeCache.stroke
            val ring = RingSamples
            brushes.forEachIndexed { line, brush ->
                path.rewind()
                // 用和角公式拆开固定角度和动态相位，每条线每帧只计算六次三角函数。
                val a = line * 2.8f - 3 * t
                val b = 4 * t - line * 2
                val c = line - 5 * t
                val cosA = .56f * cos(a)
                val sinA = .56f * sin(a)
                val cosB = .29f * cos(b)
                val sinB = .29f * sin(b)
                val cosC = .15f * cos(c)
                val sinC = .15f * sin(c)
                for (i in 0 until RING_SAMPLES) {
                    val wave = ring.sin10[i] * cosA + ring.cos10[i] * sinA +
                        ring.sin15[i] * cosB + ring.cos15[i] * sinB +
                        ring.cos23[i] * cosC - ring.sin23[i] * sinC
                    // 只移动局部波峰，整圈半径不跟随节拍缩放。
                    val crest = (1 + wave) / 2
                    val radius = size.width * (.403f + .089f * crest * crest)
                    val x = center.x + radius * ring.unitX[i]
                    val y = center.y + radius * ring.unitY[i]
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                val opacity = when {
                    line == 0 -> .91f
                    style == WaveStyle.ColorRing -> .72f
                    else -> .48f
                }
                drawPath(path, brush, alpha = opacity * amplitude, style = stroke)
            }
        }
        return
    }
    if (style == WaveStyle.Background) {
        val path = remember { Path() }
        val strokeCache = remember { object { var width = -1f; var stroke = Stroke(1f) } }
        Canvas(modifier) {
            val alpha = gain.value * 0.15f
            if (alpha <= 0f) return@Canvas
            val t = phase.floatValue
            val strokeWidth = 1.35.dp.toPx()
            if (strokeCache.width != strokeWidth) {
                strokeCache.width = strokeWidth
                strokeCache.stroke = Stroke(width = strokeWidth)
            }
            val stroke = strokeCache.stroke
            repeat(BG_LINES) { j ->
                path.rewind()
                for (step in 0..BG_STEPS) {
                    val u = step / BG_STEPS.toFloat()
                    val y = 0.345f + 0.0075f * j +
                        0.067f * sin(u * 6 + t * 1.5f + j * 0.21f) +
                        0.027f * cos(u * 12 - t - j * 0.15f)
                    if (step == 0) path.moveTo(0f, size.height * y)
                    else path.lineTo(size.width * u, size.height * y)
                }
                drawPath(path, primary, alpha = alpha, style = stroke)
            }
        }
        return
    }

    val color = if (style == WaveStyle.Cover) Color.White else primary
    Canvas(modifier.semantics { contentDescription = if (active) "正在播放" else "当前歌曲" }) {
        val t = phase.floatValue
        val width = 3.dp.toPx()
        val bottom = center.y + 8.5.dp.toPx()
        repeat(4) { i ->
            val pulse = 0.5f + 0.31f * sin(t * 7 + i * 2.3f) + 0.19f * cos(t * (4 + i % 3) - i * 0.7f)
            val height = 17.dp.toPx() * gain.value * pulse
            val x = center.x + (i - 1.5f) * 5.dp.toPx()
            if (height < 0.5f) {
                drawCircle(color, width / 2, Offset(x, bottom))
            } else {
                drawLine(color, Offset(x, bottom), Offset(x, bottom - height), width, StrokeCap.Round)
            }
        }
    }
}

private const val RING_SAMPLES = 480
private const val BG_LINES = 15
private const val BG_STEPS = 54
/** 首次绘制光环时初始化，两条线共享采样表。 */
private object RingSamples {
    private fun angle(i: Int) = (2 * kotlin.math.PI * i / RING_SAMPLES).toFloat()
    val unitX = FloatArray(RING_SAMPLES) { cos(angle(it)) }
    val unitY = FloatArray(RING_SAMPLES) { sin(angle(it)) }
    val sin10 = FloatArray(RING_SAMPLES) { sin(10 * angle(it)) }
    val cos10 = FloatArray(RING_SAMPLES) { cos(10 * angle(it)) }
    val sin15 = FloatArray(RING_SAMPLES) { sin(15 * angle(it)) }
    val cos15 = FloatArray(RING_SAMPLES) { cos(15 * angle(it)) }
    val sin23 = FloatArray(RING_SAMPLES) { sin(23 * angle(it)) }
    val cos23 = FloatArray(RING_SAMPLES) { cos(23 * angle(it)) }
}
