package com.xmusic.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.xmusic.core.designsystem.theme.SkinFrameRate
import com.xmusic.core.designsystem.theme.isReducedMotionOrPowerSave
import com.xmusic.core.designsystem.theme.rememberSkinAnimationClock
import kotlin.math.PI
import kotlin.math.sin

private data class ParticleSeed(
    val xRatio: Float,
    val yOffset: Float,
    val fallSpeed: Float,
    val swayAmpDp: Float,
    val swayFreq: Float,
    val radiusDp: Float,
    val baseAlpha: Float,
    val phase: Float,
    val isForeground: Boolean
)

private val AMBIENT_PARTICLE_SEEDS: Array<ParticleSeed> = Array(42) { idx ->
    val isForeground = idx < 20
    val layerIdx = if (isForeground) idx else idx - 20
    val seedA = ((idx * 37 + 13) % 97) / 97f
    val seedB = ((idx * 61 + 29) % 89) / 89f
    val seedC = ((idx * 83 + 41) % 79) / 79f
    ParticleSeed(
        xRatio = ((layerIdx + 0.5f + (seedA - 0.5f) * 0.65f) / if (isForeground) 20f else 22f).coerceIn(0.02f, 0.98f),
        yOffset = seedB,
        fallSpeed = if (isForeground) 0.11f + seedC * 0.05f else 0.07f + seedC * 0.035f,
        swayAmpDp = if (isForeground) 8f + seedA * 6f else 5f + seedA * 4f,
        swayFreq = 1.1f + seedB * 0.9f,
        radiusDp = if (isForeground) 2.2f + seedC * 1.4f else 1.4f + seedC * 0.9f,
        baseAlpha = if (isForeground) 0.58f + seedA * 0.28f else 0.32f + seedA * 0.22f,
        phase = seedC * (2f * PI.toFloat()),
        isForeground = isForeground
    )
}

/**
 * 垂直边缘淡入淡出曲线：顶部 0..0.14 淡入，底部 0.78..1.0 淡出（零离屏 saveLayer）。
 */
internal fun computeVerticalEdgeFade(normalizedY: Float): Float {
    val y = normalizedY.coerceIn(0f, 1f)
    return when {
        y < 0.14f -> y / 0.14f
        y > 0.78f -> ((1f - y) / 0.22f).coerceAtLeast(0f)
        else -> 1f
    }
}

/**
 * 参数化双层氛围粒子层（支持 `snowfall` / `petals` / `stardust`，`none` 或关闭时零节点零帧率）。
 */
@Composable
fun AmbientParticleOverlay(
    preset: String,
    active: Boolean,
    tintColor: Color = Color.White,
    visible: Boolean = true,
    modifier: Modifier = Modifier
) {
    if (preset !in setOf("snowfall", "petals", "stardust")) return
    if (isReducedMotionOrPowerSave()) return

    val fade = remember { Animatable(if (visible) 1f else 0f) }
    LaunchedEffect(visible) {
        if (visible) {
            fade.animateTo(1f, tween(durationMillis = 450))
        } else {
            // 对齐 H5：关闭时立即隐藏，不残留半透明雪幕。
            fade.snapTo(0f)
        }
    }

    val clock = rememberSkinAnimationClock(
        active = active && visible,
        frameRate = SkinFrameRate.AMBIENT_30
    )

    if (preset == "snowfall") {
        androidx.compose.foundation.layout.Spacer(modifier.fillMaxSize().graphicsLayer().drawWithCache {
            val snow = createSnowPainter(size.width, size.height, density, tintColor)
            onDrawBehind {
                if (size.width > 0f && size.height > 0f && fade.value > 0f) {
                    snow.paint(this, clock.elapsedSeconds, fade.value)
                }
            }
        })
        return
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
    ) {
        val globalAlpha = fade.value
        if (globalAlpha <= 0.005f || size.width <= 1f || size.height <= 1f) return@Canvas
        val t = clock.elapsedSeconds
        for (p in AMBIENT_PARTICLE_SEEDS) {
            val yNorm = (p.yOffset + t * p.fallSpeed) % 1f
            val edgeAlpha = computeVerticalEdgeFade(yNorm)
            if (edgeAlpha <= 0.01f) continue
            val alpha = (p.baseAlpha * edgeAlpha * globalAlpha).coerceIn(0f, 1f)
            val sway = sin(t * p.swayFreq + p.phase) * p.swayAmpDp.dp.toPx()
            val cx = p.xRatio * size.width + sway
            val cy = yNorm * size.height
            drawParticle(
                preset = preset,
                center = Offset(cx, cy),
                radiusPx = p.radiusDp.dp.toPx(),
                color = tintColor,
                alpha = alpha,
                rotationDeg = (t * 40f + p.phase * 57f) % 360f
            )
        }
    }
}

private fun DrawScope.drawParticle(
    preset: String,
    center: Offset,
    radiusPx: Float,
    color: Color,
    alpha: Float,
    rotationDeg: Float
) {
    when (preset) {
        "petals" -> {
            rotate(degrees = rotationDeg, pivot = center) {
                drawOval(
                    color = color,
                    topLeft = Offset(center.x - radiusPx * 0.85f, center.y - radiusPx * 1.25f),
                    size = androidx.compose.ui.geometry.Size(radiusPx * 1.7f, radiusPx * 2.5f),
                    alpha = alpha
                )
            }
        }
        "stardust" -> {
            drawCircle(
                color = color,
                radius = radiusPx * 1.6f,
                center = center,
                alpha = alpha * 0.28f
            )
            drawCircle(
                color = color,
                radius = radiusPx * 0.68f,
                center = center,
                alpha = alpha
            )
        }
        else -> {
            drawCircle(
                color = color,
                radius = radiusPx,
                center = center,
                alpha = alpha
            )
        }
    }
}

internal fun interface SnowPainter {
    fun paint(scope: DrawScope, time: Float, alpha: Float)
}

internal expect fun createSnowPainter(width: Float, height: Float, density: Float, color: Color): SnowPainter

// 与 H5 Snowfall.js 共用相位规则。只用容器宽高定位，尺寸始终由同一个密度换算。
internal class SnowParticle(index: Int, width: Float, height: Float, density: Float) {
    private val flake = index % 4 == 0
    private val direction = if (index % 8 < 4) 1f else -1f
    private val start = (index * 17 + 5) % COUNT / COUNT.toFloat()
    private val centerX = (index + .5f) * width / COUNT
    private val drift = direction * (5 + index % 7) * density
    val duration = (if (flake) 8f else 11f) + index * 7 % 13 / 3f
    val diameter = density * (if (flake) 9f + index % 5 else 2f + index % 3 * .6f)
    val opacity = (if (flake) .7f else .36f) + index % 5 * .06f
    val turn = if (flake) direction * (60 + index % 21) else 0f
    private val travel = height + diameter

    fun phase(seconds: Float): Float = seconds / duration + start
    fun y(progress: Float): Float = progress * travel - diameter * .5f

    // 横向往返周期独立于落地复位，避免在中途突然换向。
    fun x(phase: Float): Float = centerX - drift * kotlin.math.cos(phase * (PI.toFloat() / .4f))

    companion object {
        const val COUNT = 24
    }
}
