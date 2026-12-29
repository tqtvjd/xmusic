package com.xmusic.feature.mine

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.XMusicInlineSearchBar
import com.xmusic.core.designsystem.component.XMusicPlayAllButton
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.FavoriteSortBy
import com.xmusic.core.model.FavoriteSortOrder

/**
 * 收藏页吸顶工具栏：左侧复用公共 [XMusicInlineSearchBar] 圆角胶囊搜索栏，
 * 歌曲 Tab 下右侧附带多维排序胶囊按钮（歌单 Tab 可隐藏排序按钮）。
 * 吸顶分隔线在 Draw 阶段延迟读取，确保滚动期间零不必要重组。
 */
@Composable
internal fun FavoriteStickyToolbar(
    query: String,
    placeholder: String,
    sortBy: FavoriteSortBy,
    sortOrder: FavoriteSortOrder,
    isStuck: Boolean,
    showSortButton: Boolean = true,
    isSongTab: Boolean = false,
    playLabel: String = "播放全部",
    playEnabled: Boolean = false,
    onPlayAll: () -> Unit = {},
    searchExpanded: Boolean = true,
    onToggleSearch: () -> Unit = {},
    onQueryChange: (String) -> Unit,
    onClearQuery: () -> Unit,
    onOpenSortSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val isAutoSort = sortBy != FavoriteSortBy.MANUAL
    val dividerColorState = animateColorAsState(
        targetValue = if (isStuck) colors.outlineVariant else Color.Transparent,
        animationSpec = tween(durationMillis = 180),
        label = "favStickyDivider"
    )
    val sortContentColor = if (isAutoSort) colors.primary else colors.onSurfaceVariant
    val dirIndicator = when {
        !isAutoSort -> "▾"
        sortOrder == FavoriteSortOrder.ASC -> "↑"
        else -> "↓"
    }
    val sortAccessibilityLabel = "排序方式：${sortBy.fullLabel(sortOrder)}"
    val hasQuery = query.trim().isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.background)
            .drawBehind {
                val dividerColor = dividerColorState.value
                if (dividerColor.alpha > 0f) {
                    val strokePx = 1.dp.toPx()
                    drawLine(
                        color = dividerColor,
                        start = Offset(0f, size.height - strokePx / 2f),
                        end = Offset(size.width, size.height - strokePx / 2f),
                        strokeWidth = strokePx
                    )
                }
            }
            .padding(
                start = XMusicSpacing.lg,
                end = XMusicSpacing.lg,
                top = 2.dp,
                bottom = 6.dp
            )
    ) {
        if (isSongTab) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                XMusicPlayAllButton(
                    label = playLabel,
                    enabled = playEnabled,
                    onClick = onPlayAll
                )
                Spacer(modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (searchExpanded) colors.primaryContainer else Color.Transparent)
                        .clickable(role = Role.Button, onClick = onToggleSearch)
                        .semantics {
                            contentDescription = if (searchExpanded) "收起搜索框" else "搜索收藏歌曲"
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = XMusicIcons.Search,
                        contentDescription = null,
                        tint = if (searchExpanded) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    if (!searchExpanded && hasQuery) {
                        Canvas(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 7.dp, end = 7.dp)
                                .size(8.dp)
                        ) {
                            drawCircle(colors.background)
                            drawCircle(colors.primary, radius = size.minDimension / 2f - 1.5.dp.toPx())
                        }
                    }
                }
                if (showSortButton) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onOpenSortSheet)
                            .semantics { contentDescription = sortAccessibilityLabel }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = XMusicIcons.SortLines,
                                contentDescription = null,
                                tint = sortContentColor,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = sortBy.shortLabel,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = sortContentColor,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = dirIndicator,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = sortContentColor.copy(alpha = 0.9f),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
            AnimatedVisibility(visible = searchExpanded) {
                XMusicInlineSearchBar(
                    query = query,
                    placeholder = placeholder,
                    onQueryChange = onQueryChange,
                    onClear = onClearQuery,
                    accessibilityLabel = placeholder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                )
            }
        } else {
            XMusicInlineSearchBar(
                query = query,
                placeholder = placeholder,
                onQueryChange = onQueryChange,
                onClear = onClearQuery,
                accessibilityLabel = placeholder,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * 收藏工具栏下方元信息提示条：仅在存在搜索筛选词时展示匹配统计与收起态「清除筛选」按钮。
 */
@Composable
internal fun FavoriteToolbarMetaRow(
    query: String,
    filteredCount: Int,
    totalCount: Int,
    isSongTab: Boolean = true,
    showClearFilter: Boolean = false,
    unitLabel: String = "首",
    onClearFilter: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return

    val leftText = if (isSongTab) {
        "“$trimmed” · 匹配 $filteredCount / $totalCount $unitLabel"
    } else {
        "匹配 $filteredCount / $totalCount $unitLabel"
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = XMusicSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = leftText,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 4.dp)
        )
        if (showClearFilter) {
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(
                onClick = onClearFilter,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 36.dp)
            ) {
                Text(
                    text = "清除筛选",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * 收藏排序维度底部抽屉：支持手动排序、按歌曲名称、按歌手名称、按专辑名称及升/降序切换。
 * 二次点击翻转升降序时通过抽屉内 [inlineFeedback] 即时反馈，避免底层 Snackbar 被弹窗遮挡。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FavoriteSortSheet(
    currentSortBy: FavoriteSortBy,
    currentSortOrder: FavoriteSortOrder,
    inlineFeedback: String? = null,
    onSelect: (FavoriteSortBy) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = XMusicSpacing.lg)
                .padding(bottom = 18.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "排序方式",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onSurface
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = inlineFeedback ?: "再次点击当前排序维度可切换升 / 降序",
                        fontSize = 12.sp,
                        color = if (inlineFeedback != null) colors.primary else colors.onSurfaceVariant,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = XMusicIcons.Close,
                        contentDescription = "关闭排序选择",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FavoriteSortBy.entries.forEach { option ->
                    val isSelected = currentSortBy == option
                    val isAuto = option != FavoriteSortBy.MANUAL
                    val dirBadge = if (currentSortOrder == FavoriteSortOrder.ASC) "升序 ↑" else "降序 ↓"
                    val subText = if (isSelected && isAuto) {
                        if (currentSortOrder == FavoriteSortOrder.ASC) {
                            "当前升序（A → Z），再次点击切换降序"
                        } else {
                            "当前降序（Z → A），再次点击切换升序"
                        }
                    } else {
                        option.description
                    }
                    FavoriteSortOptionRow(
                        icon = sortOptionIcon(option),
                        title = option.displayName,
                        subtitle = subText,
                        selected = isSelected,
                        directionBadge = if (isSelected && isAuto) dirBadge else null,
                        onClick = { onSelect(option) }
                    )
                }
            }
        }
    }
}

private fun sortOptionIcon(option: FavoriteSortBy): ImageVector = when (option) {
    FavoriteSortBy.MANUAL -> XMusicIcons.ReorderTracks
    FavoriteSortBy.TITLE -> XMusicIcons.MusicNote
    FavoriteSortBy.ARTIST -> XMusicIcons.PersonOutline
    FavoriteSortBy.ALBUM -> XMusicIcons.AlbumDisc
}

@Composable
private fun FavoriteSortOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    directionBadge: String?,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val containerColor = if (selected) colors.primaryContainer else colors.surfaceContainer
    val borderColor = if (selected) colors.primary.copy(alpha = 0.30f) else Color.Transparent
    val iconBoxColor = if (selected) {
        colors.primary.copy(alpha = 0.16f)
    } else {
        colors.surface
    }
    val iconTint = if (selected) colors.primary else colors.onSurfaceVariant
    val titleColor = if (selected) colors.onPrimaryContainer else colors.onSurface
    val subColor = if (selected) {
        colors.onPrimaryContainer.copy(alpha = 0.85f)
    } else {
        colors.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(containerColor)
            .border(1.5.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(iconBoxColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = subColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (directionBadge != null) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 24.dp)
                        .clip(CircleShape)
                        .background(colors.primary)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = directionBadge,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            if (selected) {
                Icon(
                    imageVector = XMusicIcons.Check,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
