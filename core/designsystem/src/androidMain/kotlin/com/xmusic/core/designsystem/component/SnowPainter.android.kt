package com.xmusic.core.designsystem.component

import android.graphics.BitmapShader
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.roundToInt

/** 以平铺采样替代上下两张位图，在着色器内完成淡出，避免每帧分配和混合整块雪幕缓冲。 */
internal actual fun createSnowPainter(
    tile: ImageBitmap, width: Float, height: Float, density: Float
): SnowPainter {
    if (width <= 0 || height <= 0) return SnowPainter { _, _, _ -> }
    val mask = LinearGradient(
        0f, 0f, 0f, height,
        intArrayOf(Color.TRANSPARENT, Color.BLACK, Color.BLACK, Color.TRANSPARENT),
        floatArrayOf(0f, .14f, .78f, 1f), Shader.TileMode.CLAMP
    )
    val textures = Array(2) {
        BitmapShader(tile.asAndroidBitmap(), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }
    val paints = Array(2) { i ->
        Paint(Paint.FILTER_BITMAP_FLAG).apply {
            shader = ComposeShader(textures[i], mask, PorterDuff.Mode.DST_IN)
        }
    }
    val matrix = Matrix()
    val margin = (15 * density).roundToInt()
    val sx = (width + 2 * margin) / tile.width
    val sy = height / tile.height
    return SnowPainter { scope, time, alpha ->
        val canvas = scope.drawContext.canvas.nativeCanvas
        for (i in 0..1) {
            val u = if (i == 0) ((time + 3f) / 9f) % 1f else ((time + 10f) / 14f) % 1f
            val x = (snowDrift(u) * density).roundToInt() - margin
            matrix.setScale(if (i == 0) sx else -sx, sy)
            matrix.postTranslate(if (i == 0) x.toFloat() else width - x, (u * height).roundToInt().toFloat())
            textures[i].setLocalMatrix(matrix)
            val paint = paints[i]
            paint.alpha = (alpha * if (i == 0) 255f else 142.8f).roundToInt().coerceIn(0, 255)
            canvas.drawRect(0f, 0f, width, height, paint)
        }
    }
}
