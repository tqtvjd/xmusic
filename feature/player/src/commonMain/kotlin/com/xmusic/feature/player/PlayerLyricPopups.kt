package com.xmusic.feature.player

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.festivalSelection
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.floatingSurface
import com.xmusic.core.designsystem.theme.xmusicChoice
import com.xmusic.core.model.LyricFontSize
import com.xmusic.core.model.LyricTextAlign
import com.xmusic.core.player.LYRIC_OFFSET_LIMIT_MS
import com.xmusic.core.player.LYRIC_OFFSET_STEP_MS
import com.xmusic.core.player.formatLyricOffset

/**
 * 歌词显示浮层：整合对齐方式（左/中/右）、歌词字号（小/标准/大）与显示译文开关。
 */
@Composable
internal fun LyricDisplayPopup(
    currentAlign: LyricTextAlign,
    currentFontSize: LyricFontSize,
    showTranslation: Boolean,
    showRomaji: Boolean = false,
    desktopLyricEnabled: Boolean = false,
    desktopLyricLocked: Boolean = false,
    anchorBounds: Rect,
    windowWidthPx: Int,
    visibleState: MutableTransitionState<Boolean>,
    onSelectAlign: (LyricTextAlign) -> Unit,
    onSelectFontSize: (LyricFontSize) -> Unit,
    onToggleTranslation: (Boolean) -> Unit,
    onToggleRomaji: (Boolean) -> Unit = {},
    onToggleDesktopLyric: (Boolean) -> Unit = {},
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
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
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
                            .festivalSelection(selected, RoundedCornerShape(10.dp))
                            .clickable(role = Role.RadioButton) { onSelectFontSize(size) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = size.displayName,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) {
                                LocalFestivalSkin.current?.color("categorySelector.selectedText")
                                    ?: MaterialTheme.colorScheme.onPrimaryContainer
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
                        text = "显示音译 / 罗马音",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "歌曲包含音译轨道时同步显示",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = showRomaji,
                    onCheckedChange = onToggleRomaji
                )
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
                        text = "桌面歌词",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when {
                            desktopLyricEnabled && desktopLyricLocked -> "已锁定 · 通知栏或设置页可解锁"
                            desktopLyricEnabled -> "已开启 · 退至后台自动显示"
                            else -> "退至后台时悬浮显示歌词"
                        },
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Switch(
                    checked = desktopLyricEnabled,
                    onCheckedChange = onToggleDesktopLyric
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
internal fun LyricOffsetPopup(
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
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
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
