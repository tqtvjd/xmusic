package com.xmusic.feature.discover

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.component.XMusicCoverImage
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.component.XMusicRequestErrorState
import com.xmusic.core.designsystem.component.XMusicTrackRow
import com.xmusic.core.designsystem.component.TrackRowPlayback
import com.xmusic.core.designsystem.component.XMusicInlineSearchBar
import com.xmusic.core.designsystem.component.XMusicTrackSkeletonList
import com.xmusic.core.designsystem.component.filterTracksLocally
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.Track

/**
 * 歌单详情全屏二级页面（沉浸式封面头图 + 主色播放全部 + 曲目列表）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongListDetailScreen(
    state: SongListDetailUiState,
    rowPlayback: TrackRowPlayback?,
    bottomContentPadding: Dp = 24.dp,
    coverModifier: Modifier = Modifier,
    isFavoriteSongList: Boolean = false,
    onToggleFavoriteSongList: (SongListItem) -> Unit = {},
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
    var searchOpen by remember(info?.id) { mutableStateOf(false) }
    var searchQuery by remember(info?.id) { mutableStateOf("") }
    val filteredTracks = remember(state.tracks, searchOpen, searchQuery) {
        if (searchOpen) filterTracksLocally(state.tracks, searchQuery) else state.tracks
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = XMusicSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = XMusicIcons.ArrowBack,
                        contentDescription = "返回"
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "歌单详情",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (state.tracks.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            searchOpen = !searchOpen
                            if (!searchOpen) searchQuery = ""
                        }
                    ) {
                        Icon(
                            imageVector = XMusicIcons.Search,
                            contentDescription = "歌单内搜索",
                            tint = if (searchOpen) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
                if (info != null) {
                    IconButton(onClick = { onToggleFavoriteSongList(info) }) {
                        Icon(
                            imageVector = if (isFavoriteSongList) {
                                XMusicIcons.Favorite
                            } else {
                                XMusicIcons.FavoriteBorder
                            },
                            contentDescription = if (isFavoriteSongList) "取消收藏歌单" else "收藏歌单",
                            tint = if (isFavoriteSongList) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }

            if (searchOpen) {
                XMusicInlineSearchBar(
                    query = searchQuery,
                    placeholder = "搜索歌单内的歌名、歌手或专辑...",
                    onQueryChange = { searchQuery = it },
                    onClear = { searchQuery = "" },
                    modifier = Modifier.padding(
                        start = XMusicSpacing.lg,
                        end = XMusicSpacing.lg,
                        top = 4.dp,
                        bottom = 8.dp
                    )
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomContentPadding),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (info != null) {
                    item(key = "hero") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = XMusicSpacing.lg,
                                    end = XMusicSpacing.lg,
                                    top = 10.dp,
                                    bottom = 6.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            XMusicCoverImage(
                                coverUrl = info.coverUrl,
                                contentDescription = info.name,
                                shape = RoundedCornerShape(16.dp),
                                placeholderIconSize = 42.dp,
                                borderWidth = 0.dp,
                                modifier = coverModifier.size(132.dp)
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = info.name,
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                val playCountText = formatPlayCount(info.playCount)
                                val metaText = listOfNotNull(
                                    info.author?.takeIf { it.isNotBlank() },
                                    playCountText.takeIf { it.isNotEmpty() }?.let { "$it 播放" }
                                ).joinToString(" · ")
                                if (metaText.isNotEmpty()) {
                                    Text(
                                        text = metaText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (!info.description.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = info.description.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    stickyHeader(key = "actions") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.background)
                                .padding(horizontal = XMusicSpacing.lg, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (state.tracks.isNotEmpty()) Button(
                                onClick = onPlayAll,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 0.dp),
                                modifier = Modifier.height(40.dp)
                            ) {
                                Icon(
                                    imageVector = XMusicIcons.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "播放全部 (${state.tracks.size})",
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = info.platform.displayName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (state.isLoading) {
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
                            actionText = "清空搜索", onAction = { searchQuery = "" },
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
                            modifier = Modifier.padding(horizontal = XMusicSpacing.lg)
                        )
                    }
                }
            }
        }
    }
}
