package com.xmusic.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 评论区全屏大图预览目标描述。
 */
@Immutable
data class PhotoPreviewTarget(
    val imageUrl: String,
    val contentDescription: String,
    val sourceBoundsOnScreen: Rect? = null,
    val sourceIntrinsicSize: Size? = null,
    val sourceCornerRadius: Dp = 10.dp,
    val placeholderMemoryCacheKey: String? = null
)

/**
 * 零分配屏幕坐标解析器：列表滚动期间仅记录 [LayoutCoordinates] 引用，点击时再一次性换算屏幕矩形。
 */
interface PhotoBoundsResolver {
    fun resolveScreenBounds(coordinates: LayoutCoordinates?): Rect?
}

@Composable
expect fun rememberPhotoBoundsResolver(): PhotoBoundsResolver

/**
 * 全屏大图预览弹窗（零重组图形层动画 + 缩略图缓存复用 + 加载/失败重试兜底）。
 */
@Composable
expect fun CommentPhotoPreviewDialog(
    target: PhotoPreviewTarget?,
    onDismiss: () -> Unit
)
