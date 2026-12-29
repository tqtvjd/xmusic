package com.xmusic.core.designsystem.component

import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.IntSize
import com.xmusic.core.designsystem.theme.SceneBitmap
import kotlin.math.roundToInt

/** 仍按完整图像的整数目标框采样；保留亚像素裁剪偏移，不改变锚点、蒙版或平铺步长。 */
internal actual fun createSceneSprite(bitmap: SceneBitmap, dst: IntSize, pivot: Offset): SceneSprite {
    val image = bitmap.image.asAndroidBitmap()
    val left = bitmap.left.toFloat() * dst.width / bitmap.width
    val top = bitmap.top.toFloat() * dst.height / bitmap.height
    val right = (bitmap.left + image.width).toFloat() * dst.width / bitmap.width
    val bottom = (bitmap.top + image.height).toFloat() * dst.height / bitmap.height
    val rect = RectF()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    return SceneSprite { scope, x, y, alpha, angle, scale ->
        val canvas = scope.drawContext.canvas.nativeCanvas
        rect.set(x + left, y + top, x + right, y + bottom)
        paint.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
        if (angle == 0f && scale == 1f) {
            canvas.drawBitmap(image, null, rect, paint)
        } else {
            val save = canvas.save()
            try {
                if (angle != 0f) canvas.rotate(angle, pivot.x, pivot.y)
                if (scale != 1f) canvas.scale(scale, scale, pivot.x, pivot.y)
                canvas.drawBitmap(image, null, rect, paint)
            } finally {
                canvas.restoreToCount(save)
            }
        }
    }
}
