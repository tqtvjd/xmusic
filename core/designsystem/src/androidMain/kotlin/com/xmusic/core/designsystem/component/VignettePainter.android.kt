package com.xmusic.core.designsystem.component

import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.nativeCanvas

/** 顶部渐变高为宽度的 1/15，此后仅剩横向渐变，直接延展最后一行。 */
internal actual fun createVignettePainter(mask: ImageBitmap, width: Float): VignettePainter {
    val scale = width.coerceAtLeast(1f) / mask.width
    val shader = BitmapShader(mask.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    shader.setLocalMatrix(Matrix().apply { setScale(scale, scale) })
    val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
    return VignettePainter { scope ->
        scope.drawContext.canvas.nativeCanvas.drawRect(0f, 0f, scope.size.width, scope.size.height, paint)
    }
}
