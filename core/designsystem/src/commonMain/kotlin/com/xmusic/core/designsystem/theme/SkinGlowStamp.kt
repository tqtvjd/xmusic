package com.xmusic.core.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt

/**
 * 离屏预烘焙一张中心高光、边缘全透明的白色径向软光晕贴图（默认 64×64 仅占 16 KB）。
 * 绘制阶段通过 [ColorFilter.tint] + 缩放直接复用，避免逐帧重建 RadialGradient Shader。
 */
fun createSoftGlowBitmap(sizePx: Int = 64): ImageBitmap {
    val safeSize = sizePx.coerceIn(16, 256)
    val bitmap = ImageBitmap(safeSize, safeSize, ImageBitmapConfig.Argb8888)
    val canvas = Canvas(bitmap)
    val drawScope = CanvasDrawScope()
    val fSize = safeSize.toFloat()
    val radius = fSize / 2f
    drawScope.draw(
        density = Density(1f),
        layoutDirection = LayoutDirection.Ltr,
        canvas = canvas,
        size = androidx.compose.ui.geometry.Size(fSize, fSize)
    ) {
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to Color.White,
                0.35f to Color.White.copy(alpha = 0.62f),
                0.7f to Color.White.copy(alpha = 0.16f),
                1.0f to Color.Transparent,
                center = Offset(radius, radius),
                radius = radius
            ),
            radius = radius,
            center = Offset(radius, radius)
        )
    }
    return bitmap
}

/**
 * 记住全局可复用的预烘焙软光晕贴图。
 */
@Composable
fun rememberSoftGlowStamp(): ImageBitmap = remember { createSoftGlowBitmap(64) }

/**
 * 使用预烘焙软光晕贴图在 [center] 绘制半径为 [radius] 的光晕，零 Shader 分配。
 */
fun DrawScope.drawGlowStamp(
    stamp: ImageBitmap,
    center: Offset,
    radius: Float,
    colorFilter: ColorFilter,
    alpha: Float,
    blendMode: BlendMode = BlendMode.Plus
) {
    if (radius <= 0.5f || alpha <= 0.002f) return
    val d = (radius * 2f).roundToInt().coerceAtLeast(2)
    val left = (center.x - radius).roundToInt()
    val top = (center.y - radius).roundToInt()
    drawImage(
        image = stamp,
        dstOffset = IntOffset(left, top),
        dstSize = IntSize(d, d),
        alpha = alpha.coerceIn(0f, 1f),
        colorFilter = colorFilter,
        blendMode = blendMode
    )
}
