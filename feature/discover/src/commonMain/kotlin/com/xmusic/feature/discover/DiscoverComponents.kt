package com.xmusic.feature.discover

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * 胶囊内部柔和横向扫光（Shimmer Sweep）加载修饰符：
 * 保持选中底色与文字稳定不闪烁，仅在加载期间于背景之上扫过一道柔和斜向微光。
 */
@Composable
internal fun Modifier.tabShimmerSweep(enabled: Boolean): Modifier {
    if (!enabled) return this
    val transition = rememberInfiniteTransition(label = "tabShimmerSweep")
    val progress by transition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "tabShimmerProgress"
    )
    return this.drawBehind {
        val bandWidth = (size.width * 0.65f).coerceAtLeast(24f)
        val startX = (size.width + bandWidth) * progress - bandWidth
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = 0.34f),
                    Color.Transparent
                ),
                start = Offset(startX, 0f),
                end = Offset(startX + bandWidth, size.height)
            )
        )
    }
}
