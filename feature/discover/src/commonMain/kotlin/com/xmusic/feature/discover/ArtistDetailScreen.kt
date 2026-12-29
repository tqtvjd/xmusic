package com.xmusic.feature.discover

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
import com.xmusic.core.designsystem.component.XMusicInlineSearchBar
import com.xmusic.core.designsystem.component.XMusicPlayAllButton
import com.xmusic.core.designsystem.component.XMusicRequestErrorState
import com.xmusic.core.designsystem.component.XMusicTrackRow
import com.xmusic.core.designsystem.component.filterTracksLocally
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.model.ArtistAlbumItem
import com.xmusic.core.model.ArtistDetail
import com.xmusic.core.model.Track

/**
 * 歌手详情二级全屏页（对齐 H5 `artist-detail`）：沉浸式顶栏 + 圆形头像简介 + 热门歌曲/专辑双 Tab。
 */
@Composable
fun ArtistDetailScreen(
    state: ArtistDetailContentState,
    rowPlayback: TrackRowPlayback?,
    bottomContentPadding: Dp = 96.dp,
    favoriteCountProvider: (Track) -> Int = { 0 },
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onImmersiveStatusBarChange: (Boolean) -> Unit = {},
    onSelectTab: (ArtistDetailTab) -> Unit,
    onOpenSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit,
    onPlayAll: (List<Track>) -> Unit,
    onTrackClick: (List<Track>, Int) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onPlayNext: (Track) -> Unit,
    onManageFavorite: (Track) -> Unit,
    onSwitchSource: (Track) -> Unit,
    onAlbumClick: (ArtistAlbumItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val detail = state.detail
    val title = detail?.name?.takeIf { it.isNotBlank() } ?: state.artistName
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
    LaunchedEffect(state.artistId, state.artistName) {
        listState.scrollToItem(0)
    }

    val allTracks = detail?.hotTracks.orEmpty()
    val filteredTracks = remember(allTracks, state.searchQuery) {
        filterTracksLocally(allTracks, state.searchQuery)
    }
    val albums = detail?.albums.orEmpty()
    val albumRows = remember(albums) { albums.chunked(2) }
    val navPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var bioExpanded by remember(state.artistName, state.artistId) { mutableStateOf(false) }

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
            item(key = "artist_hero") {
                ArtistHeroSection(
                    title = title,
                    detail = detail,
                    platformLabel = state.platform.displayName,
                    statusTop = statusTop,
                    bioExpanded = bioExpanded,
                    onToggleBio = { bioExpanded = !bioExpanded },
                    scrollProgressProvider = { scrollProgressState.value }
                )
            }

            item(key = "artist_tabs") {
                Surface(
                    color = colors.background,
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = XMusicSpacing.lg, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (detail?.isFallbackSearch == true) {
                            FallbackHintBanner(
                                text = "当前平台未提供原生歌手详情，已按歌手名称聚合检索结果"
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ArtistTabPill(
                                label = "热门歌曲 (${allTracks.size})",
                                selected = state.selectedTab == ArtistDetailTab.SONGS,
                                onClick = { onSelectTab(ArtistDetailTab.SONGS) }
                            )
                            ArtistTabPill(
                                label = "专辑 (${albums.size})",
                                selected = state.selectedTab == ArtistDetailTab.ALBUMS,
                                onClick = { onSelectTab(ArtistDetailTab.ALBUMS) }
                            )
                        }
                    }
                }
            }

            when {
                state.isLoading && detail == null -> {
                    item(key = "artist_loading") {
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
                    item(key = "artist_error") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp)
                        ) {
                            XMusicRequestErrorState(
                                title = "歌手详情加载失败",
                                onRetry = onRetry,
                                description = state.errorMessage
                            )
                        }
                    }
                }
                state.selectedTab == ArtistDetailTab.SONGS -> {
                    item(key = "artist_play_all") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = XMusicSpacing.lg, vertical = 6.dp),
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
                                text = if (hasQuery) "匹配 ${filteredTracks.size} / ${allTracks.size} 首" else "共 ${allTracks.size} 首",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                    if (filteredTracks.isEmpty()) {
                        item(key = "artist_songs_empty") {
                            XMusicEmptyState(
                                icon = XMusicIcons.MusicNote,
                                title = if (state.searchQuery.isNotBlank()) "未找到匹配歌曲" else "暂无热门歌曲",
                                description = if (state.searchQuery.isNotBlank()) {
                                    "换个关键词试试看"
                                } else {
                                    "该歌手下暂未获取到可展示曲目"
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
                                playback = rowPlayback,
                                showCover = true,
                                showCoverPlatformBadge = true,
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
                else -> {
                    if (albums.isEmpty()) {
                        item(key = "artist_albums_empty") {
                            XMusicEmptyState(
                                icon = XMusicIcons.Album,
                                title = "暂无专辑数据",
                                description = "未获取到该歌手的公开专辑列表",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp)
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = albumRows,
                            key = { rowIndex, pair -> "album_row_${pair.first().id}_$rowIndex" }
                        ) { _, pair ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = XMusicSpacing.lg, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                pair.forEach { album ->
                                    ArtistAlbumGridCard(
                                        album = album,
                                        onClick = { onAlbumClick(album) },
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

        // 沉浸式固定顶栏（Draw 阶段读取进度，滚动零重组）
        ImmersiveDetailTopBar(
            title = title,
            scrollProgressProvider = { scrollProgressState.value },
            showSearch = state.selectedTab == ArtistDetailTab.SONGS && allTracks.isNotEmpty(),
            searchOpen = state.searchOpen,
            searchQuery = state.searchQuery,
            searchPlaceholder = "筛选歌手热门歌曲...",
            onBack = onBack,
            onOpenSearch = onOpenSearch,
            onSearchQueryChange = onSearchQueryChange,
            onCloseSearch = onCloseSearch
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArtistHeroSection(
    title: String,
    detail: ArtistDetail?,
    platformLabel: String,
    statusTop: Dp,
    bioExpanded: Boolean,
    onToggleBio: () -> Unit,
    scrollProgressProvider: () -> Float
) {
    val avatarUrl = detail?.avatarUrl
    val alias = detail?.alias.orEmpty()
    val songCount = detail?.songCount ?: 0
    val albumCount = detail?.albumCount ?: 0
    val bio = detail?.bio.orEmpty()
    val colors = MaterialTheme.colorScheme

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
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(82.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (!avatarUrl.isNullOrBlank()) {
                        XMusicCoverImage(
                            coverUrl = avatarUrl,
                            contentDescription = title,
                            shape = CircleShape,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = title.take(1),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (alias.isNotBlank()) {
                        Text(
                            text = alias,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HeroInfoPill(detail?.platform?.displayName ?: platformLabel)
                        if (songCount > 0) HeroInfoPill("单曲 $songCount")
                        if (albumCount > 0) HeroInfoPill("专辑 $albumCount")
                    }
                }
            }

            if (bio.isNotBlank()) {
                val chevronAngle by animateFloatAsState(
                    targetValue = if (bioExpanded) 180f else 0f,
                    animationSpec = tween(220),
                    label = "artistBioChevron"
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

@Composable
private fun ArtistTabPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) colors.primaryContainer else colors.surfaceContainerLow,
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(role = Role.Tab, onClick = onClick)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ArtistAlbumGridCard(
    album: ArtistAlbumItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            XMusicCoverImage(
                coverUrl = album.coverUrl,
                contentDescription = album.name,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
            )
            Text(
                text = album.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val meta = listOfNotNull(
                album.releaseDate.takeIf { it.isNotBlank() },
                album.trackCount.takeIf { it > 0 }?.let { "$it 首" }
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun HeroInfoPill(text: String) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color.White.copy(alpha = 0.18f)
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

@Composable
internal fun FallbackHintBanner(text: String) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surfaceContainerLow,
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
        )
    }
}

/**
 * 歌手与专辑详情页共用的沉浸式固定顶栏（Draw 阶段读取进度，滚动零重组）。
 */
@Composable
internal fun ImmersiveDetailTopBar(
    title: String,
    scrollProgressProvider: () -> Float,
    showSearch: Boolean,
    searchOpen: Boolean,
    searchQuery: String,
    searchPlaceholder: String,
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onCloseSearch: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val searchClosedAlpha by animateFloatAsState(
        targetValue = if (searchOpen) 0f else 1f,
        animationSpec = tween(180),
        label = "immersiveTopBarTitleGate"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val alpha = scrollProgressProvider()
                if (alpha > 0.001f) {
                    drawRect(colors.background.copy(alpha = alpha))
                }
            }
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = XMusicSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .drawBehind {
                            val badgeAlpha = 0.30f * (1f - scrollProgressProvider())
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
                            .graphicsLayer { alpha = 1f - scrollProgressProvider() }
                    )
                    Icon(
                        imageVector = XMusicIcons.ArrowBack,
                        contentDescription = null,
                        tint = colors.onSurface,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { alpha = scrollProgressProvider() }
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
                            val reveal = ((scrollProgressProvider() - 0.50f) / 0.50f).coerceIn(0f, 1f)
                            alpha = reveal * searchClosedAlpha
                        }
                )

                if (showSearch) {
                    if (searchOpen) {
                        XMusicInlineSearchBar(
                            query = searchQuery,
                            placeholder = searchPlaceholder,
                            onQueryChange = onSearchQueryChange,
                            onClear = onCloseSearch,
                            modifier = Modifier
                                .width(maxWidth)
                                .padding(end = 4.dp)
                        )
                    } else {
                        IconButton(
                            onClick = onOpenSearch,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .drawBehind {
                                        val badgeAlpha = 0.30f * (1f - scrollProgressProvider())
                                        if (badgeAlpha > 0.005f) {
                                            drawRect(Color(0xFF0C0E12).copy(alpha = badgeAlpha))
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = XMusicIcons.Search,
                                    contentDescription = "搜索",
                                    tint = Color.White,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .graphicsLayer { alpha = 1f - scrollProgressProvider() }
                                )
                                Icon(
                                    imageVector = XMusicIcons.Search,
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .graphicsLayer { alpha = scrollProgressProvider() }
                                )
                                if (searchQuery.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(7.dp)
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(colors.primary)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
