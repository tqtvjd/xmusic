package com.xmusic.feature.discover

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.TrackRowPlayback
import com.xmusic.core.designsystem.component.XMusicCoverImage
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.component.XMusicRequestErrorState
import com.xmusic.core.designsystem.component.XMusicTrackRow
import com.xmusic.core.designsystem.component.XMusicTrackSkeletonList
import com.xmusic.core.designsystem.component.filterTracksLocally
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.Track
import kotlinx.coroutines.delay

/**
 * 歌单详情全屏二级页面：
 * 延伸至沉浸式状态栏的宽度适配顶置封面 + 柔和渐现多段深色渐变遮罩 +
 * 顶栏向左展开 50% 圆角搜索胶囊 + 默认 4 行可平滑展开简介与曲目分批呈现。
 */
@Composable
fun SongListDetailScreen(
    state: SongListDetailUiState,
    rowPlayback: TrackRowPlayback?,
    bottomContentPadding: Dp = 24.dp,
    searchOpen: Boolean = false,
    onSearchOpenChange: (Boolean) -> Unit = {},
    coverModifier: Modifier = Modifier,
    overlayLayerModifier: (Float) -> Modifier = { Modifier },
    isSharedTransitionActive: Boolean = false,
    isFavoriteSongList: Boolean = false,
    onToggleFavoriteSongList: (SongListItem) -> Unit = {},
    onImmersiveStatusBarChange: (Boolean) -> Unit = {},
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onPlayAll: () -> Unit,
    onTrackClick: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onPlayNext: (Track) -> Unit = onAddToQueue,
    onManageFavorite: ((Track) -> Unit)? = null,
    onSwitchSource: ((Track) -> Unit)? = null,
    favoriteCountProvider: (Track) -> Int = { 0 },
    modifier: Modifier = Modifier
) {
    val info = state.songList
    val detailKey = info?.let { "${it.platform.id}_${it.id}" }
    var searchQuery by remember(detailKey) { mutableStateOf("") }
    LaunchedEffect(searchOpen) {
        if (!searchOpen && searchQuery.isNotEmpty()) {
            searchQuery = ""
        }
    }
    val density = LocalDensity.current
    var heroRevealed by remember(detailKey) { mutableStateOf(false) }
    // 转场屏障：与 SharedTransitionScope.isTransitionActive 精确同帧同步，飞行期间不挂载骨架与曲目列表；
    // 封面自带透明内凹圆角底边，归位后直接透出下方列表背景并淡入播放全部按钮与曲目。
    var transitionSettled by remember(detailKey) { mutableStateOf(false) }
    LaunchedEffect(detailKey) {
        if (detailKey != null) {
            heroRevealed = true
        }
    }
    LaunchedEffect(detailKey, isSharedTransitionActive) {
        if (detailKey != null && !isSharedTransitionActive) {
            delay(32L)
            if (!isSharedTransitionActive) {
                transitionSettled = true
            }
        }
    }

    val filteredTracks = remember(state.tracks, searchOpen, searchQuery) {
        if (searchOpen) filterTracksLocally(state.tracks, searchQuery) else state.tracks
    }
    val listContentAlphaState = animateFloatAsState(
        targetValue = if (transitionSettled && !state.isLoading) 1f else 0f,
        animationSpec = tween(durationMillis = 200, easing = LinearOutSlowInEasing),
        label = "detailListAlpha"
    )

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val fontScale = density.fontScale.coerceAtLeast(1f)
    val heroBaseHeight = 284.dp + ((fontScale - 1f) * 80f).coerceAtLeast(0f).dp
    val heroMinHeight = heroBaseHeight + statusBarTop
    val defaultHeroHeightPx = remember(heroMinHeight, density) {
        with(density) { heroMinHeight.roundToPx() }
    }
    val topBarInsetPx = remember(statusBarTop, density) {
        with(density) { (statusBarTop + 48.dp + 20.dp).roundToPx() }
    }
    val stickyInsetPx = remember(statusBarTop, density) {
        with(density) { (statusBarTop + 48.dp - 2.dp).roundToPx() }
    }
    val minThresholdPx = remember(density) {
        with(density) { 120.dp.roundToPx() }
    }
    // 保留 State 对象并在 derivedStateOf 内延迟读取，避免简介展开动画期间每帧触发整页重组。
    val measuredHeroHeightState = remember(detailKey) { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val scrolled by remember(listState, defaultHeroHeightPx, topBarInsetPx, minThresholdPx) {
        derivedStateOf {
            val heroH = measuredHeroHeightState.intValue.takeIf { it > 0 } ?: defaultHeroHeightPx
            val threshold = (heroH - topBarInsetPx).coerceAtLeast(minThresholdPx)
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset >= threshold
        }
    }
    val showStickyPlayAll by remember(listState, defaultHeroHeightPx, stickyInsetPx, minThresholdPx) {
        derivedStateOf {
            val heroH = measuredHeroHeightState.intValue.takeIf { it > 0 } ?: defaultHeroHeightPx
            val threshold = (heroH - stickyInsetPx).coerceAtLeast(minThresholdPx)
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset >= threshold
        }
    }

    DisposableEffect(scrolled, info != null) {
        onImmersiveStatusBarChange(info != null && !scrolled)
        onDispose { onImmersiveStatusBarChange(false) }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomContentPadding),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (info != null) {
                    item(key = "hero") {
                        DetailImmersiveHero(
                            info = info,
                            heroMinHeight = heroMinHeight,
                            statusBarTop = statusBarTop,
                            revealed = heroRevealed,
                            coverModifier = coverModifier,
                            overlayLayerModifier = overlayLayerModifier,
                            onHeightMeasured = { heightPx ->
                                if (heightPx > 0 && heightPx != measuredHeroHeightState.intValue) {
                                    measuredHeroHeightState.intValue = heightPx
                                }
                            }
                        )
                    }

                    item(key = "actions") {
                        DetailPlayAllBar(
                            trackCount = state.tracks.size,
                            visible = transitionSettled && state.tracks.isNotEmpty() && !showStickyPlayAll,
                            animateEntrance = true,
                            topPadding = 0.dp,
                            onPlayAll = onPlayAll
                        )
                    }
                }

                if (!transitionSettled) {
                    item(key = "transition_placeholder") {
                        Spacer(modifier = Modifier.height(240.dp))
                    }
                } else if (state.isLoading) {
                    item(key = "loading") {
                        XMusicTrackSkeletonList(
                            count = 6,
                            modifier = Modifier.padding(horizontal = XMusicSpacing.lg)
                        )
                    }
                } else if (state.errorMessage != null) {
                    item(key = "error") {
                        Column(modifier = Modifier.padding(horizontal = XMusicSpacing.lg)) {
                            XMusicRequestErrorState(title = "歌单曲目加载失败", onRetry = onRetry)
                        }
                    }
                } else if (state.tracks.isEmpty()) {
                    item(key = "empty") {
                        XMusicEmptyState(
                            icon = XMusicIcons.TrackList,
                            title = "歌单暂无曲目",
                            description = "可以返回歌单广场查看其他歌单。",
                            modifier = Modifier.padding(horizontal = XMusicSpacing.lg)
                        )
                    }
                } else if (filteredTracks.isEmpty()) {
                    item(key = "filter_empty") {
                        XMusicEmptyState(
                            icon = XMusicIcons.Search,
                            title = "没有找到匹配的歌曲",
                            description = "试试其他歌名、歌手或专辑关键词。",
                            actionText = "清空搜索",
                            onAction = { searchQuery = "" },
                            modifier = Modifier.padding(horizontal = XMusicSpacing.lg)
                        )
                    }
                } else {
                    itemsIndexed(
                        items = filteredTracks,
                        key = { idx, t -> "${t.platform.id}_${t.id}_$idx" }
                    ) { index, track ->
                        XMusicTrackRow(
                            track = track,
                            index = index + 1,
                            playback = rowPlayback,
                            onClick = { onTrackClick(track) },
                            onAddToQueue = { onAddToQueue(track) },
                            onPlayNext = { onPlayNext(track) },
                            onManageFavorite = onManageFavorite?.let { callback -> { callback(track) } },
                            onSwitchSource = onSwitchSource?.let { callback -> { callback(track) } },
                            favoriteCategoryCount = favoriteCountProvider(track),
                            modifier = Modifier
                                .padding(horizontal = XMusicSpacing.lg)
                                .graphicsLayer { alpha = listContentAlphaState.value }
                        )
                    }
                }
            }

            // 顶栏 + 滚动吸顶播放全部栏（位于最上层，绝不遮挡首屏封面且自然避让状态栏）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
            ) {
                DetailImmersiveTopBar(
                    title = info?.name.orEmpty(),
                    revealed = heroRevealed,
                    scrolled = scrolled,
                    showSearch = state.isLoading || state.tracks.isNotEmpty(),
                    canOpenSearch = state.tracks.isNotEmpty(),
                    searchOpen = searchOpen,
                    searchQuery = searchQuery,
                    isFavorite = isFavoriteSongList,
                    showFavorite = info != null,
                    overlayModifier = overlayLayerModifier(3f),
                    onBack = {
                        if (searchOpen) {
                            onSearchOpenChange(false)
                            searchQuery = ""
                        } else {
                            onBack()
                        }
                    },
                    onOpenSearch = { onSearchOpenChange(true) },
                    onSearchQueryChange = { searchQuery = it },
                    onClearOrCloseSearch = {
                        if (searchQuery.isNotEmpty()) {
                            searchQuery = ""
                        } else {
                            onSearchOpenChange(false)
                        }
                    },
                    onToggleFavorite = { info?.let(onToggleFavoriteSongList) }
                )

                if (showStickyPlayAll && state.tracks.isNotEmpty()) {
                    DetailPlayAllBar(
                        trackCount = state.tracks.size,
                        visible = true,
                        animateEntrance = false,
                        onPlayAll = onPlayAll
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailImmersiveHero(
    info: SongListItem,
    heroMinHeight: Dp,
    statusBarTop: Dp,
    revealed: Boolean,
    coverModifier: Modifier,
    overlayLayerModifier: (Float) -> Modifier,
    onHeightMeasured: (Int) -> Unit
) {
    val playCountText = formatPlayCount(info.playCount)
    val density = LocalDensity.current
    val firstTierSlidePx = remember(density) { with(density) { 12.dp.toPx() } }
    val secondTierSlidePx = remember(density) { with(density) { 14.dp.toPx() } }
    var descExpanded by remember(info.platform, info.id) { mutableStateOf(false) }
    var canExpandDesc by remember(info.platform, info.id, info.description) { mutableStateOf(false) }
    val arrowRotationState = animateFloatAsState(
        targetValue = if (descExpanded) 180f else 0f,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "detailDescArrowRotation"
    )
    // 暗幕、两梯队文案均位于封面 Overlay 之上实时淡入，严格还原 H5 柔和渐现与轻盈上浮节奏。
    val scrimAlphaState = animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 280, delayMillis = 160, easing = LinearOutSlowInEasing),
        label = "detailScrimAlpha"
    )
    val primaryTierAlphaState = animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 260, delayMillis = 120, easing = DETAIL_EMPHASIZED_EASING),
        label = "detailPrimaryTierAlpha"
    )
    val primaryTierOffsetYState = animateFloatAsState(
        targetValue = if (revealed) 0f else firstTierSlidePx,
        animationSpec = tween(durationMillis = 300, delayMillis = 120, easing = DETAIL_EMPHASIZED_EASING),
        label = "detailPrimaryTierOffset"
    )
    val secondaryTierAlphaState = animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 280, delayMillis = 170, easing = DETAIL_EMPHASIZED_EASING),
        label = "detailSecondaryTierAlpha"
    )
    val secondaryTierOffsetYState = animateFloatAsState(
        targetValue = if (revealed) 0f else secondTierSlidePx,
        animationSpec = tween(durationMillis = 320, delayMillis = 170, easing = DETAIL_EMPHASIZED_EASING),
        label = "detailSecondaryTierOffset"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = heroMinHeight)
            .onSizeChanged { onHeightMeasured(it.height) }
    ) {
        // Layer 0：随暗幕柔和渐现的深色底，底部自带 20dp 内凹圆角裁切，展开超长简介后自然补充底部区域
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(DETAIL_HERO_BOTTOM_ARCH_SHAPE)
                .graphicsLayer { alpha = scrimAlphaState.value }
                .background(Color(0xFF0A0C10))
        )

        // Layer 1：宽度适配、顶边对齐状态栏的全宽封面；底部直接内凹裁切出 20dp 透明圆角，
        // 从转场第 0ms 起即天生呈现圆角，无需外部白色圆角条遮盖，彻底杜绝直角变圆角与交叉遮挡。
        Box(
            modifier = Modifier
                .matchParentSize()
                .then(coverModifier)
                .clip(DETAIL_HERO_BOTTOM_ARCH_SHAPE)
        ) {
            XMusicCoverImage(
                coverUrl = info.coverUrl,
                contentDescription = info.name,
                shape = RectangleShape,
                placeholderIconSize = 54.dp,
                borderWidth = 0.dp,
                enableCrossfade = false,
                placeholderMemoryCacheKey = info.coverUrl?.takeIf { it.isNotBlank() },
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(align = Alignment.Top, unbounded = true)
                    .aspectRatio(1f)
            )
        }

        // Layer 2：仅在标题及以下区域柔和渐现的底部暗幕（标题以上 0..32% 完全通透无遮罩），同享 20dp 内凹圆角裁切
        Box(
            modifier = Modifier
                .matchParentSize()
                .then(overlayLayerModifier(2f))
                .clip(DETAIL_HERO_BOTTOM_ARCH_SHAPE)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(align = Alignment.Top, unbounded = true)
                    .aspectRatio(1f)
                    .graphicsLayer { alpha = scrimAlphaState.value }
                    .background(DETAIL_HERO_SCRIM_BRUSH)
            )
        }

        // Layer 3：顶部锚定文案区（展开/收起副标题时，上方胶囊、标题、作者与前 4 行简介均纹丝不动）
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .heightIn(min = heroMinHeight)
                .then(overlayLayerModifier(2.5f))
                .padding(
                    start = XMusicSpacing.lg,
                    end = XMusicSpacing.lg,
                    top = statusBarTop + 96.dp,
                    bottom = if (canExpandDesc) 22.dp else 30.dp
                ),
            verticalArrangement = Arrangement.Top
        ) {
            Row(
                modifier = Modifier.graphicsLayer {
                    alpha = primaryTierAlphaState.value
                    translationY = primaryTierOffsetYState.value
                },
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (playCountText.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x750C0E12))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = XMusicIcons.Headphones,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = playCountText,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0x750C0E12))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = info.platform.displayName,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = info.name,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 20.sp,
                    lineHeight = 26.sp,
                    fontWeight = FontWeight.Bold,
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.42f),
                        offset = Offset(0f, 1.5f),
                        blurRadius = 6f
                    )
                ),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer {
                    alpha = primaryTierAlphaState.value
                    translationY = primaryTierOffsetYState.value
                }
            )

            val authorText = info.author.trim()
            if (authorText.isNotEmpty()) {
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = authorText,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.92f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.graphicsLayer {
                        alpha = secondaryTierAlphaState.value
                        translationY = secondaryTierOffsetYState.value
                    }
                )
            }

            val descText = remember(info.description) { formatSongListDescription(info.description) }
            if (descText.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = secondaryTierAlphaState.value
                            translationY = secondaryTierOffsetYState.value
                        },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = descText,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = Color.White.copy(alpha = 0.82f),
                        maxLines = if (descExpanded) Int.MAX_VALUE else 4,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { result ->
                            if (!descExpanded) {
                                val overflow = result.hasVisualOverflow
                                if (canExpandDesc != overflow) {
                                    canExpandDesc = overflow
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(
                                animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing)
                            )
                    )
                    if (canExpandDesc) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) { descExpanded = !descExpanded }
                                .semantics {
                                    contentDescription = if (descExpanded) "收起歌单简介" else "展开全部歌单简介"
                                }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(22.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x610C0E12))
                                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                                    .padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = XMusicIcons.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.90f),
                                    modifier = Modifier
                                        .size(14.dp)
                                        .graphicsLayer { rotationZ = arrowRotationState.value }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailImmersiveTopBar(
    title: String,
    revealed: Boolean,
    scrolled: Boolean,
    showSearch: Boolean,
    canOpenSearch: Boolean,
    searchOpen: Boolean,
    searchQuery: String,
    isFavorite: Boolean,
    showFavorite: Boolean,
    overlayModifier: Modifier,
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearOrCloseSearch: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val topBarDropPx = remember(density) { with(density) { (-28).dp.toPx() } }
    val topBarAlphaState = animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = tween(durationMillis = 260, delayMillis = 220, easing = LinearOutSlowInEasing),
        label = "detailTopBarAlpha"
    )
    val topBarOffsetYState = animateFloatAsState(
        targetValue = if (revealed) 0f else topBarDropPx,
        animationSpec = tween(durationMillis = 300, delayMillis = 220, easing = DETAIL_EMPHASIZED_EASING),
        label = "detailTopBarOffsetY"
    )
    val barBgState = animateColorAsState(
        targetValue = if (scrolled) colors.background else Color.Transparent,
        animationSpec = tween(200),
        label = "detailTopBarBg"
    )
    val navTitleAlphaState = animateFloatAsState(
        targetValue = if (scrolled && !searchOpen) 1f else 0f,
        animationSpec = tween(200),
        label = "detailNavTitleAlpha"
    )
    val iconBadgeColorState = animateColorAsState(
        targetValue = if (scrolled) Color.Transparent else Color(0x4D0C0E12),
        animationSpec = tween(200),
        label = "detailIconBadgeBg"
    )
    val iconTint = if (scrolled) colors.onSurface else Color.White
    val favTint = when {
        isFavorite && scrolled -> colors.primary
        isFavorite -> Color(0xFFFF6B7A)
        scrolled -> colors.onSurfaceVariant
        else -> Color.White
    }

    val searchExpandProgress by animateFloatAsState(
        targetValue = if (searchOpen) 1f else 0f,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "detailSearchExpand"
    )
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(searchOpen) {
        if (searchOpen) {
            delay(100L)
            focusRequester.requestFocus()
        } else {
            keyboard?.hide()
        }
    }

    // 静态外层容器承载实底背景与 Overlay 层级（不随入场位移，避免极速滚动露缝）；内部内容行执行自上而下轻盈淡入。
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(overlayModifier)
            .drawBehind { drawRect(barBgState.value) }
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = XMusicSpacing.sm)
                .graphicsLayer {
                    alpha = topBarAlphaState.value
                    translationY = topBarOffsetYState.value
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .drawBehind { drawRect(iconBadgeColorState.value) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = XMusicIcons.ArrowBack,
                        contentDescription = "返回",
                        tint = iconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 4.dp, end = 44.dp)
                        .graphicsLayer { alpha = navTitleAlphaState.value }
                )

                if (showSearch) {
                    val collapsedWidth = 36.dp
                    val pillWidth = collapsedWidth + (maxWidth - collapsedWidth).coerceAtLeast(0.dp) * searchExpandProgress
                    val fullyCollapsed = !searchOpen && searchExpandProgress <= 0.01f
                    val pillBgState = animateColorAsState(
                        targetValue = when {
                            scrolled && searchOpen -> colors.surfaceContainerHigh
                            scrolled -> Color.Transparent
                            searchOpen -> Color(0x850C0E12)
                            else -> Color(0x4D0C0E12)
                        },
                        animationSpec = tween(200),
                        label = "detailSearchPillBg"
                    )
                    val pillBorder by animateColorAsState(
                        targetValue = when {
                            !searchOpen -> Color.Transparent
                            scrolled -> colors.outlineVariant
                            else -> Color.White.copy(alpha = 0.22f)
                        },
                        animationSpec = tween(200),
                        label = "detailSearchPillBorder"
                    )
                    val searchContentColor = if (scrolled) colors.onSurface else Color.White
                    val searchHintColor = if (scrolled) colors.onSurfaceVariant else Color.White.copy(alpha = 0.72f)
                    val searchIconAlpha = if (canOpenSearch || searchOpen) 1f else 0.55f

                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .width(pillWidth.coerceAtLeast(48.dp))
                            .then(
                                if (fullyCollapsed) {
                                    Modifier
                                        .clip(CircleShape)
                                        .clickable(enabled = canOpenSearch, role = Role.Button, onClick = onOpenSearch)
                                } else {
                                    Modifier
                                }
                            ),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Row(
                            modifier = Modifier
                                .width(pillWidth)
                                .height(36.dp)
                                .clip(CircleShape)
                                .drawBehind { drawRect(pillBgState.value) }
                                .border(1.dp, pillBorder, CircleShape),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier.size(36.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = XMusicIcons.Search,
                                    contentDescription = if (searchOpen) null else "歌单内搜索",
                                    tint = (if (scrolled) colors.onSurfaceVariant else Color.White).copy(alpha = searchIconAlpha),
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            if (searchExpandProgress > 0.25f) {
                                val innerAlpha = ((searchExpandProgress - 0.25f) / 0.75f).coerceIn(0f, 1f)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .graphicsLayer { alpha = innerAlpha },
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (searchQuery.isEmpty()) {
                                        Text(
                                            text = "搜索歌名、歌手或专辑...",
                                            fontSize = 13.sp,
                                            color = searchHintColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = searchQuery,
                                        onValueChange = onSearchQueryChange,
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            fontSize = 13.sp,
                                            color = searchContentColor
                                        ),
                                        cursorBrush = SolidColor(if (scrolled) colors.primary else Color.White),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequester)
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(width = 44.dp, height = 36.dp)
                                        .graphicsLayer { alpha = innerAlpha }
                                        .clip(CircleShape)
                                        .clickable(role = Role.Button, onClick = onClearOrCloseSearch),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = XMusicIcons.Close,
                                        contentDescription = if (searchQuery.isNotEmpty()) "清空搜索" else "收起搜索",
                                        tint = if (scrolled) colors.onSurfaceVariant else Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showFavorite) {
                IconButton(onClick = onToggleFavorite, modifier = Modifier.size(48.dp)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .drawBehind { drawRect(iconBadgeColorState.value) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isFavorite) XMusicIcons.Favorite else XMusicIcons.FavoriteBorder,
                            contentDescription = if (isFavorite) "取消收藏歌单" else "收藏歌单",
                            tint = favTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailPlayAllBar(
    trackCount: Int,
    visible: Boolean,
    animateEntrance: Boolean = false,
    topPadding: Dp = 10.dp,
    onPlayAll: () -> Unit
) {
    val density = LocalDensity.current
    val slideOffsetPx = remember(density) { with(density) { 6.dp.toPx() } }
    var shown by remember(animateEntrance) { mutableStateOf(!animateEntrance && visible) }
    LaunchedEffect(visible, animateEntrance) {
        shown = visible
    }
    val barAlphaState = animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = if (animateEntrance) {
            tween(durationMillis = 280, easing = DETAIL_EMPHASIZED_EASING)
        } else {
            tween(durationMillis = 0)
        },
        label = "detailPlayAllAlpha"
    )
    val barOffsetYState = animateFloatAsState(
        targetValue = if (shown) 0f else slideOffsetPx,
        animationSpec = if (animateEntrance) {
            tween(durationMillis = 280, easing = DETAIL_EMPHASIZED_EASING)
        } else {
            tween(durationMillis = 0)
        },
        label = "detailPlayAllOffsetY"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(
                start = XMusicSpacing.lg,
                end = XMusicSpacing.lg,
                top = topPadding,
                bottom = 10.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (visible) {
            Button(
                onClick = onPlayAll,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp),
                modifier = Modifier
                    .height(40.dp)
                    .graphicsLayer {
                        alpha = barAlphaState.value
                        translationY = barOffsetYState.value
                    }
            ) {
                Icon(
                    imageVector = XMusicIcons.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "播放全部 ($trackCount)",
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "共 $trackCount 首",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.graphicsLayer {
                    alpha = barAlphaState.value
                    translationY = barOffsetYState.value
                }
            )
        } else {
            Spacer(modifier = Modifier.height(40.dp))
        }
    }
}

private val DETAIL_EMPHASIZED_EASING = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/**
 * 顶部沉浸式封面底部的透明内凹圆角形状：
 * 在底边向内裁切出半径为 [cornerRadius] 的圆角拱形，使下方列表背景自然呈现圆角卡片效果，
 * 且在共享封面飞行第 0ms 起即自带圆角，彻底避免“先直角后切圆角”与列表背景交叉遮挡。
 */
private class HeroBottomArchShape(private val cornerRadius: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { cornerRadius.toPx() }
            .coerceAtMost(size.width / 2f)
            .coerceAtMost(size.height / 2f)
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(0f, 0f)
            lineTo(w, 0f)
            lineTo(w, h)
            arcTo(
                rect = Rect(left = w - 2f * r, top = h - r, right = w, bottom = h + r),
                startAngleDegrees = 0f,
                sweepAngleDegrees = -90f,
                forceMoveTo = false
            )
            lineTo(r, h - r)
            arcTo(
                rect = Rect(left = 0f, top = h - r, right = 2f * r, bottom = h + r),
                startAngleDegrees = 270f,
                sweepAngleDegrees = -90f,
                forceMoveTo = false
            )
            close()
        }
        return Outline.Generic(path)
    }
}

private val DETAIL_HERO_BOTTOM_ARCH_SHAPE = HeroBottomArchShape(20.dp)

private val DETAIL_HERO_SCRIM_BRUSH = Brush.verticalGradient(
    0.00f to Color.Transparent,
    0.32f to Color.Transparent,
    0.48f to Color(0x520A0C10),
    0.68f to Color(0xBD0A0C10),
    0.86f to Color(0xEC0A0C10),
    1.00f to Color(0xFF0A0C10)
)

private val HTML_BR_REGEX = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
private val EXCESS_NEWLINES_REGEX = Regex("""\n{3,}""")

/**
 * 规范化歌单简介文本：将 `<br>` / `<br/>` / `<br />` 与 `\r\n` 统一转为 `\n`，并压缩过多空行。
 */
internal fun formatSongListDescription(raw: String): String {
    if (raw.isBlank()) return ""
    return raw
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace(HTML_BR_REGEX, "\n")
        .replace(EXCESS_NEWLINES_REGEX, "\n\n")
        .trim()
}
