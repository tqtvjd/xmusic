package com.xmusic.core.designsystem.component

import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import kotlin.math.roundToInt

/** 单片路径以原点为中心，绘制时只平移和旋转，不随页头宽高拉伸。 */
private fun snowflakePath(diameter: Float): Path {
    val arm = Path().apply {
        moveTo(0f, 0f)
        lineTo(0f, -5f)
        moveTo(-1.6f, -4f)
        lineTo(0f, -2.5f)
        lineTo(1.6f, -4f)
    }
    val matrix = android.graphics.Matrix()
    return Path().apply {
        repeat(6) { index ->
            matrix.setScale(diameter / 12f, diameter / 12f)
            matrix.postRotate(index * 60f)
            addPath(arm, matrix)
        }
    }
}

internal actual fun createSnowPainter(
    width: Float, height: Float, density: Float, color: Color
): SnowPainter {
    if (width <= 0f || height <= 0f) return SnowPainter { _, _, _ -> }
    val particles = Array(SnowParticle.COUNT) { SnowParticle(it, width, height, density) }
    val paths = Array(particles.size) { index ->
        particles[index].takeIf { it.turn != 0f }?.let { snowflakePath(it.diameter) }
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color.toArgb()
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    val baseAlpha = paint.alpha
    return SnowPainter { scope, time, alpha ->
        val canvas = scope.drawContext.canvas.nativeCanvas
        val layer = canvas.save()
        canvas.clipRect(0f, 0f, width, height)
        for (i in particles.indices) {
            val p = particles[i]
            val phase = p.phase(time)
            val progress = phase % 1f
            val y = p.y(progress)
            val fade = computeVerticalEdgeFade(y / height)
            if (fade <= 0f) continue
            paint.alpha = (baseAlpha * alpha * fade * p.opacity).roundToInt()
            val x = p.x(phase)
            val path = paths[i]
            if (path == null) {
                paint.style = Paint.Style.FILL
                canvas.drawCircle(x, y, p.diameter * .5f, paint)
            } else {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = p.diameter / 12f
                val save = canvas.save()
                canvas.translate(x, y)
                canvas.rotate(p.turn * progress)
                canvas.drawPath(path, paint)
                canvas.restoreToCount(save)
            }
        }
        canvas.restoreToCount(layer)
    }
}
