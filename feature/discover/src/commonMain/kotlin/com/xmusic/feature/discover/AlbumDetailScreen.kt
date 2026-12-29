package com.xmusic.feature.discover

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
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
import com.xmusic.core.designsystem.component.filterTracksLocally
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.AlbumDetail
import com.xmusic.core.model.Track
import kotlin.math.roundToInt

/**
 * 专辑详情二级全屏页（对齐 H5 `album-detail`）：方封面 + 可点击歌手名跳转 + 曲目列表。
 */
@Composable
fun AlbumDetailScreen(
    state: AlbumDetailContentState,
    rowPlayback: TrackRowPlayback?,
    bottomContentPadding: Dp = 96.dp,
    favoriteCountProvider: (Track) -> Int = { 0 },
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onImmersiveStatusBarChange: (Boolean) -> Unit = {},
    onArtistClick: () -> Unit,
    onOpenSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit,
    onPlayAll: (List<Track>) -> Unit,
    onTrackClick: (List<Track>, Int) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onManageFavorite: (Track) -> Unit,
    onSwitchSource: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val detail = state.detail
    val title = detail?.name?.takeIf { it.isNotBlank() } ?: state.albumName
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val fadeRangePx = remember(density) { with(density) { 150.dp.toPx() } }
    val fadeStartPx = remember(density) { with(density) { 30.dp.toPx() } }

    val scrollProgressState = remember {
        derivedStateOf {
            val offset = if (listState.firstVisibleItemIndex == 0) {
                listState.firstVisibleItemScrollOffset.toFloat()
            } else {
                fadeStartPx + fadeRangePx
            }
            ((offset - fadeStartPx) / fadeRangePx).coerceIn(0f, 1f)
        }
    }
    val isImmersiveHero by remember {
        derivedStateOf { scrollProgressState.value < 0.55f }
    }
    LaunchedEffect(isImmersiveHero) {
        onImmersiveStatusBarChange(isImmersiveHero)
    }
    DisposableEffect(Unit) {
        onDispose { onImmersiveStatusBarChange(false) }
    }
    LaunchedEffect(state.albumId, state.albumName) {
        listState.scrollToItem(0)
    }

    val allTracks = detail?.tracks.orEmpty()
    val filteredTracks = remember(allTracks, state.searchQuery) {
        filterTracksLocally(allTracks, state.searchQuery)
    }
    val navPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var bioExpanded by remember(state.albumName, state.albumId) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomContentPadding + navPadding + 16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "album_hero") {
                AlbumHeroSection(
                    title = title,
                    detail = detail,
                    fallbackArtist = state.artistName,
                    platformLabel = state.platform.displayName,
                    statusTop = statusTop,
                    bioExpanded = bioExpanded,
                    onToggleBio = { bioExpanded = !bioExpanded },
                    onArtistClick = onArtistClick,
                    scrollProgressProvider = { scrollProgressState.value }
                )
            }

            when {
                state.isLoading && detail == null -> {
                    item(key = "album_loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 240.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
                state.errorMessage != null && detail == null -> {
                    item(key = "album_error") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp)
                        ) {
                            XMusicRequestErrorState(
                                title = "专辑详情加载失败",
                                onRetry = onRetry,
                                description = state.errorMessage
                            )
                        }
                    }
                }
                else -> {
                    if (detail?.isFallbackSearch == true) {
                        item(key = "album_fallback") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = XMusicSpacing.lg, vertical = 8.dp)
                            ) {
                                FallbackHintBanner(
                                    text = "当前平台未提供原生专辑详情，已按专辑名称聚合检索结果"
                                )
                            }
                        }
                    }

                    item(key = "album_play_all") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = XMusicSpacing.lg, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val hasQuery = state.searchQuery.isNotBlank()
                            XMusicPlayAllButton(
                                label = if (hasQuery) "播放匹配" else "播放全部",
                                enabled = filteredTracks.isNotEmpty(),
                                onClick = { onPlayAll(filteredTracks) }
                            )
                            Text(
                                text = formatAlbumSummary(allTracks, filteredTracks, state.searchQuery),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }

                    if (filteredTracks.isEmpty()) {
                        item(key = "album_empty") {
                            XMusicEmptyState(
                                icon = XMusicIcons.Album,
                                title = if (state.searchQuery.isNotBlank()) "未找到匹配曲目" else "暂无专辑曲目",
                                description = if (state.searchQuery.isNotBlank()) {
                                    "换个关键词试试看"
                                } else {
                                    "该专辑下暂未获取到可展示曲目"
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp)
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = filteredTracks,
                            key = { idx, track -> "${track.platform.id}:${track.id}:$idx" }
                        ) { idx, track ->
                            XMusicTrackRow(
                                track = track,
                                index = idx + 1,
                                playback = rowPlayback,
                                showCover = false,
                                onClick = { onTrackClick(filteredTracks, idx) },
                                onAddToQueue = { onAddToQueue(track) },
                                onPlayNext = { onPlayNext(track) },
                                onManageFavorite = { onManageFavorite(track) },
                                onSwitchSource = { onSwitchSource(track) },
                                favoriteCategoryCount = favoriteCountProvider(track),
                                modifier = Modifier.padding(horizontal = XMusicSpacing.sm)
                            )
                        }
                    }
                }
            }
        }

        ImmersiveDetailTopBar(
            title = title,
            scrollProgressProvider = { scrollProgressState.value },
            showSearch = allTracks.isNotEmpty(),
            searchOpen = state.searchOpen,
            searchQuery = state.searchQuery,
            searchPlaceholder = "筛选专辑内曲目...",
            onBack = onBack,
            onOpenSearch = onOpenSearch,
            onSearchQueryChange = onSearchQueryChange,
            onCloseSearch = onCloseSearch
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AlbumHeroSection(
    title: String,
    detail: AlbumDetail?,
    fallbackArtist: String,
    platformLabel: String,
    statusTop: Dp,
    bioExpanded: Boolean,
    onToggleBio: () -> Unit,
    onArtistClick: () -> Unit,
    scrollProgressProvider: () -> Float
) {
    val colors = MaterialTheme.colorScheme
    val artistName = detail?.artist?.takeIf { it.isNotBlank() } ?: fallbackArtist
    val releaseDate = detail?.releaseDate.orEmpty()
    val company = detail?.company.orEmpty()
    val bio = detail?.bio.orEmpty()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(
                        colors.primary.copy(alpha = 0.78f),
                        Color(0xFF14161D)
                    )
                )
            )
            .padding(top = statusTop + 60.dp, start = 18.dp, end = 18.dp, bottom = 26.dp)
            .graphicsLayer {
                alpha = (1f - scrollProgressProvider() * 0.85f).coerceIn(0.15f, 1f)
            }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                XMusicCoverImage(
                    coverUrl = detail?.coverUrl,
                    contentDescription = title,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.size(104.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (artistName.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color.White.copy(alpha = 0.18f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(role = Role.Button, onClick = onArtistClick)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = artistName,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Icon(
                                    imageVector = XMusicIcons.KeyboardArrowRight,
                                    contentDescription = "查看歌手详情",
                                    tint = Color.White.copy(alpha = 0.9f),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HeroInfoPill(detail?.platform?.displayName ?: platformLabel)
                        if (releaseDate.isNotBlank()) HeroInfoPill(releaseDate)
                        if (company.isNotBlank()) HeroInfoPill(company)
                    }
                }
            }

            if (bio.isNotBlank()) {
                val chevronAngle by animateFloatAsState(
                    targetValue = if (bioExpanded) 180f else 0f,
                    animationSpec = tween(220),
                    label = "albumBioChevron"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onToggleBio)
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = bio,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.86f),
                        maxLines = if (bioExpanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = XMusicIcons.KeyboardArrowDown,
                        contentDescription = if (bioExpanded) "收起简介" else "展开简介",
                        tint = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = chevronAngle }
                    )
                }
            }
        }
    }
}

private fun formatAlbumSummary(
    allTracks: List<Track>,
    filteredTracks: List<Track>,
    searchQuery: String
): String {
    if (searchQuery.isNotBlank()) {
        return "匹配 ${filteredTracks.size} / ${allTracks.size} 首"
    }
    val base = "共 ${allTracks.size} 首"
    if (allTracks.isEmpty() || allTracks.any { it.durationMs <= 0L }) return base
    val totalMinutes = (allTracks.sumOf { it.durationMs } / 60_000.0).roundToInt().coerceAtLeast(1)
    return "$base · 约 $totalMinutes 分钟"
}
