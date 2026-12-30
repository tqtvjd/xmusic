package com.xmusic.feature.mine

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.TrackRowPlayback
import com.xmusic.core.designsystem.component.XMusicEmptyState
import com.xmusic.core.designsystem.component.XMusicInlineSearchBar
import com.xmusic.core.designsystem.component.XMusicPlayAllButton
import com.xmusic.core.designsystem.component.XMusicSegmentedTabBar
import com.xmusic.core.designsystem.component.XMusicTabItem
import com.xmusic.core.designsystem.component.XMusicTrackRow
import com.xmusic.core.designsystem.component.secondaryHeader
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.designsystem.theme.rememberSceneTokens
import com.xmusic.core.model.LocalAuthMode
import com.xmusic.core.model.LocalMusicGroup
import com.xmusic.core.model.LocalMusicSort
import com.xmusic.core.model.LocalMusicTab
import com.xmusic.core.model.LocalSourceType
import com.xmusic.core.model.LocalTrackEntry
import com.xmusic.core.model.Track

@Composable
fun LocalMusicScreen(
    uiState: LocalMusicUiState,
    rowPlayback: TrackRowPlayback?,
    bottomContentPadding: Dp,
    onBack: () -> Unit,
    onRescan: () -> Unit,
    onOpenScanSettings: () -> Unit,
    onRequestMediaStore: () -> Unit,
    onRequestSafFolder: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onCleanupMissing: () -> Unit,
    onSelectTab: (LocalMusicTab) -> Unit,
    onSelectGroup: (String?) -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearSearchQuery: () -> Unit,
    onCycleSort: () -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onManageFavorite: (Track) -> Unit,
    onOpenTrackInfo: (Track) -> Unit,
    favoriteCountProvider: (Track) -> Int,
    modifier: Modifier = Modifier
) {
    val skin = LocalFestivalSkin.current
    val headerForeground = skin?.colorOrNull("header.foreground") ?: MaterialTheme.colorScheme.onSurface
    val listState = rememberLazyListState()

    val spinTransition = rememberInfiniteTransition(label = "local_scan_spin")
    val spinAngle by spinTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "local_scan_angle"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .secondaryHeader()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(XMusicIcons.ArrowBack, contentDescription = "返回我的", tint = headerForeground)
            }
            Text(
                text = "本地音乐",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = headerForeground,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onRescan) {
                Icon(
                    imageVector = XMusicIcons.Refresh,
                    contentDescription = "重新扫描",
                    tint = headerForeground,
                    modifier = if (uiState.scanning) Modifier.rotate(spinAngle) else Modifier
                )
            }
            IconButton(onClick = onOpenScanSettings) {
                Icon(
                    imageVector = XMusicIcons.FilterList,
                    contentDescription = "扫描设置",
                    tint = headerForeground
                )
            }
        }

        val canShowLibrary = uiState.authMode.hasLibraryAccess
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = XMusicSpacing.lg,
                end = XMusicSpacing.lg,
                top = 8.dp,
                bottom = bottomContentPadding
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (uiState.errorMessage != null && !canShowLibrary) {
                item(key = "local_error") {
                    XMusicEmptyState(
                        title = "本地媒体库读取失败",
                        description = uiState.errorMessage,
                        icon = XMusicIcons.PlaybackWarning,
                        actionText = "重新扫描",
                        onAction = onRescan
                    )
                }
            } else {
                item(key = "local_summary") {
                    LocalSummaryCard(
                        trackCount = uiState.libraryEntriesCount,
                        authMode = uiState.authMode,
                        safFolderCount = uiState.settings.safFolders.size,
                        scanning = uiState.scanning,
                        lastScanEpochMs = uiState.lastScanEpochMs,
                        onAction = if (uiState.authMode == LocalAuthMode.SAF) {
                            onRequestMediaStore
                        } else {
                            onOpenScanSettings
                        }
                    )
                }

                if (uiState.missingCount > 0) {
                    item(key = "local_missing_banner") {
                        LocalMissingBanner(
                            missingCount = uiState.missingCount,
                            onCleanup = onCleanupMissing
                        )
                    }
                }

                item(key = "local_tabs") {
                    XMusicSegmentedTabBar(
                        items = LocalMusicTab.entries.map { XMusicTabItem(it, it.label) },
                        selectedId = uiState.activeTab,
                        onHeader = false,
                        onSelect = onSelectTab
                    )
                }

                if (!canShowLibrary) {
                    item(key = "local_auth_guide") {
                        LocalAuthGuideCard(
                            authMode = uiState.authMode,
                            onRequestMediaStore = onRequestMediaStore,
                            onOpenAppSettings = onOpenAppSettings,
                            onRequestSafFolder = onRequestSafFolder
                        )
                    }
                } else if (uiState.filteredEntries.isEmpty() && uiState.searchQuery.isBlank()) {
                    item(key = "local_empty_filtered") {
                        XMusicEmptyState(
                            title = "暂无符合条件的本地歌曲",
                            description = "可调整最小时长过滤或通过 SAF 添加更多音乐文件夹。",
                            icon = XMusicIcons.LibraryMusic,
                            actionText = "调整扫描设置",
                            onAction = onOpenScanSettings
                        )
                    }
                } else if (uiState.activeTab == LocalMusicTab.TRACKS) {
                    item(key = "local_tracks_toolbar") {
                        LocalTracksToolbar(
                            playableCount = uiState.playableTracks.size,
                            hasQuery = uiState.searchQuery.isNotBlank(),
                            searchOpen = uiState.searchOpen,
                            searchQuery = uiState.searchQuery,
                            sortBy = uiState.sortBy,
                            onPlayAll = {
                                val playable = uiState.playableTracks
                                if (playable.isNotEmpty()) onPlayTracks(playable, 0)
                            },
                            onToggleSearch = onToggleSearch,
                            onSearchQueryChange = onSearchQueryChange,
                            onClearSearchQuery = onClearSearchQuery,
                            onCycleSort = onCycleSort
                        )
                    }

                    if (uiState.filteredEntries.isEmpty()) {
                        item(key = "local_search_miss") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(XMusicRadius.lg))
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(vertical = 28.dp, horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "没有匹配的本地歌曲，试试其他关键词",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        val playable = uiState.playableTracks
                        itemsIndexed(
                            items = uiState.filteredEntries,
                            key = { _, entry -> entry.uri }
                        ) { _, entry ->
                            LocalTrackListItem(
                                entry = entry,
                                playableList = playable,
                                rowPlayback = rowPlayback,
                                favoriteCountProvider = favoriteCountProvider,
                                onPlayTracks = onPlayTracks,
                                onPlayNext = onPlayNext,
                                onAddToQueue = onAddToQueue,
                                onManageFavorite = onManageFavorite,
                                onOpenTrackInfo = onOpenTrackInfo
                            )
                        }
                    }
                } else {
                    val selectedGroup = uiState.selectedGroup
                    if (selectedGroup != null) {
                        val groupPlayable = selectedGroup.entries.filterNot { it.isMissing }.map { it.track }
                        item(key = "local_group_breadcrumb") {
                            LocalGroupBreadcrumb(
                                group = selectedGroup,
                                playableCount = groupPlayable.size,
                                onBackToGroups = { onSelectGroup(null) },
                                onPlayGroup = {
                                    if (groupPlayable.isNotEmpty()) onPlayTracks(groupPlayable, 0)
                                }
                            )
                        }
                        itemsIndexed(
                            items = selectedGroup.entries,
                            key = { _, entry -> "grp_${selectedGroup.key}_${entry.uri}" }
                        ) { _, entry ->
                            LocalTrackListItem(
                                entry = entry,
                                playableList = groupPlayable,
                                rowPlayback = rowPlayback,
                                favoriteCountProvider = favoriteCountProvider,
                                onPlayTracks = onPlayTracks,
                                onPlayNext = onPlayNext,
                                onAddToQueue = onAddToQueue,
                                onManageFavorite = onManageFavorite,
                                onOpenTrackInfo = onOpenTrackInfo
                            )
                        }
                    } else {
                        itemsIndexed(
                            items = uiState.groups,
                            key = { _, group -> "${uiState.activeTab.name}_${group.key}" }
                        ) { _, group ->
                            LocalGroupCardRow(
                                group = group,
                                tab = uiState.activeTab,
                                onSelect = { onSelectGroup(group.key) },
                                onPlayGroup = {
                                    val ids = group.entries.filterNot { it.isMissing }.map { it.track }
                                    if (ids.isNotEmpty()) onPlayTracks(ids, 0)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LocalAuthGuideCard(
    authMode: LocalAuthMode,
    onRequestMediaStore: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRequestSafFolder: () -> Unit
) {
    val isDenied = authMode == LocalAuthMode.DENIED
    val isPermDenied = authMode == LocalAuthMode.PERMANENTLY_DENIED
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .clip(RoundedCornerShape(XMusicRadius.lg))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = XMusicIcons.LibraryMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = when {
                isPermDenied -> "音频权限已被关闭"
                isDenied -> "未获得音频访问权限"
                else -> "导入本地音乐"
            },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                isPermDenied -> "可前往应用设置开启权限，或只选择存放音乐的文件夹。"
                isDenied -> "可重新授权，或只选择存放音乐的文件夹。"
                else -> "扫描设备上的音乐，或只导入指定文件夹。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            lineHeight = 19.sp
        )
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = if (isPermDenied) onOpenAppSettings else onRequestMediaStore,
            modifier = Modifier.fillMaxWidth().height(44.dp),
            shape = RoundedCornerShape(999.dp)
        ) {
            Text(
                text = when {
                    isPermDenied -> "前往系统设置开启权限"
                    isDenied -> "重新授权"
                    else -> "扫描设备音乐"
                },
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(10.dp))
        FilledTonalButton(
            onClick = onRequestSafFolder,
            modifier = Modifier.fillMaxWidth().height(44.dp),
            shape = RoundedCornerShape(999.dp)
        ) {
            Text(
                text = "选择文件夹",
                fontWeight = FontWeight.SemiBold
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "默认自动过滤 30 秒以下提示音与通话录音，支持同名 .lrc 与内嵌歌词",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun LocalSummaryCard(
    trackCount: Int,
    authMode: LocalAuthMode,
    safFolderCount: Int,
    scanning: Boolean,
    lastScanEpochMs: Long,
    onAction: () -> Unit
) {
    val scene = rememberSceneTokens()
    val sourceLabel = when (authMode) {
        LocalAuthMode.BOTH -> "设备和 $safFolderCount 个文件夹"
        LocalAuthMode.MEDIA_STORE -> "设备音频"
        LocalAuthMode.SAF -> "$safFolderCount 个文件夹"
        LocalAuthMode.NONE -> "未导入"
        LocalAuthMode.DENIED, LocalAuthMode.PERMANENTLY_DENIED -> "未获授权"
    }
    val statusText = when {
        !authMode.hasLibraryAccess -> "尚未扫描"
        scanning -> "正在扫描本地音频…"
        lastScanEpochMs > 0L -> "扫描完成"
        else -> "待扫描"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(XMusicRadius.lg))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, scene.stroke, RoundedCornerShape(XMusicRadius.lg))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "$trackCount 首 · $sourceLabel",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = statusText,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(10.dp))
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(onClick = onAction)
        ) {
            Text(
                text = when {
                    !authMode.hasLibraryAccess -> "扫描设置"
                    authMode == LocalAuthMode.SAF -> "开启全库扫描"
                    else -> "管理目录"
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

@Composable
private fun LocalMissingBanner(
    missingCount: Int,
    onCleanup: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(XMusicRadius.lg))
            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.10f))
            .border(
                1.dp,
                MaterialTheme.colorScheme.error.copy(alpha = 0.24f),
                RoundedCornerShape(XMusicRadius.lg)
            )
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "发现 $missingCount 首本地文件已失效",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f)
        )
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(onClick = onCleanup)
        ) {
            Text(
                text = "一键清理",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
private fun LocalTracksToolbar(
    playableCount: Int,
    hasQuery: Boolean,
    searchOpen: Boolean,
    searchQuery: String,
    sortBy: LocalMusicSort,
    onPlayAll: () -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearSearchQuery: () -> Unit,
    onCycleSort: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            XMusicPlayAllButton(
                label = if (hasQuery) "播放结果" else "播放全部",
                enabled = playableCount > 0,
                onClick = onPlayAll
            )
            Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = onToggleSearch) {
                    Icon(
                        imageVector = XMusicIcons.Search,
                        contentDescription = "筛选本地歌曲",
                        tint = if (searchOpen || hasQuery) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                if (hasQuery) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 8.dp, end = 8.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
            TextButton(onClick = onCycleSort) {
                Icon(
                    imageVector = XMusicIcons.SortLines,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(sortBy.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (searchOpen) {
            XMusicInlineSearchBar(
                query = searchQuery,
                onQueryChange = onSearchQueryChange,
                onClear = onClearSearchQuery,
                placeholder = "按歌名、歌手、专辑或文件夹筛选"
            )
        }
    }
}

@Composable
private fun LocalTrackListItem(
    entry: LocalTrackEntry,
    playableList: List<Track>,
    rowPlayback: TrackRowPlayback?,
    favoriteCountProvider: (Track) -> Int,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onManageFavorite: (Track) -> Unit,
    onOpenTrackInfo: (Track) -> Unit
) {
    val track = entry.track
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(XMusicRadius.md))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 4.dp)
    ) {
        XMusicTrackRow(
            track = track,
            playback = rowPlayback,
            showCover = true,
            showCoverPlatformBadge = true,
            extraTag = if (entry.isMissing) "文件已失效" else entry.format,
            favoriteCategoryCount = favoriteCountProvider(track),
            onClick = {
                val idx = playableList.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                if (playableList.isNotEmpty() && !entry.isMissing) {
                    onPlayTracks(playableList, idx)
                } else {
                    onPlayTracks(listOf(track), 0)
                }
            },
            onPlayNext = { onPlayNext(track) },
            onAddToQueue = { onAddToQueue(track) },
            onManageFavorite = { onManageFavorite(track) },
            onLocalTrackInfo = { onOpenTrackInfo(track) }
        )
    }
}

@Composable
private fun LocalGroupBreadcrumb(
    group: LocalMusicGroup,
    playableCount: Int,
    onBackToGroups: () -> Unit,
    onPlayGroup: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBackToGroups, modifier = Modifier.size(36.dp)) {
            Icon(XMusicIcons.ArrowBack, contentDescription = "返回分组列表")
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(
                text = group.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${group.subtitle} · ${group.entries.size} 首",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        XMusicPlayAllButton(
            label = "播放本组",
            enabled = playableCount > 0,
            onClick = onPlayGroup
        )
    }
}

@Composable
private fun LocalGroupCardRow(
    group: LocalMusicGroup,
    tab: LocalMusicTab,
    onSelect: () -> Unit,
    onPlayGroup: () -> Unit
) {
    val icon = when (tab) {
        LocalMusicTab.FOLDERS -> XMusicIcons.FolderOpen
        LocalMusicTab.ARTISTS -> XMusicIcons.Artist
        else -> XMusicIcons.Album
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(XMusicRadius.md))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(role = Role.Button, onClick = onSelect)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = group.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (tab == LocalMusicTab.FOLDERS) {
                    val isSaf = group.sourceType == LocalSourceType.SAF
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isSaf) {
                            Color(0xFF10B981).copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        }
                    ) {
                        Text(
                            text = if (isSaf) "SAF" else "系统库",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSaf) Color(0xFF059669) else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Text(
                text = "${group.subtitle} · ${group.entries.size} 首",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        IconButton(
            onClick = onPlayGroup,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
        ) {
            Icon(
                imageVector = XMusicIcons.PlayArrow,
                contentDescription = "播放 ${group.title}",
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
