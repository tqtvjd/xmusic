package com.xmusic.core.designsystem.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicFloatingLevel
import com.xmusic.core.designsystem.theme.XMusicShadows
import com.xmusic.core.designsystem.theme.localizedName
import com.xmusic.core.designsystem.theme.xmusicFloatingShadow
import com.xmusic.core.model.MusicPlatform

/**
 * 统一平台切换胶囊（32.dp 高、全圆角）+ 锚定下方带指向小三角与弹簧缩放的 2 列卡片 Popup。
 */
@Composable
fun XMusicPlatformSelector(
    selectedPlatform: MusicPlatform,
    platforms: List<MusicPlatform>,
    onSelectPlatform: (MusicPlatform) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val transitionState = remember { MutableTransitionState(false) }
    transitionState.targetState = expanded

    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "platformArrowRotation"
    )
    val density = LocalDensity.current
    val offsetYPx = with(density) { 36.dp.roundToPx() }
    // Popup 窗口按内容裁切，内容里要留出阴影空间；锚点偏移回补同样的距离，卡片位置保持不变
    val shadowRoomPx = with(density) { XMusicShadows.room.roundToPx() }

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .height(32.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                .clickable { expanded = !expanded }
                .padding(start = 12.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = selectedPlatform.localizedName(),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
            Spacer(modifier = Modifier.width(2.dp))
            Icon(
                imageVector = XMusicIcons.KeyboardArrowDown,
                contentDescription = "切换平台",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer { rotationZ = arrowRotation }
            )
        }

        if (transitionState.currentState || transitionState.targetState) {
            Popup(
                alignment = Alignment.TopEnd,
                offset = IntOffset(shadowRoomPx, offsetYPx - shadowRoomPx),
                onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = true)
            ) {
                Box(modifier = Modifier.padding(XMusicShadows.room)) {
                    AnimatedVisibility(
                        visibleState = transitionState,
                        enter = fadeIn(tween(140)) + scaleIn(
                            initialScale = 0.72f,
                            transformOrigin = TransformOrigin(0.90f, 0f),
                            animationSpec = spring(
                                dampingRatio = 0.68f,
                                stiffness = 520f
                            )
                        ),
                        exit = fadeOut(tween(140)) + scaleOut(
                            targetScale = 0.72f,
                            transformOrigin = TransformOrigin(0.90f, 0f),
                            animationSpec = tween(160, easing = FastOutLinearInEasing)
                        )
                    ) {
                        XMusicPlatformPopupGrid(
                            title = "选择音乐平台",
                            items = platforms.map { it to it.localizedName() },
                            selectedId = selectedPlatform,
                            caretAlignment = Alignment.End,
                            caretOffset = 18.dp,
                            onSelect = { platform ->
                                expanded = false
                                onSelectPlatform(platform)
                            },
                            modifier = Modifier.width(256.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 通用 2 列卡片式平台/来源选择浮层（顶部带指向小三角，供右上角平台 Popup 与搜索页下拉浮层复用）。
 */
@Composable
fun <T> XMusicPlatformPopupGrid(
    title: String,
    items: List<Pair<T, String>>,
    selectedId: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    caretAlignment: Alignment.Horizontal = Alignment.End,
    caretOffset: Dp = 18.dp
) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    val cardShape = RoundedCornerShape(18.dp)

    Box(modifier = modifier) {
        Surface(
            shape = cardShape,
            color = surfaceColor,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
                .xmusicFloatingShadow(cardShape, XMusicFloatingLevel.Popup)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "点击切换",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))

                val rows = items.chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { (id, label) ->
                                val selected = id == selectedId
                                val cardShape = RoundedCornerShape(12.dp)
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(cardShape)
                                        .background(
                                            if (selected) {
                                                MaterialTheme.colorScheme.primaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            }
                                        )
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                Color.Transparent
                                            },
                                            shape = cardShape
                                        )
                                        .clickable { onSelect(id) }
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (selected) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Box(
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = XMusicIcons.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(11.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            if (rowItems.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // 顶部指向小方块（10dp 旋转 45°，压住卡片上沿，与播放页浮层同款）
        val caretHorizontalAlign = when (caretAlignment) {
            Alignment.Start -> Alignment.TopStart
            Alignment.End -> Alignment.TopEnd
            else -> Alignment.TopCenter
        }
        val caretXOffset = when (caretAlignment) {
            Alignment.Start -> caretOffset
            Alignment.End -> -caretOffset
            else -> 0.dp
        }
        Box(
            modifier = Modifier
                .align(caretHorizontalAlign)
                .offset(x = caretXOffset, y = 3.dp)
                .size(10.dp)
                .rotate(45f)
                .background(surfaceColor)
        )
    }
}
