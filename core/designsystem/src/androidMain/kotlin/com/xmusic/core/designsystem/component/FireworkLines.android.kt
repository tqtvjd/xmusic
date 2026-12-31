package com.xmusic.core.designsystem.component

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb

internal actual fun Color.fireworkArgb(): Int = toArgb()

/** 同一批只解包一次画布和画笔，保留逐线透明度、圆端点与原有叠放顺序。 */
internal actual fun DrawScope.paintFireworkLines(rays: FireworkRays, count: Int) {
    val canvas = drawContext.canvas.nativeCanvas
    val paint = rays.paint.asFrameworkPaint()
    val lines = rays.lines
    val colors = rays.colors
    for (i in 0 until count) {
        val k = i * 4
        paint.color = colors[i]
        canvas.drawLine(lines[k], lines[k + 1], lines[k + 2], lines[k + 3], paint)
    }
}

/** 同色同亮度的尾迹一次提交，珠点使用圆端画笔，无需逐颗切换画笔。 */
internal actual fun DrawScope.paintSpringParticles(sparks: SpringFireworks, scale: Float, u: Float, opacity: Float) {
    val canvas = drawContext.canvas.nativeCanvas
    val paint = sparks.paint.asFrameworkPaint()
    val particles = sparks.particles
    for (i in 0 until particles.count) {
        val batch = particles.active[i]!!
        val part = batch.part
        val strength = if (part < 5) 1f - part * .2f else if (part == 7) .55f else 1f
        val alpha = (255 * opacity * batch.intensity * strength).toInt()
        paint.color = batch.rgb or (alpha shl 24)
        if (part < 5) {
            paint.strokeCap = android.graphics.Paint.Cap.BUTT
            paint.strokeWidth = scale * (.34f + strength * (1.34f - .59f * u))
            canvas.drawLines(batch.coords, 0, batch.used, paint)
        } else {
            paint.strokeCap = android.graphics.Paint.Cap.ROUND
            val diameter = when (part) {
                5 -> 2.08f
                6 -> 2.64f
                else -> 1.4f
            }
            paint.strokeWidth = scale * diameter * (1f - .38f * u)
            canvas.drawPoints(batch.coords, 0, batch.used, paint)
        }
    }
}
