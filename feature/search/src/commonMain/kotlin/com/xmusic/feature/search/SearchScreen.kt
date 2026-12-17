package com.xmusic.feature.search

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.xmusic.core.designsystem.component.TrackRowPlayback
import com.xmusic.core.designsystem.component.XMusicCoverImage
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.component.XMusicPlatformPopupGrid
import com.xmusic.core.designsystem.component.XMusicPlatformPopupWidth
import com.xmusic.core.designsystem.component.XMusicRequestErrorState
import com.xmusic.core.designsystem.component.XMusicSegmentedTabBar
import com.xmusic.core.designsystem.component.XMusicTabItem
import com.xmusic.core.designsystem.component.XMusicTrackRow
import com.xmusic.core.designsystem.component.XMusicTrackSkeletonList
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicShadows
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.designsystem.theme.localizedName
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.Track

private val SEARCH_CATEGORY_TABS = listOf(
    XMusicTabItem(id = SearchCategory.SONG, label = SearchCategory.SONG.label),
    XMusicTabItem(id = SearchCategory.PLAYLIST, label = SearchCategory.PLAYLIST.label)
)

/**
 * 音乐搜索页，支持歌曲与歌单分类搜索、输入框聚焦描边与滚动自动分页。
 */
@Composable
fun SearchScreen(
    state: SearchUiState,
    rowPlayback: TrackRowPlayback?,
    bottomContentPadding: Dp = 84.dp,
    onKeywordChange: (String) -> Unit,
    onSearchFocused: () -> Unit,
    onClearHistory: () -> Unit,
    onRemoveHistoryEntry: (SearchHistoryEntry) -> Unit,
    onSearchHistoryEntry: (SearchHistoryEntry) -> Unit,
    onSelectPlatform: (MusicPlatform?) -> Unit,
    onSelectCategory: (SearchCategory) -> Unit = {},
    onSearch: () -> Unit,
    onRetrySearch: () -> Unit,
    onLoadMore: () -> Unit,
    onTrackClick: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onPlayNext: (Track) -> Unit = onAddToQueue,
    onManageFavorite: ((Track) -> Unit)? = null,
    onSwitchSource: ((Track) -> Unit)? = null,
    favoriteCountProvider: (Track) -> Int = { 0 },
    onPlaylistClick: (SongListItem) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val submit = {
        if (state.keyword.isNotBlank()) focusManager.clearFocus()
        onSearch()
    }
    val songListState = rememberLazyListState()
    val playlistListState = rememberLazyListState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = XMusicSpacing.lg)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 12.dp)
        ) {
            Text(
                text = "搜索",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.align(Alignment.CenterStart)
            )
            XMusicSegmentedTabBar(
                items = SEARCH_CATEGORY_TABS,
                selectedId = state.selectedCategory,
                isLoading = !state.showHistory && state.activeIsLoading,
                onSelect = onSelectCategory,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        var inputFocused by remember { mutableStateOf(false) }
        val focusAlpha by animateFloatAsState(
            targetValue = if (inputFocused) 1f else 0f,
            animationSpec = tween(160),
            label = "搜索框焦点描边"
        )
        var platformMenuExpanded by remember { mutableStateOf(false) }
        val transitionState = remember { MutableTransitionState(false) }
        transitionState.targetState = platformMenuExpanded
        val chevronRotation by animateFloatAsState(
            targetValue = if (platformMenuExpanded) 180f else 0f,
            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            label = "searchPlatformChevron"
        )
        val density = LocalDensity.current
        val popupOffsetY = with(density) { 42.dp.roundToPx() }
        val triggerStartInsetPx = with(density) { 6.dp.roundToPx() }
        // Popup 窗口按内容裁切，内容四周均留出完整阴影空间；锚点偏移回补同样的距离，卡片左缘与搜索框对齐
        val shadowRoomPx = with(density) { XMusicShadows.room.roundToPx() }
        val selectedLabel = state.selectedPlatform?.localizedName()?.removeSuffix("音乐") ?: "聚合"
        val popupItems: List<Pair<MusicPlatform?, String>> = buildList {
            add(null to "聚合搜索")
            state.availablePlatforms.forEach { platform ->
                add(platform to platform.localizedName())
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = focusAlpha), CircleShape)
                .padding(start = 6.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(CircleShape)
                        .clickable { platformMenuExpanded = !platformMenuExpanded }
                        .padding(start = 10.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selectedLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Icon(
                        imageVector = XMusicIcons.KeyboardArrowDown,
                        contentDescription = "切换搜索平台",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(14.dp)
                            .graphicsLayer { rotationZ = chevronRotation }
                    )
                }

                if (transitionState.currentState || transitionState.targetState) {
                    Popup(
                        alignment = Alignment.TopStart,
                        // 回补搜索框左内边距和完整阴影留白，卡片左缘对齐搜索框且外阴影不被裁切。
                        offset = IntOffset(-triggerStartInsetPx - shadowRoomPx, popupOffsetY - shadowRoomPx),
                        onDismissRequest = { platformMenuExpanded = false },
                        properties = PopupProperties(focusable = true, clippingEnabled = false)
                    ) {
                        Box(modifier = Modifier.padding(XMusicShadows.room)) {
                            androidx.compose.animation.AnimatedVisibility(
                                visibleState = transitionState,
                                enter = fadeIn(tween(140)) + scaleIn(
                                    initialScale = 0.72f,
                                    transformOrigin = TransformOrigin(0.12f, 0f),
                                    animationSpec = spring(
                                        dampingRatio = 0.68f,
                                        stiffness = 520f
                                    )
                                ),
                                exit = fadeOut(tween(140)) + scaleOut(
                                    targetScale = 0.72f,
                                    transformOrigin = TransformOrigin(0.12f, 0f),
                                    animationSpec = tween(160, easing = FastOutLinearInEasing)
                                )
                            ) {
                                XMusicPlatformPopupGrid(
                                    title = "选择搜索平台",
                                    items = popupItems,
                                    selectedId = state.selectedPlatform,
                                    caretAlignment = Alignment.Start,
                                    caretOffset = 29.dp,
                                    onSelect = { platform ->
                                        platformMenuExpanded = false
                                        onSelectPlatform(platform)
                                    },
                                    modifier = Modifier.width(XMusicPlatformPopupWidth)
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (state.keyword.isEmpty()) {
                    Text(
                        text = "搜索歌曲、歌手、专辑或歌单",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = state.keyword,
                    onValueChange = onKeywordChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit() }),
                    modifier = Modifier.fillMaxWidth().onFocusChanged {
                        inputFocused = it.isFocused
                        if (it.isFocused) onSearchFocused()
                    }
                )
            }
            if (state.keyword.isNotEmpty()) {
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = { onKeywordChange("") },
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        imageVector = XMusicIcons.Close,
                        contentDescription = "清空关键词",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            IconButton(
                onClick = submit,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = XMusicIcons.Search,
                    contentDescription = "搜索",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        state.keywordError?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        when {
            state.showHistory && state.history.isNotEmpty() -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = bottomContentPadding)
                ) {
                    item(key = "history_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "搜索历史",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            FilledTonalButton(onClick = onClearHistory) { Text("清除") }
                        }
                    }
                    itemsIndexed(state.history) { _, entry ->
                        val platform = entry.platform?.localizedName() ?: "聚合搜索"
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Row(
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                    .clickable(role = Role.Button) {
                                        focusManager.clearFocus()
                                        onSearchHistoryEntry(entry)
                                    }
                                    .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = XMusicIcons.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = entry.keyword,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    platform,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onRemoveHistoryEntry(entry) }) {
                                Icon(
                                    XMusicIcons.Close,
                                    contentDescription = "删除搜索记录 ${entry.keyword}（$platform）",
                                    modifier = Modifier.size(17.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            state.showHistory -> {
                XMusicEmptyState(
                    icon = XMusicIcons.Search,
                    title = "探索想听的音乐",
                    description = "输入歌名、歌手、专辑或歌单名，选择平台后点击搜索"
                )
            }
            state.activeIsLoading -> {
                if (state.selectedCategory == SearchCategory.PLAYLIST) {
                    SearchPlaylistSkeletonList(count = 6)
                } else {
                    XMusicTrackSkeletonList(count = 6)
                }
            }
            state.activeErrorMessage != null -> {
                XMusicRequestErrorState(title = "搜索请求失败", onRetry = onRetrySearch)
            }
            state.selectedCategory == SearchCategory.SONG -> {
                if (state.tracks.isEmpty()) {
                    XMusicEmptyState(
                        icon = XMusicIcons.Search,
                        title = "未找到相关歌曲",
                        description = "试试其他关键词或切换搜索平台。"
                    )
                } else {
                    AutoLoadMoreEffect(
                        listState = songListState,
                        itemCount = state.tracks.size,
                        hasMore = state.hasMore,
                        isLoadingMore = state.isLoadingMore,
                        loadMoreError = state.loadMoreError,
                        onLoadMore = onLoadMore
                    )
                    LazyColumn(
                        state = songListState,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = bottomContentPadding),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        itemsIndexed(
                            items = state.tracks,
                            key = { idx, t -> "${t.platform.id}_${t.id}_$idx" }
                        ) { _, track ->
                            XMusicTrackRow(
                                track = track,
                                showCover = true,
                                playback = rowPlayback,
                                onClick = { onTrackClick(track) },
                                onAddToQueue = { onAddToQueue(track) },
                                onPlayNext = { onPlayNext(track) },
                                onManageFavorite = onManageFavorite?.let { callback -> { callback(track) } },
                                onSwitchSource = onSwitchSource?.let { callback -> { callback(track) } },
                                favoriteCategoryCount = favoriteCountProvider(track)
                            )
                        }

                        item(key = "song_list_footer") {
                            SearchListFooter(
                                isLoadingMore = state.isLoadingMore,
                                hasMore = state.hasMore,
                                loadMoreError = state.loadMoreError,
                                onRetryLoadMore = onLoadMore
                            )
                        }
                    }
                }
            }
            else -> {
                if (state.playlists.isEmpty()) {
                    XMusicEmptyState(
                        icon = XMusicIcons.Search,
                        title = "未找到相关歌单",
                        description = "试试其他关键词或切换搜索平台。"
                    )
                } else {
                    AutoLoadMoreEffect(
                        listState = playlistListState,
                        itemCount = state.playlists.size,
                        hasMore = state.playlistHasMore,
                        isLoadingMore = state.isPlaylistLoadingMore,
                        loadMoreError = state.playlistLoadMoreError,
                        onLoadMore = onLoadMore
                    )
                    LazyColumn(
                        state = playlistListState,
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = bottomContentPadding),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        itemsIndexed(
                            items = state.playlists,
                            key = { idx, p -> "${p.platform.id}_${p.id}_$idx" }
                        ) { _, playlist ->
                            SearchPlaylistRow(
                                playlist = playlist,
                                showPlatformTag = state.isAggregateSearch,
                                onClick = { onPlaylistClick(playlist) }
                            )
                        }

                        item(key = "playlist_list_footer") {
                            SearchListFooter(
                                isLoadingMore = state.isPlaylistLoadingMore,
                                hasMore = state.playlistHasMore,
                                loadMoreError = state.playlistLoadMoreError,
                                onRetryLoadMore = onLoadMore
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 监听列表滚动位置：当倒数第 2 项进入可见区域时自动触发下一页加载。
 */
@Composable
private fun AutoLoadMoreEffect(
    listState: LazyListState,
    itemCount: Int,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    loadMoreError: String?,
    onLoadMore: () -> Unit
) {
    val shouldLoadMore by remember(listState, itemCount, hasMore, isLoadingMore, loadMoreError) {
        derivedStateOf {
            if (!hasMore || isLoadingMore || loadMoreError != null || itemCount == 0) {
                false
            } else {
                val lastVisibleIndex = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                val triggerIndex = (itemCount - 2).coerceAtLeast(0)
                lastVisibleIndex >= triggerIndex
            }
        }
    }
    LaunchedEffect(shouldLoadMore, itemCount) {
        if (shouldLoadMore) {
            onLoadMore()
        }
    }
}

@Composable
private fun SearchListFooter(
    isLoadingMore: Boolean,
    hasMore: Boolean,
    loadMoreError: String?,
    onRetryLoadMore: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(top = 12.dp, bottom = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        when {
            isLoadingMore -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = "正在加载更多...",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            loadMoreError != null -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "加载失败，",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "点击重试",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button, onClick = onRetryLoadMore)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }
            !hasMore -> {
                Text(
                    text = "没有更多了~",
                    fontSize = 12.sp,
                    letterSpacing = 0.2.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f)
                )
            }
        }
    }
}

@Composable
private fun SearchPlaylistRow(
    playlist: SongListItem,
    showPlatformTag: Boolean,
    onClick: () -> Unit
) {
    val subText = remember(playlist.author, playlist.trackCount, playlist.playCount) {
        buildList {
            if (playlist.author.isNotBlank()) add(playlist.author)
            if (playlist.trackCount > 0) add("${playlist.trackCount}首")
            if (playlist.playCount > 0L) add("${formatPlaylistPlayCount(playlist.playCount)}播放")
        }.joinToString(" · ")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        XMusicCoverImage(
            coverUrl = playlist.coverUrl,
            contentDescription = playlist.name,
            shape = RoundedCornerShape(12.dp),
            placeholderIconSize = 22.dp,
            borderWidth = 0.dp,
            modifier = Modifier.size(56.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (showPlatformTag || subText.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (showPlatformTag) {
                        Text(
                            text = playlist.platform.localizedName(),
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                    if (subText.isNotEmpty()) {
                        Text(
                            text = subText,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        Icon(
            imageVector = XMusicIcons.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun SearchPlaylistSkeletonList(count: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(count) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .height(15.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.46f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    )
                }
            }
        }
    }
}

private fun formatPlaylistPlayCount(count: Long): String = when {
    count >= 100_000_000L -> {
        val tenths = (count / 10_000_000L)
        "${tenths / 10}.${tenths % 10}亿"
    }
    count >= 10_000L -> {
        val tenths = (count / 1_000L)
        "${tenths / 10}.${tenths % 10}万"
    }
    else -> count.toString()
}
