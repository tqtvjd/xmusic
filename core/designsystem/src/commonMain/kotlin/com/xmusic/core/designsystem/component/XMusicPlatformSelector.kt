package com.xmusic.core.designsystem.component

import com.xmusic.core.designsystem.theme.LocalFestivalSkin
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
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.TransformOrigin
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
import com.xmusic.core.designsystem.theme.floatingSurface
import com.xmusic.core.designsystem.theme.localizedName
import com.xmusic.core.designsystem.theme.xmusicChoice
import com.xmusic.core.designsystem.theme.xmusicFloatingShadow
import com.xmusic.core.model.MusicPlatform

/** 歌单、排行榜与搜索页共用的音乐平台选择浮层卡片宽度。 */
val XMusicPlatformPopupWidth: Dp = 264.dp

/**
 * 歌单和排行榜共用的文字入口，浮层尖角指向下拉箭头。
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
    val skin = LocalFestivalSkin.current
    val triggerHeight = 40.dp
    val offsetYPx = with(density) { triggerHeight.roundToPx() }
    // Popup 窗口按内容裁切，内容里要留出阴影空间；锚点偏移回补同样的距离，卡片位置保持不变
    val shadowRoomPx = with(density) { XMusicShadows.room.roundToPx() }

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .height(triggerHeight)
                .clip(CircleShape)
                .festivalGlass(CircleShape)
                .clickable { expanded = !expanded }
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = selectedPlatform.localizedName(),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = skin?.color("header.foreground") ?: MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = XMusicIcons.KeyboardArrowDown,
                contentDescription = "切换平台",
                tint = skin?.color("header.foreground") ?: MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(14.dp)
                    .graphicsLayer { rotationZ = arrowRotation }
            )
        }

        if (transitionState.currentState || transitionState.targetState) {
            Popup(
                alignment = Alignment.TopEnd,
                offset = IntOffset(shadowRoomPx, offsetYPx - shadowRoomPx),
                onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = true, clippingEnabled = false)
            ) {
                Box(modifier = Modifier.popupDismissArea { expanded = false }) {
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
                            // 卡片圆角 18dp + 尖角半宽约 7.1dp + 平直过渡余量，中心距右缘 28dp（23 + 5）。
                            caretOffset = 23.dp,
                            onSelect = { platform ->
                                expanded = false
                                onSelectPlatform(platform)
                            },
                            modifier = Modifier.width(XMusicPlatformPopupWidth)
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
    val surfaceColor = MaterialTheme.colorScheme.floatingSurface
    val cardShape = RoundedCornerShape(18.dp)

    Box(modifier = modifier) {
        Surface(
            shape = cardShape,
            color = surfaceColor,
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
                                        .xmusicChoice(selected, cardShape, MaterialTheme.colorScheme)
                                        .festivalSelection(selected, cardShape)
                                        .clickable { onSelect(id) }
                                        .padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) {
                                            LocalFestivalSkin.current?.color("categorySelector.selectedText") ?: MaterialTheme.colorScheme.onPrimaryContainer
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
        XMusicPopupCaret(
            side = 10.dp,
            fillColor = surfaceColor,
            modifier = Modifier
                .align(caretHorizontalAlign)
                .offset(x = caretXOffset, y = 3.dp)
        )
    }
}
