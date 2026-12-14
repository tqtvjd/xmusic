package com.xmusic.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 浅色浮层用白色表面，深色浮层提高一档亮度。 */
val ColorScheme.floatingSurface: Color
    get() = if (surface.luminance() < 0.5f) surfaceContainerHigh else surface

/** 浮动元素层级：决定投影强度，浮层与迷你条共用同一套双层阴影。 */
enum class XMusicFloatingLevel { Popup, MiniBar }

/**
 * 浮动元素（Popup 浮层、迷你播放条）的统一投影与配套常量。
 */
object XMusicShadows {
    /**
     * 阴影扩散出卡片边界的距离。
     *
     * Popup 窗口按内容尺寸裁切，内容里必须预留同样大小的透明留白，否则阴影会被窗口切出一条硬边，
     * 沿圆角看就是一圈渐变断层。
     */
    val room: Dp = 24.dp
}

/**
 * 双层柔和投影：小半径贴边层压出轮廓，大半径低透明层做扩散。
 *
 * 单层 `elevation`（`Surface(shadowElevation = …)`）在圆角外是一圈均匀的渐变暗环，与背景相接处
 * 有明显分界；改用两层负扩展效果后阴影集中落在卡片下方与四角之外，浅色与深色背景都更干净。
 */
fun Modifier.xmusicFloatingShadow(
    shape: Shape,
    level: XMusicFloatingLevel = XMusicFloatingLevel.Popup
): Modifier {
    val tightElevation = 3.dp
    val softElevation = if (level == XMusicFloatingLevel.Popup) 16.dp else 10.dp
    val tightAlpha = if (level == XMusicFloatingLevel.Popup) 0.08f else 0.06f
    val softAlpha = if (level == XMusicFloatingLevel.Popup) 0.10f else 0.08f
    return this
        .shadow(
            elevation = tightElevation,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = tightAlpha),
            spotColor = Color.Black.copy(alpha = tightAlpha * 1.2f)
        )
        .shadow(
            elevation = softElevation,
            shape = shape,
            clip = false,
            ambientColor = Color.Black.copy(alpha = softAlpha),
            spotColor = Color.Black.copy(alpha = softAlpha * 1.3f)
        )
}
