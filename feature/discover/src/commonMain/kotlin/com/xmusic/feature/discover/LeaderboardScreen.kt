package com.xmusic.feature.discover

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.component.XMusicRequestErrorState
import com.xmusic.core.designsystem.component.XMusicErrorBanner
import com.xmusic.core.designsystem.component.XMusicPlatformSelector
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
    val listState = rememberLazyListState()
    var showBoardSheet by remember { mutableStateOf(false) }
    var boardTabRecenterKey by remember { mutableIntStateOf(0) }
    // 换榜后回到榜单顶部，避免停在上一张榜单的中段位置
    LaunchedEffect(state.selectedBoardId) { listState.scrollToItem(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = XMusicSpacing.lg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "排行榜",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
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
                    BoardAllEntry(
                        count = state.boards.size,
                        onClick = { showBoardSheet = true }
                    )
                }
            }
        }

        if (selectedBoard != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(XMusicRadius.md),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedBoard.name,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val subtitle = listOfNotNull(
                            selectedBoard.updateFrequency.takeIf { it.isNotBlank() },
                            state.tracks.takeIf { it.isNotEmpty() }?.let { "${it.size} 首" }
                        ).joinToString(" · ")
                        if (subtitle.isNotEmpty()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (state.tracks.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(12.dp))
                        Button(
                            onClick = onPlayAll,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Icon(
                                imageVector = XMusicIcons.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("播放全部", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (state.errorMessage != null && state.tracks.isEmpty()) {
            XMusicRequestErrorState(title = "榜单加载失败", onRetry = onRefresh)
        } else if ((state.isLoading || !state.hasLoadedOnce) && state.tracks.isEmpty()) {
            XMusicTrackSkeletonList(count = 7)
        } else if (state.tracks.isEmpty()) {
            XMusicEmptyState(
                icon = XMusicIcons.Leaderboard,
                title = "榜单暂无曲目",
                description = "可以切换到其他榜单看看。"
            )
        } else {
            if (state.errorMessage != null) {
                XMusicErrorBanner(message = "榜单刷新失败，当前显示已缓存的曲目。", onAction = onRefresh)
                Spacer(modifier = Modifier.height(8.dp))
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = bottomContentPadding),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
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

/**
 * 「全部」入口：无背景容器、36dp 高度的胶囊按钮，打开分组榜单抽屉。
 */
@Composable
private fun BoardAllEntry(
    count: Int,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .height(36.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "全部榜单，共 $count 个" }
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = XMusicIcons.GridView,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = "全部",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false
        )
    }
}
