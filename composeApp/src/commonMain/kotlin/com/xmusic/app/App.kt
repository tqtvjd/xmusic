package com.xmusic.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.xmusic.app.theme.XMusicTheme
import com.xmusic.app.ui.SettingsScreen
import com.xmusic.feature.discover.LeaderboardScreen
import com.xmusic.feature.discover.LeaderboardViewModel
import com.xmusic.feature.discover.SongListDetailScreen
import com.xmusic.feature.discover.SongListScreen
import com.xmusic.feature.discover.SongListViewModel
import com.xmusic.feature.player.FullPlayerScreen
import com.xmusic.feature.player.MiniPlayerBar
import com.xmusic.feature.player.PlayQueueSheet
import com.xmusic.feature.player.PlayerViewModel
import com.xmusic.feature.search.SearchScreen
import com.xmusic.feature.search.SearchViewModel
import com.xmusic.feature.source.SourceScreen
import com.xmusic.feature.source.SourceViewModel
import org.koin.compose.koinInject

private enum class MainTab(val title: String, val icon: ImageVector) {
    PLAYLIST("歌单", Icons.AutoMirrored.Rounded.QueueMusic),
    LEADERBOARD("排行榜", Icons.Rounded.Leaderboard),
    SEARCH("搜索", Icons.Rounded.Search),
    SETTINGS("设置", Icons.Rounded.Settings)
}

/**
 * XMusic 跨平台根界面：4 Tab 导航（歌单/排行榜/搜索/设置）+ 迷你播放条 + 全屏播放页 + 二级页。
 */
@Composable
fun App(
    onPickLocalScriptFile: ((String) -> Unit) -> Unit = {},
    showFullPlayer: Boolean = false,
    onShowFullPlayerChange: (Boolean) -> Unit = {},
    showSourceManager: Boolean = false,
    onShowSourceManagerChange: (Boolean) -> Unit = {}
) {
    val songListViewModel: SongListViewModel = koinInject()
    val leaderboardViewModel: LeaderboardViewModel = koinInject()
    val sourceViewModel: SourceViewModel = koinInject()
    val searchViewModel: SearchViewModel = koinInject()
    val playerViewModel: PlayerViewModel = koinInject()

    val songListState by songListViewModel.state.collectAsState()
    val detailState by songListViewModel.detailState.collectAsState()
    val leaderboardState by leaderboardViewModel.state.collectAsState()
    val sourceState by sourceViewModel.state.collectAsState()
    val searchState by searchViewModel.state.collectAsState()
    val playerState by playerViewModel.state.collectAsState()

    var currentTab by remember { mutableStateOf(MainTab.PLAYLIST) }
    var showQueueSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        sourceViewModel.restoreSavedScripts()
        songListViewModel.ensureLoaded()
    }

    LaunchedEffect(currentTab) {
        when (currentTab) {
            MainTab.PLAYLIST -> songListViewModel.ensureLoaded()
            MainTab.LEADERBOARD -> leaderboardViewModel.ensureLoaded()
            MainTab.SEARCH,
            MainTab.SETTINGS -> Unit
        }
    }

    XMusicTheme {
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
                bottomBar = {
                    Column {
                        if (playerState.playback.currentTrack != null) {
                            MiniPlayerBar(
                                playback = playerState.playback,
                                onOpenFullPlayer = { onShowFullPlayerChange(true) },
                                onTogglePlayPause = playerViewModel::togglePlayPause,
                                onSkipToNext = playerViewModel::skipToNext,
                                onOpenQueue = { showQueueSheet = true }
                            )
                        }
                        NavigationBar {
                            MainTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = currentTab == tab,
                                    onClick = { currentTab = tab },
                                    icon = { Icon(tab.icon, contentDescription = null) },
                                    label = { Text(tab.title) }
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                when (currentTab) {
                    MainTab.PLAYLIST -> SongListScreen(
                        state = songListState,
                        onSelectPlatform = songListViewModel::selectPlatform,
                        onSelectSort = songListViewModel::selectSort,
                        onRefresh = songListViewModel::refresh,
                        onLoadMore = songListViewModel::loadMore,
                        onOpenDetail = songListViewModel::openDetail,
                        modifier = Modifier.padding(innerPadding)
                    )
                    MainTab.LEADERBOARD -> LeaderboardScreen(
                        state = leaderboardState,
                        currentPlayingTrackId = playerState.playback.currentTrack?.id,
                        onSelectPlatform = leaderboardViewModel::selectPlatform,
                        onSelectBoard = leaderboardViewModel::selectBoard,
                        onRefresh = leaderboardViewModel::refresh,
                        onPlayAll = leaderboardViewModel::playAll,
                        onTrackClick = leaderboardViewModel::playTrack,
                        onAddToQueue = leaderboardViewModel::addToQueue,
                        modifier = Modifier.padding(innerPadding)
                    )
                    MainTab.SEARCH -> SearchScreen(
                        state = searchState,
                        currentPlayingTrackId = playerState.playback.currentTrack?.id,
                        onKeywordChange = searchViewModel::onKeywordChange,
                        onSelectPlatform = searchViewModel::onSelectPlatform,
                        onSearch = searchViewModel::search,
                        onLoadMore = searchViewModel::loadMore,
                        onTrackClick = searchViewModel::onTrackClick,
                        onAddToQueue = searchViewModel::onAddToQueue,
                        modifier = Modifier.padding(innerPadding)
                    )
                    MainTab.SETTINGS -> SettingsScreen(
                        activeSourceName = sourceState.activeScript?.name,
                        currentQuality = playerState.playback.currentQuality,
                        onOpenSourceManager = { onShowSourceManagerChange(true) },
                        onSelectQuality = playerViewModel::setPreferredQuality,
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }

            if (detailState.songList != null) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .navigationBarsPadding()
                ) {
                    SongListDetailScreen(
                        state = detailState,
                        currentPlayingTrackId = playerState.playback.currentTrack?.id,
                        onBack = songListViewModel::clearDetail,
                        onPlayAll = songListViewModel::playAllDetailTracks,
                        onTrackClick = songListViewModel::playDetailTrack,
                        onAddToQueue = songListViewModel::addToQueue,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                    if (playerState.playback.currentTrack != null) {
                        MiniPlayerBar(
                            playback = playerState.playback,
                            onOpenFullPlayer = { onShowFullPlayerChange(true) },
                            onTogglePlayPause = playerViewModel::togglePlayPause,
                            onSkipToNext = playerViewModel::skipToNext,
                            onOpenQueue = { showQueueSheet = true }
                        )
                    }
                }
            }

            if (showSourceManager) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onShowSourceManagerChange(false) }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                            }
                            Text(
                                text = "返回设置",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        SourceScreen(
                            state = sourceState,
                            onPickLocalFile = {
                                onPickLocalScriptFile { content ->
                                    sourceViewModel.importFromContent(content)
                                }
                            },
                            onImportFromUrl = sourceViewModel::importFromUrl,
                            onImportFromContent = sourceViewModel::importFromContent,
                            onActivateScript = sourceViewModel::activateScript,
                            onDeleteScript = sourceViewModel::deleteScript,
                            onDismissMessage = sourceViewModel::clearMessage,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (showFullPlayer) {
                FullPlayerScreen(
                    state = playerState,
                    onCollapse = { onShowFullPlayerChange(false) },
                    onTogglePlayPause = playerViewModel::togglePlayPause,
                    onSkipToNext = playerViewModel::skipToNext,
                    onSkipToPrevious = playerViewModel::skipToPrevious,
                    onSeekTo = playerViewModel::seekTo,
                    onCyclePlaybackMode = playerViewModel::cyclePlaybackMode,
                    onSelectQuality = playerViewModel::setPreferredQuality,
                    onToggleLyricsView = playerViewModel::toggleLyricsView,
                    onOpenQueue = { showQueueSheet = true }
                )
            }

            if (showQueueSheet) {
                PlayQueueSheet(
                    playback = playerState.playback,
                    onDismiss = { showQueueSheet = false },
                    onSelectIndex = { index ->
                        playerViewModel.playQueueIndex(index)
                        showQueueSheet = false
                    },
                    onRemoveIndex = playerViewModel::removeQueueIndex,
                    onClearQueue = playerViewModel::clearQueue
                )
            }
        }
    }
}
