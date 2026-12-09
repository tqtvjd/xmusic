package com.xmusic.feature.discover

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.XMusicCoverImage
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.component.XMusicErrorBanner
import com.xmusic.core.designsystem.component.XMusicGridItemSkeleton
import com.xmusic.core.designsystem.component.XMusicPlatformSelector
import com.xmusic.core.designsystem.component.rememberSkeletonAlpha
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.SongListSort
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
    coverModifierProvider: @Composable (SongListItem) -> Modifier = { Modifier },
    onSelectPlatform: (MusicPlatform) -> Unit,
    onSelectSort: (SongListSort) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenDetail: (SongListItem) -> Unit,
    modifier: Modifier = Modifier
) {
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

    val gridState = rememberLazyGridState()
    val showStickyFilter by remember {
        derivedStateOf { gridState.firstVisibleItemIndex >= 1 }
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

            item(span = { GridItemSpan(safeColumns) }, key = "header_filter") {
                SongListFilterToolbar(
                    sort = state.sort,
                    columns = safeColumns,
                    onSelectSort = onSelectSort
                )
            }

            state.errorMessage?.let { err ->
                item(span = { GridItemSpan(safeColumns) }, key = "error") {
                    XMusicErrorBanner(
                        message = err,
                        actionText = "重试",
                        onAction = onRefresh
                    )
                }
            }

            if (state.isLoading && state.items.isEmpty()) {
                val skeletonCount = safeColumns * 3
                items(skeletonCount) {
                    XMusicGridItemSkeleton(
                        cornerRadius = coverCorner,
                        alpha = skeletonAlpha
                    )
                }
            } else if (!state.isLoading && state.items.isEmpty() && state.errorMessage == null) {
                item(span = { GridItemSpan(safeColumns) }, key = "empty") {
                    XMusicEmptyState(
                        icon = Icons.Rounded.LibraryMusic,
                        title = "暂无歌单内容",
                        description = "网络连接似乎开小差了，点击下方按钮重试加载",
                        actionText = "重新加载",
                        onAction = onRefresh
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

            if (state.isLoadingMore) {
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
            Surface(
                color = MaterialTheme.colorScheme.background.copy(alpha = 0.94f),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = XMusicSpacing.lg, vertical = XMusicSpacing.sm)
                ) {
                    SongListFilterToolbar(
                        sort = state.sort,
                        columns = safeColumns,
                        onSelectSort = onSelectSort
                    )
                }
            }
        }
    }
}

@Composable
private fun SongListFilterToolbar(
    sort: SongListSort,
    columns: Int,
    onSelectSort: (SongListSort) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            SongListSort.entries.forEach { option ->
                val selected = sort == option
                Box(
                    modifier = Modifier
                        .height(28.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.surface else Color.Transparent
                        )
                        .clickable { onSelectSort(option) }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = option.displayName,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }

        Text(
            text = "精选推荐 · ${columns}列",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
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
                .then(coverModifier)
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
                modifier = Modifier.fillMaxSize()
            )
            if (countText.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = badgeTop, start = badgeStart),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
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
