package com.xmusic.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 浮层顶部指向小三角：45° 旋转的小方块，填充与浮层卡片同色，只描外沿两条边。
 *
 * 卡片带 1dp 描边时，方块压在卡片上沿会盖住一段描边；补上这两条边后缺口正好接成指向锚点的尖角。
 */
@Composable
fun XMusicPopupCaret(
    modifier: Modifier = Modifier,
    side: Dp = 10.dp,
    fillColor: Color = MaterialTheme.colorScheme.surface,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant
) {
    Canvas(modifier = modifier.size(side)) {
        rotate(45f) {
            drawRect(color = fillColor, size = size)
            val stroke = 1.dp.toPx()
            drawLine(borderColor, Offset.Zero, Offset(size.width, 0f), strokeWidth = stroke)
            drawLine(borderColor, Offset.Zero, Offset(0f, size.height), strokeWidth = stroke)
        }
    }
}
