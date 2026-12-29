package com.xmusic.feature.discover

import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.xmusic.core.designsystem.component.LocalHomeControlSurface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicCategoryDefaults

internal fun categoryMotionMillis(label: String?) = if (label == null) 180 else 220

private val ClearWidth = 26.dp

/** 分类栏末端操作，圆底与分类条等高，触区独立于圆底尺寸。 */
@Composable
internal fun CategoryActionButton(
    icon: ImageVector,
    description: String,
    label: String? = null,
    onClear: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val transition = updateTransition(label, label = "分类操作")
    val colors = MaterialTheme.colorScheme
    val skin = LocalFestivalSkin.current
    val selectedFill = if (label != null) skin?.brush("selected") else null
    val selectedInk = skin?.color("categorySelector.selectedText") ?: colors.onPrimaryContainer
    val background = animateColorAsState(
        if (label == null) LocalHomeControlSurface.current ?: skin?.color("header.glass") ?: colors.surfaceContainerHigh else colors.primaryContainer,
        tween(categoryMotionMillis(label)),
        label = "分类操作底色"
    )
    val margin = (XMusicCategoryDefaults.touchHeight - XMusicCategoryDefaults.height) / 2
    Box(
        modifier = Modifier.height(XMusicCategoryDefaults.touchHeight)
            // 圆底由触区独立绘制，避免收起时跟随离场内容一起被裁掉。
            .drawBehind {
                inset(margin.toPx()) {
                    val radius = CornerRadius(size.height / 2)
                    if (selectedFill != null) {
                        drawRoundRect(selectedFill, cornerRadius = radius)
                    } else {
                        drawRoundRect(background.value, cornerRadius = radius)
                        skin?.colorOrNull("header.outline")?.let { outline ->
                            drawRoundRect(outline, cornerRadius = radius, style = Stroke(1.dp.toPx()))
                        }
                    }
                }
            },
        contentAlignment = Alignment.CenterEnd
    ) {
        transition.AnimatedContent(
            modifier = Modifier.padding(margin).height(XMusicCategoryDefaults.height).clip(CircleShape),
            contentAlignment = Alignment.CenterEnd,
            transitionSpec = {
                val duration = categoryMotionMillis(targetState)
                (fadeIn(tween(duration - 50, delayMillis = 50, easing = LinearEasing)) togetherWith
                    fadeOut(tween(120, easing = LinearEasing)))
                    .using(SizeTransform { _, _ -> tween(duration) })
            }
        ) { name ->
            if (name == null) {
                Box(Modifier.size(XMusicCategoryDefaults.height), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(18.dp), tint = skin?.color("header.foreground") ?: colors.onSurfaceVariant)
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = name,
                        modifier = Modifier.padding(start = 9.dp, end = 5.dp)
                            .widthIn(max = with(LocalDensity.current) { 12.sp.toDp() * 4 })
                            .clearAndSetSemantics { },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = selectedInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box(Modifier.width(ClearWidth), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.align(Alignment.CenterStart).size(1.dp, 12.dp)
                                .drawBehind { drawRect(selectedInk.copy(alpha = 0.2f)) }
                        )
                        Icon(XMusicIcons.Close, null, Modifier.size(16.dp), tint = selectedInk)
                    }
                }
            }
        }
        // 触区与动画内容分层。切换期间不让离场按钮或刚出现的漏斗截获连点。
        if (transition.currentState == label) {
            Row(Modifier.matchParentSize().clip(CircleShape)) {
                Box(
                    Modifier.weight(1f).fillMaxHeight()
                        .clickable(role = Role.Button, onClick = onClick)
                        .semantics { contentDescription = description }
                )
                if (label != null && onClear != null) {
                    Box(
                        Modifier.width(ClearWidth + margin).fillMaxHeight()
                            .clickable(role = Role.Button, onClick = onClear)
                            .semantics { contentDescription = "清除筛选，恢复默认" }
                    )
                }
            }
        }
    }
}
