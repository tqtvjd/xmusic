package com.xmusic.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.xmusic.app.theme.XMusicTheme
import com.xmusic.feature.player.FullPlayerScreen
import com.xmusic.feature.player.MiniPlayerBar
import com.xmusic.feature.player.PlayQueueSheet
import com.xmusic.feature.player.PlayerViewModel
import com.xmusic.feature.search.SearchScreen
import com.xmusic.feature.search.SearchViewModel
import com.xmusic.feature.source.SourceScreen
import com.xmusic.feature.source.SourceViewModel
import org.koin.compose.koinInject

private enum class MainTab(val title: String) {
    SEARCH("搜索"),
    SOURCE("音源")
}

/**
 * XMusic 跨平台根界面：组装搜索、音源管理、迷你播放条、全屏播放页与播放队列。
 */
@Composable
fun App(
    onPickLocalScriptFile: ((String) -> Unit) -> Unit = {},
    showFullPlayer: Boolean = false,
    onShowFullPlayerChange: (Boolean) -> Unit = {}
) {
    val sourceViewModel: SourceViewModel = koinInject()
    val searchViewModel: SearchViewModel = koinInject()
    val playerViewModel: PlayerViewModel = koinInject()

    val sourceState by sourceViewModel.state.collectAsState()
    val searchState by searchViewModel.state.collectAsState()
    val playerState by playerViewModel.state.collectAsState()

    var currentTab by remember { mutableStateOf(MainTab.SEARCH) }
    var showQueueSheet by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        sourceViewModel.restoreSavedScripts()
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
                            NavigationBarItem(
                                selected = currentTab == MainTab.SEARCH,
                                onClick = { currentTab = MainTab.SEARCH },
                                icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                label = { Text(MainTab.SEARCH.title) }
                            )
                            NavigationBarItem(
                                selected = currentTab == MainTab.SOURCE,
                                onClick = { currentTab = MainTab.SOURCE },
                                icon = { Icon(Icons.Rounded.Extension, contentDescription = null) },
                                label = { Text(MainTab.SOURCE.title) }
                            )
                        }
                    }
                }
            ) { innerPadding ->
                when (currentTab) {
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
                    MainTab.SOURCE -> SourceScreen(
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
                        modifier = Modifier.padding(innerPadding)
                    )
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
