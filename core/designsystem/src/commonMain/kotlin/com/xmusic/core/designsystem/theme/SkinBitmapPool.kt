package com.xmusic.core.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

/**
 * 计算按目标尺寸降采样的 2 的幂次采样率（入参非正数安全返回 1）。
 */
fun computeSampleSize(srcWidth: Int, srcHeight: Int, reqWidth: Int, reqHeight: Int): Int {
    if (srcWidth <= 0 || srcHeight <= 0 || reqWidth <= 0 || reqHeight <= 0) return 1
    var inSampleSize = 1
    if (srcHeight > reqHeight || srcWidth > reqWidth) {
        val halfHeight = srcHeight / 2
        val halfWidth = srcWidth / 2
        while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
            inSampleSize *= 2
        }
    }
    return inSampleSize
}

/**
 * 按需异步降采样并缓存指定 [slot] 的皮肤静态图（优先命中 Eager 位图，未命中则走 LRU + IO 解码）。
 */
@Composable
expect fun rememberSkinSlotBitmap(
    skin: FestivalSkin?,
    slot: String,
    maxWidthPx: Int = 1080,
    maxHeightPx: Int = 1080
): ImageBitmap?

/**
 * 清理旧皮肤的按需解码位图缓存（保留 [keepSkinId] 对应条目；为 `null` 时全部清空）。
 */
expect fun evictSkinBitmapCache(keepSkinId: String? = null)

/** 仅场景绘制使用裁剪后的纹理，布局、旋转中心和蒙版始终按原画布计算。 */
internal class SceneBitmap(
    val image: ImageBitmap,
    val width: Int = image.width,
    val height: Int = image.height,
    val left: Int = 0,
    val top: Int = 0
)

@Composable
internal expect fun rememberSceneBitmap(skin: FestivalSkin, slot: String): SceneBitmap?

@Composable
internal expect fun rememberSceneVignette(): ImageBitmap?
