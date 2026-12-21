package com.xmusic.feature.player

import com.xmusic.core.designsystem.component.popupDismissArea
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.xmusic.core.designsystem.component.XMusicPopupCaret
import com.xmusic.core.designsystem.component.XMusicRequestErrorState
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicFloatingLevel
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.designsystem.theme.XMusicShadows
import com.xmusic.core.designsystem.theme.floatingSurface
import com.xmusic.core.designsystem.theme.xmusicChoice
import com.xmusic.core.designsystem.theme.xmusicFloatingShadow
import com.xmusic.core.model.LyricFontSize
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.LyricTextAlign
import com.xmusic.core.model.Track
import kotlin.math.roundToInt

/** 浮层淡入淡出时长：与原型 `.14s ease` 一致。 */
private const val POPUP_FADE_ANIM_MS = 140

/** 浮层退场缩放时长：与原型 `.24s` 一致。 */
private const val POPUP_EXIT_ANIM_MS = 240

/** 浮层起始/结束缩放比例：与原型 `scale(0.72)` 一致。 */
private const val POPUP_SCALE = 0.72f

/** 浮层卡片顶部与入口热区底部之间的间距（入口热区 48dp、视觉 40dp，对应原型 `entry.bottom + 9px`）。 */
private val POPUP_GAP_FROM_HOT_ZONE = 5.dp

/** 卡片上沿之上留给箭头的空间：5dp 边长 + 旋转 45° 后多出的角，避免被弹窗窗口裁掉。 */
private val POPUP_ARROW_ROOM = 8.dp

/** 箭头方块边长：原型 10px。 */
private val POPUP_ARROW_SIZE = 10.dp

/** 卡片右沿相对入口中心的右移量：原型 `center - width + 24`。 */
private val POPUP_ANCHOR_BIAS = 24.dp

/** 浮层与屏幕边缘的最小留白：原型 14px。 */
private val POPUP_MIN_MARGIN = 14.dp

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
    lyricTextAlign: LyricTextAlign,
    lyricFontSize: LyricFontSize = LyricFontSize.NORMAL,
    showLyricTranslation: Boolean = true,
    isLyricLoading: Boolean,
    lyricError: String?,
    onSeekToLyricLine: (Int) -> Unit,
    onNudgeLyricOffset: (Long) -> Unit,
    onResetLyricOffset: () -> Unit,
    onSelectLyricTextAlign: (LyricTextAlign) -> Unit,
    onSelectLyricFontSize: (LyricFontSize) -> Unit = {},
    onToggleLyricTranslation: (Boolean) -> Unit = {},
    onRetryLyric: () -> Unit = {},
    onSwitchToVinyl: () -> Unit,
    modifier: Modifier = Modifier
) {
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
                        anchorBounds = alignEntryBounds,
                        windowWidthPx = windowWidthPx,
                        visibleState = alignPopupTransition,
                        onSelectAlign = onSelectLyricTextAlign,
                        onSelectFontSize = onSelectLyricFontSize,
                        onToggleTranslation = onToggleLyricTranslation,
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

/**
 * 歌词显示浮层：整合对齐方式（左/中/右）、歌词字号（小/标准/大）与显示译文开关。
 */
@Composable
private fun LyricDisplayPopup(
    currentAlign: LyricTextAlign,
    currentFontSize: LyricFontSize,
    showTranslation: Boolean,
    anchorBounds: Rect,
    windowWidthPx: Int,
    visibleState: MutableTransitionState<Boolean>,
    onSelectAlign: (LyricTextAlign) -> Unit,
    onSelectFontSize: (LyricFontSize) -> Unit,
    onToggleTranslation: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    // 字号放大时卡片按比例加宽（上限约 269dp），保证三列选项与译文开关不被挤压
    val cardWidth = 240.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.16f)
    AnchoredPopover(
        anchorBounds = anchorBounds,
        windowWidthPx = windowWidthPx,
        visibleState = visibleState,
        cardWidth = cardWidth,
        onDismiss = onDismiss
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "歌词显示",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.padding(top = 2.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                LyricTextAlign.entries.forEach { align ->
                    val selected = align == currentAlign
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .xmusicChoice(selected, RoundedCornerShape(12.dp), MaterialTheme.colorScheme)
                            .clickable(role = Role.RadioButton) { onSelectAlign(align) }
                            .padding(vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = when (align) {
                                LyricTextAlign.LEFT -> XMusicIcons.LyricAlignLeft
                                LyricTextAlign.CENTER -> XMusicIcons.LyricAlignCenter
                                LyricTextAlign.RIGHT -> XMusicIcons.LyricAlignRight
                            },
                            contentDescription = null,
                            tint = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = align.displayName,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1
                        )
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )
            Text(
                text = "歌词字号",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LyricFontSize.entries.forEach { size ->
                    val selected = size == currentFontSize
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .xmusicChoice(selected, RoundedCornerShape(10.dp), MaterialTheme.colorScheme)
                            .clickable(role = Role.RadioButton) { onSelectFontSize(size) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = size.displayName,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1
                        )
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 10.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "显示译文",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "包含翻译歌词时同步显示",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = showTranslation,
                    onCheckedChange = onToggleTranslation
                )
            }
        }
    }
}

/**
 * 歌词偏移浮层：锚定在入口图标正下方，顶部箭头指回入口，点击外部或返回键关闭。
 *
 * 卡片宽度随系统字号有限放大（232dp 起，最多约 269dp），保证读数与副标题不被挤压。
 */
@Composable
private fun LyricOffsetPopup(
    offsetMs: Long,
    anchorBounds: Rect,
    windowWidthPx: Int,
    visibleState: MutableTransitionState<Boolean>,
    onNudge: (Long) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    // 字号放大时卡片按比例加宽（上限约 269dp），给读数与副标题留足空间
    val cardWidth = 232.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.16f)
    AnchoredPopover(
        anchorBounds = anchorBounds,
        windowWidthPx = windowWidthPx,
        visibleState = visibleState,
        cardWidth = cardWidth,
        onDismiss = onDismiss
    ) {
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
                .size(44.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = XMusicIcons.Close,
                contentDescription = "关闭歌词偏移",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * 播放页贴边浮层通用外壳：锚定在入口正下方、顶部带指回入口的旋转小方块，点击外部或返回键关闭。
 *
 * 水平位置取「卡片右沿 = 入口中心 + [POPUP_ANCHOR_BIAS]」再夹到屏幕安全区内，等价于原型
 * `left = clamp(center - width + 24, 14, W - width - 14)`；缩放原点落在箭头所在的 x 上。
 * [windowWidthPx] 由调用方以容器左右留白对称反推，仅用于贴边保护。
 */
@Composable
internal fun AnchoredPopover(
    anchorBounds: Rect,
    windowWidthPx: Int,
    visibleState: MutableTransitionState<Boolean>,
    cardWidth: Dp,
    onDismiss: () -> Unit,
    anchorBias: Dp = POPUP_ANCHOR_BIAS,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    val cardWidthPx = with(density) { cardWidth.roundToPx() }
    val marginPx = with(density) { POPUP_MIN_MARGIN.roundToPx() }
    val anchorBiasPx = with(density) { anchorBias.roundToPx() }
    val arrowRoomPx = with(density) { POPUP_ARROW_ROOM.roundToPx() }
    val arrowHalfPx = with(density) { (POPUP_ARROW_SIZE / 2).roundToPx() }
    val gapPx = with(density) { POPUP_GAP_FROM_HOT_ZONE.roundToPx() }
    // Popup 窗口按内容裁切，内容里要留出阴影空间；锚点偏移回补同样的距离，卡片位置保持不变
    val shadowRoomPx = with(density) { XMusicShadows.room.roundToPx() }

    val maxLeftPx = (windowWidthPx - marginPx - cardWidthPx).coerceAtLeast(marginPx)
    val cardLeftPx = (anchorBounds.center.x + anchorBiasPx - cardWidthPx)
        .roundToInt()
        .coerceIn(marginPx, maxLeftPx)
    // 箭头中心始终对准入口中心；卡片被推回安全区时箭头跟着平移
    val arrowCenterPx = (anchorBounds.center.x - cardLeftPx).roundToInt()
    val transformOriginX = if (cardWidthPx <= 0) {
        1f
    } else {
        (arrowCenterPx.toFloat() / cardWidthPx).coerceIn(0f, 1f)
    }

    Popup(
        // 注意：此处 alignment/offset 以「入口组件左上角」为原点（非窗口原点），故要减去锚点坐标
        alignment = Alignment.TopStart,
        offset = IntOffset(
            x = cardLeftPx - anchorBounds.left.roundToInt() - shadowRoomPx,
            y = (anchorBounds.height + gapPx - arrowRoomPx - shadowRoomPx).roundToInt()
        ),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Box(modifier = Modifier.popupDismissArea(onDismiss = onDismiss)) {
            AnimatedVisibility(
                visibleState = visibleState,
                enter = fadeIn(tween(POPUP_FADE_ANIM_MS)) +
                    scaleIn(
                        initialScale = POPUP_SCALE,
                        transformOrigin = TransformOrigin(transformOriginX, 0f),
                        animationSpec = spring(dampingRatio = 0.68f, stiffness = 520f)
                    ),
                exit = fadeOut(tween(POPUP_FADE_ANIM_MS)) +
                    scaleOut(
                        targetScale = POPUP_SCALE,
                        transformOrigin = TransformOrigin(transformOriginX, 0f),
                        animationSpec = tween(POPUP_EXIT_ANIM_MS, easing = FastOutLinearInEasing)
                    )
            ) {
                Box(modifier = Modifier.padding(top = POPUP_ARROW_ROOM)) {
                    val cardShape = RoundedCornerShape(18.dp)
                    Surface(
                        shape = cardShape,
                        color = MaterialTheme.colorScheme.floatingSurface,
                        modifier = Modifier
                            .width(cardWidth)
                            .xmusicFloatingShadow(cardShape, XMusicFloatingLevel.Popup)
                    ) {
                        Box(content = content)
                    }
                    // 指回入口的箭头：10dp 实心小方块旋转 45°，与平台浮层保持同一形态
                    XMusicPopupCaret(
                        side = POPUP_ARROW_SIZE,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset {
                                // 从卡片右沿往左推，使方块中心落在入口中心（arrowCenterPx）上
                                IntOffset(
                                    x = arrowCenterPx + arrowHalfPx - cardWidthPx,
                                    y = -arrowHalfPx
                                )
                            }
                    )
                }
            }
        }
    }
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
                    with(MaterialTheme.colorScheme) {
                        val fill = if (floatingSurface == surfaceContainerHigh) {
                            onSurface.copy(alpha = 0.12f)
                        } else {
                            surfaceContainerHigh
                        }
                        fill.copy(alpha = if (enabled) fill.alpha else fill.alpha * 0.4f)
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
