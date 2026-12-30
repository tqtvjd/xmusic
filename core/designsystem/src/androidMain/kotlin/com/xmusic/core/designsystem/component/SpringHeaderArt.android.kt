package com.xmusic.core.designsystem.component

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** 对齐 H5 的 spring/secondary.svg。几何和描边随绘制缓存复用，不订阅动画时钟。 */
internal actual fun Modifier.springHeaderArt(): Modifier = drawWithCache {
    val width = minOf(size.width * .21f, 76.dp.toPx())
    val left = (size.width - width) * .69f
    val ratio = width / 128f
    val gold = Color(0xffffd595)
    val line = Stroke(1f, cap = StrokeCap.Round)
    val rim = Stroke(3f, cap = StrokeCap.Round)
    fun path(data: String) = PathParser().parsePathString(data).toPath()
    val cords = path("M66 0v28M98 0v16")
    val body = Path().apply { addOval(Rect(-16f, -12f, 16f, 12f)) }
    val ribs = Path().apply {
        addOval(Rect(-10f, -12f, 10f, 12f))
        addOval(Rect(-4f, -12f, 4f, 12f))
    }
    val caps = path("M-6-12h12M-6 12h12")
    val tassel = path("M0 14v13m-2-6v5m4-5v5")
    val clouds = path(
        "M1 61h36c8 0 8-8 2-8-2-9-15-9-16 0-6-2-10 4-6 5h16" +
            "m48 8h32c7 0 7-7 2-7-1-8-13-8-14 0-6-2-9 4-5 4h12"
    )
    val stars = path("M37 22q0 5 4 5-4 0-4 5 0-5-4-5 4 0 4-5m48 25q0 4 3 4-3 0-3 4 0-4-3-4 3 0 3-4")
    onDrawBehind {
        clipRect {
            withTransform({
                translate(left, 0f)
                scale(ratio, ratio, Offset.Zero)
            }) {
                drawPath(cords, gold, .72f, style = line)
                fun lantern(x: Float, y: Float, factor: Float) {
                    withTransform({
                        translate(x, y)
                        scale(factor, factor, Offset.Zero)
                    }) {
                        drawPath(body, Color(0xffff612d), .54f * .72f)
                        drawPath(body, gold, .72f, style = line)
                        drawPath(ribs, gold, .72f, style = line)
                        drawPath(caps, gold, .72f, style = rim)
                        drawPath(tassel, gold, .72f, style = line)
                    }
                }
                lantern(66f, 40f, 1f)
                lantern(98f, 25f, .68f)
                drawPath(clouds, gold, .25f, style = line)
                drawPath(stars, Color(0xffffe1a0), .7f)
            }
        }
    }
}
