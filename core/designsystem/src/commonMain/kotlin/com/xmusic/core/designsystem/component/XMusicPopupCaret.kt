package com.xmusic.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.xmusic.core.designsystem.theme.XMusicShadows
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

/** Popup 窗口包含阴影和尖角。仅圆角卡片内部接收操作，外围按下时拦截并关闭。 */
fun Modifier.popupDismissArea(flipUp: Boolean = false, onDismiss: () -> Unit): Modifier =
    pointerInput(flipUp, onDismiss) {
        val room = XMusicShadows.room.roundToPx()
        val arrow = 8.dp.roundToPx()
        val radius = 18.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val left = room.toFloat()
            val top = left + if (flipUp) 0 else arrow
            val right = size.width - left
            val bottom = size.height - left - if (flipUp) arrow else 0
            val r = minOf(radius, (right - left) / 2, (bottom - top) / 2).coerceAtLeast(0f)
            val x = down.position.x
            val y = down.position.y
            val dx = maxOf(left + r - x, x - right + r, 0f)
            val dy = maxOf(top + r - y, y - bottom + r, 0f)
            if (dx * dx + dy * dy > r * r) {
                down.consume()
                onDismiss()
            }
        }
    }.padding(XMusicShadows.room)
