package com.xmusic.feature.search

import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.component.festivalHeader
import androidx.compose.material3.LocalContentColor
import com.xmusic.core.designsystem.theme.XMusicSpacing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import com.xmusic.core.designsystem.component.SearchCircleSize
import com.xmusic.core.designsystem.component.searchCircleColor
import com.xmusic.core.designsystem.icon.XMusicIcons

/** 所有元素读取同一时间轴，折返时保持当前几何形状与透明度。 */
internal fun Float.phase(start: Float, end: Float): Float =
    ((this - start) / (end - start)).coerceIn(0f, 1f)

/** 以搜索框为坐标原点插值。收起与展开共用几何路径，不缩放输入内容。 */
internal fun searchMorphBounds(center: Offset, diameter: Float, target: Size, fraction: Float): Rect {
    val radius = diameter / 2
    val start = center - Offset(radius, radius)
    return Rect(
        start * (1f - fraction),
        Size(
            diameter + (target.width - diameter) * fraction,
            diameter + (target.height - diameter) * fraction
        )
    )
}

@Composable
internal fun SearchMorphBar(
    origin: Offset,
    progress: () -> Float,
    focusAlpha: Float,
    onBack: () -> Unit,
    content: @Composable RowScope.() -> Unit
) {
    val tint = searchCircleColor().compositeOver(MaterialTheme.colorScheme.background)
    val surface = MaterialTheme.colorScheme.surface
    val primary = MaterialTheme.colorScheme.primary
    var position by remember { mutableStateOf(Offset.Zero) }
    Row(
        Modifier.fillMaxWidth().festivalHeader(gutter = XMusicSpacing.lg, bottom = 6.dp).padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.size(width = 26.dp, height = 44.dp).graphicsLayer {
                alpha = progress().phase(.5f, .9f)
            }
        ) {
            Icon(XMusicIcons.ArrowBack, "返回上一页", Modifier.size(22.dp), tint = LocalFestivalSkin.current?.color("header.foreground") ?: LocalContentColor.current)
        }
        Box(
            Modifier.weight(1f).height(46.dp)
                .onGloballyPositioned { position = it.positionInRoot() }
                .drawBehind {
                    val time = progress()
                    val fraction = FastOutSlowInEasing.transform(time.phase(.14f, 1f))
                    val rect = searchMorphBounds(origin - position, SearchCircleSize.toPx(), size, fraction)
                    val topLeft = rect.topLeft
                    val bounds = rect.size
                    drawRoundRect(lerp(tint, surface, fraction), topLeft, bounds, CornerRadius(bounds.height / 2))
                    val border = focusAlpha * time.phase(.69f, .98f)
                    if (border > 0f) {
                        val stroke = 1.5.dp.toPx()
                        drawRoundRect(
                            primary.copy(alpha = border),
                            topLeft + Offset(stroke / 2, stroke / 2),
                            Size(bounds.width - stroke, bounds.height - stroke),
                            CornerRadius((bounds.height - stroke) / 2),
                            style = Stroke(stroke)
                        )
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            // 原图标只在锚点淡出，框内操作在各自的最终位置淡入。
            Icon(
                XMusicIcons.Search, null,
                Modifier.size(20.dp).graphicsLayer {
                    translationX = origin.x - position.x - size.width / 2
                    translationY = origin.y - position.y - 23.dp.toPx()
                    alpha = 1f - progress().phase(.31f, .62f)
                },
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                Modifier.fillMaxWidth().height(46.dp)
                    .graphicsLayer { alpha = progress().phase(.58f, .98f) }
                    .padding(start = 6.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )
        }
    }
}
