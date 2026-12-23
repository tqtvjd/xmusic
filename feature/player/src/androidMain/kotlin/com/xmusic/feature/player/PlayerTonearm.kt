package com.xmusic.feature.player

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp

/** 以原型的 272 单位光环为基准。底座、臂杆相对转轴绘制，配重和唱头使用各自的局部坐标。 */
internal data class TonearmSkin(
    val base: TonearmPart = DefaultBase,
    val shaft: TonearmPart = DefaultShaft,
    val weight: TonearmPart = DefaultWeight,
    val head: TonearmPart = DefaultHead,
    val hub: TonearmPart = { drawCircle(it.accent, 5f, Offset.Zero) },
    val shadow: Boolean = true
)

internal typealias TonearmPart = DrawScope.(TonearmColors) -> Unit
internal data class TonearmColors(val body: Color, val accent: Color, val rim: Color)

/** 播放器宿主可通过 copy 只替换需要换肤的部件。 */
internal val LocalTonearmSkin = staticCompositionLocalOf { TonearmSkin() }

internal fun DrawScope.drawTonearm(
    halo: Rect,
    skin: TonearmSkin,
    scheme: ColorScheme,
    opacity: Float,
    angle: Float
) {
    val unit = halo.width / 272f
    if (unit <= 0f) return
    val colors = TonearmColors(
        lerp(Color.White, scheme.primary, .05f).copy(alpha = opacity),
        scheme.primary.copy(alpha = opacity),
        scheme.onSurface.copy(alpha = .12f * opacity)
    )
    translate(halo.center.x + 131 * unit, halo.center.y - 96 * unit) {
        scale(unit, pivot = Offset.Zero) {
            // 使用偏移轮廓模拟浅阴影，避免在全屏画布上创建模糊图层。
            if (skin.shadow) {
                val shade = Color.Black.copy(alpha = .12f * opacity)
                translate(top = 2f) {
                    drawParts(skin, TonearmColors(shade, Color.Transparent, Color.Transparent), angle)
                }
            }
            drawParts(skin, colors, angle)
        }
    }
}

private fun DrawScope.drawParts(skin: TonearmSkin, colors: TonearmColors, angle: Float) {
    skin.base(this, colors)
    rotate(angle, Offset.Zero) {
        skin.shaft(this, colors)
        rotate(21f, Offset.Zero) { skin.weight(this, colors) }
        skin.hub(this, colors)
        translate(-40f, 143f) {
            rotate(40f, Offset.Zero) { skin.head(this, colors) }
        }
    }
}

private val DefaultBase: TonearmPart = { colors ->
    drawCircle(colors.rim, 15f, Offset.Zero)
    drawCircle(colors.body, 11f, Offset.Zero)
}

private val DefaultShaft: TonearmPart = run {
    val path = Path().apply {
        moveTo(0f, 0f)
        cubicTo(-19f, 46f, -15f, 101f, -29f, 127f)
        quadraticTo(-32f, 133f, -43f, 146f)
    }
    val stroke = Stroke(5f, cap = StrokeCap.Round)
    val shaft: TonearmPart = { colors -> drawPath(path, colors.body, style = stroke) }
    shaft
}

private val DefaultWeight: TonearmPart = { colors ->
    drawRect(colors.body, Offset(-3f, -26f), Size(6f, 26f))
    drawRoundRect(colors.body, Offset(-7f, -35f), Size(14f, 17f), CornerRadius(5f))
}

private val DefaultHead: TonearmPart = { colors ->
    drawRoundRect(colors.body, Offset(-4f, -5f), Size(8f, 12f), CornerRadius(2f))
    drawRoundRect(colors.body, Offset(-8f, 2f), Size(16f, 24f), CornerRadius(5f))
    drawLine(colors.accent, Offset(-3f, 14f), Offset(-3f, 17f), 1.8f, StrokeCap.Round)
    drawLine(colors.accent, Offset(0f, 11f), Offset(0f, 19f), 1.8f, StrokeCap.Round)
    drawLine(colors.accent, Offset(3f, 13f), Offset(3f, 16f), 1.8f, StrokeCap.Round)
}
