package com.xmusic.core.designsystem.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/** 选项以色阶区分，只有选中项绘制主题色边框。点击和语义由各控件提供。 */
fun Modifier.xmusicChoice(selected: Boolean, shape: Shape, colors: ColorScheme): Modifier {
    val base = clip(shape).background(if (selected) colors.surface else colors.surfaceContainer)
    return if (selected) base.border(1.5.dp, colors.primary, shape) else base
}
