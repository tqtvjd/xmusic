package com.xmusic.core.designsystem.theme

import androidx.compose.ui.unit.dp

/**
 * XMusic 统一间距阶梯（4dp 网格）。
 */
object XMusicSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
}

/**
 * XMusic 统一圆角阶梯。
 */
object XMusicRadius {
    val xs = 6.dp
    val sm = 10.dp
    val md = 14.dp
    val lg = 20.dp
    val full = 999.dp
}

/** 分类条、筛选入口和收藏分类共用的视觉尺寸，交互区域独立于背景。 */
object XMusicCategoryDefaults {
    val height = 30.dp
    val indicatorInset = 2.dp
    val indicatorHeight = height - indicatorInset * 2
    val horizontalInset = 3.dp
    val touchHeight = maxOf(36.dp, height)
}
