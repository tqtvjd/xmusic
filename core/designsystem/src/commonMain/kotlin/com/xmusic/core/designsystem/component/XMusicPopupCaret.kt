package com.xmusic.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import com.xmusic.core.designsystem.theme.floatingSurface
import androidx.compose.ui.unit.dp

/** 与浮层同色的实心尖角，旋转后覆盖卡片上沿。 */
@Composable
fun XMusicPopupCaret(
    modifier: Modifier = Modifier,
    side: Dp = 10.dp,
    fillColor: Color = MaterialTheme.colorScheme.floatingSurface
) {
    Canvas(modifier = modifier.size(side)) {
        rotate(45f) {
            drawRect(color = fillColor, size = size)
        }
    }
}
