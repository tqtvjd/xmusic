package com.xmusic.feature.discover

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onSizeChanged
import coil3.compose.AsyncImage
import com.xmusic.core.designsystem.component.festivalHeader
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.rememberSceneTokens
import com.xmusic.core.designsystem.theme.sceneCardShadow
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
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
import com.xmusic.core.designsystem.component.HomeSceneTab
import com.xmusic.core.designsystem.component.XMusicHomeHeaderContainer
import com.xmusic.core.designsystem.component.homeTabContentEnter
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

@Composable
expect fun rememberSongListGridState(): LazyGridState

/**
 * 歌单广场页面：支持 2 / 3 / 4 列自适应网格、左下角圆角半透明耳麦播放量胶囊与吸顶筛选。
 */
@Composable
fun SongListScreen(
    onOpenSearch: ((androidx.compose.ui.geometry.Offset) -> Unit)?,
    state: SongListUiState,
    columns: Int = 3,
    bottomContentPadding: Dp = 84.dp,
    gridState: LazyGridState = rememberSongListGridState(),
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
    onOpenDetailWithBounds: ((SongListItem, Rect, Rect, Dp) -> Unit)? = null,
    onChangeColumns: ((Int) -> Unit)? = null,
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

    val currentSkin = LocalFestivalSkin.current
    val gridOnly = currentSkin?.layout?.feature == "grid"
    LaunchedEffect(gridOnly) {
        if (gridState.firstVisibleItemIndex <= 1) {
            gridState.scrollToItem(0)
        }
    }
    val sortLabel = state.availableSorts.firstOrNull { it.id == state.selectedSortId }?.name ?: "推荐"
    Column(modifier = modifier.fillMaxSize()) {
        XMusicHomeHeaderContainer(sceneTab = HomeSceneTab.DISCOVER, scroll = gridState) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).height(44.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                XMusicSearchTitle("发现", onOpenSearch, art = "headerHome")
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

        val uniqueItems = remember(state.items) {
            state.items.distinctBy { "${it.platform.id}_${it.id}" }
        }
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(safeColumns),
            contentPadding = PaddingValues(
                start = XMusicSpacing.lg,
                top = 6.dp,
                end = XMusicSpacing.lg,
                bottom = bottomContentPadding
            ),
            horizontalArrangement = Arrangement.spacedBy(gridGap),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.weight(1f).fillMaxWidth().homeTabContentEnter(gridState, HomeSceneTab.DISCOVER)
        ) {
            if (state.errorMessage != null && uniqueItems.isNotEmpty()) {
                item(span = { GridItemSpan(safeColumns) }, key = "refresh_error") {
                    XMusicErrorBanner(
                        message = "歌单刷新失败，当前显示已缓存的歌单。",
                        onAction = onRefresh
                    )
                }
            }

            if (state.errorMessage != null && uniqueItems.isEmpty()) {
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
            } else if (uniqueItems.isEmpty()) {
                item(span = { GridItemSpan(safeColumns) }, key = "empty") {
                    XMusicEmptyState(
                        icon = XMusicIcons.GridView,
                        title = "当前筛选暂无歌单",
                        description = "试试其他筛选条件或切换平台。"
                    )
                }
            } else {
                val featured = if (!gridOnly) uniqueItems.firstOrNull() else null
                if (featured != null) {
                    item(span = { GridItemSpan(safeColumns) }, key = "featured_playlist", contentType = "featured") {
                        FeaturedPlaylistHeroCard(
                            item = featured,
                            sortLabel = sortLabel,
                            compact = currentSkin?.layout?.feature == "compact",
                            decorUri = currentSkin?.imageUri("featureDecor"),
                            revealMotion = currentSkin?.layout?.ornamentMotion == "reveal",
                            coverModifier = coverModifierProvider(featured),
                            onClick = { onOpenDetail(featured) },
                            onClickWithBounds = onOpenDetailWithBounds?.let { cb ->
                                { cardBounds, coverBounds -> cb(featured, cardBounds, coverBounds, 14.dp) }
                            }
                        )
                    }
                }
                item(span = { GridItemSpan(safeColumns) }, key = "collection_heading", contentType = "heading") {
                    CollectionHeadingRow(
                        title = if (gridOnly) "${sortLabel}歌单" else "更多歌单",
                        columns = safeColumns,
                        onChangeColumns = onChangeColumns
                    )
                }
                val gridItems = if (featured != null) uniqueItems.drop(1) else uniqueItems
                items(
                    items = gridItems,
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
                        onClick = { onOpenDetail(item) },
                        onClickWithBounds = onOpenDetailWithBounds?.let { cb ->
                            { cardBounds, coverBounds -> cb(item, cardBounds, coverBounds, coverCorner) }
                        }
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
                .fillMaxWidth(),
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
                    color = LocalFestivalSkin.current?.color("header.foreground") ?: MaterialTheme.colorScheme.onSurfaceVariant,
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
    onClick: () -> Unit,
    onClickWithBounds: ((cardBounds: Rect, coverBounds: Rect) -> Unit)? = null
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

    val skin = LocalFestivalSkin.current
    val interactionSource = remember { MutableInteractionSource() }
    val boundsHolder = remember {
        object {
            var cardCoords: LayoutCoordinates? = null
            var coverCoords: LayoutCoordinates? = null
        }
    }
    val handleClick = {
        if (onClickWithBounds != null) {
            val cardRect = boundsHolder.cardCoords?.takeIf { it.isAttached }?.boundsInRoot() ?: Rect.Zero
            val coverRect = boundsHolder.coverCoords?.takeIf { it.isAttached }?.boundsInRoot() ?: Rect.Zero
            onClickWithBounds(cardRect, coverRect)
        } else {
            onClick()
        }
    }
    val cardShadow = if (columns >= 3) 6.dp else 10.dp

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { boundsHolder.cardCoords = it }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = handleClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .onGloballyPositioned { boundsHolder.coverCoords = it }
                .shadow(
                    elevation = cardShadow,
                    shape = RoundedCornerShape(coverCorner),
                    ambientColor = Color.Black.copy(alpha = 0.22f),
                    spotColor = Color.Black.copy(alpha = 0.26f)
                )
                .clip(RoundedCornerShape(coverCorner))
                .then(
                    skin?.colorOrNull("player.accent")?.let { accent ->
                        Modifier.border(1.dp, accent.copy(alpha = .54f), RoundedCornerShape(coverCorner))
                    } ?: Modifier
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = androidx.compose.material3.ripple(),
                    onClick = handleClick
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
                        .background(
                            if (skin == null) Color(0x75101216)
                            else lerp(Color(0x990C0A0C), MaterialTheme.colorScheme.primary, 0.24f)
                        )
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
            else -> if (skin != null) MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                else MaterialTheme.typography.titleSmall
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

@Composable
private fun FeaturedPlaylistHeroCard(
    item: SongListItem,
    sortLabel: String,
    compact: Boolean,
    decorUri: String?,
    revealMotion: Boolean,
    coverModifier: Modifier,
    onClick: () -> Unit,
    onClickWithBounds: ((Rect, Rect) -> Unit)?
) {
    val scene = rememberSceneTokens()
    val cardHeight = if (compact) 108.dp else 138.dp
    val coverSize = if (compact) 84.dp else 108.dp
    val boundsHolder = remember {
        object {
            var cardCoords: LayoutCoordinates? = null
            var coverCoords: LayoutCoordinates? = null
        }
    }
    val revealProgress = remember(item.id, revealMotion) { Animatable(if (revealMotion) 0f else 1f) }
    LaunchedEffect(item.id, revealMotion) {
        if (revealMotion) {
            revealProgress.snapTo(0f)
            revealProgress.animateTo(1f, tween(550))
        }
    }
    val handleClick = {
        if (onClickWithBounds != null) {
            val cardRect = boundsHolder.cardCoords?.takeIf { it.isAttached }?.boundsInRoot() ?: Rect.Zero
            val coverRect = boundsHolder.coverCoords?.takeIf { it.isAttached }?.boundsInRoot() ?: Rect.Zero
            onClickWithBounds(cardRect, coverRect)
        } else {
            onClick()
        }
    }
    val decorOverlayBrush = remember(scene.start) {
        Brush.horizontalGradient(
            0f to scene.start.copy(alpha = 0.72f),
            0.55f to scene.start.copy(alpha = 0.24f),
            1f to Color.Transparent
        )
    }
    val shape = RoundedCornerShape(19.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(cardHeight)
            .onGloballyPositioned { boundsHolder.cardCoords = it }
            .sceneCardShadow(shape)
            .clip(shape)
            .background(scene.heroBrush)
            .clickable(onClick = handleClick)
    ) {
        if (decorUri != null) {
            AsyncImage(
                model = decorUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        val p = revealProgress.value
                        alpha = 0.25f + 0.75f * p
                        val s = 1.06f - 0.06f * p
                        scaleX = s
                        scaleY = s
                    }
            )
            Box(Modifier.matchParentSize().background(decorOverlayBrush))
        } else {
            if (!item.coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = item.coverUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(0.28f)
                        .blur(22.dp)
                )
                Box(Modifier.matchParentSize().background(decorOverlayBrush))
            }
            Canvas(Modifier.matchParentSize()) {
                val center = Offset(size.width * 0.83f, size.height * 0.76f)
                for (r in 24..140 step 16) {
                    drawCircle(
                        Color.White.copy(alpha = 0.06f),
                        radius = r.dp.toPx(),
                        center = center,
                        style = Stroke(1.dp.toPx())
                    )
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 22.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(end = 16.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "${sortLabel}歌单",
                        color = scene.highlight,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Icon(
                        imageVector = XMusicIcons.KeyboardArrowRight,
                        contentDescription = null,
                        tint = scene.highlight,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = item.name,
                    color = scene.onHero,
                    fontSize = if (compact) 17.sp else 19.sp,
                    lineHeight = if (compact) 22.sp else 24.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val countText = formatPlayCount(item.playCount)
                val meta = listOfNotNull(
                    countText.takeIf { it.isNotEmpty() },
                    item.author?.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Spacer(Modifier.height(5.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (countText.isNotEmpty()) {
                            Icon(
                                imageVector = XMusicIcons.Headphones,
                                contentDescription = null,
                                tint = scene.onHero.copy(alpha = 0.86f),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                        Text(
                            text = meta,
                            color = scene.onHero.copy(alpha = 0.86f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Box(
                modifier = Modifier.size(width = coverSize + 20.dp, height = coverSize),
                contentAlignment = Alignment.CenterStart
            ) {
                Canvas(
                    modifier = Modifier
                        .size(coverSize)
                        .offset(x = 20.dp)
                ) {
                    val r = size.minDimension / 2f
                    drawCircle(Color(0xFF17151C), r)
                    drawCircle(
                        Brush.sweepGradient(
                            0.0f to Color.Transparent,
                            0.12f to Color.White.copy(alpha = 0.22f),
                            0.25f to Color.Transparent,
                            0.48f to Color.White.copy(alpha = 0.25f),
                            0.60f to Color.Transparent
                        ),
                        r
                    )
                    drawCircle(
                        Color(0xFF37323A),
                        r * 0.72f,
                        style = Stroke(1.dp.toPx())
                    )
                    drawCircle(
                        Color(0xFF37323A),
                        r * 0.48f,
                        style = Stroke(1.dp.toPx())
                    )
                    drawCircle(
                        scene.highlight,
                        r,
                        style = Stroke(1.dp.toPx())
                    )
                }
                Box(
                    modifier = Modifier
                        .size(coverSize)
                        .onGloballyPositioned { boundsHolder.coverCoords = it }
                        .shadow(8.dp, RoundedCornerShape(14.dp))
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                ) {
                    XMusicCoverImage(
                        coverUrl = item.coverUrl,
                        contentDescription = item.name,
                        shape = RoundedCornerShape(14.dp),
                        borderWidth = 0.dp,
                        memoryCacheKey = item.coverUrl?.takeIf { it.isNotBlank() },
                        modifier = coverModifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun CollectionHeadingRow(
    title: String,
    columns: Int,
    onChangeColumns: ((Int) -> Unit)?
) {
    val next = if (columns >= 4) 2 else columns + 1
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        if (onChangeColumns != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onChangeColumns(next) }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = XMusicIcons.GridView,
                    contentDescription = "当前每行 $columns 列，切换到 $next 列",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "$columns 列",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
