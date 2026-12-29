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
