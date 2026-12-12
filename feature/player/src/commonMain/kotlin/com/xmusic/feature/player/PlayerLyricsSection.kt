package com.xmusic.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.xmusic.core.designsystem.component.XMusicCoverImage
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.Track
import kotlin.math.roundToInt

/** 浮层出入场动画时长：与原型一致，0.18s。 */
private const val LYRIC_OFFSET_POPUP_ANIM_MS = 180

/** 浮层相对入口按钮的上移量：箭头露出卡片上沿的高度。 */
private val LYRIC_OFFSET_POPUP_ARROW_ROOM = 5.dp

/** 浮层与屏幕边缘的最小留白。 */
private val LYRIC_OFFSET_POPUP_MIN_MARGIN = 14.dp

/**
 * 全屏播放页沉浸式歌词视图：顶部迷你头（含歌词偏移入口与切回唱片按钮）+ 滚动高亮歌词列表。
 */
@Composable
fun PlayerLyricsSection(
    track: Track,
    lyricLines: List<LyricLine>,
    activeLyricIndex: Int,
    lyricOffsetMs: Long,
    isLyricLoading: Boolean,
    lyricError: String?,
    onSeekToLyricLine: (Int) -> Unit,
    onNudgeLyricOffset: (Long) -> Unit,
    onResetLyricOffset: () -> Unit,
    onSwitchToVinyl: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    // 浮层绑定到打开时的曲目键：切歌当帧即失效，不会出现「浮层还开着、读数却已换成新曲目」的中间帧
    val trackKey = track.lyricOffsetKey()
    var offsetPopupTrackKey by remember { mutableStateOf<String?>(null) }
    val showOffsetPopup = offsetPopupTrackKey == trackKey
    val offsetPopupTransition = remember { MutableTransitionState(false) }
    var offsetEntryBounds by remember { mutableStateOf(Rect.Zero) }

    LaunchedEffect(showOffsetPopup) {
        offsetPopupTransition.targetState = showOffsetPopup
    }

    LaunchedEffect(activeLyricIndex, lyricLines.size) {
        if (activeLyricIndex >= 0 && activeLyricIndex < lyricLines.size) {
            listState.animateScrollToItem(
                index = (activeLyricIndex - 2).coerceAtLeast(0)
            )
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            XMusicCoverImage(
                coverUrl = track.coverUrl,
                contentDescription = track.name,
                shape = RoundedCornerShape(XMusicRadius.sm),
                placeholderIconSize = 20.dp,
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.name,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                // 记录入口的窗口坐标：浮层贴到屏幕左缘时据此把卡片推回安全区，并让箭头继续指向图标
                modifier = Modifier.onGloballyPositioned { offsetEntryBounds = it.boundsInWindow() }
            ) {
                LyricOffsetEntryButton(
                    offsetMs = lyricOffsetMs,
                    onClick = { offsetPopupTrackKey = trackKey }
                )
                // 关闭后继续保留 Popup 组合，直到退场动画播完，避免卡片瞬间消失
                if (showOffsetPopup || offsetPopupTransition.currentState) {
                    LyricOffsetPopup(
                        offsetMs = lyricOffsetMs,
                        anchorBounds = offsetEntryBounds,
                        visibleState = offsetPopupTransition,
                        onNudge = onNudgeLyricOffset,
                        onReset = onResetLyricOffset,
                        onDismiss = { offsetPopupTrackKey = null }
                    )
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .height(32.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable(onClick = onSwitchToVinyl)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "封面",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            when {
                isLyricLoading -> CircularProgressIndicator()
                lyricError != null -> Text(
                    text = lyricError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                lyricLines.isEmpty() -> Text(
                    text = "暂无歌词",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else -> LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(lyricLines) { index, line ->
                        val isActive = index == activeLyricIndex
                        Text(
                            text = line.text,
                            fontSize = if (isActive) 21.sp else 17.sp,
                            lineHeight = if (isActive) 29.sp else 25.sp,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                            color = if (isActive) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(XMusicRadius.sm))
                                .clickable { onSeekToLyricLine(index) }
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 歌词偏移入口：视觉 32dp，热区补到 48dp；偏移非零时图标使用主题色。
 */
@Composable
private fun LyricOffsetEntryButton(
    offsetMs: Long,
    onClick: () -> Unit
) {
    val hasOffset = offsetMs != 0L
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.size(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = XMusicIcons.Tune,
                contentDescription = if (hasOffset) {
                    "调整歌词偏移，当前 ${formatLyricOffset(offsetMs)}"
                } else {
                    "调整歌词偏移，未调整"
                },
                tint = if (hasOffset) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * 贴边小卡片浮层：锚定在入口图标正下方，顶部箭头指回图标，点击外部或返回键关闭。
 *
 * 宽度随系统字号有限放大（232dp 起，最多约 269dp），保证副标题完整、两个步进按钮不被挤压；
 * 卡片贴到屏幕左缘时整体右移，始终留出 [LYRIC_OFFSET_POPUP_MIN_MARGIN] 边距，箭头跟着图标平移。
 */
@Composable
private fun LyricOffsetPopup(
    offsetMs: Long,
    anchorBounds: Rect,
    visibleState: MutableTransitionState<Boolean>,
    onNudge: (Long) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 6.dp.roundToPx() }
    // 字号放大时卡片按比例加宽（上限约 269dp），给读数与副标题留足空间
    val cardWidth = 232.dp * density.fontScale.coerceIn(1f, 1.16f)
    val cardWidthPx = with(density) { cardWidth.roundToPx() }
    val marginPx = with(density) { LYRIC_OFFSET_POPUP_MIN_MARGIN.roundToPx() }
    // 右沿对齐入口；若因此压到屏幕左缘，则整体右移，保证至少 14dp 留白
    val xShiftPx = if (anchorBounds.width <= 0f) {
        0
    } else {
        (cardWidthPx + marginPx - anchorBounds.right).coerceAtLeast(0f).roundToInt()
    }
    val arrowCenterFromRightPx = with(density) { 24.dp.roundToPx() } + xShiftPx
    val arrowHalfPx = with(density) { 4.5.dp.roundToPx() }

    Popup(
        alignment = Alignment.TopEnd,
        offset = with(density) {
            // 卡片上沿落在入口按钮下方 10dp，顶部留出箭头露出空间
            IntOffset(
                x = xShiftPx,
                y = (48.dp + 10.dp - LYRIC_OFFSET_POPUP_ARROW_ROOM).roundToPx()
            )
        },
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        AnimatedVisibility(
            visibleState = visibleState,
            enter = fadeIn(tween(LYRIC_OFFSET_POPUP_ANIM_MS)) +
                slideInVertically(tween(LYRIC_OFFSET_POPUP_ANIM_MS)) { -slideOffsetPx } +
                scaleIn(
                    animationSpec = tween(LYRIC_OFFSET_POPUP_ANIM_MS),
                    initialScale = 0.94f,
                    transformOrigin = TransformOrigin(1f, 0f)
                ),
            exit = fadeOut(tween(LYRIC_OFFSET_POPUP_ANIM_MS)) +
                slideOutVertically(tween(LYRIC_OFFSET_POPUP_ANIM_MS)) { -slideOffsetPx } +
                scaleOut(
                    animationSpec = tween(LYRIC_OFFSET_POPUP_ANIM_MS),
                    targetScale = 0.94f,
                    transformOrigin = TransformOrigin(1f, 0f)
                )
        ) {
            Box(modifier = Modifier.padding(top = LYRIC_OFFSET_POPUP_ARROW_ROOM)) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    shadowElevation = 12.dp,
                    modifier = Modifier.width(cardWidth)
                ) {
                    Box {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "歌词偏移",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp, end = 36.dp)
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 16.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OffsetStepButton(
                                    isPlus = false,
                                    description = "歌词提前 0.5 秒",
                                    enabled = offsetMs > -LYRIC_OFFSET_LIMIT_MS,
                                    onClick = { onNudge(-LYRIC_OFFSET_STEP_MS) }
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .padding(horizontal = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = formatLyricOffset(offsetMs),
                                        fontSize = 19.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (offsetMs != 0L) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "±0.5s 步进 · 范围 ±10s",
                                        fontSize = 9.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(top = 1.dp)
                                    )
                                }
                                OffsetStepButton(
                                    isPlus = true,
                                    description = "歌词延后 0.5 秒",
                                    enabled = offsetMs < LYRIC_OFFSET_LIMIT_MS,
                                    onClick = { onNudge(LYRIC_OFFSET_STEP_MS) }
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp),
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 24.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .clickable(
                                            enabled = offsetMs != 0L,
                                            role = Role.Button,
                                            onClick = onReset
                                        )
                                        .padding(horizontal = 10.dp, vertical = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "归零",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (offsetMs != 0L) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                        }
                                    )
                                }
                            }
                        }

                        // 关闭按钮贴角：与卡片上、右边缘各留 8dp，和原型一致
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 8.dp, end = 8.dp)
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClick = onDismiss),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = XMusicIcons.Close,
                                contentDescription = "关闭歌词偏移",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                // 指向入口图标的箭头：随卡片右移一起平移，始终正对图标热区中心
                LyricOffsetArrow(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset {
                            IntOffset(
                                x = -(arrowCenterFromRightPx - arrowHalfPx),
                                y = -arrowHalfPx
                            )
                        }
                )
            }
        }
    }
}

/**
 * 浮层顶部的小箭头：随主题填充，只保留两条上边缘描边，视觉上指回入口图标。
 */
@Composable
private fun LyricOffsetArrow(modifier: Modifier = Modifier) {
    val fillColor = MaterialTheme.colorScheme.surface
    val borderColor = MaterialTheme.colorScheme.outlineVariant
    val strokeWidth = with(LocalDensity.current) { 1.dp.toPx() }
    Box(
        modifier = modifier
            .size(9.dp)
            .rotate(45f)
            .drawBehind {
                drawRect(color = fillColor)
                drawLine(
                    color = borderColor,
                    start = Offset(0f, size.height),
                    end = Offset(0f, 0f),
                    strokeWidth = strokeWidth
                )
                drawLine(
                    color = borderColor,
                    start = Offset(0f, 0f),
                    end = Offset(size.width, 0f),
                    strokeWidth = strokeWidth
                )
            }
    )
}

/**
 * 步进按钮：视觉 32dp，热区补到 48dp；到达边界时置灰且不可点击。
 *
 * 加减号用矢量线段绘制而不是文字，避免系统字号放大后字形撑破 32dp 圆底。
 */
@Composable
private fun OffsetStepButton(
    isPlus: Boolean,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val contentColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
    }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = description,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(
                    if (enabled) {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.4f)
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            OffsetStepGlyph(isPlus = isPlus, color = contentColor)
        }
    }
}

/** 步进符号：横线与读数里的减号（−）保持同一字形观感。 */
@Composable
private fun OffsetStepGlyph(
    isPlus: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.size(14.dp)) {
        val strokeWidth = 1.8.dp.toPx()
        val arm = 5.5.dp.toPx()
        drawLine(
            color = color,
            start = Offset(center.x - arm, center.y),
            end = Offset(center.x + arm, center.y),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
        if (isPlus) {
            drawLine(
                color = color,
                start = Offset(center.x, center.y - arm),
                end = Offset(center.x, center.y + arm),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }
    }
}
