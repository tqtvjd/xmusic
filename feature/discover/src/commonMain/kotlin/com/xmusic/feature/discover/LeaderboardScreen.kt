package com.xmusic.feature.discover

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.xmusic.core.designsystem.component.XMusicCoverImage
import com.xmusic.core.designsystem.component.HomeSceneTab
import com.xmusic.core.designsystem.component.XMusicHomeHeaderContainer
import com.xmusic.core.designsystem.component.homeTabContentEnter
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.rememberSceneTokens
import com.xmusic.core.designsystem.theme.sceneCardShadow
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.component.XMusicSearchTitle
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.component.XMusicRequestErrorState
import com.xmusic.core.designsystem.component.XMusicErrorBanner
import com.xmusic.core.designsystem.component.XMusicPlatformSelector
import com.xmusic.core.designsystem.component.XMusicPlayAllButton
import com.xmusic.core.designsystem.component.XMusicSegmentedTabBar
import com.xmusic.core.designsystem.component.XMusicTabItem
import com.xmusic.core.designsystem.component.XMusicTrackRow
import com.xmusic.core.designsystem.component.TrackRowPlayback
import com.xmusic.core.designsystem.component.XMusicTrackSkeletonList
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track

/**
 * 排行榜页面：大标题 + 平台胶囊 + 横向榜单芯片 + 摘要卡片 + Top 3 高亮排名列表。
 */
@Composable
fun LeaderboardScreen(
    listState: LazyListState,
    onOpenSearch: ((androidx.compose.ui.geometry.Offset) -> Unit)?,
    state: LeaderboardUiState,
    rowPlayback: TrackRowPlayback?,
    bottomContentPadding: Dp = 84.dp,
    onSelectPlatform: (MusicPlatform) -> Unit,
    onSelectBoard: (String) -> Unit,
    onRefresh: () -> Unit,
    onPlayAll: () -> Unit,
    onTrackClick: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onPlayNext: (Track) -> Unit = onAddToQueue,
    onManageFavorite: ((Track) -> Unit)? = null,
    onSwitchSource: ((Track) -> Unit)? = null,
    favoriteCountProvider: (Track) -> Int = { 0 },
    modifier: Modifier = Modifier
) {
    val selectedBoard = state.boards.firstOrNull { it.bangId == state.selectedBoardId }
        ?: state.boards.firstOrNull()
    var showBoardSheet by remember { mutableStateOf(false) }
    var boardTabRecenterKey by remember { mutableIntStateOf(0) }

    Column(modifier = modifier.fillMaxSize()) {
        XMusicHomeHeaderContainer(sceneTab = HomeSceneTab.CHART, scroll = listState) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = if (state.boards.isNotEmpty()) 8.dp else 0.dp)
                    .height(44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                XMusicSearchTitle("排行榜", onOpenSearch, art = "headerChart")
                XMusicPlatformSelector(
                    selectedPlatform = state.selectedPlatform,
                    platforms = state.availablePlatforms,
                    onSelectPlatform = onSelectPlatform
                )
            }

            if (state.boards.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    XMusicSegmentedTabBar(
                        items = state.boards.map { XMusicTabItem(id = it.bangId, label = it.name) },
                        selectedId = state.selectedBoardId ?: state.boards.first().bangId,
                        isLoading = state.isLoading,
                        edgeFade = true,
                        centerSelected = true,
                        recenterKey = boardTabRecenterKey,
                        onSelect = onSelectBoard,
                        modifier = Modifier.weight(1f)
                    )
                    // 榜单超过 4 个时，横向芯片不足以快速定位，固定入口改为分组抽屉
                    if (state.boards.size > 4) {
                        CategoryActionButton(
                            icon = XMusicIcons.GridView,
                            description = "全部榜单，共 ${state.boards.size} 个",
                            onClick = { showBoardSheet = true }
                        )
                    }
                }
            }
        }

        val isEmptyError = state.errorMessage != null && state.tracks.isEmpty()
        val isLoadingEmpty = (state.isLoading || !state.hasLoadedOnce) && state.tracks.isEmpty()

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().homeTabContentEnter(listState, HomeSceneTab.CHART),
            contentPadding = PaddingValues(
                start = XMusicSpacing.lg,
                top = 6.dp,
                end = XMusicSpacing.lg,
                bottom = bottomContentPadding
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (selectedBoard != null) {
                item(key = "board_summary", contentType = "board_summary") {
                    LeaderboardSummaryHeroCard(
                        boardName = selectedBoard.name,
                        updateFrequency = selectedBoard.updateFrequency,
                        tracks = if (isEmptyError || isLoadingEmpty) emptyList() else state.tracks,
                        onPlayAll = if (isEmptyError || isLoadingEmpty) null else onPlayAll
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
            }
            if (isEmptyError) {
                item(key = "board_error", contentType = "state") {
                    XMusicRequestErrorState(title = "榜单加载失败", onRetry = onRefresh)
                }
            } else if (isLoadingEmpty) {
                item(key = "board_skeleton", contentType = "skeleton") {
                    XMusicTrackSkeletonList(count = 7)
                }
            } else if (state.tracks.isEmpty()) {
                item(key = "board_empty", contentType = "state") {
                    XMusicEmptyState(
                        icon = XMusicIcons.Leaderboard,
                        title = "榜单暂无曲目",
                        description = "可以切换到其他榜单看看。"
                    )
                }
            } else {
                if (state.errorMessage != null) {
                    item(key = "board_error_banner", contentType = "banner") {
                        XMusicErrorBanner(message = "榜单刷新失败，当前显示已缓存的曲目。", onAction = onRefresh)
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
                itemsIndexed(
                    items = state.tracks,
                    key = { idx, t -> "${t.platform.id}_${t.id}_$idx" }
                ) { index, track ->
                    XMusicTrackRow(
                        track = track,
                        index = index + 1,
                        highlightTop3 = true,
                        playback = rowPlayback,
                        onClick = { onTrackClick(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        onPlayNext = { onPlayNext(track) },
                        onManageFavorite = onManageFavorite?.let { callback -> { callback(track) } },
                        onSwitchSource = onSwitchSource?.let { callback -> { callback(track) } },
                        favoriteCategoryCount = favoriteCountProvider(track)
                    )
                }
            }
        }
    }

    if (showBoardSheet) {
        LeaderboardBoardSheet(
            platform = state.selectedPlatform,
            boards = state.boards,
            selectedBoardId = state.selectedBoardId,
            onSelectBoard = { bangId ->
                showBoardSheet = false
                boardTabRecenterKey++
                onSelectBoard(bangId)
            },
            onDismiss = { showBoardSheet = false }
        )
    }
}

@Composable
private fun LeaderboardSummaryHeroCard(
    boardName: String,
    updateFrequency: String,
    tracks: List<Track>,
    onPlayAll: (() -> Unit)?
) {
    val skin = LocalFestivalSkin.current
    val scene = rememberSceneTokens()
    val chartDecorUri = skin?.imageUri("chartDecor")
    val useRecordArt = skin?.layout?.chartArt == "record"
    val shape = RoundedCornerShape(19.dp)
    val subtitle = listOfNotNull(
        updateFrequency.takeIf { it.isNotBlank() },
        tracks.takeIf { it.isNotEmpty() }?.let { "${it.size} 首" }
    ).joinToString(" · ")

    val decorOverlayBrush = remember(scene.start) {
        Brush.horizontalGradient(
            0f to scene.start.copy(alpha = 0.72f),
            0.55f to scene.start.copy(alpha = 0.25f),
            1f to Color.Transparent
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 112.dp)
            .sceneCardShadow(shape)
            .clip(shape)
            .background(scene.heroBrush)
    ) {
        if (chartDecorUri != null) {
            AsyncImage(
                model = chartDecorUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            Box(Modifier.matchParentSize().background(decorOverlayBrush))
        }

        if (useRecordArt) {
            Canvas(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(116.dp)
                    .offset(x = 18.dp, y = 6.dp)
            ) {
                val r = size.minDimension / 2f
                drawCircle(Color(0xFF141218), r)
                drawCircle(scene.highlight.copy(alpha = 0.8f), r, style = Stroke(2.dp.toPx()))
                drawCircle(Color.White.copy(alpha = 0.12f), r * 0.76f, style = Stroke(1.dp.toPx()))
                drawCircle(Color.White.copy(alpha = 0.12f), r * 0.56f, style = Stroke(1.dp.toPx()))
                drawCircle(scene.heroBrush, r * 0.34f)
                drawCircle(scene.highlight, r * 0.34f, style = Stroke(1.dp.toPx()))
                drawCircle(Color.Black, r * 0.08f)
            }
        } else if (tracks.isNotEmpty()) {
            val top3 = tracks.take(3)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 14.dp)
                    .size(width = 110.dp, height = 74.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                top3.reversed().forEachIndexed { revIdx, track ->
                    val idx = top3.size - 1 - revIdx
                    val offsetX = when (idx) {
                        0 -> 0.dp
                        1 -> 22.dp
                        else -> 44.dp
                    }
                    val angle = when (idx) {
                        0 -> -7f
                        1 -> 4f
                        else -> 14f
                    }
                    val scale = when (idx) {
                        0 -> 1f
                        1 -> 0.94f
                        else -> 0.88f
                    }
                    XMusicCoverImage(
                        coverUrl = track.coverUrl,
                        contentDescription = track.name,
                        shape = RoundedCornerShape(13.dp),
                        borderWidth = 1.dp,
                        modifier = Modifier
                            .offset(x = offsetX)
                            .size(64.dp)
                            .graphicsLayer {
                                rotationZ = angle
                                scaleX = scale
                                scaleY = scale
                            }
                            .shadow(5.dp, RoundedCornerShape(13.dp))
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 16.dp, end = 128.dp, top = 11.dp, bottom = 11.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = boardName,
                color = scene.onHero,
                fontSize = 20.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = scene.onHero.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (tracks.isNotEmpty() && onPlayAll != null) {
                Spacer(Modifier.height(9.dp))
                Row(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable(onClick = onPlayAll)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = XMusicIcons.PlayArrow,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "播放全部",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
