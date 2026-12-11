package com.xmusic.feature.discover

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.component.XMusicCoverImage
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.component.XMusicErrorBanner
import com.xmusic.core.designsystem.component.XMusicGridItemSkeleton
import com.xmusic.core.designsystem.component.XMusicPlatformSelector
import com.xmusic.core.designsystem.component.XMusicRequestErrorState
import com.xmusic.core.designsystem.component.XMusicSegmentedTabBar
import com.xmusic.core.designsystem.component.XMusicTabItem
import com.xmusic.core.designsystem.component.rememberSkeletonAlpha
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.SongListSort
import com.xmusic.core.model.SongListSortOption
import com.xmusic.core.model.SongListTag
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/**
 * 歌单广场页面：支持 2 / 3 / 4 列自适应网格、左上角无背景耳麦播放量角标与吸顶筛选。
 */
@Composable
fun SongListScreen(
    state: SongListUiState,
    columns: Int = 2,
    bottomContentPadding: Dp = 84.dp,
    gridState: LazyGridState = rememberLazyGridState(),
    coverModifierProvider: @Composable (SongListItem) -> Modifier = { Modifier },
    onSelectPlatform: (MusicPlatform) -> Unit,
    onSelectSort: (SongListSort) -> Unit,
    onSelectSortId: (String) -> Unit = { id ->
        onSelectSort(if (id == "new") SongListSort.NEW else SongListSort.HOT)
    },
    onSelectTag: (SongListTag?) -> Unit = {},
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenDetail: (SongListItem) -> Unit,
    showSourceGuide: Boolean = false,
    onOpenSourceManager: () -> Unit = {},
    onDismissSourceGuide: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showTagSheet by remember { mutableStateOf(false) }
    val safeColumns = columns.coerceIn(2, 4)
    val gridGap = when (safeColumns) {
        4 -> 8.dp
        3 -> 10.dp
        else -> 14.dp
    }
    val coverCorner = when (safeColumns) {
        4 -> 12.dp
        3 -> 14.dp
        else -> 18.dp
    }

    val showStickyFilter by remember {
        derivedStateOf {
            gridState.firstVisibleItemIndex > 1 ||
                (gridState.firstVisibleItemIndex == 1 && gridState.firstVisibleItemScrollOffset > 0)
        }
    }
    val currentState by rememberUpdatedState(state)
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)

    LaunchedEffect(gridState) {
        snapshotFlow {
            val layoutInfo = gridState.layoutInfo
            val totalCount = layoutInfo.totalItemsCount
            val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val s = currentState
            s.hasMore &&
                !s.isLoading &&
                !s.isLoadingMore &&
                s.loadMoreError == null &&
                s.items.isNotEmpty() &&
                totalCount > 0 &&
                lastVisibleIndex >= totalCount - safeColumns
        }
            .distinctUntilChanged()
            .filter { it }
            .collect {
                currentOnLoadMore()
            }
    }

    val skeletonAlpha = rememberSkeletonAlpha()

    Box(modifier = modifier.fillMaxSize()) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(safeColumns),
            contentPadding = PaddingValues(
                start = XMusicSpacing.lg,
                end = XMusicSpacing.lg,
                bottom = bottomContentPadding
            ),
            horizontalArrangement = Arrangement.spacedBy(gridGap),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(span = { GridItemSpan(safeColumns) }, key = "header_title") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "歌单",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    XMusicPlatformSelector(
                        selectedPlatform = state.selectedPlatform,
                        platforms = state.availablePlatforms,
                        onSelectPlatform = onSelectPlatform
                    )
                }
            }

            if (showSourceGuide) {
                item(span = { GridItemSpan(safeColumns) }, key = "source_guide") {
                    SourceGuideCard(
                        onOpenSourceManager = onOpenSourceManager,
                        onDismiss = onDismissSourceGuide
                    )
                }
            }

            item(span = { GridItemSpan(safeColumns) }, key = "header_filter") {
                SongListFilterToolbar(
                    sorts = state.availableSorts,
                    selectedSortId = state.selectedSortId,
                    selectedTag = state.selectedTag,
                    isLoading = state.isLoading,
                    hasTags = state.tags.hotTags.isNotEmpty() || state.tags.groups.isNotEmpty(),
                    onSelectSortId = onSelectSortId,
                    onOpenTagSheet = { showTagSheet = true }
                )
            }

            if (state.errorMessage != null && state.items.isNotEmpty()) {
                item(span = { GridItemSpan(safeColumns) }, key = "refresh_error") {
                    XMusicErrorBanner(
                        message = "歌单刷新失败，当前显示已缓存的歌单。",
                        onAction = onRefresh
                    )
                }
            }

            if (state.errorMessage != null && state.items.isEmpty()) {
                item(span = { GridItemSpan(safeColumns) }, key = "error") {
                    XMusicRequestErrorState(title = "歌单广场加载失败", onRetry = onRefresh)
                }
            } else if ((state.isLoading || !state.hasLoadedOnce) && state.items.isEmpty()) {
                val skeletonCount = safeColumns * 3
                items(skeletonCount) {
                    XMusicGridItemSkeleton(
                        cornerRadius = coverCorner,
                        alpha = skeletonAlpha
                    )
                }
            } else if (state.items.isEmpty()) {
                item(span = { GridItemSpan(safeColumns) }, key = "empty") {
                    XMusicEmptyState(
                        icon = XMusicIcons.GridView,
                        title = "当前筛选暂无歌单",
                        description = "试试其他筛选条件或切换平台。"
                    )
                }
            } else {
                items(state.items, key = { "${it.platform.id}_${it.id}" }) { item ->
                    SongListGridCard(
                        item = item,
                        columns = safeColumns,
                        coverCorner = coverCorner,
                        coverModifier = coverModifierProvider(item),
                        onClick = { onOpenDetail(item) }
                    )
                }
            }

            if (state.loadMoreError != null) {
                item(span = { GridItemSpan(safeColumns) }, key = "load_more_error") {
                    XMusicErrorBanner(message = "更多歌单加载失败。", onAction = onLoadMore)
                }
            } else if (state.isLoadingMore) {
                item(span = { GridItemSpan(safeColumns) }, key = "loading_more") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp))
                    }
                }
            }
        }

        if (showStickyFilter) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(horizontal = XMusicSpacing.lg)
                ) {
                    SongListFilterToolbar(
                        sorts = state.availableSorts,
                        selectedSortId = state.selectedSortId,
                        selectedTag = state.selectedTag,
                        isLoading = state.isLoading,
                        hasTags = state.tags.hotTags.isNotEmpty() || state.tags.groups.isNotEmpty(),
                        onSelectSortId = onSelectSortId,
                        onOpenTagSheet = { showTagSheet = true }
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.06f),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }
        }
    }

    if (showTagSheet) {
        SongListTagSheet(
            platform = state.selectedPlatform,
            tags = state.tags,
            selectedTag = state.selectedTag,
            onSelectTag = onSelectTag,
            onDismiss = { showTagSheet = false }
        )
    }
}

@Composable
private fun SourceGuideCard(
    onOpenSourceManager: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surface,
        shape = RoundedCornerShape(XMusicRadius.lg),
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 14.dp, end = 6.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = colors.primaryContainer,
                contentColor = colors.primary,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = XMusicIcons.SourceImport,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "先导入音源，才能开始播放",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = "XMusic 是空壳播放器，不内置任何音源。请自行导入兼容 LX 的自定义源脚本（.js），导入后即可解析歌曲并播放。",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(11.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onOpenSourceManager,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(36.dp)
                    ) {
                        Text(
                            text = "去导入音源",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = XMusicIcons.KeyboardArrowRight,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = "入口：我的 → 设置 → 自定义音源",
                        fontSize = 11.sp,
                        color = colors.onSurfaceVariant
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = XMusicIcons.Close,
                    contentDescription = "暂时隐藏音源导入引导",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun SongListFilterToolbar(
    sorts: List<SongListSortOption>,
    selectedSortId: String,
    selectedTag: SongListTag?,
    isLoading: Boolean = false,
    hasTags: Boolean,
    onSelectSortId: (String) -> Unit,
    onOpenTagSheet: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (sorts.size > 1) {
            XMusicSegmentedTabBar(
                items = sorts.map { XMusicTabItem(id = it.id, label = it.name) },
                selectedId = selectedSortId,
                isLoading = isLoading,
                onSelect = onSelectSortId,
                modifier = Modifier.weight(1f)
            )
        } else {
            Text(
                text = sorts.firstOrNull()?.let { "${it.name}歌单" } ?: "推荐歌单",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }

        if (hasTags) {
            Spacer(modifier = Modifier.width(8.dp))
            val tagActive = selectedTag != null
            Row(
                modifier = Modifier
                    .height(32.dp)
                    .clip(CircleShape)
                    .background(
                        if (tagActive) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    )
                    .clickable(onClick = onOpenTagSheet)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = XMusicIcons.FilterList,
                    contentDescription = null,
                    tint = if (tagActive) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = selectedTag?.name ?: "筛选",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    color = if (tagActive) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Icon(
                    imageVector = XMusicIcons.KeyboardArrowDown,
                    contentDescription = null,
                    tint = if (tagActive) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun SongListGridCard(
    item: SongListItem,
    columns: Int,
    coverCorner: Dp,
    coverModifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val countText = formatPlayCount(item.playCount)
    val badgeTop = when (columns) {
        4 -> 5.dp
        3 -> 6.dp
        else -> 8.dp
    }
    val badgeStart = when (columns) {
        4 -> 6.dp
        3 -> 7.dp
        else -> 9.dp
    }
    val iconSize = when (columns) {
        4 -> 10.dp
        3 -> 11.dp
        else -> 12.dp
    }
    val badgeFontSize = when (columns) {
        4 -> 9.sp
        3 -> 10.sp
        else -> 11.sp
    }

    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .shadow(
                    elevation = 10.dp,
                    shape = RoundedCornerShape(coverCorner),
                    ambientColor = Color.Black.copy(alpha = 0.22f),
                    spotColor = Color.Black.copy(alpha = 0.26f)
                )
                .clip(RoundedCornerShape(coverCorner))
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    onClick = onClick
                )
        ) {
            XMusicCoverImage(
                coverUrl = item.coverUrl,
                contentDescription = item.name,
                shape = RoundedCornerShape(coverCorner),
                placeholderIconSize = if (columns >= 3) 26.dp else 34.dp,
                borderWidth = 0.dp,
                modifier = coverModifier.fillMaxSize()
            )
            if (countText.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = badgeTop, start = badgeStart),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = XMusicIcons.Headphones,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(iconSize)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = countText,
                        fontSize = badgeFontSize,
                        lineHeight = badgeFontSize,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false,
                        style = MaterialTheme.typography.labelSmall.copy(
                            shadow = Shadow(
                                color = Color.Black.copy(alpha = 0.5f),
                                offset = Offset(0f, 1.5f),
                                blurRadius = 4f
                            )
                        )
                    )
                }
            }
        }

        val titleStyle = when (columns) {
            4 -> MaterialTheme.typography.bodySmall.copy(
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            3 -> MaterialTheme.typography.bodySmall.copy(
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
            else -> MaterialTheme.typography.titleSmall
        }
        Spacer(modifier = Modifier.height(if (columns == 4) 5.dp else 7.dp))
        Text(
            text = item.name,
            style = titleStyle,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (columns == 2 && !item.author.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.author.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
