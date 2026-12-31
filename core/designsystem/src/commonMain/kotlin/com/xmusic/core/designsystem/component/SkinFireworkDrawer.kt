package com.xmusic.core.designsystem.component

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.xmusic.core.model.SkinSchemaConstants
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private val FIREWORK_COLORS = listOf(
    Color(0xFFFFF5BB),
    Color(0xFFFFB04C),
    Color(0xFFFF7551)
)
private val FIREWORK_RISE_COLOR = Color(0xFFFFD479)

/**
 * 安全解析 `#RRGGBB` / `#RRGGBBAA` 十六进制颜色（兼容 CSS 尾部 Alpha 写法），非法输入回退 [fallback]。
 */
fun parseHexColorOrDefault(raw: String?, fallback: Color): Color {
    if (raw == null || !SkinSchemaConstants.HEX_COLOR_REGEX.matches(raw)) return fallback
    val hex = raw.drop(1)
    val argb = if (hex.length == 8) {
        hex.takeLast(2) + hex.take(6)
    } else {
        "FF$hex"
    }
    return Color(argb.toLong(16))
}

private const val RAY_COUNT = 46

/** 同一朵烟花的发散方向和长度固定，只在发射时计算；复用坐标、颜色缓冲和一支画笔。 */
class FireworkRays {
    internal val x = FloatArray(RAY_COUNT)
    internal val y = FloatArray(RAY_COUNT)
    internal val paint = Paint().apply { strokeCap = StrokeCap.Round }
    internal val lines = FloatArray(4 * RAY_COUNT)
    internal val colors = IntArray(RAY_COUNT)
    private val paletteArgb = IntArray(RAY_COUNT)
    private var lastPalette: List<Color>? = null
    private var lastSeed = Float.NaN
    private var lastRadius = Float.NaN

    internal fun preparePalette(palette: List<Color>) {
        if (lastPalette === palette) return
        lastPalette = palette
        for (i in paletteArgb.indices) paletteArgb[i] = palette[i % palette.size].fireworkArgb()
    }

    internal fun color(index: Int, alpha: Float): Int = fadedArgb(paletteArgb[index], alpha)

    internal fun prepare(seed: Float, radius: Float) {
        if (seed == lastSeed && radius == lastRadius) return
        lastSeed = seed
        lastRadius = radius
        for (i in 0 until RAY_COUNT) {
            val angle = i * 2.4f + seed
            val length = radius * (.74f + .24f * sin(i * 73f + seed))
            x[i] = cos(angle) * length
            y[i] = sin(angle) * length
        }
    }
}

/**
 * 在 [center] 绘制归一化生命周期 [age]（`0f..1f`）的单朵烟花（零逐帧对象分配）。
 */
fun DrawScope.drawFireworkBurst(
    center: Offset,
    radius: Float,
    age: Float,
    seed: Float,
    rays: FireworkRays,
    palette: List<Color>? = null
) {
    if (age < 0f || age >= 1f || radius <= 1f) return
    val lines = rays.lines
    var count = 0
    if (age < 0.3f) {
        val u = age / 0.3f
        val oneMinusU = 1f - u
        val h = radius * 1.6f * oneMinusU * oneMinusU
        val color = (palette?.firstOrNull() ?: FIREWORK_RISE_COLOR).fireworkArgb()
        rays.paint.strokeWidth = 1.6f
        for (j in 0 until 10) {
            val alpha = (1f - j / 10f) * u
            if (alpha <= .01f) continue
            val y = center.y + h + j * 2f
            val k = count * 4
            lines[k] = center.x
            lines[k + 1] = y
            lines[k + 2] = center.x
            lines[k + 3] = y + 1.6f
            rays.colors[count++] = fadedArgb(color, alpha)
        }
    } else {
        val u = (age - 0.3f) / 0.7f
        val oneMinusU = 1f - u
        val spread = 1f - oneMinusU * oneMinusU * oneMinusU
        val tail = max(0f, spread - 0.28f * oneMinusU)
        val fall = radius * 0.32f * u * u
        val strokeW = (1.65f - u).coerceAtLeast(0.5f)
        val baseFade = 1f - u.pow(1.4f)
        rays.preparePalette(if (palette.isNullOrEmpty()) FIREWORK_COLORS else palette)
        rays.prepare(seed, radius)
        rays.paint.strokeWidth = strokeW
        for (i in 0 until RAY_COUNT) {
            val dx = rays.x[i]
            val dy = rays.y[i]
            val alpha = (baseFade * (.8f + .2f * cos(i + u * 22f))).coerceIn(0f, 1f)
            if (alpha <= .01f) continue
            val k = count * 4
            lines[k] = center.x + dx * tail
            lines[k + 1] = center.y + dy * tail + fall
            lines[k + 2] = center.x + dx * spread
            lines[k + 3] = center.y + dy * spread + fall
            rays.colors[count++] = rays.color(i, alpha)
        }
    }
    if (count > 0) paintFireworkLines(rays, count)
}

internal fun fadedArgb(color: Int, alpha: Float): Int =
    (color and 0x00ffffff) or (((color ushr 24) * alpha).roundToInt() shl 24)

internal expect fun Color.fireworkArgb(): Int

internal expect fun DrawScope.paintFireworkLines(rays: FireworkRays, count: Int)

/** 仅春节场景创建，复用绘制缓冲，单帧不创建粒子对象。 */
class SpringFireworks {
    internal var interacting = false
    internal val particles = SpringParticles()
    internal val paint = Paint()

    fun DrawScope.sky(seconds: Float, statusBottom: Float = 0f) {
        val scale = minOf(size.width / 412f, size.height / 154f)
        for (i in springLaunches.indices) {
            val launch = springLaunches[i]
            val age = launch.age(seconds)
            if (age < 1f) {
                val radius = launch.radius * scale
                val y = maxOf(launch.y * scale, statusBottom + radius * .4f)
                shell(Offset(size.width * launch.x / 412f, y), radius, age, i, statusBottom = statusBottom)
            }
        }
    }

    fun DrawScope.shell(
        center: Offset, radius: Float, age: Float, index: Int,
        opacity: Float = 1f, statusBottom: Float = 0f
    ) {
        if (!age.isFinite() || age < 0f || age >= 1f || radius <= 1f || index < 0) return
        val scale = minOf(density * 1.35f, radius / 44f)
        if (age < .19f) {
            val drift = if (index % 2 == 0) 7f else -6f
            for (i in 0 until 16) {
                val t = age / .19f - i * .022f
                if (t < 0f) break
                val x = scale * (drift + .7f * sin(t * 9)) * (1 - t)
                val y = radius * 1.62f * (1 - t).pow(1.65f)
                val fade = 1f - i / 16f
                drawCircle(
                    if (i < 3) Color(0xFFFFF6CB) else Color(0xFFFFD174),
                    scale * if (i == 0) 1.35f else .85f,
                    center + Offset(x, y), opacity * minOf(1f, t * 6) * fade * fade
                )
            }
            return
        }
        val u = (age - .19f) / .81f
        val flash = kotlin.math.exp(-17f * u) * opacity
        if (flash > .01f) {
            for (i in 1..8) drawCircle(Color(0xFFFFB855), radius * .08f * i, center, flash * .105f)
            drawCircle(Color(0xFFFFF6CB), 2.6f * scale, center, flash)
        }
        particles.prepare(center.x, center.y, radius, u, index, interacting, statusBottom)
        paintSpringParticles(this@SpringFireworks, scale, u, opacity)
    }
}

internal expect fun DrawScope.paintSpringParticles(sparks: SpringFireworks, scale: Float, u: Float, opacity: Float)
