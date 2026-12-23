package com.xmusic.feature.player

import androidx.compose.animation.core.MutableTransitionState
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.xmusic.core.player.formatLyricOffset
import com.xmusic.core.player.lyricOffsetKey
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.XMusicRequestErrorState
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.model.LyricFontSize
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.LyricTextAlign
import com.xmusic.core.model.Track
import kotlin.math.roundToInt

/**
 * 歌词展示样式配置（对齐方式、字号档位、是否显示译文）。
 */
@Immutable
data class LyricDisplayStyle(
    val textAlign: LyricTextAlign = LyricTextAlign.LEFT,
    val fontSize: LyricFontSize = LyricFontSize.NORMAL,
    val showTranslation: Boolean = true,
    val desktopLyricEnabled: Boolean = false,
    val desktopLyricLocked: Boolean = false
)

/**
 * 歌词视图交互回调集合。
 */
@Immutable
data class LyricInteractionCallbacks(
    val onSeekToLyricLine: (Int) -> Unit,
    val onNudgeLyricOffset: (Long) -> Unit,
    val onResetLyricOffset: () -> Unit,
    val onSelectLyricTextAlign: (LyricTextAlign) -> Unit,
    val onSelectLyricFontSize: (LyricFontSize) -> Unit = {},
    val onToggleLyricTranslation: (Boolean) -> Unit = {},
    val onToggleDesktopLyric: (Boolean) -> Unit = {},
    val onRetryLyric: () -> Unit = {},
    val onSwitchToVinyl: () -> Unit
)

/**
 * 全屏播放页沉浸式歌词视图：顶部迷你头（含歌词偏移入口与切回唱片按钮）+ 滚动高亮歌词列表。
 */
@Composable
fun PlayerLyricsSection(
    track: Track,
    transition: PlayerTransition,
    selected: Boolean,
    lyricLines: List<LyricLine>,
    activeLyricIndex: Int,
    lyricOffsetMs: Long,
    displayStyle: LyricDisplayStyle,
    isLyricLoading: Boolean,
    lyricError: String?,
    callbacks: LyricInteractionCallbacks,
    modifier: Modifier = Modifier
) {
    val lyricTextAlign = displayStyle.textAlign
    val lyricFontSize = displayStyle.fontSize
    val showLyricTranslation = displayStyle.showTranslation
    val onSeekToLyricLine = callbacks.onSeekToLyricLine
    val onNudgeLyricOffset = callbacks.onNudgeLyricOffset
    val onResetLyricOffset = callbacks.onResetLyricOffset
    val onSelectLyricTextAlign = callbacks.onSelectLyricTextAlign
    val onSelectLyricFontSize = callbacks.onSelectLyricFontSize
    val onToggleLyricTranslation = callbacks.onToggleLyricTranslation
    val onRetryLyric = callbacks.onRetryLyric
    val onSwitchToVinyl = callbacks.onSwitchToVinyl
    val listState = rememberLazyListState()
    // 浮层绑定到打开时的曲目键：切歌当帧即失效，不会出现「浮层还开着、读数却已换成新曲目」的中间帧
    val trackKey = track.lyricOffsetKey()
    var offsetPopupTrackKey by remember { mutableStateOf<String?>(null) }
    val showOffsetPopup = selected && offsetPopupTrackKey == trackKey
    var showAlignPopup by remember { mutableStateOf(false) }
    LaunchedEffect(selected) {
        if (!selected) {
            offsetPopupTrackKey = null
            showAlignPopup = false
        }
    }
    val offsetPopupTransition = remember { MutableTransitionState(false) }
    val alignPopupTransition = remember { MutableTransitionState(false) }
    var offsetEntryBounds by remember { mutableStateOf(Rect.Zero) }
    var alignEntryBounds by remember { mutableStateOf(Rect.Zero) }
    var sectionBounds by remember { mutableStateOf(Rect.Zero) }
    // 外层左右留白对称，用容器自身的窗口坐标反推窗口宽度，供浮层夹进屏幕安全区
    val windowWidthPx = (sectionBounds.left + sectionBounds.right).roundToInt()

    LaunchedEffect(showOffsetPopup) {
        offsetPopupTransition.targetState = showOffsetPopup
    }
    LaunchedEffect(showAlignPopup) {
        alignPopupTransition.targetState = showAlignPopup
    }

    LaunchedEffect(selected, activeLyricIndex, lyricLines.size) {
        if (selected && activeLyricIndex >= 0 && activeLyricIndex < lyricLines.size) {
            listState.animateScrollToItem(
                index = (activeLyricIndex - 2).coerceAtLeast(0)
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .then(transition.stage(true))
            .onGloballyPositioned { sectionBounds = it.boundsInWindow() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(transition.drag)
                // 上 6 + 下 10 配合 48dp 热区，让 44dp 封面落在原型 8..52 的位置，整行仍为 64dp
                .padding(top = 6.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onSwitchToVinyl)
                .then(transition.anchor(PlayerSlot.LyricDisc, "返回封面")))
            Spacer(Modifier.width(8.dp))
            Spacer(Modifier.weight(1f).height(36.dp)
                .then(transition.anchor(PlayerSlot.LyricText, "${track.name} · ${track.artist}")))
            Box(
                // 记录入口的窗口坐标：浮层贴到屏幕边缘时据此把卡片推回安全区，并让箭头继续指向图标
                modifier = transition.fade(PlayerFade.LyricTools)
                    .onGloballyPositioned { alignEntryBounds = it.boundsInWindow() }
            ) {
                LyricAlignEntryButton(
                    align = lyricTextAlign,
                    expanded = showAlignPopup,
                    onClick = {
                        offsetPopupTrackKey = null
                        showAlignPopup = true
                    }
                )
                // 关闭后继续保留 Popup 组合，直到退场动画播完，避免卡片瞬间消失
                if (showAlignPopup || alignPopupTransition.currentState) {
                    LyricDisplayPopup(
                        currentAlign = lyricTextAlign,
                        currentFontSize = lyricFontSize,
                        showTranslation = showLyricTranslation,
                        desktopLyricEnabled = displayStyle.desktopLyricEnabled,
                        desktopLyricLocked = displayStyle.desktopLyricLocked,
                        anchorBounds = alignEntryBounds,
                        windowWidthPx = windowWidthPx,
                        visibleState = alignPopupTransition,
                        onSelectAlign = onSelectLyricTextAlign,
                        onSelectFontSize = onSelectLyricFontSize,
                        onToggleTranslation = onToggleLyricTranslation,
                        onToggleDesktopLyric = callbacks.onToggleDesktopLyric,
                        onDismiss = { showAlignPopup = false }
                    )
                }
            }
            Box(
                // 记录入口的窗口坐标：浮层贴到屏幕左缘时据此把卡片推回安全区，并让箭头继续指向图标
                modifier = transition.fade(PlayerFade.LyricTools).onGloballyPositioned { offsetEntryBounds = it.boundsInWindow() }
            ) {
                LyricOffsetEntryButton(
                    offsetMs = lyricOffsetMs,
                    expanded = showOffsetPopup,
                    onClick = {
                        showAlignPopup = false
                        offsetPopupTrackKey = trackKey
                    }
                )
                // 关闭后继续保留 Popup 组合，直到退场动画播完，避免卡片瞬间消失
                if (showOffsetPopup || offsetPopupTransition.currentState) {
                    LyricOffsetPopup(
                        offsetMs = lyricOffsetMs,
                        anchorBounds = offsetEntryBounds,
                        windowWidthPx = windowWidthPx,
                        visibleState = offsetPopupTransition,
                        onNudge = onNudgeLyricOffset,
                        onReset = onResetLyricOffset,
                        onDismiss = { offsetPopupTrackKey = null }
                    )
                }
            }
            Box(modifier = transition.fade(PlayerFade.LyricTools)) {
                LyricBackToCoverButton(onClick = onSwitchToVinyl)
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .then(transition.fade(PlayerFade.Lyrics))
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            when {
                isLyricLoading -> CircularProgressIndicator()
                lyricError != null -> XMusicRequestErrorState(
                    title = "歌词加载失败",
                    description = lyricError,
                    onRetry = onRetryLyric
                )
                lyricLines.isEmpty() -> Text(
                    text = "暂无歌词",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                else -> {
                    val baseSize = when (lyricFontSize) {
                        LyricFontSize.SMALL -> 15.sp
                        LyricFontSize.NORMAL -> 17.sp
                        LyricFontSize.LARGE -> 20.sp
                    }
                    val activeSize = when (lyricFontSize) {
                        LyricFontSize.SMALL -> 18.sp
                        LyricFontSize.NORMAL -> 21.sp
                        LyricFontSize.LARGE -> 24.sp
                    }
                    val baseLh = when (lyricFontSize) {
                        LyricFontSize.SMALL -> 22.sp
                        LyricFontSize.NORMAL -> 25.sp
                        LyricFontSize.LARGE -> 29.sp
                    }
                    val activeLh = when (lyricFontSize) {
                        LyricFontSize.SMALL -> 26.sp
                        LyricFontSize.NORMAL -> 29.sp
                        LyricFontSize.LARGE -> 33.sp
                    }
                    val transSize = when (lyricFontSize) {
                        LyricFontSize.SMALL -> 12.sp
                        LyricFontSize.NORMAL -> 13.sp
                        LyricFontSize.LARGE -> 15.sp
                    }
                    val transLh = when (lyricFontSize) {
                        LyricFontSize.SMALL -> 17.sp
                        LyricFontSize.NORMAL -> 19.sp
                        LyricFontSize.LARGE -> 22.sp
                    }
                    val textAlign = when (lyricTextAlign) {
                        LyricTextAlign.LEFT -> TextAlign.Start
                        LyricTextAlign.CENTER -> TextAlign.Center
                        LyricTextAlign.RIGHT -> TextAlign.End
                    }
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(vertical = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(lyricLines) { index, line ->
                            val isActive = index == activeLyricIndex
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(XMusicRadius.sm))
                                    .clickable { onSeekToLyricLine(index) }
                                    .padding(horizontal = 8.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = line.text,
                                    fontSize = if (isActive) activeSize else baseSize,
                                    lineHeight = if (isActive) activeLh else baseLh,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isActive) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    },
                                    textAlign = textAlign,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                val translation = line.translation?.takeIf { showLyricTranslation && it.isNotBlank() }
                                if (translation != null) {
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = translation,
                                        fontSize = transSize,
                                        lineHeight = transLh,
                                        fontWeight = FontWeight.Normal,
                                        color = if (isActive) {
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                        },
                                        textAlign = textAlign,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 歌词对齐入口：图标随当前对齐方式变化；浮层展开时铺令牌容器底色。
 */
@Composable
private fun LyricAlignEntryButton(
    align: LyricTextAlign,
    expanded: Boolean,
    onClick: () -> Unit
) {
    LyricToolsButton(
        icon = when (align) {
            LyricTextAlign.LEFT -> XMusicIcons.LyricAlignLeft
            LyricTextAlign.CENTER -> XMusicIcons.LyricAlignCenter
            LyricTextAlign.RIGHT -> XMusicIcons.LyricAlignRight
        },
        contentDescription = "歌词对齐，当前${align.displayName}",
        tint = if (expanded) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        expanded = expanded,
        iconSize = 20.dp,
        onClick = onClick
    )
}

/**
 * 歌词偏移入口：波形图标；偏移非零时图标使用主题色。
 */
@Composable
private fun LyricOffsetEntryButton(
    offsetMs: Long,
    expanded: Boolean,
    onClick: () -> Unit
) {
    val hasOffset = offsetMs != 0L
    LyricToolsButton(
        icon = XMusicIcons.LyricOffset,
        contentDescription = if (hasOffset) {
            "调整歌词偏移，当前 ${formatLyricOffset(offsetMs)}"
        } else {
            "调整歌词偏移，未调整"
        },
        // 偏移生效时主题色优先，与原型里 id 选择器压过展开态配色一致
        tint = when {
            hasOffset -> MaterialTheme.colorScheme.primary
            expanded -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> MaterialTheme.colorScheme.onSurface
        },
        expanded = expanded,
        iconSize = 21.dp,
        onClick = onClick
    )
}

/**
 * 标题行图标入口：视觉 40dp、热区补到 48dp；浮层展开时铺 primaryContainer 圆底。
 */
@Composable
private fun LyricToolsButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    expanded: Boolean,
    iconSize: Dp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    if (expanded) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * 返回封面：无底色的纯文字按钮，视觉最小宽 44dp、热区 48dp。
 */
@Composable
private fun LyricBackToCoverButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .height(40.dp)
                .widthIn(min = 44.dp)
                .clip(CircleShape)
                .padding(horizontal = 7.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "封面",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}
