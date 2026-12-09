package com.xmusic.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 与原型及参考图 1:1 一致的播放队列图标：
 * 三条圆润水平线，左上短线左侧嵌一枚小巧圆润播放三角形。
 */
@Composable
fun XMusicQueueIcon(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val strokeWidth = w * 0.085f

        // 左上角圆润小播放三角形
        val triPath = Path().apply {
            moveTo(w * 0.21f, h * 0.22f)
            lineTo(w * 0.36f, h * 0.305f)
            lineTo(w * 0.21f, h * 0.39f)
            close()
        }
        drawPath(path = triPath, color = tint)
        drawPath(
            path = triPath,
            color = tint,
            style = Stroke(width = w * 0.03f, join = StrokeJoin.Round, cap = StrokeCap.Round)
        )

        // 第一行右侧短线
        drawLine(
            color = tint,
            start = Offset(w * 0.46f, h * 0.305f),
            end = Offset(w * 0.81f, h * 0.305f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
        // 第二行长线
        drawLine(
            color = tint,
            start = Offset(w * 0.19f, h * 0.52f),
            end = Offset(w * 0.81f, h * 0.52f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
        // 第三行长线
        drawLine(
            color = tint,
            start = Offset(w * 0.19f, h * 0.735f),
            end = Offset(w * 0.81f, h * 0.735f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
    }
}
