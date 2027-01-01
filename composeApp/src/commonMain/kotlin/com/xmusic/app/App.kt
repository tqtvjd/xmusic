package com.xmusic.app

import com.xmusic.core.designsystem.component.XMusicResultDialog
import com.xmusic.core.network.NetworkMonitor
import androidx.compose.runtime.key
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.util.lerp
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawBehind
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.LocalSceneMotionGate
import com.xmusic.core.designsystem.theme.SceneMotionGate
import com.xmusic.core.designsystem.theme.SkinGradient
import com.xmusic.core.designsystem.theme.SkinRepository
import com.xmusic.core.model.SkinSchemaConstants
import com.xmusic.core.designsystem.theme.XMusicFloatingLevel
import com.xmusic.core.designsystem.theme.rememberDockTokens
import com.xmusic.core.designsystem.theme.xmusicFloatingShadow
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
import androidx.compose.foundation.layout.widthIn
import com.xmusic.core.designsystem.theme.skinStatusBarsPadding
import com.xmusic.feature.discover.rememberSongListGridState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.xmusic.app.local.LocalMusicViewModel
import com.xmusic.app.storage.UserPreferencesStorage
import com.xmusic.app.storage.AppCacheCoordinator
import com.xmusic.app.storage.CachedAudioViewModel
import com.xmusic.core.player.AudioCacheManager
import com.xmusic.feature.mine.CachedAudioScreen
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
import com.xmusic.feature.mine.LocalMusicScreen
import com.xmusic.feature.mine.LocalPermissionPermanentlyDeniedDialog
import com.xmusic.feature.mine.LocalPermissionRationaleDialog
import com.xmusic.feature.mine.LocalScanSettingsDialog
import com.xmusic.feature.mine.LocalTrackInfoDialog
import com.xmusic.feature.sync.LocalBackupScreen
import com.xmusic.feature.mine.MineScreen
import com.xmusic.feature.mine.UserFeedbackDialog
import com.xmusic.feature.mine.UserFeedbackUiState
import com.xmusic.feature.mine.FEEDBACK_MESSAGE_MIN_LENGTH
import com.xmusic.feature.settings.SettingsScreen
import com.xmusic.feature.settings.SkinSettingsScreen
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
import com.xmusic.core.model.isLocalTrack
import com.xmusic.core.designsystem.component.LocalPlaybackWaveVisible
import com.xmusic.core.designsystem.component.LocalTrackDetailActions
import com.xmusic.core.designsystem.component.LocalTrackInfoAction
import com.xmusic.core.designsystem.component.TrackDetailActions
import com.xmusic.core.designsystem.component.TrackRowPlayback
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.player.AudioPlayerEngine
import com.xmusic.core.player.SleepTimer
import com.xmusic.feature.discover.AlbumDetailScreen
import com.xmusic.feature.discover.ArtistAlbumDetailViewModel
import com.xmusic.feature.discover.ArtistDetailScreen
import com.xmusic.feature.discover.ArtistPickerBottomSheet
import com.xmusic.feature.discover.DetailPageType
import com.xmusic.feature.discover.LeaderboardScreen
import com.xmusic.feature.discover.LeaderboardViewModel
import com.xmusic.feature.discover.SongListDetailScreen
import com.xmusic.feature.discover.SongListScreen
import com.xmusic.feature.discover.SongListViewModel
import com.xmusic.feature.player.CommentBottomSheet
import com.xmusic.feature.player.DockControlPanel
import com.xmusic.feature.player.FullPlayerScreen
import com.xmusic.feature.player.MiniPlayerBar
import com.xmusic.feature.player.PlayerFade
import com.xmusic.feature.player.PlayerTransitionHost
import com.xmusic.feature.player.PlayQueueSheet
import com.xmusic.feature.player.PlaybackErrorBar
import com.xmusic.feature.player.PlaybackSourceGuideDialog
import com.xmusic.feature.player.PlayerViewModel
import com.xmusic.feature.player.TrackCommentViewModel
import com.xmusic.feature.player.SwitchSourceDialog
import com.xmusic.feature.player.formatFriendlyError
import com.xmusic.feature.search.SearchScreen
import com.xmusic.feature.search.SearchViewModel
import com.xmusic.feature.source.ScriptUpdateAlertDialog
import com.xmusic.feature.source.SourceScreen
import com.xmusic.feature.source.SourceViewModel
import kotlinx.coroutines.coroutineScope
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
    dockPanelExpanded: Boolean = false,
    onDockPanelExpandedChange: (Boolean) -> Unit = {},
    allowAutoPlayOnLaunch: Boolean = true,
    onPlaybackControllerReady: (AudioPlayerController) -> Unit = {},
    onShowFullPlayerChange: (Boolean) -> Unit = {},
    showFavorites: Boolean = false,
    onShowFavoritesChange: (Boolean) -> Unit = {},
    showSearch: Boolean = false,
    onShowSearchChange: (Boolean) -> Unit = {},
    showHistory: Boolean = false,
    onShowHistoryChange: (Boolean) -> Unit = {},
    showCachedAudio: Boolean = false,
    onShowCachedAudioChange: (Boolean) -> Unit = {},
    showLocalMusic: Boolean = false,
    onShowLocalMusicChange: (Boolean) -> Unit = {},
    hasMediaStoreAudioPermission: Boolean = false,
    onRequestMediaStoreAudioPermission: () -> Unit = {},
    onTriggerMediaStorePermissionPrompt: () -> Unit = {},
    onRequestSafFolder: () -> Unit = {},
    showSettings: Boolean = false,
    onShowSettingsChange: (Boolean) -> Unit = {},
    showDisplaySettings: Boolean = false,
    onShowDisplaySettingsChange: (Boolean) -> Unit = {},
    showSkinSettings: Boolean = false,
    onShowSkinSettingsChange: (Boolean) -> Unit = {},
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
    onDetailLightIconsChange: (Boolean?) -> Unit = {},
    appVersionName: String? = null,
    updateDialog: @Composable (UpdateUiState, () -> Unit, () -> Unit, (UpdateRoute) -> Unit, () -> Unit) -> Unit,
    springInviteDialog: @Composable (onDismiss: () -> Unit, onSettings: () -> Unit) -> Unit,
    onOpenExternalUrl: (String) -> Unit = {},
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
            themePreset = initialDisplayPrefs.themePreset,
            skinId = initialDisplayPrefs.skinId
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
    val skinRepository: SkinRepository = koinInject()
    val skinEntries by skinRepository.entries.collectAsState()
    val skinInstallStates by skinRepository.installStates.collectAsState()
    val skinLocalPreviewUris by skinRepository.localPreviewUris.collectAsState()
    val skinMissingHint by skinRepository.missingSkinHint.collectAsState()
    val skinIsOffline by skinRepository.isOffline.collectAsState()
    val displayPrefs by userPrefsViewModel.displayPreferences.collectAsState()

    LaunchedEffect(displayPrefs.skinId) {
        skinRepository.syncDesiredSkin(displayPrefs.skinId)
    }
    LaunchedEffect(showSkinSettings) {
        if (showSkinSettings) skinRepository.refreshIndex()
    }
    val songListViewModel: SongListViewModel = koinInject()
    val artistAlbumDetailViewModel: ArtistAlbumDetailViewModel = koinInject()
    val leaderboardViewModel: LeaderboardViewModel = koinInject()
    val sourceViewModel: SourceViewModel = koinInject()
    val searchViewModel: SearchViewModel = koinInject()
    val playerViewModel: PlayerViewModel = koinInject()
    val commentViewModel: TrackCommentViewModel = koinInject()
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
    val playerDetails: ArtistAlbumDetailViewModel = koinInject(org.koin.core.qualifier.named("playerDetails"))
    val playerDetailsState by playerDetails.uiState.collectAsState()
    val playerChildVisible = showFullPlayer && playerDetailsState.activePage != null
    val artistAlbumState by artistAlbumDetailViewModel.uiState.collectAsState()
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

    var currentTab by rememberSaveable(
        stateSaver = Saver(
            save = { it.name },
            restore = { name -> MainTab.entries.firstOrNull { it.name == name } ?: MainTab.DISCOVER }
        )
    ) { mutableStateOf(MainTab.DISCOVER) }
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
    var mineGroupId by rememberSaveable { mutableStateOf<String?>(null) }
    var createMineGroup by rememberSaveable { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var detailImmersiveStatusBar by remember { mutableStateOf(false) }
    var showPlaybackSourceGuide by remember { mutableStateOf(false) }
    var sourceImportHighlightToken by remember { mutableLongStateOf(0L) }
    var sourcesRestored by remember { mutableStateOf(false) }
    var categoryPickerTrack by remember { mutableStateOf<Track?>(null) }
    val audioCache: AudioCacheManager = koinInject()
    val cachedAudio = remember(audioCache, appCacheCoordinator, playerController, userPrefsViewModel) {
        CachedAudioViewModel(audioCache, appCacheCoordinator) {
            userPrefsViewModel.listeningHistory.value + userPrefsViewModel.favoriteTracks.value +
                playerController.state.value.queue
        }
    }
    val cacheState by cachedAudio.state.collectAsState()

    fun updateCache(action: suspend () -> Boolean) {
        appScope.launch {
            if (!action()) onShowToast("缓存操作失败，请重试")
        }
    }

    fun playWithSource(play: () -> Unit) {
        if (!sourcesRestored) return
        if (sourceViewModel.state.value.scripts.isEmpty()) {
            playerViewModel.clearPlaybackNotice()
            showPlaybackSourceGuide = true
        } else {
            play()
        }
    }

    fun playTracksWithSourceCheck(tracks: List<Track>, index: Int) {
        val target = tracks.getOrNull(index)
        if (target?.isLocalTrack == true) {
            playerController.playQueue(tracks, index)
        } else {
            playWithSource { playerController.playQueue(tracks, index) }
        }
    }

    fun openSourceManagerForImport() {
        sourceImportHighlightToken += 1
        songListViewModel.clearDetail()
        artistAlbumDetailViewModel.closeAll()
        onShowFullPlayerChange(false)
        onShowFavoritesChange(false)
        onShowHistoryChange(false)
        onShowCachedAudioChange(false)
        onShowLocalMusicChange(false)
        onShowSearchChange(false)
        onShowDisplaySettingsChange(false)
        onShowSkinSettingsChange(false)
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

    val cacheVisible = isAppForeground && (showCachedAudio || showSettings || currentTab == MainTab.MINE)
    LaunchedEffect(cacheVisible, showSettings, showCachedAudio, playerState.playback.currentTrack?.id) {
        if (!cacheVisible) return@LaunchedEffect
        val includeOther = showSettings || showCachedAudio
        launch { audioCache.completedEvents.collect { cachedAudio.refresh(includeOther) } }
        cachedAudio.refresh(includeOther, recover = showCachedAudio)
    }

    LaunchedEffect(currentTab) {
        when (currentTab) {
            MainTab.DISCOVER -> songListViewModel.ensureLoaded()
            MainTab.LEADERBOARD -> leaderboardViewModel.ensureLoaded()
            MainTab.MINE -> Unit
        }
    }

    var playerChildImmersive by remember { mutableStateOf(false) }
    var artistAlbumImmersiveStatusBar by remember { mutableStateOf(false) }
    val hasSettingsSubOverlay = showSettings ||
        showDisplaySettings ||
        showSkinSettings ||
        showBackgroundProtection ||
        showAudioEffects ||
        showSourceManager ||
        showWebDavSettings ||
        showLocalBackup ||
        showAgreementDocument
    val hasMainSubOverlay = showFavorites || showHistory || showCachedAudio || showLocalMusic || hasSettingsSubOverlay
    val hasOverlay = detailState.songList != null || artistAlbumState.activePage != null || hasMainSubOverlay || showSearch
    // 详情吸顶后使用内容背景的明暗，离开时交还给皮肤的首页顶栏策略。
    val darkDetailBackground = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val detailLightIcons = when {
        playerChildVisible -> playerChildImmersive || darkDetailBackground
        artistAlbumState.activePage != null && !showFullPlayer && !hasSettingsSubOverlay ->
            artistAlbumImmersiveStatusBar || darkDetailBackground
        detailState.songList != null && !showFullPlayer && !hasMainSubOverlay ->
            detailImmersiveStatusBar || darkDetailBackground
        else -> null
    }
    LaunchedEffect(detailLightIcons) { onDetailLightIconsChange(detailLightIcons) }
    LaunchedEffect(detailState.songList?.id, detailState.songList?.platform) {
        if (detailState.songList == null) {
            onDetailSearchBackInterceptChange(false)
        }
    }
    val songListGridState = rememberSongListGridState()

    LaunchedEffect(showFullPlayer, playerState.playback.currentTrack == null) {
        if (!showFullPlayer || playerState.playback.currentTrack == null) playerDetails.closeAll()
    }
    val currentTrack = playerState.playback.currentTrack
    val rowPlayback = currentTrack?.let {
        TrackRowPlayback(it.platform, it.id, playerState.playback.status)
    }
    LaunchedEffect(currentTrack?.platform, currentTrack?.id) {
        if (currentTrack != null) {
            userPrefsViewModel.recordListeningHistory(currentTrack)
        }
    }
    val searchKeyboardVisible = (searchMounted || showCachedAudio) && WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val showMiniBar = currentTrack != null && !searchKeyboardVisible &&
        artistAlbumState.activePage == null && !playerChildVisible &&
        (!showSettings || showCachedAudio) &&
        !showDisplaySettings &&
        !showSkinSettings &&
        !showBackgroundProtection &&
        !showAudioEffects &&
        !showSourceManager &&
        !showWebDavSettings &&
        !showLocalBackup &&
        !showAgreementDocument
    val compactDockSplit = displayPrefs.compactNavigationBar && showMiniBar && !hasOverlay

    LaunchedEffect(
        displayPrefs.compactNavigationBar,
        showMiniBar,
        hasOverlay,
        showFullPlayer,
        showQueueSheet,
        switchSourceState.targetTrack,
        categoryPickerTrack,
        showPlaybackSourceGuide
    ) {
        if (
            !displayPrefs.compactNavigationBar ||
            !showMiniBar ||
            hasOverlay ||
            showQueueSheet ||
            switchSourceState.targetTrack != null ||
            categoryPickerTrack != null ||
            showPlaybackSourceGuide
        ) {
            if (dockPanelExpanded && !showFullPlayer) onDockPanelExpandedChange(false)
        }
    }
    LaunchedEffect(currentTab) {
        if (dockPanelExpanded) onDockPanelExpandedChange(false)
    }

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

    val tabBottomPadding = when {
        compactDockSplit -> 92.dp
        showMiniBar -> 136.dp
        else -> 84.dp
    }
    val overlayBottomPadding = if (showMiniBar) 92.dp else 24.dp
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

    // 歌单的生命周期由浏览路由决定，全屏播放器切换不应重新启动入场动画。
    val isDetailActive = detailState.songList != null
    val activeDetailKey = detailState.songList?.let { "${it.platform.id}_${it.id}" }
    var detailMounted by remember { mutableStateOf(false) }
    val mountedDetailKey = activeDetailKey ?: cachedDetailState.songList
        ?.takeIf { detailMounted }?.let { "${it.platform.id}_${it.id}" }
    val detailListState = rememberSaveable(mountedDetailKey, saver = LazyListState.Saver) {
        LazyListState()
    }
    val detailSavedState = rememberSaveableStateHolder()
    androidx.compose.runtime.DisposableEffect(mountedDetailKey) {
        onDispose { mountedDetailKey?.let(detailSavedState::removeState) }
    }
    var detailAnchor by remember { mutableStateOf<DetailContainerAnchor?>(null) }
    var detailClosing by remember { mutableStateOf(false) }
    var detailScrolledFar by remember { mutableStateOf(false) }
    var detailTransitionActive by remember { mutableStateOf(false) }
    val routeEasing = remember { CubicBezierEasing(0.32f, 0.08f, 0.18f, 1f) }
    val detailRouteProgress = remember { Animatable(0f) }
    LaunchedEffect(isDetailActive, activeDetailKey) {
        if (isDetailActive) {
            val wasMounted = detailMounted
            detailClosing = false
            detailScrolledFar = false
            detailMounted = true
            detailTransitionActive = true
            coroutineScope {
                if (!wasMounted) {
                    detailRouteProgress.snapTo(0f)
                }
                val openDuration = (320f * (1f - detailRouteProgress.value))
                    .toInt()
                    .coerceAtLeast(40)
                launch {
                    detailRouteProgress.animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = openDuration,
                            easing = routeEasing
                        )
                    )
                }
                launch {
                    delay(220L)
                    detailTransitionActive = false
                }
            }
        } else if (detailMounted) {
            detailClosing = true
            detailTransitionActive = false
            val closeDuration = ((if (detailScrolledFar) 220f else 300f) * detailRouteProgress.value)
                .toInt()
                .coerceAtLeast(40)
            detailRouteProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(
                    durationMillis = closeDuration,
                    easing = routeEasing
                )
            )
            detailMounted = false
            detailClosing = false
            detailAnchor = null
        }
    }

    val trackDetailActions = remember(artistAlbumDetailViewModel) {
        TrackDetailActions(
            onViewArtist = artistAlbumDetailViewModel::openArtistFromTrack,
            onViewAlbum = artistAlbumDetailViewModel::openAlbumFromTrack
        )
    }
    val playerDetailActions = remember(playerDetails) {
        TrackDetailActions(
            onViewArtist = playerDetails::openArtistFromTrack,
            onViewAlbum = playerDetails::openAlbumFromTrack
        )
    }

    val localMusicViewModel: LocalMusicViewModel = koinInject()
    val localMusicState by localMusicViewModel.state.collectAsState()
    val commentState by commentViewModel.state.collectAsState()
    var inviteSeen by remember { mutableStateOf(userPrefsStorage.hasSeenSkinInvite(SPRING_INVITE_ID)) }
    var inviteVisible by rememberSaveable { mutableStateOf(false) }
    val discoverHome = isAppForeground && currentTab == MainTab.DISCOVER && !hasOverlay &&
        !showFullPlayer && !searchMounted && !dockPanelExpanded
    val canCheckIndex = discoverHome && !inviteSeen && skinMissingHint == null &&
        displayPrefs.skinId == SkinSchemaConstants.BUILTIN_SKIN_ID &&
        networkStatus.availability == NetworkAvailability.ONLINE
    var indexChecked by remember(isAppForeground, networkStatus.availability) { mutableStateOf(false) }
    LaunchedEffect(canCheckIndex) {
        if (canCheckIndex && !indexChecked) {
            skinRepository.refreshIndex()
            indexChecked = true
        }
    }
    val inviteSlotFree = discoverHome && !updateState.checking && updateState.prompt == null &&
        !updateState.invalidSignature && sourceState.pendingUpdateAlert == null &&
        !showQueueSheet && !commentState.isOpen && !showPlaybackSourceGuide &&
        switchSourceState.targetTrack == null && categoryPickerTrack == null &&
        !feedbackUiState.visible && !importPlaylistState.visible && playlistNotice == null &&
        importPlaylistState.errorMessage == null && localMusicState.infoDialogTrack == null
    LaunchedEffect(inviteSlotFree, canCheckIndex, indexChecked, skinIsOffline, skinEntries, skinInstallStates) {
        if (inviteSlotFree && canCheckIndex && indexChecked && !skinIsOffline && canInviteSpring(
                skinEntries.find { it.id == SPRING_INVITE_ID }, skinInstallStates[SPRING_INVITE_ID],
                displayPrefs.skinId, inviteSeen, com.xmusic.app.storage.currentEpochMillis()
            )
        ) {
            inviteVisible = true
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(
        LocalTrackDetailActions provides trackDetailActions,
        LocalTrackInfoAction provides localMusicViewModel::openTrackInfo
    ) {
    XMusicTheme(
        themeMode = displayPrefs.themeMode,
        dynamicColor = displayPrefs.dynamicColorEnabled,
        themePreset = displayPrefs.themePreset,
        skinId = displayPrefs.skinId
    ) {
        if (inviteVisible && inviteSlotFree) {
            LaunchedEffect(Unit) {
                userPrefsStorage.markSkinInviteSeen(SPRING_INVITE_ID)
                inviteSeen = true
            }
            springInviteDialog(
                { inviteVisible = false },
                {
                    inviteVisible = false
                    onShowSettingsChange(true)
                    onShowSkinSettingsChange(true)
                }
            )
        }
        if (updateState.prompt != null || updateState.invalidSignature) {
            updateDialog(updateState, updates::dismiss, updates::skip, updates::selectRoute) {
                updates.check(manual = true)
            }
        } else {
            sourceState.pendingUpdateAlert?.let { scriptAlert ->
                ScriptUpdateAlertDialog(
                    alert = scriptAlert,
                    onDismiss = sourceViewModel::dismissUpdateAlert,
                    onOpenUrl = { url ->
                        sourceViewModel.dismissUpdateAlert()
                        onOpenExternalUrl(url)
                    }
                )
            }
        }
        CompositionLocalProvider(
            LocalShowOriginalPlatformName provides displayPrefs.showOriginalPlatformName,
            LocalPlaybackWaveVisible provides (isAppForeground && !playerChildVisible),
            LocalSceneMotionGate provides SceneMotionGate(
                playing = playerState.playback.status == PlaybackStatus.PLAYING,
                animationsAllowed = isAppForeground,
                homeVisible = isAppForeground && !hasOverlay && !showFullPlayer && !showAgreementDocument
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                val dockRouteProgress = remember { Animatable(if (hasOverlay) 1f else 0f) }
                // 两个入口共用界面，各自保存有限历史，覆盖时不销毁浏览页。
                val detailLayer: @Composable (ArtistAlbumDetailViewModel, Boolean) -> Unit = { controller, inPlayer ->
                    val pageState by controller.uiState.collectAsState()
                    val holder = rememberSaveableStateHolder()
                    val retained = remember { mutableSetOf<String>() }
                    val routes = controller.routes
                    SideEffect {
                        (retained - routes.toSet()).forEach(holder::removeState)
                        retained.clear()
                        retained.addAll(routes)
                    }
                    routes.lastOrNull()?.let { route ->
                        holder.SaveableStateProvider(route) {
                            when (pageState.activePage) {
                                DetailPageType.ARTIST -> {
                                    ArtistDetailScreen(
                                        state = pageState.artistState,
                                        rowPlayback = rowPlayback,
                                        favoriteCountProvider = favoriteCountProvider,
                                        onImmersiveStatusBarChange = { immersive ->
                                            if (inPlayer) playerChildImmersive = immersive else artistAlbumImmersiveStatusBar = immersive
                                        },
                                        onBack = { controller.handleBack() },
                                        onRetry = controller::retry,
                                        onSelectTab = controller::switchArtistTab,
                                        onOpenSearch = { controller.setArtistSearchOpen(true) },
                                        onSearchQueryChange = controller::updateArtistSearchQuery,
                                        onCloseSearch = { controller.setArtistSearchOpen(false) },
                                        onPlayAll = { tracks -> playWithSource { songListViewModel.playDetailTracks(tracks) } },
                                        onTrackClick = { tracks, idx ->
                                            tracks.getOrNull(idx)?.let { track ->
                                                playWithSource { songListViewModel.playDetailTrack(track, tracks) }
                                            }
                                        },
                                        onAddToQueue = songListViewModel::addToQueue,
                                        onPlayNext = { track -> playerViewModel.insertNext(track) },
                                        onManageFavorite = { track -> categoryPickerTrack = track },
                                        onSwitchSource = playerViewModel::openSwitchSource,
                                        onAlbumClick = { album ->
                                            controller.openAlbum(
                                                platform = album.platform,
                                                albumId = album.id,
                                                albumName = album.name,
                                                artistName = album.artist.ifBlank { pageState.artistState.artistName },
                                                pushToBackStack = true
                                            )
                                        }
                                    )
                                }
                                DetailPageType.ALBUM -> {
                                    AlbumDetailScreen(
                                        state = pageState.albumState,
                                        rowPlayback = rowPlayback,
                                        favoriteCountProvider = favoriteCountProvider,
                                        onImmersiveStatusBarChange = { immersive ->
                                            if (inPlayer) playerChildImmersive = immersive else artistAlbumImmersiveStatusBar = immersive
                                        },
                                        onBack = { controller.handleBack() },
                                        onRetry = controller::retry,
                                        onArtistClick = controller::openArtistFromCurrentAlbum,
                                        onOpenSearch = { controller.setAlbumSearchOpen(true) },
                                        onSearchQueryChange = controller::updateAlbumSearchQuery,
                                        onCloseSearch = { controller.setAlbumSearchOpen(false) },
                                        onPlayAll = { tracks -> playWithSource { songListViewModel.playDetailTracks(tracks) } },
                                        onTrackClick = { tracks, idx ->
                                            tracks.getOrNull(idx)?.let { track ->
                                                playWithSource { songListViewModel.playDetailTrack(track, tracks) }
                                            }
                                        },
                                        onAddToQueue = songListViewModel::addToQueue,
                                        onPlayNext = { track -> playerViewModel.insertNext(track) },
                                        onManageFavorite = { track -> categoryPickerTrack = track },
                                        onSwitchSource = playerViewModel::openSwitchSource
                                    )
                                }
                                null -> Unit
                            }
                        }
                    }
                    if (pageState.pendingArtistPickerTrack != null) {
                        ArtistPickerBottomSheet(
                            artists = pageState.pendingArtistRefs,
                            onSelect = controller::selectArtistFromPicker,
                            onDismiss = controller::dismissArtistPicker
                        )
                    }
                }
                PlayerTransitionHost(
                    playback = playerState.playback,
                    expanded = showFullPlayer && currentTrack != null,
                    lyrics = playerState.showLyrics,
                    miniVisible = showMiniBar,
                    compactDockSplit = compactDockSplit,
                    compactFold = if (displayPrefs.compactNavigationBar && showMiniBar) {
                        { 1f - dockRouteProgress.value }
                    } else null,
                    dockPanelExpanded = dockPanelExpanded,
                    onExpandedChange = onShowFullPlayerChange,
                    home = { motion ->
                        NetworkBannerLayout(
                            banner = homeNetworkBanner(networkStatus.availability, isDetailActive, hasMainSubOverlay),
                            onOpenCaptivePortal = onOpenCaptivePortalSettings
                        ) {
                            val detailHostBoundsHolder = remember { object { var rect: Rect = Rect.Zero } }
                            val detailDensity = LocalDensity.current
                            var dockBoundsRect by remember { mutableStateOf(Rect.Zero) }

                            LaunchedEffect(hasOverlay) {
                                val duration = when {
                                    isDetailActive -> 320
                                    detailMounted || detailClosing -> if (detailScrolledFar) 220 else 300
                                    else -> 280
                                }
                                val remaining = if (hasOverlay) 1f - dockRouteProgress.value else dockRouteProgress.value
                                dockRouteProgress.animateTo(
                                    targetValue = if (hasOverlay) 1f else 0f,
                                    animationSpec = tween(durationMillis = (duration * remaining).toInt().coerceAtLeast(1), easing = routeEasing)
                                )
                            }

                            // 列表向下滚动超过 24dp 时自动收起精简控制面板（对齐 H5 dock-panel.js）。
                            LaunchedEffect(dockPanelExpanded, currentTab) {
                                if (!dockPanelExpanded) return@LaunchedEffect
                                val thresholdPx = with(detailDensity) { 24.dp.toPx() }
                                var minPos = Int.MAX_VALUE
                                snapshotFlow {
                                    when (currentTab) {
                                        MainTab.DISCOVER -> songListGridState.firstVisibleItemIndex to songListGridState.firstVisibleItemScrollOffset
                                        MainTab.LEADERBOARD -> boardList.firstVisibleItemIndex to boardList.firstVisibleItemScrollOffset
                                        MainTab.MINE -> mineList.firstVisibleItemIndex to mineList.firstVisibleItemScrollOffset
                                    }
                                }.collect { (idx, offset) ->
                                    val approxPos = idx * 10000 + offset
                                    if (minPos == Int.MAX_VALUE || approxPos < minPos) {
                                        minPos = approxPos
                                    } else if (idx > 0 && minPos < 10000 || approxPos - minPos > thresholdPx) {
                                        onDockPanelExpandedChange(false)
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .onGloballyPositioned { detailHostBoundsHolder.rect = it.boundsInRoot() }
                                    .pointerInput(dockPanelExpanded, compactDockSplit) {
                                        if (!dockPanelExpanded || !compactDockSplit) return@pointerInput
                                        awaitPointerEventScope {
                                            while (true) {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                                val down = event.changes.firstOrNull { it.pressed && !it.previousPressed }
                                                if (down != null) {
                                                    val globalPos = detailHostBoundsHolder.rect.topLeft + down.position
                                                    if (!dockBoundsRect.contains(globalPos)) {
                                                        onDockPanelExpandedChange(false)
                                                    }
                                                }
                                            }
                                        }
                                    }
                            ) {
                            // 1. 主界面常驻保活：进出歌单详情页时不销毁重建主 Tab 树，消除返回时的长帧掉帧。
                            val activeDetail = if (isDetailActive) detailState else cachedDetailState

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(if (isDetailActive) Modifier.clearAndSetSemantics { } else Modifier)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .then(if (searchMounted) Modifier.clearAndSetSemantics { } else Modifier)
                                        .graphicsLayer {
                                            alpha = 1f - FastOutSlowInEasing.transform(
                                                (searchProgress.value / 0.55f).coerceIn(0f, 1f)
                                            )
                                        }
                                ) {
                                    when (currentTab) {
                                        MainTab.DISCOVER -> SongListScreen(
                                            onOpenSearch = openSearch,
                                            state = songListState,
                                            columns = displayPrefs.playlistColumns,
                                            bottomContentPadding = tabBottomPadding,
                                            gridState = songListGridState,
                                            onSelectPlatform = { platform ->
                                                userPrefsViewModel.setLastSongListPlatform(platform)
                                                songListViewModel.selectPlatform(platform)
                                            },
                                            onSelectSort = songListViewModel::selectSort,
                                            onSelectSortId = songListViewModel::selectSortId,
                                            onSelectTag = songListViewModel::selectTag,
                                            onRefresh = songListViewModel::refresh,
                                            onLoadMore = songListViewModel::loadMore,
                                            onOpenDetail = { item ->
                                                detailAnchor = null
                                                songListViewModel.openDetail(item)
                                            },
                                            onChangeColumns = userPrefsViewModel::setPlaylistColumns,
                                            onOpenDetailWithBounds = { item, cardBounds, coverBounds, corner ->
                                                detailAnchor = DetailContainerAnchor(
                                                    openBounds = cardBounds,
                                                    closeBounds = coverBounds,
                                                    cornerRadius = corner
                                                )
                                                songListViewModel.openDetail(item)
                                            }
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
                                            onPlay = { tracks, index -> playTracksWithSourceCheck(tracks, index) },
                                            onAddToQueue = playerController::addToQueue,
                                            onPlayNext = { playerViewModel.insertNext(it) },
                                            onManageFavorite = { categoryPickerTrack = it },
                                            onSwitchSource = playerViewModel::openSwitchSource,
                                            favoriteCountProvider = favoriteCountProvider,
                                            favoriteCoverUrls = remember(favoriteCategories) {
                                                buildAllFavoriteTracks(favoriteCategories).take(2).map { it.coverUrl }
                                            },
                                            bottomContentPadding = tabBottomPadding,
                                            onOpenFavorites = { id, create ->
                                                mineGroupId = id
                                                createMineGroup = create
                                                onShowFavoritesChange(true)
                                            },
                                            cacheSubtitle = cacheState.subtitle(playbackPrefs.maxCacheSizeBytes),
                                            onOpenCache = { onShowCachedAudioChange(true) },
                                            onOpenLocalMusic = { onShowLocalMusicChange(true) },
                                            localMusicCount = localMusicState.libraryEntriesCount,
                                            localCoverUrls = localMusicState.libraryCoverUrls,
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
                                        modifier = Modifier.skinStatusBarsPadding().imePadding().navigationBarsPadding(),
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
                                        onPlaylistClick = { item ->
                                            detailAnchor = null
                                            songListViewModel.openDetail(item)
                                        },
                                        onPlaylistClickWithBounds = { item, coverBounds, corner ->
                                            detailAnchor = DetailContainerAnchor(
                                                openBounds = coverBounds,
                                                closeBounds = coverBounds,
                                                cornerRadius = corner
                                            )
                                            songListViewModel.openDetail(item)
                                        }
                                    )
                                    if (!showSearch) {
                                        // 收起期间阻止透明控件误触下层列表。
                                        Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { } })
                                    }
                                }
                            }

                            // 2. 歌单详情页叠加层（双向 Container Transform 卡片容器展开与收拢）
                            if (detailMounted && mountedDetailKey != null) {
                                val detailInfo = activeDetail.songList
                                val isFavList = favoriteSongLists.any {
                                    detailInfo != null && it.platform == detailInfo.platform && it.id == detailInfo.id
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val progress = detailRouteProgress.value
                                            val hostRect = detailHostBoundsHolder.rect
                                            val anchor = detailAnchor
                                            val sourceBounds = if (detailClosing) anchor?.closeBounds else anchor?.openBounds
                                            if (
                                                anchor != null &&
                                                sourceBounds != null &&
                                                sourceBounds.width > 0f &&
                                                hostRect.width > 0f &&
                                                !(detailClosing && detailScrolledFar)
                                            ) {
                                                val targetScale = (sourceBounds.width / hostRect.width).coerceIn(0.15f, 1f)
                                                val targetDx = sourceBounds.left - hostRect.left
                                                val targetDy = sourceBounds.top - hostRect.top
                                                val visibleH = sourceBounds.height / targetScale
                                                val targetClipBottom = (hostRect.height - visibleH).coerceAtLeast(0f)
                                                val targetRadiusPx = with(detailDensity) { anchor.cornerRadius.toPx() } / targetScale

                                                val curScale = lerp(targetScale, 1f, progress)
                                                val curDx = lerp(targetDx, 0f, progress)
                                                val curDy = lerp(targetDy, 0f, progress)
                                                val curClipBottom = lerp(targetClipBottom, 0f, progress)
                                                val curRadius = lerp(targetRadiusPx, 0f, progress)

                                                transformOrigin = TransformOrigin(0f, 0f)
                                                scaleX = curScale
                                                scaleY = curScale
                                                translationX = curDx
                                                translationY = curDy
                                                alpha = (progress * 4f).coerceIn(0f, 1f)
                                                if (curClipBottom > 0.5f || curRadius > 0.5f) {
                                                    shape = DetailContainerClipShape(curClipBottom, curRadius)
                                                    clip = true
                                                } else {
                                                    clip = false
                                                }
                                            } else {
                                                val curScale = lerp(0.96f, 1f, progress)
                                                transformOrigin = TransformOrigin.Center
                                                scaleX = curScale
                                                scaleY = curScale
                                                alpha = progress
                                                clip = false
                                            }
                                        }
                                ) {
                                    detailSavedState.SaveableStateProvider(mountedDetailKey) {
                                        SongListDetailScreen(
                                            state = activeDetail,
                                            listState = detailListState,
                                            rowPlayback = rowPlayback,
                                            bottomContentPadding = overlayBottomPadding,
                                            closeSearchSignal = detailSearchCloseSignal,
                                            onSearchBackInterceptChange = onDetailSearchBackInterceptChange,
                                            isClosing = detailClosing,
                                            isSharedTransitionActive = detailTransitionActive,
                                            onScrolledFarChange = { detailScrolledFar = it },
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
                                    }
                                }
                            }
                            if (detailClosing) {
                                // 退场缩拢期间在宿主根层全屏拦截触摸，防止误点外部露出的发现页卡片触发半路闪现。
                                Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } })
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
                                            playTracksWithSourceCheck(tracks, 0)
                                        }
                                    },
                                    onTrackClick = { track, queue ->
                                        val idx = queue.indexOfFirst {
                                            it.platform == track.platform && it.id == track.id
                                        }.coerceAtLeast(0)
                                        playTracksWithSourceCheck(queue, idx)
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
                                        detailAnchor = null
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
                                            playTracksWithSourceCheck(listeningHistory, 0)
                                        }
                                    },
                                    onPlayTracks = { tracks ->
                                        if (tracks.isNotEmpty()) {
                                            playTracksWithSourceCheck(tracks, 0)
                                        }
                                    },
                                    onClearHistory = userPrefsViewModel::clearListeningHistory,
                                    onTrackClick = { track ->
                                        val idx = listeningHistory.indexOfFirst {
                                            it.platform == track.platform && it.id == track.id
                                        }.coerceAtLeast(0)
                                        playTracksWithSourceCheck(listeningHistory, idx)
                                    },
                                    onTrackClickInQueue = { queue, index ->
                                        if (queue.isNotEmpty()) {
                                            playTracksWithSourceCheck(queue, index)
                                        }
                                    },
                                    onAddToQueue = playerController::addToQueue,
                                    onPlayNext = { track -> playerViewModel.insertNext(track) },
                                    onManageFavorite = { track -> categoryPickerTrack = track },
                                    onSwitchSource = playerViewModel::openSwitchSource,
                                    favoriteCountProvider = favoriteCountProvider
                                )
                            }

                            // 3.6 二级全屏页：本地音乐
                            AnimatedVisibility(
                                visible = showLocalMusic,
                                enter = slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it } +
                                    fadeIn(tween(240)),
                                exit = slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } +
                                    fadeOut(tween(200))
                            ) {
                                LocalMusicScreen(
                                    uiState = localMusicState,
                                    rowPlayback = rowPlayback,
                                    bottomContentPadding = overlayBottomPadding,
                                    onBack = { onShowLocalMusicChange(false) },
                                    onRescan = localMusicViewModel::rescan,
                                    onOpenScanSettings = localMusicViewModel::openScanSettingsDialog,
                                    onRequestMediaStore = onRequestMediaStoreAudioPermission,
                                    onRequestSafFolder = onRequestSafFolder,
                                    onOpenAppSettings = onOpenAppInfo,
                                    onCleanupMissing = {
                                        val removedCount = localMusicState.missingCount
                                        localMusicViewModel.cleanupMissingTracks()
                                        onShowToast("已清理 $removedCount 首失效记录")
                                    },
                                    onSelectTab = localMusicViewModel::setTab,
                                    onSelectGroup = localMusicViewModel::selectGroup,
                                    onToggleSearch = localMusicViewModel::toggleSearch,
                                    onSearchQueryChange = localMusicViewModel::setSearchQuery,
                                    onClearSearchQuery = localMusicViewModel::clearSearchQuery,
                                    onCycleSort = {
                                        val nextSort = localMusicViewModel.cycleSort()
                                        onShowToast("已按${nextSort.label}排序")
                                    },
                                    onPlayTracks = { tracks, idx ->
                                        playerController.playQueue(tracks, idx)
                                    },
                                    onPlayNext = { track -> playerViewModel.insertNext(track) },
                                    onAddToQueue = playerController::addToQueue,
                                    onManageFavorite = { track -> categoryPickerTrack = track },
                                    onOpenTrackInfo = localMusicViewModel::openTrackInfo,
                                    favoriteCountProvider = favoriteCountProvider
                                )
                            }

                            detailLayer(artistAlbumDetailViewModel, false)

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
                                    desktopLyricCoverUrl = playerState.playback.currentTrack?.coverUrl,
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
                                    currentCacheSizeBytes = cacheState.audioBytes + cacheState.otherBytes,
                                    cachedSongCount = cacheState.songs.size,
                                    webDavConfigured = webDavState.config.isConfigured,
                                    onBack = { onShowSettingsChange(false) },
                                    onOpenDisplaySettings = { onShowDisplaySettingsChange(true) },
                                    onOpenSkinSettings = { onShowSkinSettingsChange(true) },
                                    onOpenSourceManager = { onShowSourceManagerChange(true) },
                                    onSelectQuality = playerViewModel::setPreferredQuality,
                                    onSelectMobileNetworkQuality = userPrefsViewModel::setMobileNetworkQuality,
                                    onToggleAudioOffload = userPrefsViewModel::setAudioOffload,
                                    onToggleAutoPlayOnLaunch = userPrefsViewModel::setAutoPlayOnLaunch,
                                    onSelectAutoSwitchSourceMode = userPrefsViewModel::setAutoSwitchSourceMode,
                                    onToggleSmartSkipDurationMismatch = userPrefsViewModel::setSmartSkipDurationMismatch,
                                    onOpenCache = { onShowCachedAudioChange(true) },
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

                            AnimatedVisibility(
                                visible = showCachedAudio,
                                enter = slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(240)),
                                exit = slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(200))
                            ) {
                                CachedAudioScreen(
                                    state = cacheState,
                                    limit = playbackPrefs.maxCacheSizeBytes,
                                    fromSettings = showSettings,
                                    playback = rowPlayback,
                                    bottomPadding = overlayBottomPadding,
                                    interceptBack = showCachedAudio && !showFullPlayer && !showQueueSheet,
                                    onBack = { onShowCachedAudioChange(false) },
                                    onReload = { appScope.launch { cachedAudio.refresh(true, recover = true) } },
                                    onLimit = { bytes ->
                                        updateCache {
                                            cachedAudio.setLimit(bytes).also { ok ->
                                                if (ok) userPrefsViewModel.setMaxCacheSizeBytes(bytes)
                                            }
                                        }
                                    },
                                    onClearAll = { updateCache(cachedAudio::clearAll) },
                                    onClearOther = { updateCache(cachedAudio::clearOther) },
                                    onDelete = { songs -> updateCache { cachedAudio.delete(songs) } },
                                    onDeleteFragment = { frag -> updateCache { cachedAudio.deleteFragment(frag) } },
                                    onClearFragments = { updateCache(cachedAudio::clearFragments) },
                                    onPlayFragment = { track ->
                                        playWithSource {
                                            playerController.playQueue(listOf(track), 0)
                                            onShowToast("开始联网播放，将自动继续缓存")
                                        }
                                    },
                                    onPlay = playerController::playQueue,
                                    onNext = { playerViewModel.insertNext(it) },
                                    onQueue = playerController::addToQueue,
                                    onFavorite = { categoryPickerTrack = it },
                                    favoriteCount = favoriteCountProvider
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
                                    onToggleShowCommentEntry = userPrefsViewModel::setShowCommentEntry,
                                    onSelectMiniPlayerTexture = userPrefsViewModel::setMiniPlayerTexture,
                                    onToggleMiniFloatingNotes = userPrefsViewModel::setMiniFloatingNotes,
                                    onSelectThemeMode = userPrefsViewModel::setThemeMode,
                                    onToggleDynamicColor = userPrefsViewModel::setDynamicColorEnabled,
                                    onSelectThemePreset = userPrefsViewModel::setThemePreset
                                )
                            }

                            AnimatedVisibility(
                                visible = showSkinSettings,
                                enter = slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { it } +
                                    fadeIn(tween(240)),
                                exit = slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { it } +
                                    fadeOut(tween(200))
                            ) {
                                SkinSettingsScreen(
                                    onBack = { onShowSkinSettingsChange(false) },
                                    onSelect = { id -> appScope.launch { skinRepository.selectSkin(id) } },
                                    entries = skinEntries,
                                    installStates = skinInstallStates,
                                    localPreviewUris = skinLocalPreviewUris,
                                    missingSkinHint = skinMissingHint,
                                    isOffline = skinIsOffline,
                                    onDownload = { id -> appScope.launch { skinRepository.downloadSkin(id) } },
                                    onCancelDownload = { id -> appScope.launch { skinRepository.cancelDownload(id) } },
                                    onUpdate = { id -> appScope.launch { skinRepository.updateSkin(id) } },
                                    onDelete = { id -> appScope.launch { skinRepository.deleteSkin(id) } },
                                    onRefresh = { appScope.launch { skinRepository.refreshIndex(force = true) } },
                                    currentEpochMs = { com.xmusic.app.storage.currentEpochMillis() },
                                    onDismissMissingHint = skinRepository::dismissMissingSkinHint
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
                            }

                            // 7. 底部渐变托底、外部点击收起与悬浮 Dock（普通 54dp 胶囊+无底板三项导航 / 精简双胶囊+上方控制面板）
                            val showBottomScrim = !hasOverlay || showMiniBar
                            if (showBottomScrim) {
                                val targetScrimHeight = when {
                                    compactDockSplit -> 84.dp
                                    !hasOverlay && showMiniBar -> 148.dp
                                    hasOverlay && showMiniBar -> 84.dp
                                    else -> 96.dp
                                }
                                val scrimHeight by animateDpAsState(
                                    targetValue = targetScrimHeight,
                                    animationSpec = tween(220, easing = FastOutSlowInEasing),
                                    label = "dockBottomScrimHeight"
                                )
                                val bg = MaterialTheme.colorScheme.background
                                val scrimBrush = remember(bg) {
                                    Brush.verticalGradient(
                                        0f to Color.Transparent,
                                        0.32f to bg.copy(alpha = 0.55f),
                                        0.58f to bg
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .background(scrimBrush)
                                        .navigationBarsPadding()
                                        .height(scrimHeight)
                                )
                            }

                            val dockShowLeftNav by remember {
                                derivedStateOf { dockRouteProgress.value < 0.99f }
                            }
                            val dockHasContent = showMiniBar || dockShowLeftNav
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .then(
                                        if (dockHasContent) {
                                            Modifier.pointerInput(Unit) { detectTapGestures { } }
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .navigationBarsPadding()
                                    .padding(bottom = 10.dp)
                                    .onGloballyPositioned { dockBoundsRect = it.boundsInRoot() },
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                val navInteractive by remember(hasOverlay) {
                                    derivedStateOf { !hasOverlay && dockRouteProgress.value <= 0.08f }
                                }
                                if (displayPrefs.compactNavigationBar && showMiniBar) {
                                    val activeTrack = currentTrack
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        PlaybackErrorBar(
                                            playerState.playbackNotice,
                                            Modifier.padding(bottom = 8.dp)
                                        )
                                        AnimatedVisibility(
                                            visible = dockPanelExpanded && compactDockSplit,
                                            enter = scaleIn(
                                                animationSpec = tween(280, easing = FastOutSlowInEasing),
                                                initialScale = 0.90f,
                                                transformOrigin = TransformOrigin(0.86f, 1f)
                                            ) + fadeIn(tween(140)),
                                            exit = scaleOut(
                                                animationSpec = tween(if (hasOverlay) 170 else 220, easing = FastOutSlowInEasing),
                                                targetScale = 0.91f,
                                                transformOrigin = TransformOrigin(0.86f, 1f)
                                            ) + fadeOut(tween(120)),
                                            modifier = Modifier
                                                .padding(bottom = 8.dp)
                                                .then(motion.fade(PlayerFade.DockShell))
                                        ) {
                                            DockControlPanel(
                                                playback = playerState.playback,
                                                isFavorite = favoriteCategories.containsDefaultFavorite(activeTrack),
                                                transition = motion,
                                                surfaceAnchorActive = dockPanelExpanded && compactDockSplit,
                                                onOpenFullPlayer = { onShowFullPlayerChange(true) },
                                                onToggleFavorite = {
                                                    controls.toggleFavorite(activeTrack)
                                                },
                                                onSkipToPrevious = {
                                                    playWithSource { controls.dispatch(PlaybackControls.Action.PREVIOUS) }
                                                },
                                                onSkipToNext = skipToNext,
                                                onOpenQueue = {
                                                    onDockPanelExpandedChange(false)
                                                    showQueueSheet = true
                                                },
                                                onSeekTo = controls::seekTo,
                                                onDismiss = { onDockPanelExpandedChange(false) }
                                            )
                                        }
                                        Box(
                                            modifier = Modifier.fillMaxWidth(),
                                            contentAlignment = Alignment.CenterEnd
                                        ) {
                                            if (dockShowLeftNav) {
                                                CompactGlassNavCapsule(
                                                    currentTab = currentTab,
                                                    enabled = navInteractive,
                                                    onSelectTab = { if (!searchMounted) currentTab = it },
                                                    modifier = Modifier
                                                        .align(Alignment.CenterStart)
                                                        .then(motion.fade(PlayerFade.DockNav))
                                                        .clipToBounds()
                                                        .layout { measurable, constraints ->
                                                            val fold = (1f - dockRouteProgress.value).coerceIn(0f, 1f)
                                                            val gapPx = 106.dp.roundToPx()
                                                            val fullNavW = (constraints.maxWidth - gapPx).coerceAtLeast(0)
                                                            val clippedW = (fullNavW * minOf(1f, fold / 0.92f)).toInt()
                                                            if (clippedW <= 2 || fullNavW <= 0) {
                                                                layout(0, 0) {}
                                                            } else {
                                                                val placeable = measurable.measure(
                                                                    constraints.copy(minWidth = fullNavW, maxWidth = fullNavW)
                                                                )
                                                                layout(clippedW, placeable.height) {
                                                                    placeable.placeRelative(0, 0)
                                                                }
                                                            }
                                                        }
                                                        .graphicsLayer {
                                                            val fold = (1f - dockRouteProgress.value).coerceIn(0f, 1f)
                                                            val s = minOf(1f, fold / 0.92f)
                                                            transformOrigin = TransformOrigin(0f, 0.5f)
                                                            scaleX = s
                                                            scaleY = s
                                                            alpha = ((fold - 0.64f) / 0.28f).coerceIn(0f, 1f)
                                                        }
                                                )
                                            }
                                            MiniPlayerBar(
                                                playback = playerState.playback,
                                                transition = motion,
                                                onOpenFullPlayer = { onShowFullPlayerChange(true) },
                                                onTogglePlayPause = togglePlayback,
                                                onSkipToNext = skipToNext,
                                                onOpenQueue = { showQueueSheet = true },
                                                compactFoldProvider = { (1f - dockRouteProgress.value).coerceIn(0f, 1f) },
                                                panelExpanded = dockPanelExpanded && compactDockSplit,
                                                onTogglePanel = { onDockPanelExpandedChange(!dockPanelExpanded) },
                                                horizontalPadding = 0.dp,
                                                texture = displayPrefs.miniPlayerTexture,
                                                floatingNotesEnabled = displayPrefs.miniFloatingNotes,
                                                modifier = Modifier.then(motion.fade(PlayerFade.DockShell))
                                            )
                                        }
                                    }
                                } else {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        AnimatedVisibility(
                                            visible = showMiniBar,
                                            enter = slideInVertically(tween(280, easing = FastOutSlowInEasing)) { it } +
                                                fadeIn(tween(220)),
                                            exit = slideOutVertically(tween(240, easing = FastOutSlowInEasing)) { it } +
                                                fadeOut(tween(180)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .then(motion.fade(PlayerFade.DockShell))
                                        ) {
                                            Box {
                                                MiniPlayerBar(
                                                    playback = playerState.playback,
                                                    transition = motion,
                                                    onOpenFullPlayer = { onShowFullPlayerChange(true) },
                                                    onTogglePlayPause = togglePlayback,
                                                    onSkipToNext = skipToNext,
                                                    onOpenQueue = { showQueueSheet = true },
                                                    texture = displayPrefs.miniPlayerTexture,
                                                    floatingNotesEnabled = displayPrefs.miniFloatingNotes
                                                )
                                                PlaybackErrorBar(
                                                    playerState.playbackNotice,
                                                    Modifier.padding(horizontal = 16.dp)
                                                )
                                            }
                                        }
                                        if (dockShowLeftNav) {
                                            val navRouteModifier = Modifier
                                                .then(motion.fade(PlayerFade.DockNav))
                                                .layout { measurable, constraints ->
                                                    val p = dockRouteProgress.value.coerceIn(0f, 1f)
                                                    val placeable = measurable.measure(constraints)
                                                    val h = (placeable.height * (1f - p)).toInt()
                                                    if (h <= 0) {
                                                        layout(0, 0) {}
                                                    } else {
                                                        layout(placeable.width, h) {
                                                            placeable.placeRelative(0, 0)
                                                        }
                                                    }
                                                }
                                                .graphicsLayer {
                                                    val p = dockRouteProgress.value.coerceIn(0f, 1f)
                                                    alpha = (1f - 1.65f * p).coerceIn(0f, 1f)
                                                    translationY = minOf(15.dp.toPx(), 34.dp.toPx() * p)
                                                }
                                            if (displayPrefs.compactNavigationBar) {
                                                CompactGlassNavCapsule(
                                                    currentTab = currentTab,
                                                    enabled = navInteractive,
                                                    onSelectTab = { if (!searchMounted) currentTab = it },
                                                    modifier = navRouteModifier
                                                        .padding(horizontal = 16.dp)
                                                        .widthIn(max = 360.dp)
                                                        .fillMaxWidth()
                                                )
                                            } else {
                                                XMusicStandardNavBar(
                                                    currentTab = currentTab,
                                                    enabled = navInteractive,
                                                    onSelectTab = { if (!searchMounted) currentTab = it },
                                                    modifier = navRouteModifier
                                                        .padding(top = if (showMiniBar) 7.dp else 0.dp)
                                                        .widthIn(max = 360.dp)
                                                        .fillMaxWidth()
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                    detail = { motion ->
                        val sleepTimerState by sleepTimer.state.collectAsState()
                        Box(if (playerChildVisible) Modifier.clearAndSetSemantics { } else Modifier) {
                            CompositionLocalProvider(LocalTrackDetailActions provides playerDetailActions) {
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
                                    showCommentEntry = displayPrefs.showCommentEntry,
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
                                    onOpenComments = { track -> commentViewModel.open(track) },
                                    onOpenQueue = { showQueueSheet = true }
                                )
                            }
                        }
                    }
                )
                if (showFullPlayer && (playerChildVisible || playerDetailsState.pendingArtistPickerTrack != null)) {
                    Box(
                        if (playerChildVisible) Modifier.fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                        else Modifier
                    ) {
                        CompositionLocalProvider(
                            LocalTrackDetailActions provides playerDetailActions,
                            LocalPlaybackWaveVisible provides isAppForeground
                        ) {
                            detailLayer(playerDetails, true)
                        }
                    }
                }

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

                val commentTrackKey = currentTrack?.let { "${it.platform.id}:${it.id}" }
                LaunchedEffect(commentTrackKey) {
                    commentViewModel.onCurrentTrackChanged(currentTrack)
                }
                if (commentState.isOpen) {
                    CommentBottomSheet(
                        state = commentState,
                        showOriginalPlatformName = displayPrefs.showOriginalPlatformName,
                        onDismiss = commentViewModel::close,
                        onSelectSort = commentViewModel::selectSort,
                        onSyncCurrentTrack = commentViewModel::syncToCurrentTrack,
                        onRefresh = commentViewModel::refresh,
                        onLoadMore = commentViewModel::loadMore,
                        onToggleRepliesExpanded = commentViewModel::toggleRepliesExpanded,
                        onCollapseReplies = commentViewModel::collapseReplies,
                        onShowMessage = onShowToast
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

            if (localMusicState.showScanSettingsDialog) {
                LocalScanSettingsDialog(
                    settings = localMusicState.settings,
                    hasMediaStorePermission = hasMediaStoreAudioPermission,
                    onRequestMediaStorePermission = onRequestMediaStoreAudioPermission,
                    onAddSafFolder = onRequestSafFolder,
                    onRemoveSafFolder = localMusicViewModel::removeSafFolder,
                    onDismiss = localMusicViewModel::dismissScanSettingsDialog,
                    onApply = localMusicViewModel::applyScanSettings
                )
            }
            localMusicState.infoDialogTrack?.let { track ->
                LocalTrackInfoDialog(
                    track = track,
                    onDismiss = localMusicViewModel::dismissTrackInfo
                )
            }
            if (localMusicState.showPermissionRationaleDialog) {
                LocalPermissionRationaleDialog(
                    onConfirm = {
                        localMusicViewModel.dismissPermissionDialogs()
                        onTriggerMediaStorePermissionPrompt()
                    },
                    onUseSafInstead = {
                        localMusicViewModel.dismissPermissionDialogs()
                        onRequestSafFolder()
                    },
                    onDismiss = localMusicViewModel::dismissPermissionDialogs
                )
            }
            if (localMusicState.showPermanentlyDeniedDialog) {
                LocalPermissionPermanentlyDeniedDialog(
                    onOpenSettings = {
                        localMusicViewModel.dismissPermissionDialogs()
                        onOpenAppInfo()
                    },
                    onUseSafInstead = {
                        localMusicViewModel.dismissPermissionDialogs()
                        onRequestSafFolder()
                    },
                    onDismiss = localMusicViewModel::dismissPermissionDialogs
                )
            }
        }
    }
    }
}

/**
 * 普通模式无底板三项底部导航栏（对应 H5 V5 `.bottom-nav-row`）。
 */
@Composable
private fun XMusicStandardNavBar(
    currentTab: MainTab,
    enabled: Boolean = true,
    onSelectTab: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val dockTokens = rememberDockTokens()
    Row(
        modifier = modifier
            .height(52.dp)
            .padding(horizontal = 8.dp)
            .then(if (enabled) Modifier else Modifier.clearAndSetSemantics {}),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MainTab.entries.forEach { tab ->
            val selected = currentTab == tab
            val contentColor = if (selected) {
                dockTokens.accent
            } else {
                dockTokens.ink.copy(alpha = 0.72f)
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(
                        enabled = enabled,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onSelectTab(tab) }
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = tab.title,
                    tint = contentColor,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = tab.title,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * 精简模式 56dp 玻璃圆角导航胶囊（对应 H5 V5 `#phone.compact-nav .bottom-nav`）。
 */
@Composable
private fun CompactGlassNavCapsule(
    currentTab: MainTab,
    enabled: Boolean = true,
    onSelectTab: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val dockTokens = rememberDockTokens()
    val capsuleShape = RoundedCornerShape(28.dp)
    val capsuleBrush = remember(dockTokens) {
        SkinGradient(
            listOf(dockTokens.tint.compositeOver(dockTokens.surface), dockTokens.surface),
            115.0
        )
    }
    Surface(
        shape = capsuleShape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, dockTokens.line),
        modifier = modifier
            .height(56.dp)
            .then(if (enabled) Modifier else Modifier.clearAndSetSemantics {})
            .xmusicFloatingShadow(capsuleShape, XMusicFloatingLevel.MiniBar)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(capsuleBrush)
                .padding(horizontal = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MainTab.entries.forEach { tab ->
                val selected = currentTab == tab
                val contentColor = if (selected) {
                    dockTokens.accent
                } else {
                    dockTokens.ink.copy(alpha = 0.72f)
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            enabled = enabled,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelectTab(tab) }
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically)
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.title,
                        tint = contentColor,
                        modifier = Modifier.size(21.dp)
                    )
                    Text(
                        text = tab.title,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = contentColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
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
    Column(Modifier.fillMaxSize().then(if (banner != null) Modifier.skinStatusBarsPadding() else Modifier)) {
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

private data class DetailContainerAnchor(
    val openBounds: Rect,
    val closeBounds: Rect,
    val cornerRadius: Dp
)

private class DetailContainerClipShape(
    private val clipBottomPx: Float,
    private val cornerRadiusPx: Float
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val visibleHeight = (size.height - clipBottomPx).coerceAtLeast(1f)
        return if (cornerRadiusPx > 0.5f) {
            Outline.Rounded(
                RoundRect(
                    left = 0f,
                    top = 0f,
                    right = size.width,
                    bottom = visibleHeight,
                    cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx)
                )
            )
        } else {
            Outline.Rectangle(Rect(0f, 0f, size.width, visibleHeight))
        }
    }
}
