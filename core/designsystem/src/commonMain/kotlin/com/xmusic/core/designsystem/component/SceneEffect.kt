package com.xmusic.core.designsystem.component

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import com.xmusic.core.designsystem.theme.drawGlowStamp
import com.xmusic.core.model.EffectSpec
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** 每层保留独立的发射时间和位置，重新绘制不会重新抽样。 */
internal class SceneEffect(
    private val spec: EffectSpec,
    private val colors: List<Color>,
    private val stamp: ImageBitmap
) {
    private val filters = colors.map { ColorFilter.tint(it) }
    private val rays = if (spec.type == "fireworks") FireworkRays() else null
    private var born = -1f
    private var next = 0f
    private var burstCenter = Offset.Zero
    private var radius = 0f
    private var seed = 0f

    fun DrawScope.paint(t: Float) {
        if (rays != null) {
            if (t >= next || t < born) {
                val r = spec.regions
                val k = if (r.isEmpty()) 0 else Random.nextInt(r.size / 4) * 4
                fun sample(i: Int) = if (r.isEmpty()) Random.nextFloat() else
                    r[k + i] + (r[k + i + 2] - r[k + i]) * Random.nextFloat()
                burstCenter = Offset(sample(0) * size.width, sample(1) * size.height)
                radius = (31f + Random.nextFloat() * 34f) * size.width / 412f
                seed = Random.nextFloat() * 6f
                born = t
                next = t + spec.periodSec + Random.nextFloat() * spec.jitterSec
            }
            val age = (t - born) / minOf(2.25f, spec.periodSec)
            if (age >= 1f) return
            beginSceneTrace(if (age < .3f) "Skin.rise" else "Skin.burst")
            try {
                drawFireworkBurst(burstCenter, radius, age, seed, rays, colors)
            } finally {
                endSceneTrace()
            }
            return
        }
        val w = size.width
        val h = size.height
        val r = spec.sizeDp * density
        for (i in 0 until spec.count) {
            val color = colors[i % colors.size]
            val tint = filters[i % filters.size]
            val u = (t / spec.periodSec + i.toFloat() / spec.count) % 1f
            val x = w * ((i * .618034f) % 1f) + spec.wind * density * sin(t + i)
            when (spec.type) {
                "bezierGlow" -> {
                    val pos = Offset(w * cubic(u, 0), h * (cubic(u, 1) + i * .057f))
                    drawGlowStamp(stamp, pos, 3.5f * r, tint, .95f)
                }
                "pulseRing" -> {
                    val angle = 6.283185f * i / spec.count
                    val unit = Offset(cos(angle), sin(angle))
                    val start = size.centerOffset() + unit * (size.minDimension * .4f)
                    drawLine(color, start, start + unit * (r * (3f + 2f * sin(19f * u + i))), density)
                }
                "ambientGlow" -> {
                    if (i < 3) drawGlowStamp(stamp, Offset(x, h * .45f), w * .6f, tint, .18f)
                    drawGlowStamp(stamp, Offset(x, h * (1f - u)), r * 2, tint, sin(3.14159f * u))
                }
                "fallingParticles" -> {
                    val a = ((spec.fadeEnd - u) / (spec.fadeEnd - spec.fadeStart)).coerceIn(0f, 1f)
                    val pos = Offset(x, h * u)
                    when (spec.shape) {
                        "rain" -> drawLine(color, pos, pos + Offset(-r, 5 * r), r * .5f, alpha = a)
                        "stardust" -> drawGlowStamp(stamp, pos, r * 2, tint, a)
                        "snow" -> drawCircle(color, r, pos, alpha = a)
                        else -> rotate(i * 37f + u * 360, pos) {
                            val origin = pos - Offset(r, r * .5f)
                            if (spec.shape == "confetti") drawRect(color, origin, Size(2 * r, r), a)
                            else drawOval(color, origin, Size(2 * r, if (spec.shape == "leaves") r else 1.6f * r), a)
                        }
                    }
                }
            }
        }
    }

    private fun Size.centerOffset() = Offset(width / 2, height / 2)

    private fun cubic(t: Float, i: Int): Float {
        val u = 1f - t
        val p = spec.curve
        return u*u*u*p[i] + 3*u*u*t*p[i+2] + 3*u*t*t*p[i+4] + t*t*t*p[i+6]
    }
}
