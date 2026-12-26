package com.xmusic.app

import com.xmusic.core.designsystem.component.XMusicResultDialog
import com.xmusic.core.network.NetworkMonitor
import androidx.compose.runtime.key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.feature.settings.AgreementDocument
import com.xmusic.app.storage.UserPreferencesStorage
import com.xmusic.app.storage.AppCacheCoordinator
import com.xmusic.app.storage.CacheUsageSnapshot
import com.xmusic.app.storage.UserPreferencesViewModel
import com.xmusic.core.model.containsDefaultFavorite
import com.xmusic.core.model.favoriteTrackKey
import com.xmusic.app.sync.LocalBackupViewModel
import com.xmusic.app.sync.WebDavSyncViewModel
import com.xmusic.feature.settings.AudioEffectsScreen
import com.xmusic.feature.settings.BackgroundProtectionScreen
import com.xmusic.feature.settings.BackgroundProtectionStatus
import com.xmusic.feature.settings.DisplaySettingsScreen
import com.xmusic.feature.settings.AgreementDocumentScreen
import com.xmusic.feature.settings.AgreementGateScreen
import com.xmusic.feature.mine.FavoriteCategoryPickerSheet
import com.xmusic.feature.mine.FavoritesScreen
import com.xmusic.feature.mine.buildAllFavoriteTracks
import com.xmusic.feature.mine.ImportPlaylistDialog
import com.xmusic.feature.mine.ListeningHistoryScreen
import com.xmusic.feature.sync.LocalBackupScreen
import com.xmusic.feature.mine.MineScreen
import com.xmusic.feature.mine.UserFeedbackDialog
import com.xmusic.feature.mine.UserFeedbackUiState
import com.xmusic.feature.mine.FEEDBACK_MESSAGE_MIN_LENGTH
import com.xmusic.feature.settings.SettingsScreen
import com.xmusic.feature.settings.UpdateUiState
import com.xmusic.feature.settings.UpdateViewModel
import com.xmusic.feature.sync.WebDavSettingsScreen
import com.xmusic.core.designsystem.theme.LocalShowOriginalPlatformName
import com.xmusic.core.designsystem.theme.XMusicTheme
import com.xmusic.core.network.UpdateRoute
import com.xmusic.core.model.CrashReporter
import com.xmusic.core.model.FeedbackSubmission
import com.xmusic.core.model.FeedbackSubmitResult
import com.xmusic.core.model.NetworkAvailability
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.UserFeedbackReporter
import com.xmusic.core.designsystem.component.LocalPlaybackWaveVisible
import com.xmusic.core.designsystem.component.TrackRowPlayback
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.player.AudioPlayerEngine
import com.xmusic.core.player.SleepTimer
import com.xmusic.feature.discover.LeaderboardScreen
import com.xmusic.feature.discover.LeaderboardViewModel
import com.xmusic.feature.discover.SongListDetailScreen
import com.xmusic.feature.discover.SongListScreen
import com.xmusic.feature.discover.SongListViewModel
import com.xmusic.feature.player.FullPlayerScreen
import com.xmusic.feature.player.MiniPlayerBar
import com.xmusic.feature.player.PlayerTransitionHost
import com.xmusic.feature.player.PlayQueueSheet
import com.xmusic.feature.player.PlaybackErrorBar
import com.xmusic.feature.player.PlaybackSourceGuideDialog
import com.xmusic.feature.player.PlayerViewModel
import com.xmusic.feature.player.SwitchSourceDialog
import com.xmusic.feature.player.formatFriendlyError
import com.xmusic.feature.search.SearchScreen
import com.xmusic.feature.search.SearchViewModel
import com.xmusic.feature.source.SourceScreen
import com.xmusic.feature.source.SourceViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private enum class MainTab(val title: String, val icon: ImageVector) {
    DISCOVER("发现", XMusicIcons.Explore),
    LEADERBOARD("排行榜", XMusicIcons.Leaderboard),
    MINE("我的", XMusicIcons.PersonOutline)
}

/**
 * XMusic 跨平台根界面：三栏导航（发现/排行榜/我的）和全局搜索+ 黑胶悬浮迷你条 + 全屏黑胶播放页共享元素转场。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun App(
    isAppForeground: Boolean = true,
    widgetAdded: Boolean = false,
    onPinWidget: (Boolean) -> Unit = {},
    onRequestDesktopLyricToggle: (Boolean) -> Unit = {},
    onRequestBluetoothLyricToggle: (Boolean) -> Unit = {},
    backgroundProtectionStatus: BackgroundProtectionStatus = BackgroundProtectionStatus(),
    onOpenBatteryOptimization: () -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    onOpenBackgroundAutoStart: () -> Unit = {},
    onOpenAppInfo: () -> Unit = {},
    onOpenAutoStart: () -> Unit = {},
    onShowToast: (String) -> Unit = {},
    onOpenCaptivePortalSettings: () -> Unit = {},
    onPickLocalScriptFile: ((String?) -> Unit) -> Unit = {},
    onPickBackupFile: ((ByteArray?) -> Unit) -> Unit = {},
    onSaveBackupFile: (fileName: String, bytes: ByteArray, onResult: (Boolean?) -> Unit) -> Unit = { _, _, cb -> cb(null) },
    showFullPlayer: Boolean = false,
    allowAutoPlayOnLaunch: Boolean = true,
    onPlaybackControllerReady: (AudioPlayerController) -> Unit = {},
    onShowFullPlayerChange: (Boolean) -> Unit = {},
    showFavorites: Boolean = false,
    onShowFavoritesChange: (Boolean) -> Unit = {},
    showSearch: Boolean = false,
    onShowSearchChange: (Boolean) -> Unit = {},
    showHistory: Boolean = false,
    onShowHistoryChange: (Boolean) -> Unit = {},
    showSettings: Boolean = false,
    onShowSettingsChange: (Boolean) -> Unit = {},
    showDisplaySettings: Boolean = false,
    onShowDisplaySettingsChange: (Boolean) -> Unit = {},
    showBackgroundProtection: Boolean = false,
    onShowBackgroundProtectionChange: (Boolean) -> Unit = {},
    showAudioEffects: Boolean = false,
    audioEffectsFromPlayer: Boolean = false,
    onShowAudioEffectsChange: (Boolean, Boolean) -> Unit = { _, _ -> },
    showSourceManager: Boolean = false,
    onShowSourceManagerChange: (Boolean) -> Unit = {},
    showWebDavSettings: Boolean = false,
    onShowWebDavSettingsChange: (Boolean) -> Unit = {},
    showLocalBackup: Boolean = false,
    onShowLocalBackupChange: (Boolean) -> Unit = {},
    showAgreementDocument: Boolean = false,
    onShowAgreementDocumentChange: (Boolean) -> Unit = {},
    detailSearchCloseSignal: Int = 0,
    onDetailSearchBackInterceptChange: (Boolean) -> Unit = {},
    onForceDarkStatusBarChange: (Boolean) -> Unit = {},
    appVersionName: String? = null,
    updateDialog: @Composable (UpdateUiState, () -> Unit, () -> Unit, (UpdateRoute) -> Unit, () -> Unit) -> Unit,
    onExitApp: () -> Unit = {}
) {
    val userPrefsStorage: UserPreferencesStorage = koinInject()
    val crashReporter: CrashReporter = koinInject()
    val feedbackReporter: UserFeedbackReporter = koinInject()
    val networkMonitor: NetworkMonitor = koinInject()
    val initialDisplayPrefs = remember { userPrefsStorage.loadDisplayPreferences() }
    var acceptedAgreementVersion by remember {
        mutableIntStateOf(userPrefsStorage.loadAcceptedAgreementVersion())
    }

    // 首启许可协议门禁：未同意当前版本前不初始化任何业务数据，也不进入主界面。
    if (acceptedAgreementVersion < AgreementDocument.VERSION) {
        XMusicTheme(
            themeMode = initialDisplayPrefs.themeMode,
            dynamicColor = initialDisplayPrefs.dynamicColorEnabled,
            themePreset = initialDisplayPrefs.themePreset
        ) {
            AgreementGateScreen(
                onAccept = {
                    userPrefsStorage.saveAcceptedAgreementVersion(AgreementDocument.VERSION)
                    crashReporter.initialize()
                    networkMonitor.start()
                    acceptedAgreementVersion = AgreementDocument.VERSION
                },
                onReject = onExitApp
            )
        }
        return
    }

    val updates: UpdateViewModel = koinInject()
    val updateState by updates.state.collectAsState()
    LaunchedEffect(updates) { updates.check(manual = false) }
    val userPrefsViewModel: UserPreferencesViewModel = koinInject()
    val displayPrefs by userPrefsViewModel.displayPreferences.collectAsState()
    val songListViewModel: SongListViewModel = koinInject()
    val leaderboardViewModel: LeaderboardViewModel = koinInject()
    val sourceViewModel: SourceViewModel = koinInject()
    val searchViewModel: SearchViewModel = koinInject()
    val playerViewModel: PlayerViewModel = koinInject()
    val playerController: AudioPlayerController = koinInject()
    val audioPlayerEngine: AudioPlayerEngine = koinInject()
    val controls: PlaybackControls = koinInject()
    val sleepTimer: SleepTimer = koinInject()
    val appCacheCoordinator: AppCacheCoordinator = koinInject()
    val webDavSyncViewModel: WebDavSyncViewModel = koinInject()
    val localBackupViewModel: LocalBackupViewModel = koinInject()
    val externalPlaylistImportViewModel: ExternalPlaylistImportViewModel = koinInject()
    val appScope = rememberCoroutineScope()
    var feedbackUiState by remember { mutableStateOf(UserFeedbackUiState()) }

    val songListState by songListViewModel.state.collectAsState()
    val detailState by songListViewModel.detailState.collectAsState()
    val leaderboardState by leaderboardViewModel.state.collectAsState()
    val sourceState by sourceViewModel.state.collectAsState()
    LaunchedEffect(sourceState.importToast) {
        sourceState.importToast?.let { message ->
            onShowToast(message)
            sourceViewModel.clearImportToast()
        }
    }
    val searchState by searchViewModel.state.collectAsState()
    var playerState by remember { mutableStateOf(playerViewModel.state.value) }
    LaunchedEffect(playerViewModel, isAppForeground) {
        playerViewModel.setLyricDemandActive(isAppForeground)
        if (!isAppForeground) return@LaunchedEffect
        // 回前台立即同步一次最新播放状态，退后台期间暂停订阅，避免后台每 500ms 触发 UI 重组。
        playerState = playerViewModel.state.value
        playerViewModel.state.collect { playerState = it }
    }
    val switchSourceState by playerViewModel.switchSourceState.collectAsState()
    val playlistNotice by externalPlaylistImportViewModel.lastNotice.collectAsState()
    val importPlaylistState by externalPlaylistImportViewModel.state.collectAsState()
    val playbackPrefs by userPrefsViewModel.playbackPreferences.collectAsState()
    val favoriteCategories by userPrefsViewModel.favoriteCategories.collectAsState()
    val favoriteTracks by userPrefsViewModel.favoriteTracks.collectAsState()
    val favoriteSongLists by userPrefsViewModel.favoriteSongLists.collectAsState()
    val listeningHistory by userPrefsViewModel.listeningHistory.collectAsState()
    val webDavState by webDavSyncViewModel.state.collectAsState()
    val localBackupState by localBackupViewModel.state.collectAsState()

    var currentTab by remember { mutableStateOf(MainTab.DISCOVER) }
    var searchCenter by remember { mutableStateOf(Offset.Zero) }
    var requestSearchInput by remember { mutableStateOf(false) }
    val searchSongs = key(searchState.submissionId) { rememberLazyListState() }
    val searchPlaylists = key(searchState.submissionId) { rememberLazyListState() }
    val mineList = rememberLazyListState()
    val boardList = key(leaderboardState.selectedPlatform, leaderboardState.selectedBoardId) {
        rememberLazyListState()
    }
    val searchProgress = remember { Animatable(0f) }
    val animatingSearch by remember { derivedStateOf { searchProgress.value > 0f } }
    val searchMounted = showSearch || animatingSearch
    val openSearch: ((Offset) -> Unit)? = if (searchMounted) null else { center ->
        searchCenter = center
        requestSearchInput = true
        onShowSearchChange(true)
    }
    LaunchedEffect(showSearch) {
        val target = if (showSearch) 1f else 0f
        val duration = (if (showSearch) 320 else 280) * kotlin.math.abs(target - searchProgress.value)
        searchProgress.animateTo(target, tween(duration.toInt(), easing = LinearEasing))
    }
    var mineGroupId by remember { mutableStateOf<String?>(null) }
    var createMineGroup by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var detailImmersiveStatusBar by remember { mutableStateOf(false) }
    var showPlaybackSourceGuide by remember { mutableStateOf(false) }
    var sourceImportHighlightToken by remember { mutableLongStateOf(0L) }
    var sourcesRestored by remember { mutableStateOf(false) }
    var categoryPickerTrack by remember { mutableStateOf<Track?>(null) }
    var cacheUsage by remember { mutableStateOf(CacheUsageSnapshot()) }

    fun playWithSource(play: () -> Unit) {
        if (!sourcesRestored) return
        if (sourceViewModel.state.value.scripts.isEmpty()) {
            playerViewModel.clearPlaybackNotice()
            showPlaybackSourceGuide = true
        } else {
            play()
        }
    }

    fun openSourceManagerForImport() {
        sourceImportHighlightToken += 1
        songListViewModel.clearDetail()
        onShowFullPlayerChange(false)
        onShowFavoritesChange(false)
        onShowHistoryChange(false)
        onShowSearchChange(false)
        onShowDisplaySettingsChange(false)
        onShowBackgroundProtectionChange(false)
        onShowWebDavSettingsChange(false)
        onShowLocalBackupChange(false)
        onShowAgreementDocumentChange(false)
        currentTab = MainTab.MINE
        onShowSettingsChange(true)
        onShowSourceManagerChange(true)
    }

    LaunchedEffect(showSourceManager) {
        if (!showSourceManager) sourceImportHighlightToken = 0L
    }

    val skipToNext: () -> Unit = { playWithSource { controls.dispatch(PlaybackControls.Action.NEXT) } }
    val togglePlayback: () -> Unit = {
        when (playerController.state.value.status) {
            PlaybackStatus.PLAYING, PlaybackStatus.LOADING, PlaybackStatus.BUFFERING ->
                controls.dispatch(PlaybackControls.Action.TOGGLE)
            else -> playWithSource { controls.dispatch(PlaybackControls.Action.TOGGLE) }
        }
    }

    LaunchedEffect(sourceState.activeScriptId, sourceState.scripts.isEmpty()) {
        playerViewModel.clearPlaybackNotice()
    }
    LaunchedEffect(Unit) {
        onPlaybackControllerReady(playerController)
        controls.restoreIfEmpty(playerController)
        songListViewModel.ensureLoaded()
        sourceViewModel.restoreSavedScriptsSuspend()
        sourcesRestored = true
        if (allowAutoPlayOnLaunch && playbackPrefs.autoPlayOnLaunch &&
            sourceViewModel.state.value.scripts.isNotEmpty() &&
            playerController.state.value.queue.isNotEmpty()
        ) {
            controls.dispatch(PlaybackControls.Action.PLAY, playerController)
        }
    }

    LaunchedEffect(showSettings) {
        if (showSettings) {
            cacheUsage = appCacheCoordinator.getCacheUsage()
        }
    }

    LaunchedEffect(currentTab) {
        when (currentTab) {
            MainTab.DISCOVER -> songListViewModel.ensureLoaded()
            MainTab.LEADERBOARD -> leaderboardViewModel.ensureLoaded()
            MainTab.MINE -> Unit
        }
    }

    val hasMainSubOverlay = showFavorites ||
        showHistory ||
        showSettings ||
        showDisplaySettings ||
        showBackgroundProtection ||
        showAudioEffects ||
        showSourceManager ||
        showWebDavSettings ||
        showLocalBackup ||
        showAgreementDocument
    val hasOverlay = detailState.songList != null || hasMainSubOverlay || showSearch
    LaunchedEffect(detailImmersiveStatusBar, detailState.songList, showFullPlayer, hasMainSubOverlay) {
        onForceDarkStatusBarChange(
            detailImmersiveStatusBar &&
                detailState.songList != null &&
                !showFullPlayer &&
                !hasMainSubOverlay
        )
    }
    LaunchedEffect(detailState.songList?.id, detailState.songList?.platform) {
        if (detailState.songList == null) {
            onDetailSearchBackInterceptChange(false)
        }
    }
    val songListGridState = rememberLazyGridState()

    val currentTrack = playerState.playback.currentTrack
    val rowPlayback = currentTrack?.let {
        TrackRowPlayback(it.platform, it.id, playerState.playback.status)
    }
    LaunchedEffect(currentTrack?.platform, currentTrack?.id) {
        if (currentTrack != null) {
            userPrefsViewModel.recordListeningHistory(currentTrack)
        }
    }
    val searchKeyboardVisible = searchMounted && WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val showMiniBar = currentTrack != null && !searchKeyboardVisible &&
        !showSettings &&
        !showDisplaySettings &&
        !showBackgroundProtection &&
        !showAudioEffects &&
        !showSourceManager &&
        !showWebDavSettings &&
        !showLocalBackup &&
        !showAgreementDocument

    val networkStatus by networkMonitor.status.collectAsState()
    var lastNetworkAvailability by remember { mutableStateOf(networkStatus.availability) }
    LaunchedEffect(networkStatus.availability) {
        val prev = lastNetworkAvailability
        val curr = networkStatus.availability
        lastNetworkAvailability = curr
        if ((prev == NetworkAvailability.OFFLINE || prev == NetworkAvailability.CAPTIVE_PORTAL) &&
            curr == NetworkAvailability.ONLINE
        ) {
            onShowToast("网络已恢复")
        }
    }

    var lastShownSourceSwitchRevision by remember { mutableLongStateOf(playerState.playback.sourceSwitchRevision) }
    LaunchedEffect(playerState.playback.sourceSwitchRevision) {
        val revision = playerState.playback.sourceSwitchRevision
        if (revision > lastShownSourceSwitchRevision) {
            lastShownSourceSwitchRevision = revision
            playerState.playback.sourceSwitchNotice?.takeIf { it.isNotBlank() }?.let(onShowToast)
        }
    }
    var lastShownHiddenErrorRevision by remember { mutableLongStateOf(playerState.playback.errorRevision) }
    LaunchedEffect(playerState.playback.errorRevision) {
        val revision = playerState.playback.errorRevision
        val error = playerState.playback.error
        if (revision > lastShownHiddenErrorRevision) {
            lastShownHiddenErrorRevision = revision
            if (error != null && !showFullPlayer && !showMiniBar) {
                onShowToast(formatFriendlyError(error))
            }
        }
    }

    val tabBottomPadding = 76.dp
    val overlayBottomPadding = 96.dp
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var cachedDetailState by remember { mutableStateOf(detailState) }
    SideEffect {
        if (detailState.songList != null) {
            cachedDetailState = detailState
        }
    }
    LaunchedEffect(detailState.songList != null) {
        if (detailState.songList != null) {
            // 底层主界面与搜索页已常驻保活，进入详情页时主动清焦点并收起软键盘，避免搜索框键盘残留。
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    val favoriteCountByTrack = remember(favoriteCategories) {
        buildMap {
            favoriteCategories.forEach { category ->
                category.tracks.forEach { track ->
                    val key = track.favoriteTrackKey()
                    put(key, (get(key) ?: 0) + 1)
                }
            }
        }
    }
    val favoriteCountProvider: (Track) -> Int = { track ->
        favoriteCountByTrack[track.favoriteTrackKey()] ?: 0
    }

    XMusicTheme(
        themeMode = displayPrefs.themeMode,
        dynamicColor = displayPrefs.dynamicColorEnabled,
        themePreset = displayPrefs.themePreset
    ) {
        if (updateState.prompt != null || updateState.invalidSignature) {
            updateDialog(updateState, updates::dismiss, updates::skip, updates::selectRoute) {
                updates.check(manual = true)
            }
        }
        CompositionLocalProvider(
            LocalShowOriginalPlatformName provides displayPrefs.showOriginalPlatformName,
            LocalPlaybackWaveVisible provides isAppForeground
        ) {
        SharedTransitionLayout {
            val sharedTransitionActive = isTransitionActive
            // 转场结束后按共享元素 API 约定卸下底层歌单卡片的隐藏锚点，复位匹配状态；
            // 否则详情页封面会被持久匹配锁死在转场期的旧 bounds 上，展开/收起简介时高度动画触发
            // matchParentSize 居中位移，导致封面图片上下跳动。
            var detailCoverTransitionSettled by remember { mutableStateOf(false) }
            val detailActive = detailState.songList != null
            LaunchedEffect(detailActive, sharedTransitionActive) {
                if (!detailActive) {
                    detailCoverTransitionSettled = false
                } else if (!sharedTransitionActive) {
                    delay(32L)
                    detailCoverTransitionSettled = true
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                PlayerTransitionHost(
                    playback = playerState.playback,
                    expanded = showFullPlayer && currentTrack != null,
                    lyrics = playerState.showLyrics,
                    miniVisible = showMiniBar,
                    onExpandedChange = onShowFullPlayerChange,
                    home = { motion ->
                        val isDetailActive = detailState.songList != null
                        NetworkBannerLayout(
                            banner = homeNetworkBanner(networkStatus.availability, isDetailActive, hasMainSubOverlay),
                            onOpenCaptivePortal = onOpenCaptivePortalSettings
                        ) {
                            // 1. 主界面常驻保活：进出歌单详情页时不销毁重建主 Tab 树，消除返回时的长帧掉帧。
                            val activeDetail = if (isDetailActive) detailState else cachedDetailState
                            val activeDetailCoverKey = activeDetail.songList?.let { "${it.platform.id}_${it.id}" }

                            // 主 Tab 内容区与底部导航栏纵向隔离（列表严格在 Tab 外，绝不穿透）
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(if (isDetailActive) Modifier.clearAndSetSemantics { } else Modifier)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                ) {
                                    AnimatedContent(
                                        targetState = currentTab,
                                        transitionSpec = {
                                            (fadeIn(tween(220, easing = LinearOutSlowInEasing)) +
                                                slideInVertically(tween(220, easing = LinearOutSlowInEasing)) { 18 })
                                                .togetherWith(fadeOut(tween(160)))
                                        },
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .statusBarsPadding()
                                            .then(if (searchMounted) Modifier.clearAndSetSemantics { } else Modifier)
                                            .graphicsLayer {
                                                alpha = 1f - FastOutSlowInEasing.transform(
                                                    (searchProgress.value / 0.55f).coerceIn(0f, 1f)
                                                )
                                            },
                                        label = "mainTabContent"
                                    ) { tab ->
                                        when (tab) {
                                            MainTab.DISCOVER -> SongListScreen(
                                                onOpenSearch = openSearch,
                                                state = songListState,
                                                columns = displayPrefs.playlistColumns,
                                                bottomContentPadding = tabBottomPadding,
                                                gridState = songListGridState,
                                                coverModifierProvider = { item ->
                                                    if (searchMounted || hasMainSubOverlay) {
                                                        Modifier
                                                    } else {
                                                        val itemKey = "${item.platform.id}_${item.id}"
                                                        val isMatchedDetailCover = isDetailActive && itemKey == activeDetailCoverKey
                                                        if (isMatchedDetailCover && detailCoverTransitionSettled) {
                                                            Modifier
                                                        } else {
                                                            Modifier.sharedElementWithCallerManagedVisibility(
                                                                sharedContentState = rememberSharedContentState(
                                                                    key = "playlist_cover_$itemKey"
                                                                ),
                                                                visible = !isMatchedDetailCover,
                                                                boundsTransform = { _, _ ->
                                                                    tween(
                                                                        durationMillis = 230,
                                                                        easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
                                                                    )
                                                                },
                                                                zIndexInOverlay = 0f
                                                            )
                                                        }
                                                    }
                                                },
                                                onSelectPlatform = { platform ->
                                                    userPrefsViewModel.setLastSongListPlatform(platform)
                                                    songListViewModel.selectPlatform(platform)
                                                },
                                                onSelectSort = songListViewModel::selectSort,
                                                onSelectSortId = songListViewModel::selectSortId,
                                                onSelectTag = songListViewModel::selectTag,
                                                onRefresh = songListViewModel::refresh,
                                                onLoadMore = songListViewModel::loadMore,
                                                onOpenDetail = songListViewModel::openDetail
                                            )
                                            MainTab.LEADERBOARD -> LeaderboardScreen(
                                                listState = boardList,
                                                onOpenSearch = openSearch,
                                                state = leaderboardState,
                                                rowPlayback = rowPlayback,
                                                bottomContentPadding = tabBottomPadding,
                                                onSelectPlatform = { platform ->
                                                    userPrefsViewModel.setLastLeaderboardPlatform(platform)
                                                    leaderboardViewModel.selectPlatform(platform)
                                                },
                                                onSelectBoard = leaderboardViewModel::selectBoard,
                                                onRefresh = leaderboardViewModel::refresh,
                                                onPlayAll = { playWithSource(leaderboardViewModel::playAll) },
                                                onTrackClick = { track -> playWithSource { leaderboardViewModel.playTrack(track) } },
                                                onAddToQueue = leaderboardViewModel::addToQueue,
                                                onPlayNext = { track -> playerViewModel.insertNext(track) },
                                                onManageFavorite = { track -> categoryPickerTrack = track },
                                                onSwitchSource = playerViewModel::openSwitchSource,
                                                favoriteCountProvider = favoriteCountProvider
                                            )
                                            MainTab.MINE -> MineScreen(
                                                listState = mineList,
                                                onOpenSearch = openSearch,
                                                favoriteCount = remember(favoriteCategories) {
                                                    buildAllFavoriteTracks(favoriteCategories).size
                                                },
                                                songListCount = favoriteSongLists.size,
                                                categories = favoriteCategories,
                                                historyTracks = listeningHistory,
                                                rowPlayback = rowPlayback,
                                                onPlay = { tracks, index -> playWithSource { playerController.playQueue(tracks, index) } },
                                                onAddToQueue = playerController::addToQueue,
                                                onPlayNext = { playerViewModel.insertNext(it) },
                                                onManageFavorite = { categoryPickerTrack = it },
                                                onSwitchSource = playerViewModel::openSwitchSource,
                                                favoriteCountProvider = favoriteCountProvider,
                                                bottomContentPadding = tabBottomPadding,
                                                onOpenFavorites = { id, create ->
                                                    mineGroupId = id
                                                    createMineGroup = create
                                                    onShowFavoritesChange(true)
                                                },
                                                onOpenHistory = { onShowHistoryChange(true) },
                                                onOpenFeedback = {
                                                    feedbackUiState = feedbackUiState.copy(
                                                        visible = true,
                                                        errorMessage = null
                                                    )
                                                },
                                                onOpenSettings = { onShowSettingsChange(true) }
                                            )
                                        }
                                    }

                                    if (searchMounted) {
                                        SearchScreen(
                                            modifier = Modifier.statusBarsPadding().imePadding().navigationBarsPadding(),
                                            state = searchState,
                                            rowPlayback = rowPlayback,
                                            bottomContentPadding = if (showMiniBar) 92.dp else 24.dp,
                                            origin = searchCenter,
                                            progress = { searchProgress.value },
                                            requestInput = requestSearchInput && showSearch,
                                            onInputRequested = { requestSearchInput = false },
                                            onBack = { onShowSearchChange(false) },
                                            songListState = searchSongs,
                                            playlistListState = searchPlaylists,
                                            onKeywordChange = { keyword ->
                                                searchViewModel.onKeywordChange(keyword)
                                                if (!searchState.showHistory) searchViewModel.showHistory()
                                            },
                                            onClearHistory = searchViewModel::clearHistory,
                                            onRemoveHistoryEntry = searchViewModel::removeHistoryEntry,
                                            onSearchHistoryEntry = { entry ->
                                                searchViewModel.searchHistoryEntry(entry)
                                                userPrefsViewModel.setLastSearchPlatform(entry.platform)
                                            },
                                            onLoadHotKeywords = { searchViewModel.ensureHotKeywordsLoaded() },
                                            onRefreshHotKeywords = { searchViewModel.ensureHotKeywordsLoaded(forceRefresh = true) },
                                            onSelectHotKeyword = searchViewModel::onSelectHotKeyword,
                                            onSelectSuggestion = searchViewModel::onSelectSuggestion,
                                            onFillSuggestion = searchViewModel::onFillSuggestion,
                                            onSelectPlatform = { platform ->
                                                userPrefsViewModel.setLastSearchPlatform(platform)
                                                searchViewModel.onSelectPlatform(platform)
                                            },
                                            onSelectCategory = searchViewModel::onSelectCategory,
                                            onSearch = searchViewModel::search,
                                            onRetrySearch = {
                                                searchViewModel.retrySearch()
                                                userPrefsViewModel.setLastSearchPlatform(searchViewModel.state.value.selectedPlatform)
                                            },
                                            onLoadMore = searchViewModel::loadMore,
                                            onTrackClick = { track -> playWithSource { searchViewModel.onTrackClick(track) } },
                                            onAddToQueue = searchViewModel::onAddToQueue,
                                            onPlayNext = { track -> playerViewModel.insertNext(track) },
                                            onManageFavorite = { track -> categoryPickerTrack = track },
                                            onSwitchSource = playerViewModel::openSwitchSource,
                                            favoriteCountProvider = favoriteCountProvider,
                                            onPlaylistClick = songListViewModel::openDetail
                                        )
                                        if (!showSearch) {
                                            // 收起期间阻止透明控件误触下层列表。
                                            Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { } })
                                        }
                                    }

                                    if (!hasMainSubOverlay && !searchMounted) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .height(8.dp)
                                                .background(
                                                    Brush.verticalGradient(
                                                        colors = listOf(
                                                            Color.Transparent,
                                                            Color.Black.copy(alpha = 0.09f)
                                                        )
                                                    )
                                                )
                                        )
                                    }
                                }

                                AnimatedVisibility(
                                    visible = !hasMainSubOverlay && !showSearch,
                                    enter = slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it } +
                                        fadeIn(tween(200)),
                                    exit = slideOutVertically(tween(280, easing = FastOutSlowInEasing)) { it } +
                                        fadeOut(tween(180))
                                ) {
                                    XMusicBottomNavBar(
                                        currentTab = currentTab,
                                        compact = displayPrefs.compactNavigationBar,
                                        onSelectTab = { if (!searchMounted) currentTab = it }
                                    )
                                }
                            }

                            // 2. 歌单详情页叠加层（保留封面共享元素双向转场，退出淡出与 230ms 退场飞行同频）
                            AnimatedVisibility(
                                visible = isDetailActive,
                                enter = fadeIn(tween(180, easing = LinearOutSlowInEasing)),
                                exit = fadeOut(tween(230, easing = LinearOutSlowInEasing)),
                                label = "playlistDetailOverlay"
                            ) {
                                val detailTransitionScope = this@AnimatedVisibility
                                val detailInfo = activeDetail.songList
                                val isFavList = favoriteSongLists.any {
                                    detailInfo != null && it.platform == detailInfo.platform && it.id == detailInfo.id
                                }
                                Box(modifier = Modifier.fillMaxSize()) {
                                    SongListDetailScreen(
                                        state = activeDetail,
                                        rowPlayback = rowPlayback,
                                        bottomContentPadding = overlayBottomPadding,
                                        closeSearchSignal = detailSearchCloseSignal,
                                        onSearchBackInterceptChange = onDetailSearchBackInterceptChange,
                                        coverModifier = if (detailInfo != null) {
                                            Modifier.sharedElement(
                                                sharedContentState = rememberSharedContentState(
                                                    key = "playlist_cover_${detailInfo.platform.id}_${detailInfo.id}"
                                                ),
                                                animatedVisibilityScope = detailTransitionScope,
                                                boundsTransform = { _, _ ->
                                                    tween(
                                                        durationMillis = 250,
                                                        easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
                                                    )
                                                },
                                                zIndexInOverlay = 0f
                                            )
                                        } else {
                                            Modifier
                                        },
                                        overlayLayerModifier = { zIndex ->
                                            Modifier.renderInSharedTransitionScopeOverlay(
                                                renderInOverlay = { isTransitionActive && isDetailActive },
                                                zIndexInOverlay = zIndex
                                            )
                                        },
                                        isSharedTransitionActive = isTransitionActive && isDetailActive,
                                        isFavoriteSongList = isFavList,
                                        onToggleFavoriteSongList = userPrefsViewModel::toggleFavoriteSongList,
                                        onImmersiveStatusBarChange = { immersive ->
                                            detailImmersiveStatusBar = immersive
                                        },
                                        onBack = songListViewModel::clearDetail,
                                        onRetry = songListViewModel::retryDetail,
                                        onPlayAll = { tracks -> playWithSource { songListViewModel.playDetailTracks(tracks) } },
                                        onTrackClick = { track, queue ->
                                            playWithSource { songListViewModel.playDetailTrack(track, queue) }
                                        },
                                        onAddToQueue = songListViewModel::addToQueue,
                                        onPlayNext = { track -> playerViewModel.insertNext(track) },
                                        onManageFavorite = { track -> categoryPickerTrack = track },
                                        onSwitchSource = playerViewModel::openSwitchSource,
                                        favoriteCountProvider = favoriteCountProvider
                                    )
                                    if (!isDetailActive) {
                                        // 退场淡出期间拦截触摸，防止误点正在消失的详情页曲目或按钮。
                                        Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { } })
                                    }
                                }
                            }

                            // 3. 二级全屏页：我的收藏
                            AnimatedVisibility(
                                visible = showFavorites,
                                enter = slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it } +
                                    fadeIn(tween(240)),
                                exit = slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } +
                                    fadeOut(tween(200))
                            ) {
                                FavoritesScreen(
                                    categories = favoriteCategories,
                                    initialGroupId = mineGroupId,
                                    initialCreate = createMineGroup,
                                    favoriteSongLists = favoriteSongLists,
                                    sortBy = displayPrefs.favoriteSortBy,
                                    sortOrder = displayPrefs.favoriteSortOrder,
                                    onSortChange = userPrefsViewModel::setFavoriteSort,
                                    rowPlayback = rowPlayback,
                                    bottomContentPadding = overlayBottomPadding,
                                    onBack = { onShowFavoritesChange(false) },
                                    onPlayAll = { tracks ->
                                        if (tracks.isNotEmpty()) {
                                            playWithSource { playerController.playQueue(tracks, 0) }
                                        }
                                    },
                                    onTrackClick = { track, queue ->
                                        val idx = queue.indexOfFirst {
                                            it.platform == track.platform && it.id == track.id
                                        }.coerceAtLeast(0)
                                        playWithSource { playerController.playQueue(queue, idx) }
                                    },
                                    onAddToQueue = playerController::addToQueue,
                                    onPlayNext = { track -> playerViewModel.insertNext(track) },
                                    onCreateCategory = userPrefsViewModel::createFavoriteCategory,
                                    onRenameCategory = userPrefsViewModel::renameFavoriteCategory,
                                    onDeleteCategory = userPrefsViewModel::deleteFavoriteCategory,
                                    onManageTrackCategories = { track -> categoryPickerTrack = track },
                                    onRemoveFromCategory = userPrefsViewModel::removeTrackFromCategory,
                                    onReorderCategoryTracks = userPrefsViewModel::reorderCategoryTracks,
                                    onRemoveTracksFromCategory = userPrefsViewModel::removeTracksFromCategory,
                                    onRemoveTracksFromAllCategories = userPrefsViewModel::removeTracksFromAllCategories,
                                    onRestoreTracksToCategories = userPrefsViewModel::restoreTracksToCategories,
                                    onOpenSongList = { songList ->
                                        onShowFavoritesChange(false)
                                        songListViewModel.openDetail(songList)
                                    },
                                    onRemoveFavoriteSongList = userPrefsViewModel::toggleFavoriteSongList,
                                    onOpenImportPlaylist = externalPlaylistImportViewModel::open,
                                    onSwitchSource = playerViewModel::openSwitchSource
                                )
                            }

                            // 3.5 二级全屏页：试听记录
                            AnimatedVisibility(
                                visible = showHistory,
                                enter = slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it } +
                                    fadeIn(tween(240)),
                                exit = slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } +
                                    fadeOut(tween(200))
                            ) {
                                ListeningHistoryScreen(
                                    historyTracks = listeningHistory,
                                    rowPlayback = rowPlayback,
                                    bottomContentPadding = overlayBottomPadding,
                                    onBack = { onShowHistoryChange(false) },
                                    onPlayAll = {
                                        if (listeningHistory.isNotEmpty()) {
                                            playWithSource { playerController.playQueue(listeningHistory, 0) }
                                        }
                                    },
                                    onClearHistory = userPrefsViewModel::clearListeningHistory,
                                    onTrackClick = { track ->
                                        val idx = listeningHistory.indexOfFirst {
                                            it.platform == track.platform && it.id == track.id
                                        }.coerceAtLeast(0)
                                        playWithSource { playerController.playQueue(listeningHistory, idx) }
                                    },
                                    onAddToQueue = playerController::addToQueue,
                                    onPlayNext = { track -> playerViewModel.insertNext(track) },
                                    onManageFavorite = { track -> categoryPickerTrack = track },
                                    onSwitchSource = playerViewModel::openSwitchSource,
                                    favoriteCountProvider = favoriteCountProvider
                                )
                            }

                            // 4. 二级全屏页：设置
                            AnimatedVisibility(
                                visible = showSettings,
                                enter = slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it } +
                                    fadeIn(tween(240)),
                                exit = slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } +
                                    fadeOut(tween(200))
                            ) {
                                SettingsScreen(
                                    widgetAdded = widgetAdded,
                                    onPinWidget = onPinWidget,
                                    onOpenAutoStart = onOpenAutoStart,
                                    onToggleDesktopLyric = onRequestDesktopLyricToggle,
                                    onUpdateDesktopLyric = userPrefsViewModel::updateDesktopLyric,
                                    onToggleBluetoothLyric = onRequestBluetoothLyricToggle,
                                    backgroundProtectionStatus = backgroundProtectionStatus,
                                    onOpenBackgroundProtection = { onShowBackgroundProtectionChange(true) },
                                    onOpenAudioEffects = { onShowAudioEffectsChange(true, false) },
                                    appVersionName = appVersionName,
                                    updateState = updateState,
                                    onCheckUpdate = { updates.check(manual = true) },
                                    onAutoUpdateChange = updates::setEnabled,
                                    activeSourceName = sourceState.activeScript?.name,
                                    currentQuality = playerState.playback.currentQuality,
                                    displayPreferences = displayPrefs,
                                    playbackPreferences = playbackPrefs,
                                    currentCacheSizeBytes = cacheUsage.totalBytes,
                                    currentAudioCacheSizeBytes = cacheUsage.audioBytes,
                                    currentOtherCacheSizeBytes = cacheUsage.otherBytes,
                                    webDavConfigured = webDavState.config.isConfigured,
                                    onBack = { onShowSettingsChange(false) },
                                    onOpenDisplaySettings = { onShowDisplaySettingsChange(true) },
                                    onOpenSourceManager = { onShowSourceManagerChange(true) },
                                    onSelectQuality = playerViewModel::setPreferredQuality,
                                    onSelectMobileNetworkQuality = userPrefsViewModel::setMobileNetworkQuality,
                                    onToggleAudioOffload = userPrefsViewModel::setAudioOffload,
                                    onToggleAutoPlayOnLaunch = userPrefsViewModel::setAutoPlayOnLaunch,
                                    onSelectAutoSwitchSourceMode = userPrefsViewModel::setAutoSwitchSourceMode,
                                    onToggleSmartSkipDurationMismatch = userPrefsViewModel::setSmartSkipDurationMismatch,
                                    onSelectMaxCacheSize = { maxBytes ->
                                        userPrefsViewModel.setMaxCacheSizeBytes(maxBytes)
                                        appScope.launch {
                                            appCacheCoordinator.updateMaxAudioCacheSizeBytes(maxBytes)
                                            cacheUsage = appCacheCoordinator.getCacheUsage()
                                        }
                                    },
                                    onClearAudioCache = {
                                        appScope.launch {
                                            appCacheCoordinator.clearAllCaches()
                                            cacheUsage = appCacheCoordinator.getCacheUsage()
                                        }
                                    },
                                    onOpenWebDavSettings = {
                                        webDavSyncViewModel.clearMessage()
                                        onShowWebDavSettingsChange(true)
                                    },
                                    onOpenLocalBackup = {
                                        onShowLocalBackupChange(true)
                                    },
                                    onOpenAgreement = { onShowAgreementDocumentChange(true) }
                                )
                            }

                            // 5. 三级全屏页：显示设置
                            AnimatedVisibility(
                                visible = showDisplaySettings,
                                enter = slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it } +
                                    fadeIn(tween(240)),
                                exit = slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } +
                                    fadeOut(tween(200))
                            ) {
                                DisplaySettingsScreen(
                                    preferences = displayPrefs,
                                    onBack = { onShowDisplaySettingsChange(false) },
                                    onSelectColumns = userPrefsViewModel::setPlaylistColumns,
                                    onToggleCompactNav = userPrefsViewModel::setCompactNavigationBar,
                                    onToggleShowOriginalPlatformName = userPrefsViewModel::setShowOriginalPlatformName,
                                    onSelectThemeMode = userPrefsViewModel::setThemeMode,
                                    onToggleDynamicColor = userPrefsViewModel::setDynamicColorEnabled,
                                    onSelectThemePreset = userPrefsViewModel::setThemePreset
                                )
                            }

                            // 5b. 三级全屏页：后台播放保护
                            AnimatedVisibility(
                                visible = showBackgroundProtection,
                                enter = slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it } +
                                    fadeIn(tween(240)),
                                exit = slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } +
                                    fadeOut(tween(200))
                            ) {
                                BackgroundProtectionScreen(
                                    status = backgroundProtectionStatus,
                                    onBack = { onShowBackgroundProtectionChange(false) },
                                    onOpenBatteryOptimization = onOpenBatteryOptimization,
                                    onOpenNotificationSettings = onOpenNotificationSettings,
                                    onOpenAutoStart = onOpenBackgroundAutoStart,
                                    onOpenAppInfo = onOpenAppInfo
                                )
                            }

                            // 6. 三级全屏页：自定义音源管理
                            AnimatedVisibility(
                                visible = showSourceManager,
                                enter = slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it } +
                                    fadeIn(tween(240)),
                                exit = slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } +
                                    fadeOut(tween(200))
                            ) {
                                SourceScreen(
                                    state = sourceState,
                                    onBack = { onShowSourceManagerChange(false) },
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
                                    onCheckHealth = { scriptId ->
                                        sourceViewModel.checkHealth(
                                            scriptId,
                                            listOfNotNull(currentTrack) + listeningHistory + favoriteTracks
                                        )
                                    },
                                    importHighlightToken = sourceImportHighlightToken
                                )
                            }

                            // 6.5 三级全屏页：WebDAV 同步设置
                            AnimatedVisibility(
                                visible = showWebDavSettings,
                                enter = slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it } +
                                    fadeIn(tween(240)),
                                exit = slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } +
                                    fadeOut(tween(200))
                            ) {
                                WebDavSettingsScreen(
                                    state = webDavState,
                                    onBack = { onShowWebDavSettingsChange(false) },
                                    onServerUrlChange = { url ->
                                        webDavSyncViewModel.updateConfig { it.copy(serverUrl = url) }
                                    },
                                    onUsernameChange = { user ->
                                        webDavSyncViewModel.updateConfig { it.copy(username = user) }
                                    },
                                    onPasswordChange = { pwd ->
                                        webDavSyncViewModel.updateConfig { it.copy(password = pwd) }
                                    },
                                    onRemoteDirChange = { dir ->
                                        webDavSyncViewModel.updateConfig { it.copy(remoteDir = dir) }
                                    },
                                    onIncludeScriptsChange = { include ->
                                        webDavSyncViewModel.updateConfig { it.copy(includeScripts = include) }
                                    },
                                    onTestConnection = webDavSyncViewModel::testConnection,
                                    onBackupNow = webDavSyncViewModel::backupNow,
                                    onRestoreNow = webDavSyncViewModel::restoreNow,
                                    onDismissMessage = webDavSyncViewModel::clearMessage,
                                    onRecoverCredentials = webDavSyncViewModel::recoverCredentials
                                )
                            }

                            // 6.55 三级全屏页：本地导入与导出
                            AnimatedVisibility(
                                visible = showLocalBackup,
                                enter = slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it } +
                                    fadeIn(tween(240)),
                                exit = slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } +
                                    fadeOut(tween(200))
                            ) {
                                LocalBackupScreen(
                                    state = localBackupState,
                                    onBack = { onShowLocalBackupChange(false) },
                                    onSelectExportFormat = localBackupViewModel::setExportFormat,
                                    onIncludeScriptsChange = localBackupViewModel::setIncludeScripts,
                                    onLxIncludeHistoryChange = localBackupViewModel::setLxIncludeHistory,
                                    onExportClick = {
                                        localBackupViewModel.exportBackup(onSaveBackupFile)
                                    },
                                    onPickImportFileClick = {
                                        localBackupViewModel.clearMessage()
                                        onPickBackupFile(localBackupViewModel::inspectImportBytes)
                                    },
                                    onToggleLxListSelection = localBackupViewModel::toggleLxImportListSelection,
                                    onConfirmRestoreXMusic = localBackupViewModel::confirmRestoreXMusicBackup,
                                    onConfirmImportLx = localBackupViewModel::confirmImportLxBackup,
                                    onDismissMessage = localBackupViewModel::clearMessage,
                                    onDismissPendingImport = localBackupViewModel::dismissPendingImport
                                )
                            }

                            // 6.6 三级全屏页：用户许可协议文档
                            AnimatedVisibility(
                                visible = showAgreementDocument,
                                enter = slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it } +
                                    fadeIn(tween(240)),
                                exit = slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } +
                                    fadeOut(tween(200))
                            ) {
                                AgreementDocumentScreen(
                                    onBack = { onShowAgreementDocumentChange(false) }
                                )
                            }

                            // 7. 底部悬浮黑胶胶囊（单实例悬浮，位于底栏上方或手势安全区上方）
                            val targetMiniBottomOffset = when {
                                hasOverlay -> 12.dp
                                displayPrefs.compactNavigationBar -> 54.dp
                                else -> 64.dp
                            }
                            val miniBottomOffset by animateDpAsState(
                                targetValue = targetMiniBottomOffset,
                                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                                label = "miniBarBottomOffset"
                            )
                            AnimatedVisibility(
                                visible = showMiniBar,
                                enter = slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it } +
                                    fadeIn(tween(220)),
                                exit = slideOutVertically(tween(240, easing = FastOutSlowInEasing)) { it } +
                                    fadeOut(tween(180)),
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(bottom = miniBottomOffset)
                            ) {
                                Box {
                                    MiniPlayerBar(
                                        playback = playerState.playback,
                                        transition = motion,
                                        onOpenFullPlayer = { onShowFullPlayerChange(true) },
                                        onTogglePlayPause = togglePlayback,
                                        onSkipToNext = skipToNext,
                                        onOpenQueue = { showQueueSheet = true }
                                    )
                                    PlaybackErrorBar(playerState.playbackNotice, Modifier.padding(horizontal = 14.dp))
                                }
                            }
                        }
                    },
                    detail = { motion ->
                        val sleepTimerState by sleepTimer.state.collectAsState()
                        FullPlayerScreen(
                            state = playerState,
                            sleepTimerState = sleepTimerState,
                            onSleepTimerPreset = sleepTimer::setPreset,
                            onCancelSleepTimer = sleepTimer::cancel,
                            transition = motion,
                            isFavorite = currentTrack != null && favoriteCategories.containsDefaultFavorite(currentTrack),
                            onCollapse = { onShowFullPlayerChange(false) },
                            onTogglePlayPause = togglePlayback,
                            onSkipToNext = skipToNext,
                            onSkipToPrevious = { playWithSource { controls.dispatch(PlaybackControls.Action.PREVIOUS) } },
                            onSeekTo = controls::seekTo,
                            onSeekToLyricLine = playerViewModel::seekToLyricLine,
                            onNudgeLyricOffset = playerViewModel::nudgeLyricOffset,
                            onResetLyricOffset = playerViewModel::resetLyricOffset,
                            lyricTextAlign = displayPrefs.lyricTextAlign,
                            lyricFontSize = displayPrefs.lyricFontSize,
                            showLyricTranslation = displayPrefs.showLyricTranslation,
                            showLyricRomaji = displayPrefs.showLyricRomaji,
                            desktopLyricEnabled = displayPrefs.desktopLyric.enabled,
                            desktopLyricLocked = displayPrefs.desktopLyric.locked,
                            bluetoothLyricEnabled = displayPrefs.bluetoothLyricEnabled,
                            audioEffectsEnabled = playbackPrefs.audioEffects.isAnyEnabled,
                            showOriginalPlatformName = displayPrefs.showOriginalPlatformName,
                            coverEffects = displayPrefs.coverEffects,
                            onCoverEffectsChange = userPrefsViewModel::setCoverEffects,
                            onSelectLyricTextAlign = userPrefsViewModel::setLyricTextAlign,
                            onSelectLyricFontSize = userPrefsViewModel::setLyricFontSize,
                            onToggleLyricTranslation = userPrefsViewModel::setShowLyricTranslation,
                            onToggleLyricRomaji = userPrefsViewModel::setShowLyricRomaji,
                            onToggleDesktopLyric = onRequestDesktopLyricToggle,
                            onToggleBluetoothLyric = onRequestBluetoothLyricToggle,
                            onOpenAudioEffects = { onShowAudioEffectsChange(true, true) },
                            estimatedPositionProvider = audioPlayerEngine::currentEstimatedPositionMs,
                            onCyclePlaybackMode = controls::cycleMode,
                            onSelectQuality = playerViewModel::setPreferredQuality,
                            onDowngradeQuality = playerViewModel::downgradeCurrentTrackQuality,
                            onDismissWeakQualityHint = playerViewModel::dismissWeakNetworkQualityHint,
                            onSelectPlaybackSpeed = playerViewModel::setPlaybackSpeed,
                            onOpenSwitchSource = playerViewModel::openSwitchSource,
                            onToggleLyricsView = playerViewModel::toggleLyricsView,
                            onRetryLyric = playerViewModel::retryLoadLyric,
                            onToggleFavorite = controls::toggleFavorite,
                            onOpenFavoriteCategories = { track -> categoryPickerTrack = track },
                            onOpenQueue = { showQueueSheet = true }
                        )
                    }
                )

                AnimatedVisibility(
                    visible = showAudioEffects,
                    enter = slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it } +
                        fadeIn(tween(240)),
                    exit = slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } +
                        fadeOut(tween(200))
                ) {
                    AudioEffectsScreen(
                        preferences = playbackPrefs.audioEffects,
                        audioOffloadEnabled = playbackPrefs.audioOffload,
                        returnLabel = if (audioEffectsFromPlayer) "返回播放" else "返回设置",
                        onUpdate = userPrefsViewModel::updateAudioEffects,
                        onBack = { onShowAudioEffectsChange(false, audioEffectsFromPlayer) }
                    )
                }

                if (showQueueSheet) {
                    PlayQueueSheet(
                        playback = playerState.playback,
                        onDismiss = { showQueueSheet = false },
                        onSelectIndex = { index ->
                            playWithSource { playerViewModel.playQueueIndex(index) }
                            showQueueSheet = false
                        },
                        onRemoveIndex = playerViewModel::removeQueueIndex,
                        onClearQueue = playerViewModel::clearQueue
                    )
                }

                if (showPlaybackSourceGuide) {
                    PlaybackSourceGuideDialog(
                        onDismiss = { showPlaybackSourceGuide = false },
                        onOpenSourceManager = {
                            showPlaybackSourceGuide = false
                            openSourceManagerForImport()
                        }
                    )
                }

                categoryPickerTrack?.let { pickerTrack ->
                    FavoriteCategoryPickerSheet(
                        track = pickerTrack,
                        categories = favoriteCategories,
                        onCreateCategory = userPrefsViewModel::createFavoriteCategory,
                        onApplyCategories = { selectedIds ->
                            userPrefsViewModel.setTrackFavoriteCategories(pickerTrack, selectedIds)
                        },
                        onDismiss = { categoryPickerTrack = null }
                    )
                }

                if (switchSourceState.targetTrack != null) {
                    SwitchSourceDialog(
                        state = switchSourceState,
                        showOriginalPlatformName = displayPrefs.showOriginalPlatformName,
                        onSelectCandidate = { candidate ->
                            playWithSource { playerViewModel.selectSwitchSourceCandidate(candidate) }
                        },
                        onRetry = playerViewModel::retrySwitchSource,
                        onDismiss = playerViewModel::dismissSwitchSource
                    )
                }

                playlistNotice?.let { message ->
                    XMusicResultDialog("导入成功", message, externalPlaylistImportViewModel::clearNotice)
                }
                importPlaylistState.errorMessage?.let { message ->
                    XMusicResultDialog("导入失败", message, externalPlaylistImportViewModel::clearError)
                }
                if (importPlaylistState.visible) {
                    ImportPlaylistDialog(
                        state = importPlaylistState,
                        showOriginalPlatformName = displayPrefs.showOriginalPlatformName,
                        onInputChange = externalPlaylistImportViewModel::updateInput,
                        onSelectPlatform = externalPlaylistImportViewModel::selectPlatform,
                        onParse = externalPlaylistImportViewModel::parse,
                        onBackToInput = externalPlaylistImportViewModel::backToInput,
                        onGroupNameChange = externalPlaylistImportViewModel::updateGroupName,
                        onConfirmImport = { externalPlaylistImportViewModel.confirmImport() },
                        onDismiss = externalPlaylistImportViewModel::dismiss
                    )
                }

                UserFeedbackDialog(
                    state = feedbackUiState,
                    onMessageChange = { text ->
                        feedbackUiState = feedbackUiState.copy(message = text, errorMessage = null)
                    },
                    onContactChange = { text ->
                        feedbackUiState = feedbackUiState.copy(contact = text, errorMessage = null)
                    },
                    onIncludeDiagnosticsChange = { checked ->
                        feedbackUiState = feedbackUiState.copy(includeDiagnostics = checked)
                    },
                    onSubmit = {
                        if (feedbackUiState.isSubmitting) return@UserFeedbackDialog
                        val trimmed = feedbackUiState.message.trim()
                        val remaining = feedbackReporter.remainingCooldownSeconds()
                        if (remaining > 0) {
                            feedbackUiState = feedbackUiState.copy(errorMessage = "提交过于频繁，请 $remaining 秒后再试")
                            return@UserFeedbackDialog
                        }
                        if (trimmed.length < FEEDBACK_MESSAGE_MIN_LENGTH) {
                            feedbackUiState = feedbackUiState.copy(errorMessage = "反馈内容至少需要 $FEEDBACK_MESSAGE_MIN_LENGTH 个字")
                            return@UserFeedbackDialog
                        }
                        val submission = FeedbackSubmission(
                            message = trimmed,
                            contact = feedbackUiState.contact.trim().takeIf { it.isNotEmpty() },
                            includeDiagnostics = feedbackUiState.includeDiagnostics
                        )
                        feedbackUiState = feedbackUiState.copy(isSubmitting = true, errorMessage = null)
                        appScope.launch {
                            when (val result = feedbackReporter.submitFeedback(submission)) {
                                FeedbackSubmitResult.Submitted -> {
                                    feedbackUiState = UserFeedbackUiState()
                                    onShowToast(
                                        if (submission.includeDiagnostics) {
                                            "反馈已提交（已附带脱敏日志），感谢建议"
                                        } else {
                                            "反馈已提交，感谢你的建议"
                                        }
                                    )
                                }
                                is FeedbackSubmitResult.Cooldown -> {
                                    feedbackUiState = feedbackUiState.copy(
                                        isSubmitting = false,
                                        errorMessage = "提交过于频繁，请 ${result.remainingSeconds} 秒后再试"
                                    )
                                }
                                FeedbackSubmitResult.Disabled -> {
                                    feedbackUiState = feedbackUiState.copy(
                                        isSubmitting = false,
                                        errorMessage = "当前构建未启用在线反馈"
                                    )
                                }
                                is FeedbackSubmitResult.Failed -> {
                                    feedbackUiState = feedbackUiState.copy(
                                        isSubmitting = false,
                                        errorMessage = result.reason
                                    )
                                }
                            }
                        }
                    },
                    onDismiss = {
                        feedbackUiState = feedbackUiState.copy(visible = false, errorMessage = null)
                    }
                )
            }
        }
        }
    }
}

@Composable
private fun XMusicBottomNavBar(
    currentTab: MainTab,
    compact: Boolean,
    onSelectTab: (MainTab) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 18.dp,
                ambientColor = Color.Black.copy(alpha = 0.28f),
                spotColor = Color.Black.copy(alpha = 0.34f)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(if (compact) 46.dp else 56.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MainTab.entries.forEach { tab ->
                val selected = currentTab == tab
                val contentColor = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectTab(tab) }
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (!compact) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.title,
                            tint = contentColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Text(
                        text = tab.title,
                        fontSize = if (compact) 15.sp else 11.sp,
                        lineHeight = if (compact) 20.sp else 14.sp,
                        fontWeight = when {
                            compact && selected -> FontWeight.Bold
                            compact -> FontWeight.Medium
                            else -> FontWeight.SemiBold
                        },
                        color = contentColor
                    )
                }
            }
        }
    }
}

/** 普通页面共享横幅，只有处于最上层的沉浸式歌单详情占满视口。 */
internal fun homeNetworkBanner(
    availability: NetworkAvailability,
    detailActive: Boolean,
    hasSubPage: Boolean
): NetworkAvailability? = when {
    detailActive && !hasSubPage -> null
    availability == NetworkAvailability.OFFLINE || availability == NetworkAvailability.CAPTIVE_PORTAL -> availability
    else -> null
}

/** 横幅和整个页面栈分占两行。父级已消费的状态栏边距不会被各页面重复添加。 */
@Composable
private fun NetworkBannerLayout(
    banner: NetworkAvailability?,
    onOpenCaptivePortal: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    Column(Modifier.fillMaxSize().then(if (banner != null) Modifier.statusBarsPadding() else Modifier)) {
        AnimatedContent(
            targetState = banner,
            transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(160)) },
            label = "networkBanner"
        ) { availability ->
            if (availability != null) {
                NetworkStatusBanner(availability, onOpenCaptivePortal, Modifier.fillMaxWidth())
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f), content = content)
    }
}

/** 顶部离线 / Wi-Fi 需认证轻量提示条。 */
@Composable
private fun NetworkStatusBanner(
    availability: NetworkAvailability,
    onOpenCaptivePortal: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDarkSurface = colorScheme.surface.luminance() < 0.5f
    val isOffline = availability == NetworkAvailability.OFFLINE
    val bgColor = if (isOffline) {
        colorScheme.error.copy(alpha = 0.10f).compositeOver(colorScheme.surface)
    } else if (isDarkSurface) {
        Color(0xFFF59E0B).copy(alpha = 0.16f).compositeOver(colorScheme.surface)
    } else {
        Color(0xFFFFF6E5)
    }
    val fgColor = if (isOffline) {
        colorScheme.error
    } else if (isDarkSurface) {
        Color(0xFFFCD34D)
    } else {
        Color(0xFFB45309)
    }
    val dividerColor = if (isOffline) {
        colorScheme.error.copy(alpha = 0.18f).compositeOver(colorScheme.surface)
    } else if (isDarkSurface) {
        Color(0xFFFCD34D).copy(alpha = 0.20f)
    } else {
        Color(0xFFB45309).copy(alpha = 0.16f)
    }

    Column(modifier = modifier.background(bgColor)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (isOffline) XMusicIcons.WifiOff else XMusicIcons.Info,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = if (isOffline) {
                    "当前无网络连接，已缓存歌曲仍可播放"
                } else {
                    "当前 Wi-Fi 需要登录认证"
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = fgColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (!isOffline) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = fgColor.copy(alpha = if (isDarkSurface) 0.20f else 0.14f),
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onOpenCaptivePortal)
                ) {
                    Text(
                        text = "去认证",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = fgColor,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(dividerColor)
        )
    }
}
