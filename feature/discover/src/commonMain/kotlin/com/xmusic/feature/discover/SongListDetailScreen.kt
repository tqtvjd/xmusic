package com.xmusic.feature.discover

import com.xmusic.core.designsystem.component.AmbientParticleOverlay
import com.xmusic.core.designsystem.component.parseHexColorOrDefault
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.LocalSceneMotionGate
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.TrackRowPlayback
import com.xmusic.core.designsystem.component.XMusicCoverImage
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.component.XMusicPlayAllButton
import com.xmusic.core.designsystem.component.XMusicRequestErrorState
import com.xmusic.core.designsystem.component.XMusicTrackRow
import com.xmusic.core.designsystem.component.XMusicTrackSkeletonList
import com.xmusic.core.designsystem.component.filterTracksLocally
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.Track
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 歌单详情全屏二级页面：
 * 延伸至沉浸式状态栏的宽度适配顶置封面 + 柔和渐现多段深色渐变遮罩 +
 * 顶栏向左展开 50% 圆角搜索胶囊 + 默认 2 行可平滑展开简介与曲目分批呈现。
 */
@Composable
fun SongListDetailScreen(
    state: SongListDetailUiState,
    rowPlayback: TrackRowPlayback?,
    bottomContentPadding: Dp = 24.dp,
    closeSearchSignal: Int = 0,
    onSearchBackInterceptChange: (Boolean) -> Unit = {},
    isClosing: Boolean = false,
    isSharedTransitionActive: Boolean = false,
    onScrolledFarChange: (Boolean) -> Unit = {},
    isFavoriteSongList: Boolean = false,
    onToggleFavoriteSongList: (SongListItem) -> Unit = {},
    onImmersiveStatusBarChange: (Boolean) -> Unit = {},
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onPlayAll: (List<Track>) -> Unit,
    onTrackClick: (Track, List<Track>) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onPlayNext: (Track) -> Unit = onAddToQueue,
    onManageFavorite: ((Track) -> Unit)? = null,
    onSwitchSource: ((Track) -> Unit)? = null,
    favoriteCountProvider: (Track) -> Int = { 0 },
    modifier: Modifier = Modifier
) {
    val info = state.songList
    val detailKey = info?.let { "${it.platform.id}_${it.id}" }
    val showSearch = state.isLoading || state.tracks.isNotEmpty()
    // 歌单详情顶栏搜索默认收起，用户手动点放大镜展开；收起后保留筛选关键词并用圆点提示。
    var localSearchOpen by remember(detailKey) { mutableStateOf(false) }
    var searchQuery by remember(detailKey) { mutableStateOf("") }
    var searchFocused by remember(detailKey) { mutableStateOf(false) }
    var manualOpened by remember(detailKey) { mutableStateOf(false) }
    var focusRequestToken by remember(detailKey) { mutableIntStateOf(0) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    val effectiveSearchOpen = showSearch && localSearchOpen
    val hasSearchQuery = searchQuery.trim().isNotEmpty()
    val shouldInterceptBack = hasSearchQuery || searchFocused || manualOpened

    LaunchedEffect(showSearch) {
        if (!showSearch) {
            if (searchQuery.isNotEmpty()) searchQuery = ""
            searchFocused = false
            manualOpened = false
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        }
    }
    DisposableEffect(shouldInterceptBack) {
        onSearchBackInterceptChange(shouldInterceptBack)
        onDispose { onSearchBackInterceptChange(false) }
    }
    val density = LocalDensity.current
    var heroRevealed by remember(detailKey) { mutableStateOf(false) }
    // 转场屏障：Container Transform 展开期间延后挂载骨架与曲目列表，待容器接近到位后淡入播放全部栏与曲目。
    var transitionSettled by remember(detailKey) { mutableStateOf(false) }
    var sawActiveTransition by remember(detailKey) { mutableStateOf(false) }
    LaunchedEffect(detailKey) {
        if (detailKey != null) {
            heroRevealed = true
        }
    }
    LaunchedEffect(detailKey, isSharedTransitionActive) {
        if (detailKey == null) return@LaunchedEffect
        if (isSharedTransitionActive) {
            sawActiveTransition = true
            transitionSettled = false
        } else if (sawActiveTransition) {
            transitionSettled = true
        } else {
            delay(32L)
            if (!isSharedTransitionActive) {
                transitionSettled = true
            }
        }
    }
    var showLoadingSkeleton by remember(detailKey) { mutableStateOf(false) }
    LaunchedEffect(detailKey, transitionSettled, state.isLoading) {
        if (transitionSettled && state.isLoading) {
            delay(120L)
            showLoadingSkeleton = true
        } else {
            showLoadingSkeleton = false
        }
    }

    val filteredTracks = remember(state.tracks, searchQuery) {
        filterTracksLocally(state.tracks, searchQuery)
    }
    val totalDurationMinutes = remember(state.tracks) {
        if (state.tracks.isNotEmpty() && state.tracks.all { it.durationMs > 0L }) {
            ((state.tracks.sumOf { it.durationMs } + 30_000L) / 60_000L).coerceAtLeast(1L)
        } else {
            null
        }
    }
    val listContentAlphaState = animateFloatAsState(
        targetValue = if (transitionSettled && !state.isLoading) 1f else 0f,
        animationSpec = tween(durationMillis = 200, easing = LinearOutSlowInEasing),
        label = "detailListAlpha"
    )

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val fontScale = density.fontScale.coerceAtLeast(1f)
    val heroBaseHeight = 264.dp + ((fontScale - 1f) * 80f).coerceAtLeast(0f).dp
    val heroMinHeight = heroBaseHeight + statusBarTop
    val defaultHeroHeightPx = remember(heroMinHeight, density) {
        with(density) { heroMinHeight.roundToPx() }
    }
    val topBarBottomPx = remember(statusBarTop, density) {
        with(density) { (statusBarTop + 48.dp).roundToPx() }
    }
    val sheetOverlapPx = remember(density) {
        with(density) { 16.dp.roundToPx() }
    }
    val minSheetTravelPx = remember(density) {
        with(density) { 120.dp.toPx() }
    }
    val minFadeSpanPx = remember(density) {
        with(density) { 140.dp.toPx() }
    }
    val fadeEndMarginPx = remember(density) {
        with(density) { 6.dp.toPx() }
    }
    val minRadiusSpanPx = remember(density) {
        with(density) { 48.dp.toPx() }
    }
    val collapseThresholdPx = remember(density) {
        with(density) { 120.dp.roundToPx() }
    }
    // 简介展开态提升至外层：底层固定封面负责渲染与测量，滚动占位层承接按钮点击，避免滚动层拦截触控。
    var descExpanded by remember(detailKey, info?.description) { mutableStateOf(false) }
    var canExpandDesc by remember(detailKey, info?.description) { mutableStateOf(false) }
    // 保留 State 对象并在 derivedStateOf 内延迟读取，避免简介展开动画期间每帧触发整页重组。
    val measuredHeroHeightState = remember(detailKey) { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val descProgress = animateFloatAsState(
        targetValue = if (descExpanded) 1f else 0f,
        animationSpec = tween(if (descExpanded) 340 else DESC_CLOSE_MS, easing = FastOutSlowInEasing),
        label = "歌单简介展开"
    )
    // 直到收起完成才恢复固定封面和两行省略号。
    val moving by remember(descProgress) { derivedStateOf { descProgress.value > 0f } }
    val reading = descExpanded || moving
    val readingFadePx = with(density) { 40.dp.toPx() }
    // 切换不同歌单时立即回到顶部，避免沿用上一歌单滚动位置误触自动收起。
    LaunchedEffect(detailKey) {
        if (detailKey != null) {
            listState.scrollToItem(0)
        }
    }
    // 面板顶部从 (heroH - 16dp) 滑至顶栏底边 (topBarBottomPx) 的总行程
    val sheetTravelPxState = remember(defaultHeroHeightPx, sheetOverlapPx, topBarBottomPx, minSheetTravelPx) {
        derivedStateOf {
            val heroH = measuredHeroHeightState.intValue.takeIf { it > 0 } ?: defaultHeroHeightPx
            (heroH - sheetOverlapPx - topBarBottomPx).toFloat().coerceAtLeast(minSheetTravelPx)
        }
    }
    // 顶栏纯色背景随滑动距离连续淡入：上滑约 10% 行程即提前开始渐现，并在整段行程内平滑过渡至 100% 不透明。
    val topBarScrollProgressState = remember(listState, sheetTravelPxState, minFadeSpanPx, fadeEndMarginPx, reading, readingFadePx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else if (reading) {
                (listState.firstVisibleItemScrollOffset / readingFadePx).coerceIn(0f, 1f)
            } else {
                val travel = sheetTravelPxState.value
                val fadeStart = travel * 0.10f
                val fadeEnd = (travel - fadeEndMarginPx).coerceAtLeast(fadeStart + minFadeSpanPx)
                ((listState.firstVisibleItemScrollOffset - fadeStart) / (fadeEnd - fadeStart))
                    .coerceIn(0f, 1f)
            }
        }
    }
    // 底层固定封面信息随面板上滑柔和淡暗（0f -> 1f），增强遮盖景深感。
    val heroDimProgressState = remember(listState, sheetTravelPxState, reading) {
        derivedStateOf {
            if (reading) return@derivedStateOf 0f
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset / sheetTravelPxState.value).coerceIn(0f, 1f)
            }
        }
    }
    // 内容面板顶部圆角在后半程接近顶栏时从 20dp 平滑归零至 0dp，彻底杜绝圆角顶撞/拼接标题栏。
    val sheetCornerRadiusDpState = remember(listState, sheetTravelPxState, minRadiusSpanPx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                0f
            } else {
                val travel = sheetTravelPxState.value
                val start = travel * 0.62f
                val span = (travel * 0.38f).coerceAtLeast(minRadiusSpanPx)
                val t = ((listState.firstVisibleItemScrollOffset - start) / span).coerceIn(0f, 1f)
                20f * (1f - t)
            }
        }
    }
    val scrolled by remember(topBarScrollProgressState) {
        derivedStateOf { topBarScrollProgressState.value >= 0.55f }
    }
    // 直接对比列表内 actions 项的真实屏幕偏移与顶栏底边像素，实现 0px 错位无缝吸顶接管。
    val showStickyPlayAll by remember(listState, topBarBottomPx) {
        derivedStateOf {
            val actionsItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "actions" }
            if (actionsItem != null) {
                actionsItem.offset <= topBarBottomPx
            } else {
                listState.firstVisibleItemIndex >= 2
            }
        }
    }
    val isPastCollapse by remember(listState, collapseThresholdPx) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > collapseThresholdPx
        }
    }
    LaunchedEffect(isPastCollapse) {
        onScrolledFarChange(isPastCollapse)
    }

    // 响应系统返回键退出搜索活跃态（同步复位 searchFocused，杜绝节点移除时焦点回调缺失导致的返回键死锁）
    var handledCloseSignal by remember(detailKey) { mutableIntStateOf(closeSearchSignal) }
    LaunchedEffect(closeSearchSignal) {
        if (closeSearchSignal != handledCloseSignal) {
            handledCloseSignal = closeSearchSignal
            searchQuery = ""
            searchFocused = false
            focusManager.clearFocus(force = true)
            keyboard?.hide()
            if (manualOpened || isPastCollapse) {
                manualOpened = false
                localSearchOpen = false
            }
        }
    }

    DisposableEffect(scrolled, info != null) {
        onImmersiveStatusBarChange(info != null && !scrolled)
        onDispose { onImmersiveStatusBarChange(false) }
    }

    val sheetBackgroundColor = MaterialTheme.colorScheme.background
    val bodyAlphaState = animateFloatAsState(
        targetValue = if (isClosing) 0f else 1f,
        animationSpec = tween(durationMillis = if (isClosing) 90 else 0, easing = LinearOutSlowInEasing),
        label = "detailBodyAlpha"
    )

    Surface(
        color = if (isClosing) Color.Transparent else sheetBackgroundColor,
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
        ) {
            // Layer 1：固定沉浸封面底层（不随列表上滑，由下方圆角内容面板整体上滑慢慢遮盖）
            if (info != null) {
                DetailImmersiveHero(
                    info = info,
                    heroMinHeight = heroMinHeight,
                    statusBarTop = statusBarTop,
                    revealed = heroRevealed,
                    isClosing = isClosing,
                    reading = reading,
                    progress = descProgress,
                    canExpandDesc = canExpandDesc,
                    heroDimProgressState = heroDimProgressState,
                    onCanExpandDescChange = { canExpandDesc = it },
                    onHeightMeasured = { heightPx ->
                        if (heightPx > 0 && heightPx != measuredHeroHeightState.intValue) {
                            measuredHeroHeightState.intValue = heightPx
                        }
                    },
                    // 展开时正文和点击热区随列表一同移动，超出视口的段落仍可阅读。
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .layout { measurable, constraints ->
                            val hero = measurable.measure(constraints.copy(maxHeight = Int.MAX_VALUE))
                            val height = minOf(hero.height, constraints.maxHeight)
                            layout(hero.width, height) {
                                val offset = when {
                                    !reading -> 0
                                    listState.firstVisibleItemIndex == 0 -> listState.firstVisibleItemScrollOffset
                                    else -> hero.height
                                }
                                hero.placeRelative(0, -offset)
                            }
                        }
                )
            }

            // Layer 2：透明滚动层（顶部留出透明封面视窗，下方为整体上滑的实底圆角内容面板）
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = bodyAlphaState.value },
                contentPadding = PaddingValues(bottom = 0.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                if (info != null) {
                    item(key = "hero_spacer", contentType = "hero_spacer") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .layout { measurable, constraints ->
                                    val heroH = measuredHeroHeightState.intValue.takeIf { it > 0 }
                                        ?: defaultHeroHeightPx
                                    val targetH = (heroH - sheetOverlapPx)
                                        .coerceAtLeast(0)
                                        .coerceIn(constraints.minHeight, constraints.maxHeight)
                                    val placeable = measurable.measure(
                                        constraints.copy(minHeight = targetH, maxHeight = targetH)
                                    )
                                    layout(placeable.width, placeable.height) {
                                        placeable.placeRelative(0, 0)
                                    }
                                }
                        ) {
                            // 仅在顶部未滚动遮盖时提供透明点击热区，视觉按钮固定在底层封面内并随面板上滑自然被遮盖。
                            if (canExpandDesc) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .padding(bottom = 8.dp)
                                        .size(width = 96.dp, height = 64.dp)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            role = Role.Button
                                        ) {
                                            if (descExpanded && listState.firstVisibleItemScrollOffset > 0) {
                                                scope.launch {
                                                    listState.animateScrollBy(
                                                        -listState.firstVisibleItemScrollOffset.toFloat(),
                                                        tween(DESC_CLOSE_MS, easing = FastOutSlowInEasing)
                                                    )
                                                }
                                            }
                                            descExpanded = !descExpanded
                                        }
                                        .semantics {
                                            contentDescription = if (descExpanded) "收起歌单简介" else "展开全部歌单简介"
                                        }
                                )
                            }
                        }
                    }

                    item(key = "actions", contentType = "actions") {
                        DetailPlayAllBar(
                            totalCount = state.tracks.size,
                            filteredCount = filteredTracks.size,
                            totalDurationMinutes = totalDurationMinutes,
                            hasQuery = hasSearchQuery,
                            visible = transitionSettled && state.tracks.isNotEmpty(),
                            animateEntrance = true,
                            isStuck = false,
                            topPadding = 12.dp,
                            bottomPadding = 8.dp,
                            topCornerRadiusDpState = sheetCornerRadiusDpState,
                            onPlayAll = { if (filteredTracks.isNotEmpty()) onPlayAll(filteredTracks) }
                        )
                    }
                }

                if (!transitionSettled) {
                    item(key = "transition_placeholder", contentType = "placeholder") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillParentMaxHeight()
                                .background(sheetBackgroundColor)
                        )
                    }
                } else if (state.isLoading) {
                    item(key = "loading", contentType = "loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(sheetBackgroundColor)
                                .padding(horizontal = XMusicSpacing.lg)
                        ) {
                            if (showLoadingSkeleton) {
                                XMusicTrackSkeletonList(count = 6)
                            } else {
                                Spacer(modifier = Modifier.fillParentMaxHeight())
                            }
                        }
                    }
                } else if (state.errorMessage != null) {
                    item(key = "error", contentType = "error") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(sheetBackgroundColor)
                                .padding(horizontal = XMusicSpacing.lg)
                        ) {
                            XMusicRequestErrorState(title = "歌单曲目加载失败", onRetry = onRetry)
                        }
                    }
                } else if (state.tracks.isEmpty()) {
                    item(key = "empty", contentType = "empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(sheetBackgroundColor)
                                .padding(horizontal = XMusicSpacing.lg)
                        ) {
                            XMusicEmptyState(
                                icon = XMusicIcons.TrackList,
                                title = "歌单暂无曲目",
                                description = "可以返回歌单广场查看其他歌单。"
                            )
                        }
                    }
                } else if (filteredTracks.isEmpty()) {
                    item(key = "filter_empty", contentType = "empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(sheetBackgroundColor)
                                .padding(horizontal = XMusicSpacing.lg)
                        ) {
                            XMusicEmptyState(
                                icon = XMusicIcons.Search,
                                title = "没有找到匹配的歌曲",
                                description = "试试其他歌名、歌手或专辑关键词。",
                                actionText = "清空搜索",
                                onAction = { searchQuery = "" }
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = filteredTracks,
                        key = { idx, t -> "${t.platform.id}_${t.id}_$idx" },
                        contentType = { _, _ -> "track" }
                    ) { index, track ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(sheetBackgroundColor)
                                .padding(horizontal = XMusicSpacing.lg, vertical = 1.dp)
                        ) {
                            XMusicTrackRow(
                                track = track,
                                index = index + 1,
                                playback = rowPlayback,
                                onClick = { onTrackClick(track, filteredTracks) },
                                onAddToQueue = { onAddToQueue(track) },
                                onPlayNext = { onPlayNext(track) },
                                onManageFavorite = onManageFavorite?.let { callback -> { callback(track) } },
                                onSwitchSource = onSwitchSource?.let { callback -> { callback(track) } },
                                favoriteCategoryCount = favoriteCountProvider(track),
                                modifier = Modifier.graphicsLayer { alpha = listContentAlphaState.value }
                            )
                        }
                    }
                }

                // 实底尾部垫片：曲目较少时保证下方纯色底完整兜底，绝不透出底层固定封面
                item(key = "sheet_bottom_pad", contentType = "spacer") {
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(bottomContentPadding + navigationBarBottom + 160.dp)
                            .background(sheetBackgroundColor)
                    )
                }
            }

            // Layer 3：顶栏 + 滚动吸顶播放全部栏（永远位于最顶层，面板圆角绝不盖住标题栏）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
            ) {
                DetailImmersiveTopBar(
                    title = info?.name.orEmpty(),
                    revealed = heroRevealed,
                    isClosing = isClosing,
                    scrollProgressState = topBarScrollProgressState,
                    scrolled = scrolled,
                    showSearch = showSearch,
                    canOpenSearch = state.tracks.isNotEmpty(),
                    searchOpen = effectiveSearchOpen,
                    searchQuery = searchQuery,
                    focusRequestToken = focusRequestToken,
                    isFavorite = isFavoriteSongList,
                    showFavorite = info != null,
                    onBack = {
                        searchFocused = false
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                        onBack()
                    },
                    onOpenSearch = {
                        if (isPastCollapse) manualOpened = true
                        localSearchOpen = true
                        focusRequestToken++
                    },
                    onSearchQueryChange = { searchQuery = it },
                    onSearchFocusChange = { focused -> searchFocused = focused },
                    onClearOrCloseSearch = {
                        if (searchQuery.isNotEmpty()) {
                            searchQuery = ""
                            focusRequestToken++
                        } else {
                            manualOpened = false
                            localSearchOpen = false
                            focusManager.clearFocus(force = true)
                            keyboard?.hide()
                        }
                    },
                    onToggleFavorite = { info?.let(onToggleFavoriteSongList) }
                )

                if (showStickyPlayAll && state.tracks.isNotEmpty()) {
                    Box(modifier = Modifier.graphicsLayer { alpha = bodyAlphaState.value }) {
                        DetailPlayAllBar(
                            totalCount = state.tracks.size,
                            filteredCount = filteredTracks.size,
                            totalDurationMinutes = totalDurationMinutes,
                            hasQuery = hasSearchQuery,
                            visible = true,
                            animateEntrance = false,
                            isStuck = true,
                            topPadding = 12.dp,
                            bottomPadding = 8.dp,
                            topCornerRadiusDpState = null,
                            onPlayAll = { if (filteredTracks.isNotEmpty()) onPlayAll(filteredTracks) }
                        )
                    }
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
    isClosing: Boolean,
    reading: Boolean,
    progress: androidx.compose.runtime.State<Float>,
    canExpandDesc: Boolean,
    heroDimProgressState: androidx.compose.runtime.State<Float>,
    onCanExpandDescChange: (Boolean) -> Unit,
    onHeightMeasured: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val playCountText = formatPlayCount(info.playCount)
    val closingAlphaState = animateFloatAsState(
        targetValue = if (isClosing) 0f else 1f,
        animationSpec = tween(durationMillis = if (isClosing) 85 else 0, easing = LinearOutSlowInEasing),
        label = "detailHeroClosingAlpha"
    )
    val veil = if (LocalFestivalSkin.current != null) lerp(Color.Black, MaterialTheme.colorScheme.primary, .18f) else null
    val scrimBottomColor = veil ?: DETAIL_HERO_DARK_BASE
    val fadeHeight = with(LocalDensity.current) { heroMinHeight.toPx() }
    val scrim = remember(veil, fadeHeight) {
        if (veil == null) detailHeroScrim(fadeHeight) else Brush.verticalGradient(
            0f to veil.copy(alpha = .66f), .30f to veil.copy(alpha = 0f),
            .48f to veil.copy(alpha = .36f), .68f to veil.copy(alpha = .78f), .96f to veil,
            endY = fadeHeight
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = heroMinHeight)
            .onSizeChanged { onHeightMeasured(it.height) }
    ) {
        // Layer 0：展开超长简介时兜底底部区域，与遮罩底色一致；退场清场时隐去避免黑底残留
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { alpha = closingAlphaState.value }
                .background(scrimBottomColor)
        )

        // Layer 1：宽度适配、顶边对齐状态栏的全宽固定封面；退场时取消裁切，无抖动释放完整 1:1 封面。
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { clip = !isClosing }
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

        // 渐变止点固定，画布覆盖全部简介，止点之后由画刷延续不透明末色。
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { alpha = closingAlphaState.value }
                .background(scrim)
        )

        val detailSkin = LocalFestivalSkin.current
        val detailMotionGate = LocalSceneMotionGate.current
        val detailAmbient = detailSkin?.scenes?.ambientOverlay
        if (detailAmbient != null &&
            detailAmbient.preset != "none" &&
            "playlistDetail" in detailAmbient.targets
        ) {
            AmbientParticleOverlay(
                preset = detailAmbient.preset,
                active = detailMotionGate.animationsAllowed && revealed && !isClosing,
                tintColor = parseHexColorOrDefault(detailAmbient.color, Color.White),
                visible = revealed && !isClosing,
                modifier = Modifier.matchParentSize()
            )
        }

        // Layer 3：底部锚定文案区（无入场动画；随面板上滑柔和淡暗，增强纵深遮盖感）
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .heightIn(min = heroMinHeight)
                .graphicsLayer {
                    alpha = closingAlphaState.value * (1f - 0.55f * heroDimProgressState.value)
                }
                .padding(
                    start = XMusicSpacing.lg,
                    end = XMusicSpacing.lg,
                    top = statusBarTop + 68.dp,
                    bottom = 26.dp
                ),
            verticalArrangement = Arrangement.Bottom
        ) {
            Row(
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
                overflow = TextOverflow.Ellipsis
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
                    overflow = TextOverflow.Ellipsis
                )
            }

            val rawDescText = remember(info.description) { formatSongListDescription(info.description) }
            val descText = remember(rawDescText, info.name, info.author) {
                if (isDuplicateSongListDescription(rawDescText, info.name, info.author)) "" else rawDescText
            }
            if (descText.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                val collapsed = !reading
                val collapsedHeight = remember(descText) { mutableIntStateOf(0) }
                Text(
                    text = descText,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = Color.White.copy(alpha = 0.82f),
                    maxLines = if (collapsed) 2 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { result ->
                        if (collapsed) {
                            collapsedHeight.intValue = result.size.height
                            if (canExpandDesc != result.hasVisualOverflow) {
                                onCanExpandDescChange(result.hasVisualOverflow)
                            }
                        } else if (result.lineCount >= 2) {
                            collapsedHeight.intValue = result.getLineBottom(1).roundToInt()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clipToBounds()
                        .layout { measurable, constraints ->
                            val text = measurable.measure(constraints)
                            val height = detailDescHeight(collapsedHeight.intValue, text.height, progress.value)
                            layout(text.width, height) { text.placeRelative(0, 0) }
                        }
                )
                if (canExpandDesc) {
                    DetailDescToggleVisual(progress, Modifier.align(Alignment.CenterHorizontally))
                }
            }
        }
    }
}

internal fun detailDescHeight(collapsed: Int, full: Int, progress: Float): Int {
    val start = collapsed.coerceIn(0, full)
    return start + ((full - start) * progress.coerceIn(0f, 1f)).roundToInt()
}

@Composable
private fun DetailDescToggleVisual(
    progress: androidx.compose.runtime.State<Float>,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .padding(top = 6.dp, bottom = 4.dp, start = 12.dp, end = 12.dp),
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
                    .graphicsLayer { rotationZ = 180f * progress.value }
            )
        }
    }
}

@Composable
private fun DetailImmersiveTopBar(
    title: String,
    revealed: Boolean,
    isClosing: Boolean,
    scrollProgressState: androidx.compose.runtime.State<Float>,
    scrolled: Boolean,
    showSearch: Boolean,
    canOpenSearch: Boolean,
    searchOpen: Boolean,
    searchQuery: String,
    focusRequestToken: Int,
    isFavorite: Boolean,
    showFavorite: Boolean,
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchFocusChange: (Boolean) -> Unit,
    onClearOrCloseSearch: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val topBarDropPx = remember(density) { with(density) { (-16).dp.toPx() } }
    val topBarAlphaState = animateFloatAsState(
        targetValue = if (revealed && !isClosing) 1f else 0f,
        animationSpec = if (isClosing) {
            tween(durationMillis = 85, easing = LinearOutSlowInEasing)
        } else {
            tween(durationMillis = 200, delayMillis = 140, easing = LinearOutSlowInEasing)
        },
        label = "detailTopBarAlpha"
    )
    val topBarOffsetYState = animateFloatAsState(
        targetValue = if (revealed || isClosing) 0f else topBarDropPx,
        animationSpec = tween(durationMillis = 240, delayMillis = 140, easing = DETAIL_EMPHASIZED_EASING),
        label = "detailTopBarOffsetY"
    )
    val searchClosedAlphaState = animateFloatAsState(
        targetValue = if (searchOpen) 0f else 1f,
        animationSpec = tween(180),
        label = "detailNavTitleSearchGate"
    )
    val collapsedFavTint = if (isFavorite) Color(0xFFFF6B7A) else Color.White
    val expandedFavTint = if (isFavorite) colors.primary else colors.onSurfaceVariant

    // 静态外层容器承载跟随滑动距离渐现的实底背景；Draw 阶段读取进度避免多余布局。
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val bgAlpha = scrollProgressState.value * topBarAlphaState.value
                if (bgAlpha > 0.001f) {
                    drawRect(colors.background.copy(alpha = bgAlpha))
                }
            }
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
                        .drawBehind {
                            val badgeAlpha = 0.30f * (1f - scrollProgressState.value)
                            if (badgeAlpha > 0.005f) {
                                drawRect(Color(0xFF0C0E12).copy(alpha = badgeAlpha))
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = XMusicIcons.ArrowBack,
                        contentDescription = "返回",
                        tint = Color.White,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { alpha = 1f - scrollProgressState.value }
                    )
                    Icon(
                        imageVector = XMusicIcons.ArrowBack,
                        contentDescription = null,
                        tint = colors.onSurface,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { alpha = scrollProgressState.value }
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
                        .graphicsLayer {
                            val scrollReveal = ((scrollProgressState.value - 0.50f) / 0.50f).coerceIn(0f, 1f)
                            alpha = scrollReveal * searchClosedAlphaState.value
                        }
                )

                if (showSearch) {
                    DetailSearchPill(
                        maxAvailableWidth = maxWidth,
                        scrolled = scrolled,
                        canOpenSearch = canOpenSearch,
                        searchOpen = searchOpen,
                        searchQuery = searchQuery,
                        focusRequestToken = focusRequestToken,
                        onOpenSearch = onOpenSearch,
                        onSearchQueryChange = onSearchQueryChange,
                        onSearchFocusChange = onSearchFocusChange,
                        onClearOrCloseSearch = onClearOrCloseSearch
                    )
                }
            }

            if (showFavorite) {
                IconButton(onClick = onToggleFavorite, modifier = Modifier.size(48.dp)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .drawBehind {
                                val badgeAlpha = 0.30f * (1f - scrollProgressState.value)
                                if (badgeAlpha > 0.005f) {
                                    drawRect(Color(0xFF0C0E12).copy(alpha = badgeAlpha))
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isFavorite) XMusicIcons.Favorite else XMusicIcons.FavoriteBorder,
                            contentDescription = if (isFavorite) "取消收藏歌单" else "收藏歌单",
                            tint = collapsedFavTint,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer { alpha = 1f - scrollProgressState.value }
                        )
                        Icon(
                            imageVector = if (isFavorite) XMusicIcons.Favorite else XMusicIcons.FavoriteBorder,
                            contentDescription = null,
                            tint = expandedFavTint,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer { alpha = scrollProgressState.value }
                        )
                    }
                }
            }
        }
    }
}

/**
 * 独立隔离的顶栏圆角搜索胶囊：
 * 展开进度与边框颜色均以 `State` 保留并在 Layout / Draw 阶段（`Modifier.layout` / `drawWithContent` /
 * `graphicsLayer`）延迟读取，260ms 自动收起与恢复动画期间仅在边界翻转时重组，确保高帧率惯性滚动零卡顿。
 */
@Composable
private fun DetailSearchPill(
    maxAvailableWidth: Dp,
    scrolled: Boolean,
    canOpenSearch: Boolean,
    searchOpen: Boolean,
    searchQuery: String,
    focusRequestToken: Int,
    onOpenSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchFocusChange: (Boolean) -> Unit,
    onClearOrCloseSearch: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    var isFocused by remember { mutableStateOf(false) }
    val searchExpandProgressState = animateFloatAsState(
        targetValue = if (searchOpen) 1f else 0f,
        animationSpec = tween(260, easing = FastOutSlowInEasing),
        label = "detailSearchExpand"
    )
    val fullyCollapsed by remember(searchOpen) {
        derivedStateOf { !searchOpen && searchExpandProgressState.value <= 0.01f }
    }
    val showExpandedInner by remember {
        derivedStateOf { searchExpandProgressState.value > 0.25f }
    }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    // 仅在用户主动点放大镜或清空时请求焦点，默认展开与滑回自动展开绝不抢焦点弹键盘。
    LaunchedEffect(focusRequestToken) {
        if (focusRequestToken > 0 && searchOpen) {
            delay(80L)
            runCatching { focusRequester.requestFocus() }
        }
    }
    LaunchedEffect(searchOpen) {
        if (!searchOpen) {
            if (isFocused) {
                isFocused = false
                onSearchFocusChange(false)
            }
            keyboard?.hide()
        }
    }

    val collapsedWidthPx = remember(density) { with(density) { 36.dp.roundToPx() } }
    val minTouchWidthPx = remember(density) { with(density) { 48.dp.roundToPx() } }
    val maxWidthPx = remember(maxAvailableWidth, density) {
        with(density) { maxAvailableWidth.roundToPx() }.coerceAtLeast(collapsedWidthPx)
    }
    val pillBgState = animateColorAsState(
        targetValue = when {
            scrolled && searchOpen && isFocused -> colors.surface
            scrolled && searchOpen -> colors.surfaceContainerHigh
            scrolled -> Color.Transparent
            searchOpen && isFocused -> Color(0x8F0C0E12)
            searchOpen -> Color(0x6B0C0E12)
            else -> Color(0x4D0C0E12)
        },
        animationSpec = tween(180),
        label = "detailSearchPillBg"
    )
    val pillBorderState = animateColorAsState(
        targetValue = when {
            !searchOpen -> Color.Transparent
            scrolled && isFocused -> colors.primary
            scrolled -> colors.outlineVariant
            isFocused -> Color.White.copy(alpha = 0.54f)
            else -> Color.White.copy(alpha = 0.22f)
        },
        animationSpec = tween(180),
        label = "detailSearchPillBorder"
    )
    val searchContentColor = if (scrolled) colors.onSurface else Color.White
    val searchHintColor = if (scrolled) colors.onSurfaceVariant else Color.White.copy(alpha = 0.76f)
    val searchIconAlpha = if (canOpenSearch || searchOpen) 1f else 0.55f

    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .layout { measurable, constraints ->
                val progress = searchExpandProgressState.value.coerceIn(0f, 1f)
                val targetW = (collapsedWidthPx + ((maxWidthPx - collapsedWidthPx) * progress).toInt())
                    .coerceAtLeast(minTouchWidthPx)
                    .coerceAtMost(constraints.maxWidth)
                val placeable = measurable.measure(
                    constraints.copy(minWidth = targetW, maxWidth = targetW)
                )
                layout(placeable.width, placeable.height) {
                    placeable.placeRelative(0, 0)
                }
            }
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
                .layout { measurable, constraints ->
                    val progress = searchExpandProgressState.value.coerceIn(0f, 1f)
                    val pillW = (collapsedWidthPx + ((maxWidthPx - collapsedWidthPx) * progress).toInt())
                        .coerceIn(collapsedWidthPx, constraints.maxWidth)
                    val placeable = measurable.measure(
                        constraints.copy(minWidth = pillW, maxWidth = pillW)
                    )
                    layout(placeable.width, placeable.height) {
                        placeable.placeRelative(0, 0)
                    }
                }
                .heightIn(min = 36.dp)
                .clip(CircleShape)
                .drawBehind { drawRect(pillBgState.value) }
                .drawWithContent {
                    drawContent()
                    val borderColor = pillBorderState.value
                    if (borderColor.alpha > 0f) {
                        val strokePx = 1.5.dp.toPx()
                        val half = strokePx / 2f
                        val radius = size.height / 2f
                        drawRoundRect(
                            color = borderColor,
                            topLeft = Offset(half, half),
                            size = Size(size.width - strokePx, size.height - strokePx),
                            cornerRadius = CornerRadius(radius, radius),
                            style = Stroke(width = strokePx)
                        )
                    }
                },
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
                if (fullyCollapsed && searchQuery.trim().isNotEmpty()) {
                    androidx.compose.foundation.Canvas(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 5.dp, end = 5.dp)
                            .size(8.dp)
                    ) {
                        drawCircle(if (scrolled) colors.background else Color(0xFF1A1C22))
                        drawCircle(colors.primary, radius = size.minDimension / 2f - 1.5.dp.toPx())
                    }
                }
            }

            if (showExpandedInner) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 6.dp)
                        .graphicsLayer {
                            alpha = ((searchExpandProgressState.value - 0.25f) / 0.75f).coerceIn(0f, 1f)
                        },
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
                        enabled = canOpenSearch,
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
                            .onFocusChanged { focusState ->
                                if (isFocused != focusState.isFocused) {
                                    isFocused = focusState.isFocused
                                    onSearchFocusChange(focusState.isFocused)
                                }
                            }
                            .semantics { contentDescription = "歌单内搜索" }
                    )
                }

                // 加载中禁用关闭按钮，避免用户误点导致加载完成后搜索栏保持收起态
                if (canOpenSearch) {
                    Box(
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 36.dp)
                            .graphicsLayer {
                                alpha = ((searchExpandProgressState.value - 0.25f) / 0.75f).coerceIn(0f, 1f)
                            }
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
                } else {
                    Spacer(modifier = Modifier.width(12.dp))
                }
            }
        }
    }
}

@Composable
private fun DetailPlayAllBar(
    totalCount: Int,
    filteredCount: Int,
    totalDurationMinutes: Long? = null,
    hasQuery: Boolean,
    visible: Boolean,
    animateEntrance: Boolean = false,
    isStuck: Boolean = false,
    topPadding: Dp = 12.dp,
    bottomPadding: Dp = 8.dp,
    topCornerRadiusDpState: androidx.compose.runtime.State<Float>? = null,
    onPlayAll: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val sheetBgPath = remember { Path() }
    var shown by remember(animateEntrance) { mutableStateOf(!animateEntrance && visible) }
    LaunchedEffect(visible, animateEntrance) {
        shown = visible
    }
    val barAlphaState = animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = if (animateEntrance) {
            tween(durationMillis = 200, easing = LinearOutSlowInEasing)
        } else {
            tween(durationMillis = 0)
        },
        label = "detailPlayAllAlpha"
    )
    val playLabel = if (hasQuery) "播放匹配" else "播放全部"

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val showDuration = !hasQuery && totalDurationMinutes != null && maxWidth >= 300.dp
        val countLabel = when {
            hasQuery -> "匹配 $filteredCount / $totalCount 首"
            showDuration -> "共 $totalCount 首 · 约 $totalDurationMinutes 分钟"
            else -> "共 $totalCount 首"
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind {
                    val radiusPx = (topCornerRadiusDpState?.value ?: 0f).dp.toPx()
                    if (radiusPx > 0.5f) {
                        sheetBgPath.rewind()
                        sheetBgPath.addRoundRect(
                            RoundRect(
                                left = 0f,
                                top = 0f,
                                right = size.width,
                                bottom = size.height,
                                topLeftCornerRadius = CornerRadius(radiusPx, radiusPx),
                                topRightCornerRadius = CornerRadius(radiusPx, radiusPx),
                                bottomRightCornerRadius = CornerRadius.Zero,
                                bottomLeftCornerRadius = CornerRadius.Zero
                            )
                        )
                        drawPath(sheetBgPath, color = colors.background)
                    } else {
                        drawRect(colors.background)
                    }
                    if (isStuck) {
                        val strokePx = 1.dp.toPx()
                        drawLine(
                            color = colors.outlineVariant,
                            start = Offset(0f, size.height - strokePx / 2f),
                            end = Offset(size.width, size.height - strokePx / 2f),
                            strokeWidth = strokePx
                        )
                    }
                }
                .padding(
                    start = XMusicSpacing.lg,
                    end = XMusicSpacing.lg,
                    top = topPadding,
                    bottom = bottomPadding
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (visible) {
                XMusicPlayAllButton(
                    label = playLabel,
                    onClick = onPlayAll,
                    enabled = filteredCount > 0,
                    modifier = Modifier.graphicsLayer {
                        alpha = barAlphaState.value
                    }
                )
                Text(
                    text = countLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            alpha = barAlphaState.value
                        }
                )
            } else {
                Spacer(modifier = Modifier.height(36.dp))
            }
        }
    }
}

private fun normalizeDescForCompare(text: String): String =
    text.lowercase().replace(Regex("[\\s\\p{Punct}，。！？、：；“”‘’（）【】《》·—…]+"), "")

private fun isDuplicateSongListDescription(desc: String, title: String, author: String): Boolean {
    val normDesc = normalizeDescForCompare(desc)
    if (normDesc.isEmpty()) return true
    val normTitle = normalizeDescForCompare(title)
    val normAuthor = normalizeDescForCompare(author)
    return normDesc == normTitle ||
        (normAuthor.isNotEmpty() && normDesc == normAuthor) ||
        (normTitle.isNotEmpty() && normAuthor.isNotEmpty() && (
            normDesc == "$normTitle$normAuthor" || normDesc == "$normAuthor$normTitle"
            ))
}

private const val DESC_CLOSE_MS = 280
private val DETAIL_EMPHASIZED_EASING = CubicBezierEasing(0.2f, 0f, 0f, 1f)
private val DETAIL_HERO_DARK_BASE = Color(0xFF0A0C10)

private fun detailHeroScrim(fadeHeight: Float) = Brush.verticalGradient(
    0.00f to Color.Transparent,
    0.30f to Color.Transparent,
    0.48f to Color(0x520A0C10),
    0.68f to Color(0xBD0A0C10),
    0.86f to Color(0xF00A0C10),
    0.96f to Color(0xFF0A0C10),
    1.00f to DETAIL_HERO_DARK_BASE,
    endY = fadeHeight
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
