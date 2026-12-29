package com.xmusic.feature.search

import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.component.festivalHeader
import com.xmusic.core.designsystem.component.festivalSelection
import com.xmusic.core.designsystem.component.popupDismissArea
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.xmusic.core.designsystem.component.XMusicClearDialog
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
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
import com.xmusic.core.model.SearchHotKeyword
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.Track

private val SEARCH_CATEGORY_TABS = listOf(
    XMusicTabItem(id = SearchCategory.SONG, label = SearchCategory.SONG.label),
    XMusicTabItem(id = SearchCategory.PLAYLIST, label = SearchCategory.PLAYLIST.label)
)

/**
 * 音乐搜索页，支持歌曲与歌单分类搜索、输入框聚焦描边与滚动自动分页。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    state: SearchUiState,
    rowPlayback: TrackRowPlayback?,
    bottomContentPadding: Dp = 84.dp,
    onKeywordChange: (String) -> Unit,
    origin: Offset,
    progress: () -> Float,
    requestInput: Boolean,
    onInputRequested: () -> Unit,
    onBack: () -> Unit,
    songListState: LazyListState,
    playlistListState: LazyListState,
    onClearHistory: () -> Unit,
    onRemoveHistoryEntry: (SearchHistoryEntry) -> Unit,
    onSearchHistoryEntry: (SearchHistoryEntry) -> Unit,
    onLoadHotKeywords: () -> Unit = {},
    onRefreshHotKeywords: () -> Unit = {},
    onSelectHotKeyword: (String) -> Unit = {},
    onSelectSuggestion: (String) -> Unit = {},
    onFillSuggestion: (String) -> Unit = {},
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
    onPlaylistClickWithBounds: ((SongListItem, Rect, Dp) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val submit = {
        if (state.keyword.isNotBlank()) focusManager.clearFocus()
        onSearch()
    }
    val requester = remember { FocusRequester() }
    var editValue by remember { mutableStateOf(TextFieldValue(state.keyword)) }
    val field = if (editValue.text == state.keyword) editValue else {
        TextFieldValue(state.keyword, TextRange(state.keyword.length))
    }
    LaunchedEffect(requestInput) {
        if (requestInput) {
            snapshotFlow { progress() }.first { it >= .68f }
            editValue = TextFieldValue(state.keyword, TextRange(0, state.keyword.length))
            requester.requestFocus()
            onInputRequested()
        }
    }

    LaunchedEffect(state.selectedPlatform) {
        onLoadHotKeywords()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { focusManager.clearFocus() } }
            .padding(horizontal = XMusicSpacing.lg)
    ) {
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

        SearchMorphBar(origin, progress, focusAlpha, {
            focusManager.clearFocus()
            onBack()
        }) {
            Box {
                Row(
                    modifier = Modifier
                        .height(34.dp)
                        .clip(CircleShape)
                        .clickable { platformMenuExpanded = !platformMenuExpanded }
                        .padding(start = 10.dp),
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
                        Box(modifier = Modifier.popupDismissArea { platformMenuExpanded = false }) {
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
                    value = field,
                    onValueChange = { value ->
                        editValue = value
                        if (value.text != state.keyword) onKeywordChange(value.text)
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(requester).onFocusChanged {
                        inputFocused = it.isFocused
                    }
                )
            }
            if (state.keyword.isNotEmpty()) {
                IconButton(
                    onClick = {
                        onKeywordChange("")
                        requester.requestFocus()
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = XMusicIcons.Close,
                        contentDescription = "清空关键词",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            IconButton(
                onClick = submit,
                modifier = Modifier.size(40.dp).graphicsLayer { alpha = progress().phase(.76f, 1f) }
            ) {
                Icon(
                    imageVector = XMusicIcons.Search,
                    contentDescription = "搜索",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Column(
            Modifier.weight(1f).fillMaxWidth().graphicsLayer {
                alpha = progress().phase(.42f, 1f)
                translationY = (1f - alpha) * 8.dp.toPx()
            }
        ) {
            if (!state.showHistory) {
                Box(
                    Modifier.fillMaxWidth().festivalHeader(gutter = XMusicSpacing.lg, bottom = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    XMusicSegmentedTabBar(
                        items = SEARCH_CATEGORY_TABS,
                        selectedId = state.selectedCategory,
                        isLoading = state.activeIsLoading,
                        onSelect = onSelectCategory,
                        modifier = Modifier.padding(top = 10.dp)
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
                state.showHistory && state.keyword.isNotBlank() -> {
                    SearchSuggestionsList(
                        query = state.keyword.trim(),
                        suggestions = state.suggestions,
                        isLoading = state.isSuggestionsLoading,
                        bottomContentPadding = bottomContentPadding,
                        onDirectSearch = submit,
                        onSelectSuggestion = { keyword ->
                            focusManager.clearFocus()
                            onSelectSuggestion(keyword)
                        },
                        onFillSuggestion = onFillSuggestion,
                        modifier = Modifier.weight(1f)
                    )
                }
                state.showHistory && (state.history.isNotEmpty() || state.hotKeywords.isNotEmpty() || state.isHotKeywordsLoading) -> {
                    SearchDiscoveryContent(
                        history = state.history,
                        hotKeywords = state.hotKeywords,
                        isHotLoading = state.isHotKeywordsLoading,
                        selectedPlatform = state.selectedPlatform,
                        bottomContentPadding = bottomContentPadding,
                        onClearHistory = onClearHistory,
                        onRemoveHistoryEntry = onRemoveHistoryEntry,
                        onSearchHistoryEntry = { entry ->
                            focusManager.clearFocus()
                            onSearchHistoryEntry(entry)
                        },
                        onRefreshHotKeywords = onRefreshHotKeywords,
                        onSelectHotKeyword = { keyword ->
                            focusManager.clearFocus()
                            onSelectHotKeyword(keyword)
                        },
                        modifier = Modifier.weight(1f)
                    )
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
                                    onClick = { onPlaylistClick(playlist) },
                                    onClickWithBounds = onPlaylistClickWithBounds?.let { cb ->
                                        { coverBounds -> cb(playlist, coverBounds, 12.dp) }
                                    }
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
    onClick: () -> Unit,
    onClickWithBounds: ((Rect) -> Unit)? = null
) {
    val coverBoundsHolder = remember { object { var cover: Rect = Rect.Zero } }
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
            .clickable(role = Role.Button) {
                if (onClickWithBounds != null) {
                    onClickWithBounds(coverBoundsHolder.cover)
                } else {
                    onClick()
                }
            }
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
            modifier = Modifier
                .size(56.dp)
                .onGloballyPositioned { coverBoundsHolder.cover = it.boundsInRoot() }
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

/**
 * 搜索待搜态内容区：上方为紧凑胶囊流「搜索历史」，下方为双列序号「热门搜索」榜。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchDiscoveryContent(
    history: List<SearchHistoryEntry>,
    hotKeywords: List<SearchHotKeyword>,
    isHotLoading: Boolean,
    selectedPlatform: MusicPlatform?,
    bottomContentPadding: Dp,
    onClearHistory: () -> Unit,
    onRemoveHistoryEntry: (SearchHistoryEntry) -> Unit,
    onSearchHistoryEntry: (SearchHistoryEntry) -> Unit,
    onRefreshHotKeywords: () -> Unit,
    onSelectHotKeyword: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val platformBadgeText = selectedPlatform?.localizedName() ?: "综合热榜"
    var confirmClear by remember { mutableStateOf(false) }
    var historyExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(history.size) {
        if (history.size <= 4 && historyExpanded) {
            historyExpanded = false
        }
    }
    if (confirmClear) {
        XMusicClearDialog(
            "清空搜索历史？", "将删除所有搜索记录，此操作无法撤销。",
            onDismiss = { confirmClear = false }, onConfirm = onClearHistory
        )
    }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(top = 4.dp, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        if (history.isNotEmpty()) {
            item(key = "history_section") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 32.dp)
                            .padding(bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "搜索历史",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            if (history.size > 4) {
                                Box(
                                    modifier = Modifier
                                        .height(30.dp)
                                        .clip(CircleShape)
                                        .clickable(role = Role.Button, onClick = { historyExpanded = !historyExpanded })
                                        .padding(horizontal = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (historyExpanded) "收起" else "展开 (${history.size})",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .height(30.dp)
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button, onClick = { confirmClear = true })
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "清空",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (!historyExpanded && history.size > 4) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            history.take(4).chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    pair.forEach { entry ->
                                        SearchHistoryChip(
                                            entry = entry,
                                            compactGrid = true,
                                            onSelect = { onSearchHistoryEntry(entry) },
                                            onRemove = { onRemoveHistoryEntry(entry) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (pair.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    } else {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            history.forEach { entry ->
                                SearchHistoryChip(
                                    entry = entry,
                                    compactGrid = false,
                                    onSelect = { onSearchHistoryEntry(entry) },
                                    onRemove = { onRemoveHistoryEntry(entry) }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (isHotLoading || hotKeywords.isNotEmpty()) {
            item(key = "hot_search_section") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 32.dp)
                            .padding(bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "热门搜索",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = platformBadgeText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Row(
                            modifier = Modifier
                                .height(30.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClick = onRefreshHotKeywords)
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = XMusicIcons.Refresh,
                                contentDescription = "刷新热门搜索",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "换一批",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (isHotLoading && hotKeywords.isEmpty()) {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                                .background(MaterialTheme.colorScheme.surface).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            repeat(7) { row ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    repeat(if (row < 3) 1 else 2) {
                                        Box(
                                            Modifier.weight(1f).height(34.dp).clip(RoundedCornerShape(10.dp))
                                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        val displayItems = hotKeywords.take(10)
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                                .background(MaterialTheme.colorScheme.surface).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            displayItems.take(3).forEachIndexed { index, item ->
                                HotKeywordCell(index + 1, item, { onSelectHotKeyword(item.keyword) }, Modifier.fillMaxWidth())
                            }
                            if (displayItems.size > 3) {
                                Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
                            }
                            displayItems.drop(3).chunked(2).forEachIndexed { rowIndex, pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    pair.forEachIndexed { colIndex, item ->
                                        val rank = rowIndex * 2 + colIndex + 4
                                        HotKeywordCell(
                                            rank = rank,
                                            item = item,
                                            onClick = { onSelectHotKeyword(item.keyword) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (pair.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HotKeywordCell(
    rank: Int,
    item: SearchHotKeyword,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isTop = rank <= 3
    Row(
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = rank.toString(),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = when (rank) {
                1 -> LocalFestivalSkin.current?.color("categorySelector.selectedText") ?: MaterialTheme.colorScheme.onPrimary
                2, 3 -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.width(if (isTop) 28.dp else 18.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(when (rank) {
                    1 -> MaterialTheme.colorScheme.primary
                    2, 3 -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.surface
                }).festivalSelection(rank == 1, RoundedCornerShape(9.dp)).padding(vertical = 4.dp)
        )
        Text(
            text = item.keyword,
            fontSize = 14.sp,
            fontWeight = if (isTop) FontWeight.SemiBold else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (!item.badge.isNullOrBlank()) {
            Text(
                text = item.badge!!,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
}

/**
 * 实时搜索联想词（Suggest）列表：首行直搜当前输入词，下方展示命中高亮联想词与填入按钮。
 */
@Composable
private fun SearchSuggestionsList(
    query: String,
    suggestions: List<String>,
    isLoading: Boolean,
    bottomContentPadding: Dp,
    onDirectSearch: () -> Unit,
    onSelectSuggestion: (String) -> Unit,
    onFillSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(top = 4.dp, bottom = bottomContentPadding)
    ) {
        item(key = "direct_search") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onDirectSearch)
                    .padding(horizontal = 4.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = XMusicIcons.Search,
                    contentDescription = null,
                    tint = primaryColor,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "搜索 “$query”",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = primaryColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            if (suggestions.isNotEmpty() || isLoading) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        itemsIndexed(
            items = suggestions,
            key = { idx, item -> "sug_${idx}_$item" }
        ) { idx, suggestion ->
            val annotated = remember(suggestion, query, primaryColor) {
                buildAnnotatedString {
                    val matchIndex = suggestion.indexOf(query, ignoreCase = true)
                    if (matchIndex < 0 || query.isEmpty()) {
                        append(suggestion)
                    } else {
                        append(suggestion.substring(0, matchIndex))
                        withStyle(SpanStyle(color = primaryColor, fontWeight = FontWeight.SemiBold)) {
                            append(suggestion.substring(matchIndex, matchIndex + query.length))
                        }
                        append(suggestion.substring(matchIndex + query.length))
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button) { onSelectSuggestion(suggestion) }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = XMusicIcons.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = annotated,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                IconButton(
                    onClick = { onFillSuggestion(suggestion) },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = XMusicIcons.NorthWest,
                        contentDescription = "将「$suggestion」填入搜索框",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            if (idx < suggestions.lastIndex) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        if (isLoading && suggestions.isEmpty()) {
            item(key = "suggest_loading") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = "正在联想相关搜索词...",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchHistoryChip(
    entry: SearchHistoryEntry,
    compactGrid: Boolean,
    onSelect: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val platformFull = entry.platform?.localizedName() ?: "聚合搜索"
    val platformShort = entry.platform?.localizedName()?.removeSuffix("音乐")
    Row(
        modifier = modifier
            .height(28.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .then(if (compactGrid) Modifier.weight(1f) else Modifier)
                .height(28.dp)
                .clickable(role = Role.Button, onClick = onSelect)
                .padding(start = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = entry.keyword,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (compactGrid) Modifier.weight(1f, fill = false) else Modifier.widthIn(max = 144.dp)
            )
            if (!platformShort.isNullOrEmpty()) {
                Text(
                    text = "· $platformShort",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
        Box(
            modifier = Modifier
                .size(width = 26.dp, height = 28.dp)
                .clip(CircleShape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = "删除搜索记录 ${entry.keyword}（$platformFull）",
                    onClick = onRemove
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = XMusicIcons.Close,
                contentDescription = "删除搜索记录 ${entry.keyword}（$platformFull）",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}
