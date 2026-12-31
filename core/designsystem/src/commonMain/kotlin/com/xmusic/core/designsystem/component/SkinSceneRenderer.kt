package com.xmusic.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntSize
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.LocalSceneMotionGate
import com.xmusic.core.designsystem.theme.SkinClockState
import com.xmusic.core.designsystem.theme.isReducedMotionOrPowerSave
import com.xmusic.core.designsystem.theme.rememberSkinAnimationClock
import com.xmusic.core.designsystem.theme.SceneBitmap
import com.xmusic.core.designsystem.theme.rememberSceneBitmap
import com.xmusic.core.designsystem.theme.rememberSceneVignette
import com.xmusic.core.designsystem.theme.rememberSoftGlowStamp
import com.xmusic.core.model.SceneLayer
import com.xmusic.core.model.ScenePoint
import kotlin.math.cos
import kotlin.math.roundToInt

/** 布局或资源变化时重建画笔和裁切路径。播放专属时钟暂停时保留相位。 */
@Composable
fun SkinSceneRenderer(
    stack: List<SceneLayer>,
    active: Boolean,
    modifier: Modifier = Modifier,
    interacting: (() -> Boolean)? = null
) {
    val gate = LocalSceneMotionGate.current
    val running = active && gate.animationsAllowed && !gate.isTransitioning && !isReducedMotionOrPowerSave()
    val clock = rememberSkinAnimationClock(
        running && stack.any { it.effect != null || it.motion?.onlyWhenPlaying == false },
        interacting = interacting
    )
    val playback = rememberSkinAnimationClock(running && gate.playing && stack.any { it.motion?.onlyWhenPlaying == true })
    val split = remember(stack) { cachedBackdropSize(stack) }
    Box(modifier.clipToBounds()) {
        if (split > 0) {
            // 仅把连续的静态底图合成为一张硬件层，避免灯笼摆动时重画纸纹、渐变和远景。
            Box(Modifier.matchParentSize().graphicsLayer { compositingStrategy = sceneLayerStrategy(size.width, size.height) }) {
                LayerRange(stack, 0, split, clock, playback, running)
            }
        }
        // 两层前景暗角不能跨越动态内容合入底图。资源未就绪或参数不一致时沿用原指令。
        val baked = remember(stack) { split <= stack.size - 2 && hasSharedVignette(stack) }
        val end = if (baked) stack.size - 2 else stack.size
        LayerRange(stack, split, end, clock, playback, running)
        if (baked) {
            val mask = rememberSceneVignette()
            if (mask == null) {
                LayerRange(stack, end, stack.size, clock, playback, running)
            } else {
                Spacer(Modifier.matchParentSize().graphicsLayer().drawWithCache {
                    val painter = createVignettePainter(mask, size.width)
                    onDrawBehind { painter.paint(this) }
                })
            }
        }
    }
}

/** 底图和标题分别最多约 3 MiB，超限直接绘制，不缩小原始画面。 */
internal fun sceneLayerStrategy(width: Float, height: Float): CompositingStrategy =
    if (width > 0 && height > 0 && width * height <= 786_432f) CompositingStrategy.Offscreen
    else CompositingStrategy.Auto

internal fun cachedBackdropSize(stack: List<SceneLayer>): Int {
    val first = stack.indexOfFirst { it.motion != null || it.effect != null }
    return if (first >= 2) first else 0
}

@Composable
private fun BoxScope.LayerRange(
    stack: List<SceneLayer>,
    start: Int,
    end: Int,
    clock: SkinClockState,
    playback: SkinClockState,
    running: Boolean
) {
    val skin = LocalFestivalSkin.current ?: return
    val bars = WindowInsets.statusBars
    val stamp = rememberSoftGlowStamp()
    // 同层的焰火顺序提交，布局缓存重建时也复用同一份颜色和坐标缓冲。
    val fireworks = remember(stack, start, end, skin.scenes.home.preset) {
        if (skin.scenes.home.preset == "spring" && (start until end).any { stack[it].isFirework() }) {
            SpringFireworks()
        } else null
    }
    val images = arrayOfNulls<SceneBitmap>(end - start)
    for (index in start until end) {
        val asset = stack[index].asset ?: continue
        images[index - start] = rememberSceneBitmap(skin, asset)
    }
    // 同一批次只有一个绘制节点订阅时钟，按声明顺序一次提交全部动态内容。
    Spacer(Modifier.matchParentSize().graphicsLayer().drawWithCache {
        val commands = Array(end - start) { i ->
            val layer = stack[start + i]
            LayerCommand(layer, images[i], size, density, bars.getTop(this).toFloat(), stamp, fireworks)
        }
        val ambient = commands.any { it.layer.effect != null || it.layer.motion?.onlyWhenPlaying == false }
        val playing = commands.any { it.layer.motion?.onlyWhenPlaying == true }
        onDrawBehind {
            // 只在现有动画帧采样滚动状态，换向时不额外触发整层重绘。
            if (fireworks != null) fireworks.interacting = clock.interacting
            val seconds = if (ambient) clock.elapsedSeconds else 0f
            val playTime = if (playing) playback.elapsedSeconds else 0f
            beginSceneTrace(if (ambient || playing) "Skin.dynamic" else "Skin.static")
            try {
                for (command in commands) with(command) {
                    paint(if (layer.motion?.onlyWhenPlaying == true) playTime else seconds, running)
                }
            } finally {
                endSceneTrace()
            }
        }
    })
}

private fun SceneLayer.isFirework() =
    effect?.type == "fireworks" || (asset == "sceneBurst" && motion?.type == "burstCycle")

private class LayerCommand(
    val layer: SceneLayer,
    val bitmap: SceneBitmap?,
    size: Size,
    density: Float,
    barHeight: Float,
    stamp: ImageBitmap,
    sparks: SpringFireworks?
) {
    private val colors = layer.colors.map { parseHexColorOrDefault(it, Color.Transparent) }
    private val inset = barHeight * layer.inset
    private val width = minOf(size.width * layer.widthRatio, layer.maxWidthDp * density) *
        if (size.width <= 340 * density) layer.narrowScale else 1f
    private val height = layer.aspectRatio?.let { width / it } ?: (size.height - inset)
    private val brush = if (layer.type != "gradient") null else when (layer.gradient) {
        "horizontal" -> Brush.horizontalGradient(colors)
        "radial" -> Brush.radialGradient(colors, Offset(size.width * layer.left, size.width * layer.top), size.width * .52f)
        else -> Brush.verticalGradient(colors, endY = height.coerceAtLeast(1f))
    }
    private val fireworks = if (layer.isFirework()) sparks else null
    private val statusBottom = barHeight
    private val effect = layer.effect?.takeIf { fireworks == null }?.let { SceneEffect(it, colors, stamp) }
    private val pieces = Array(if (bitmap == null) 0 else maxOf(1, layer.points.size)) { index ->
        val point = layer.points.getOrNull(index)
        val scale = point?.scale ?: 1f
        ScenePiece(layer, point, width * scale, height * scale, size, inset, requireNotNull(bitmap))
    }

    fun DrawScope.paint(seconds: Float, running: Boolean) {
        if (size.height <= 0 || size.width <= 0) return
        if (brush != null) {
            if (layer.gradient == "radial") {
                withTransform({ scale(1f, size.height / size.width, Offset.Zero) }) {
                    drawRect(brush, size = Size(size.width, size.width), alpha = layer.opacity)
                }
            } else drawRect(brush, alpha = layer.opacity)
        }
        if (fireworks != null && running) {
            val motion = layer.motion
            if (motion != null) {
                val phase = seconds + motion.phaseSec
                val period = motion.periodSec
                val age = ((phase % period + period) % period) / period * 1.7f
                val right = layer.anchorX > .5f
                val x = layer.left * size.width + ((if (right) .36f else .56f) - layer.anchorX) * width
                val cycle = kotlin.math.floor(phase / period).toInt()
                val index = kotlin.math.abs(cycle * 3 + if (right) 1 else 0)
                with(fireworks) {
                    val radius = width * .30f
                    shell(Offset(x, maxOf(size.height * .29f, statusBottom + radius * .4f)),
                        radius, age, index, minOf(1f, layer.opacity * 1.65f), statusBottom)
                }
            } else {
                with(fireworks) { sky(seconds, statusBottom) }
            }
            return
        }
        if (effect != null && running) with(effect) { paint(seconds) }
        if (bitmap != null && width > 0 && height > 0) {
            for (piece in pieces) with(piece) { paint(seconds, colors) }
        }
    }
}

private class ScenePiece(
    val layer: SceneLayer,
    point: ScenePoint?,
    val w: Float,
    val h: Float,
    size: Size,
    inset: Float,
    bitmap: SceneBitmap
) {
    private val motion = layer.motion
    private val period = point?.periodSec ?: motion?.periodSec ?: 1f
    private val phase = (point?.phaseSec ?: 0f) + (motion?.phaseSec ?: 0f)
    private val x = (point?.xRatio ?: layer.left) * size.width
    private val left = x - layer.anchorX * w
    private val top = (point?.yRatio ?: layer.top) * size.height + inset + w * layer.offsetYWidth
    private val pivot = Offset(left + (motion?.pivotX ?: .5f) * w, top + (motion?.pivotY ?: .5f) * h)
    private val dst = IntSize(w.roundToInt().coerceAtLeast(1), h.roundToInt().coerceAtLeast(1))
    private val sprite = createSceneSprite(bitmap, dst, pivot)
    private val mask = motion?.clip?.takeIf { it.isNotEmpty() }?.let { coords ->
        Path().apply {
            moveTo(left + coords[0] * w, top + coords[1] * h)
            for (i in 2 until coords.size step 2) lineTo(left + coords[i] * w, top + coords[i + 1] * h)
            close()
        }
    }

    fun DrawScope.paint(seconds: Float, colors: List<Color>) {
        for (i in layer.ropes.indices) {
            val lineX = x + layer.ropes[i] * density
            drawLine(colors.firstOrNull() ?: Color.White, Offset(lineX, 0f), Offset(lineX, top), density * 2)
        }
        val t = ((seconds + phase) % period + period) % period / period
        if (mask != null) clipPath(mask) { transformed(t) } else transformed(t)
    }

    private fun DrawScope.transformed(t: Float) {
        var angle = 0f
        var alpha = layer.opacity
        var scale = 1f
        var shift = 0f
        if (motion != null) {
            val ease = .5f - .5f * cos(6.2831855f * t)
            alpha *= motion.minAlpha + (1f - motion.minAlpha) * ease
            when (motion.type) {
                "spin" -> angle = t * 360
                "sway" -> angle = motion.minDeg + (motion.maxDeg - motion.minDeg) * ease
                "breathe" -> {
                    alpha = motion.minAlpha + (1f - motion.minAlpha) * ease
                    scale = motion.minScale + (1f - motion.minScale) * ease
                }
                "drift" -> shift = -w * t
                "burstCycle" -> {
                    scale = when {
                        t < .14f -> .65f + .24f * t / .14f
                        t < .5f -> .89f + .23f * (t - .14f) / .36f
                        t < .72f -> 1.12f + .02f * (t - .5f) / .22f
                        else -> .4f + .25f * (t - .75f) / .25f
                    }
                    alpha = when {
                        t < .14f -> .14f + .46f * t / .14f
                        t < .5f -> .6f - .32f * (t - .14f) / .36f
                        t < .72f -> .28f * (.72f - t) / .22f
                        else -> .14f * ((t - .75f) / .25f).coerceAtLeast(0f)
                    }
                }
            }
        }
        if (alpha <= 0f) return
        var y = top.roundToInt()
        var budget = 256
        do {
            var x = (left + shift).roundToInt()
            do {
                sprite.draw(this, x, y, alpha, angle, scale)
                x += dst.width
                budget--
            } while ((layer.tile || motion?.type == "drift") && x < size.width && budget > 0)
            y += dst.height
        } while (layer.tile && y < size.height && budget > 0)
    }
}

/** 保留原图几何信息，裁剪偏移只在创建绘制指令时换算一次。 */
internal fun interface SceneSprite {
    fun draw(scope: DrawScope, x: Int, y: Int, alpha: Float, angle: Float, scale: Float)
}

internal expect fun createSceneSprite(bitmap: SceneBitmap, dst: IntSize, pivot: Offset): SceneSprite

internal fun hasSharedVignette(stack: List<SceneLayer>): Boolean = stack.size >= 2 &&
    stack[stack.lastIndex - 1] == SceneLayer(
        "gradient", colors = listOf("#4E081E80", "#4E081E00"), aspectRatio = 15f
    ) && stack.last() == SceneLayer(
        "gradient", colors = listOf("#4907213B", "#49072100", "#49072100", "#49072142"), gradient = "horizontal"
    )

internal fun interface VignettePainter {
    fun paint(scope: DrawScope)
}

internal expect fun createVignettePainter(mask: ImageBitmap, width: Float): VignettePainter
