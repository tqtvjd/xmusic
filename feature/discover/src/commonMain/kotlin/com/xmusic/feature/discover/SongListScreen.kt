package com.xmusic.feature.discover

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import com.xmusic.core.designsystem.component.XMusicSearchTitle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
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
import com.xmusic.core.designsystem.component.rememberSkeletonAlphaState
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.SongListSort
import com.xmusic.core.model.SongListSortOption
import com.xmusic.core.model.SongListTag
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/**
 * 歌单广场页面：支持 2 / 3 / 4 列自适应网格、左下角圆角半透明耳麦播放量胶囊与吸顶筛选。
 */
@Composable
fun SongListScreen(
    onOpenSearch: ((androidx.compose.ui.geometry.Offset) -> Unit)?,
    state: SongListUiState,
    columns: Int = 3,
    bottomContentPadding: Dp = 84.dp,
    gridState: LazyGridState = rememberLazyGridState(),
    coverModifierProvider: @Composable (SongListItem) -> Modifier = { Modifier },
    titleModifierProvider: @Composable (SongListItem) -> Modifier = { Modifier },
    badgeModifierProvider: @Composable (SongListItem) -> Modifier = { Modifier },
    onSelectPlatform: (MusicPlatform) -> Unit,
    onSelectSort: (SongListSort) -> Unit,
    onSelectSortId: (String) -> Unit = { id ->
        onSelectSort(if (id == "new") SongListSort.NEW else SongListSort.HOT)
    },
    onSelectTag: (SongListTag?) -> Unit = {},
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenDetail: (SongListItem) -> Unit,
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

    // 标题只在下滑浏览时收起，筛选栏始终吸顶，网格不随动画重排。
    val threshold = with(androidx.compose.ui.platform.LocalDensity.current) { 54.dp.roundToPx() }
    val folded by remember(gridState, threshold) {
        derivedStateOf {
            !gridState.lastScrolledBackward &&
                (gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset >= threshold)
        }
    }
    val headerOffset by animateDpAsState(if (folded) (-54).dp else 0.dp, tween(200), label = "发现标题收放")
    val currentState by rememberUpdatedState(state)
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)

    LaunchedEffect(gridState, safeColumns) {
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

    val showSkeleton = (state.isLoading || !state.hasLoadedOnce) && state.items.isEmpty() && state.errorMessage == null
    val skeletonAlphaState = if (showSkeleton) rememberSkeletonAlphaState() else null

    Box(modifier = modifier.fillMaxSize().clipToBounds()) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(safeColumns),
            contentPadding = PaddingValues(
                start = XMusicSpacing.lg,
                top = 112.dp,
                end = XMusicSpacing.lg,
                bottom = bottomContentPadding
            ),
            horizontalArrangement = Arrangement.spacedBy(gridGap),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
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
            } else if (showSkeleton && skeletonAlphaState != null) {
                val skeletonCount = safeColumns * 3
                items(
                    count = skeletonCount,
                    key = { "skeleton_$it" },
                    contentType = { "skeleton" }
                ) {
                    XMusicGridItemSkeleton(
                        cornerRadius = coverCorner,
                        alphaState = skeletonAlphaState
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
                items(
                    items = state.items,
                    key = { "${it.platform.id}_${it.id}" },
                    contentType = { "songlist" }
                ) { item ->
                    SongListGridCard(
                        item = item,
                        columns = safeColumns,
                        coverCorner = coverCorner,
                        coverModifier = coverModifierProvider(item),
                        titleModifier = titleModifierProvider(item),
                        badgeModifier = badgeModifierProvider(item),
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

        Column(
            Modifier.fillMaxWidth()
                .offset { IntOffset(0, headerOffset.roundToPx()) }
                .background(MaterialTheme.colorScheme.background)
                // 整个吸顶栏参与命中测试，收起时腾出的空白也不会穿透到歌单网格。
                .pointerInput(Unit) {
                    awaitEachGesture { awaitFirstDown(requireUnconsumed = false) }
                }
                .padding(horizontal = XMusicSpacing.lg)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp).height(44.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                XMusicSearchTitle("发现", onOpenSearch)
                XMusicPlatformSelector(
                    selectedPlatform = state.selectedPlatform,
                    platforms = state.availablePlatforms,
                    onSelectPlatform = onSelectPlatform
                )
            }
            SongListFilterToolbar(
                sorts = state.availableSorts,
                selectedSortId = state.selectedSortId,
                selectedTag = state.selectedTag,
                isLoading = state.isLoading,
                hasTags = state.tags.hotTags.isNotEmpty() || state.tags.groups.isNotEmpty(),
                onSelectSortId = onSelectSortId,
                onClearTag = { onSelectTag(null) },
                onOpenTagSheet = { showTagSheet = true }
            )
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
private fun SongListFilterToolbar(
    sorts: List<SongListSortOption>,
    selectedSortId: String,
    selectedTag: SongListTag?,
    isLoading: Boolean = false,
    hasTags: Boolean,
    onSelectSortId: (String) -> Unit,
    onClearTag: () -> Unit,
    onOpenTagSheet: () -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val available = maxWidth
        // 放大系统字号时优先收紧水平间距，保留文字大小及固定的筛选入口。
        val textSpace = available / androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
        val label = selectedTag?.name
        val (minimum, reduction) = when {
            label == null -> 6.dp to 0.dp
            label.length <= 2 -> 6.dp to 4.dp
            else -> 4.dp to 6.dp
        }
        val itemPadding by animateDpAsState(
            ((textSpace + XMusicSpacing.lg * 2) / 10 - 22.dp - reduction).coerceIn(minimum, 12.dp),
            tween(categoryMotionMillis(label)),
            label = "筛选时调整排序间距"
        )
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
                    centerSelected = true,
                    itemPadding = itemPadding,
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
                CategoryActionButton(
                    icon = XMusicIcons.FilterList,
                    description = selectedTag?.let { "更换筛选分类，当前为${it.name}" } ?: "筛选歌单",
                    label = label,
                    onClear = onClearTag,
                    onClick = onOpenTagSheet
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
    titleModifier: Modifier = Modifier,
    badgeModifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val countText = formatPlayCount(item.playCount)
    val badgeInset = when (columns) {
        4 -> 5.dp
        3 -> 6.dp
        else -> 7.dp
    }
    val badgePadH = when (columns) {
        4 -> 4.dp
        3 -> 5.dp
        else -> 6.dp
    }
    val badgePadV = when (columns) {
        4 -> 1.dp
        3 -> 1.5.dp
        else -> 2.dp
    }
    val badgeGap = when (columns) {
        4 -> 2.dp
        3 -> 2.5.dp
        else -> 3.dp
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
                memoryCacheKey = item.coverUrl?.takeIf { it.isNotBlank() },
                modifier = coverModifier.fillMaxSize()
            )
            if (countText.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(bottom = badgeInset, start = badgeInset)
                        .then(badgeModifier)
                        .clip(CircleShape)
                        .background(Color(0x75101216))
                        .padding(horizontal = badgePadH, vertical = badgePadV),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(badgeGap)
                ) {
                    Icon(
                        imageVector = XMusicIcons.Headphones,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(iconSize)
                    )
                    Text(
                        text = countText,
                        fontSize = badgeFontSize,
                        lineHeight = badgeFontSize,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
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
            overflow = TextOverflow.Ellipsis,
            modifier = titleModifier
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
