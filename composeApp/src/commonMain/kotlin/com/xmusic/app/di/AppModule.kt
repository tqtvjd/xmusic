package com.xmusic.app.di

import com.xmusic.app.ExternalPlaylistImportViewModel
import com.xmusic.app.PlaybackControls
import com.xmusic.app.local.LocalMusicScanner
import com.xmusic.app.local.LocalMusicViewModel
import com.xmusic.app.storage.UserPreferencesStorage
import com.xmusic.app.storage.UserPreferencesViewModel
import com.xmusic.app.storage.currentEpochMillis
import com.xmusic.app.sync.LocalBackupViewModel
import com.xmusic.app.sync.WebDavSyncViewModel
import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.CrashReporter
import com.xmusic.core.model.isLocalTrack
import com.xmusic.core.network.KtorNetworkHttpClient
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.network.NetworkMonitor
import com.xmusic.core.network.WebDavClient
import com.xmusic.core.network.createPlatformHttpClient
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.player.CandidateSearchResult
import com.xmusic.core.player.DefaultAudioPlayerController
import com.xmusic.core.player.PlayUrlResolver
import com.xmusic.core.player.PlaybackCollaborators
import com.xmusic.core.player.PlaybackPolicyConfig
import com.xmusic.core.player.SleepTimer
import com.xmusic.core.player.PlatformSearches
import com.xmusic.core.player.TrackCoverProvider
import com.xmusic.core.player.TrackSourceFallbackProvider
import com.xmusic.core.script.LxScriptEngine
import com.xmusic.core.script.LxUnsupportedApiInvocation
import com.xmusic.core.script.QuickJsLxScriptEngine
import com.xmusic.core.script.ScriptBootstrapper
import com.xmusic.core.source.DefaultMusicSourceRepository
import com.xmusic.core.source.ExternalPlaylistImporter
import com.xmusic.core.source.LrcParser
import com.xmusic.core.source.MusicSourceRepository
import com.xmusic.core.source.TrackSourceMatcher
import com.xmusic.core.source.comment.DefaultTrackCommentGateway
import com.xmusic.core.source.comment.KgCommentProvider
import com.xmusic.core.source.comment.KwCommentProvider
import com.xmusic.core.source.comment.MgCommentProvider
import com.xmusic.core.source.comment.TrackCommentGateway
import com.xmusic.core.source.comment.TxCommentProvider
import com.xmusic.core.source.comment.WyCommentProvider
import com.xmusic.core.source.kg.KgMetadataProvider
import com.xmusic.core.source.kw.KwMetadataProvider
import com.xmusic.core.source.mg.MgMetadataProvider
import com.xmusic.core.source.tx.TxMetadataProvider
import com.xmusic.core.source.wy.WyMetadataProvider
import com.xmusic.feature.discover.ArtistAlbumDetailViewModel
import com.xmusic.feature.discover.LeaderboardViewModel
import com.xmusic.feature.discover.SongListViewModel
import com.xmusic.core.player.LyricController
import com.xmusic.core.player.LyricOffsetStore
import com.xmusic.core.player.LyricProvider
import com.xmusic.feature.player.PlayerViewModel
import com.xmusic.feature.player.TrackCommentViewModel
import com.xmusic.feature.search.SearchHistoryStore
import com.xmusic.feature.search.SearchViewModel
import com.xmusic.feature.source.SavedScriptBootstrapper
import com.xmusic.feature.source.SourceViewModel
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import org.koin.dsl.module

/**
 * 跨平台共享层 Koin 依赖注入模块。
 */
val commonAppModule = module {
    single<NetworkHttpClient> {
        val estimator = getOrNull<NetworkMonitor>()?.weakNetworkEstimator
        KtorNetworkHttpClient(
            logger = get(),
            onHttpObserved = estimator?.let { obs -> { durationMs, timedOut -> obs.recordHttpSample(durationMs, timedOut) } }
        )
    }
    single<LxScriptEngine> {
        val estimator = getOrNull<NetworkMonitor>()?.weakNetworkEstimator
        val crashReporter = getOrNull<CrashReporter>()
        QuickJsLxScriptEngine(
            networkClient = KtorNetworkHttpClient(
                maxResponseBytes = 2 * 1024 * 1024,
                logger = get(),
                onHttpObserved = estimator?.let { obs -> { durationMs, timedOut -> obs.recordHttpSample(durationMs, timedOut) } }
            ),
            logger = get(),
            onUnsupportedApiUsed = { invocation ->
                reportUnsupportedLxApi(crashReporter, invocation)
            }
        )
    }
    single<MusicSourceRepository> {
        val networkMonitor = getOrNull<NetworkMonitor>()
        DefaultMusicSourceRepository(
            providers = listOf(
                TxMetadataProvider(get()),
                KwMetadataProvider(get()),
                KgMetadataProvider(get()),
                WyMetadataProvider(get()),
                MgMetadataProvider(get())
            ),
            scriptEngine = get(),
            logger = get(),
            metadataCacheStorage = get(),
            isWeakOrOfflineNetwork = {
                val s = networkMonitor?.currentStatus()
                s != null && (s.isOffline || s.isWeakNetwork)
            }
        )
    }
    single {
        SavedScriptBootstrapper(
            scriptEngine = get(),
            storage = get()
        )
    }
    single<TrackCommentGateway> {
        DefaultTrackCommentGateway(
            providers = listOf(
                WyCommentProvider(get()),
                TxCommentProvider(get()),
                KwCommentProvider(get()),
                MgCommentProvider(get()),
                KgCommentProvider(get())
            )
        )
    }
    single {
        TrackCommentViewModel(
            commentGateway = get(),
            scope = get()
        )
    }
    single<ScriptBootstrapper> { get<SavedScriptBootstrapper>() }
    single<PlayUrlResolver> {
        object : PlayUrlResolver {
            override suspend fun resolve(
                track: com.xmusic.core.model.Track,
                preferredQuality: com.xmusic.core.model.AudioQuality
            ): AppResult<com.xmusic.core.model.ResolvedMusicUrl> =
                resolve(track, preferredQuality, allowFallback = true)

            override suspend fun resolve(
                track: com.xmusic.core.model.Track,
                preferredQuality: com.xmusic.core.model.AudioQuality,
                allowFallback: Boolean
            ): AppResult<com.xmusic.core.model.ResolvedMusicUrl> {
                // 将初始化放在实际解析入口，冷启动、会话重连和前台播放都不能绕过，且不反向依赖 SourceViewModel。
                return if (get<ScriptBootstrapper>().ensureReady()) {
                    get<MusicSourceRepository>().resolvePlayUrl(
                        track = track,
                        preferredQuality = preferredQuality,
                        allowFallback = allowFallback
                    )
                } else {
                    get<AppLogger>().w("PlaybackSource", "没有已就绪的脚本，检查完整本地缓存")
                    AppResult.Failure(AppError.ScriptInitFailed("音源尚未就绪"))
                }
            }
        }
    }
    single { PlaybackControls(get(), get()) }
    single<AudioPlayerController> {
        val prefsStorage: UserPreferencesStorage = get()
        // 播放快照落盘通过合并通道放到后台串行协程，避免主线程序列化大队列并自动合并高频写入。
        val snapshotChannel = Channel<com.xmusic.core.model.PlaybackSnapshot>(Channel.CONFLATED)
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            for (snapshot in snapshotChannel) {
                prefsStorage.savePlaybackSnapshot(snapshot)
            }
        }
        val settings = get<UserPreferencesViewModel>().playbackPreferences
        val scripts = get<LxScriptEngine>()
        // 严守冷启动合规门禁：此处仅注入只读网络状态流，实际系统回调注册由已同意协议后的入口显式调用 start()。
        val networkMonitor = getOrNull<NetworkMonitor>()
        DefaultAudioPlayerController(
            urlResolver = get(),
            engine = get(),
            scope = get(),
            collaborators = PlaybackCollaborators(
                logger = get(),
                audioCacheManager = get(),
                onSaveSnapshot = { snapshot ->
                    snapshotChannel.trySend(snapshot.copy(savedAtEpochMs = currentEpochMillis()))
                },
                fallbackProvider = createPlatformFallbackProvider(
                    sourceRepositoryProvider = { get<MusicSourceRepository>() },
                    scriptEngineProvider = { scripts }
                ),
                durationProber = getOrNull(),
                invalidateUrl = { track -> get<MusicSourceRepository>().invalidatePlayUrlCache(track) },
                coverProvider = TrackCoverProvider { track, onStale ->
                    if (track.isLocalTrack) {
                        val localCover = getOrNull<LocalMusicScanner>()?.loadOrExtractCoverUri(track)
                        if (localCover != null) AppResult.Success(localCover) else AppResult.Success("")
                    } else {
                        get<MusicSourceRepository>().getCoverWithCache(track, onStale)
                    }
                },
                networkStatus = networkMonitor?.status,
                cachedTrackMatchScore = { target, candidate ->
                    TrackSourceMatcher.matchScore(target, candidate, strictDurationFilter = true)
                },
                localUriReadable = { track ->
                    getOrNull<LocalMusicScanner>()?.isUriReadable(track) ?: true
                },
                onSwitchSourceSucceeded = { original, replacement, isManual ->
                    get<MusicSourceRepository>().rememberPreferredSwitchSource(original, replacement, isManual)
                }
            ),
            policy = PlaybackPolicyConfig(
                prefetchDelayMs = 2_500L,
                pluginSettings = settings,
                scriptGeneration = { scripts.currentSessionGeneration },
                scriptChanges = scripts.diagnosticsUpdates.map { scripts.currentSessionGeneration }.distinctUntilChanged(),
                ensureScriptReady = { get<ScriptBootstrapper>().ensureReady() },
                isAggregateScript = { get<MusicSourceRepository>().isAggregateScriptActive() }
            )
        ).also { get<PlaybackControls>().attach(it) }
    }
    single { SleepTimer(controller = get(), scope = get()) }
    single {
        val displayPrefs = get<UserPreferencesStorage>().loadDisplayPreferences()
        SongListViewModel(
            sourceRepository = get(),
            playerController = get(),
            scope = get(),
            initialPlatform = displayPrefs.lastSongListPlatform,
            cacheStorage = get()
        )
    }
    single(org.koin.core.qualifier.named("playerDetails")) {
        ArtistAlbumDetailViewModel(sourceRepository = get(), scope = get())
    }
    single {
        ArtistAlbumDetailViewModel(
            sourceRepository = get(),
            scope = get()
        )
    }
    single {
        val displayPrefs = get<UserPreferencesStorage>().loadDisplayPreferences()
        LeaderboardViewModel(
            sourceRepository = get(),
            playerController = get(),
            scope = get(),
            initialPlatform = displayPrefs.lastLeaderboardPlatform,
            cacheStorage = get()
        )
    }
    single {
        val appLogger = get<AppLogger>()
        val crashReporter = getOrNull<CrashReporter>()
        SourceViewModel(
            scriptEngine = get(),
            httpClient = get(),
            storage = get(),
            scope = get(),
            createCheckEngine = { probeClient ->
                QuickJsLxScriptEngine(
                    networkClient = probeClient,
                    logger = appLogger,
                    onUnsupportedApiUsed = { invocation ->
                        reportUnsupportedLxApi(crashReporter, invocation)
                    }
                )
            },
            bootstrapper = get()
        )
    }
    single {
        SearchHistoryStore(storage = get())
    }
    single {
        val displayPrefs = get<UserPreferencesStorage>().loadDisplayPreferences()
        SearchViewModel(
            sourceRepository = get(),
            playerController = get(),
            scope = get(),
            initialPlatform = displayPrefs.lastSearchPlatform,
            historyStore = get()
        )
    }
    single {
        // 写盘放到应用级后台作用域，避免每次步进都在主线程整表序列化
        LyricOffsetStore(
            storage = get(),
            persistScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        )
    }
    single {
        LyricController(
            lyricProvider = LyricProvider { track, onStale ->
                if (track.isLocalTrack) {
                    val raw = getOrNull<LocalMusicScanner>()?.loadLocalLyric(track)
                    AppResult.Success(LrcParser.parse(raw.orEmpty()))
                } else {
                    get<MusicSourceRepository>().getLyricWithCache(track, onStale)
                }
            },
            scope = get(),
            lyricOffsetStore = get(),
            initialDemandActive = false
        ).also { lyricController ->
            lyricController.attach(get<AudioPlayerController>())
        }
    }
    single {
        LocalMusicViewModel(
            scanner = get(),
            storage = get(),
            scope = get(),
            logger = get()
        )
    }
    single {
        val scripts = get<LxScriptEngine>()
        val networkMonitor = getOrNull<NetworkMonitor>()
        PlayerViewModel(
            playerController = get(),
            sourceRepository = get(),
            scope = get(),
            lyricOffsetStore = get(),
            sharedLyricController = get(),
            supportedSwitchPlatforms = { extractPlayableScriptPlatforms(scripts) },
            networkStatus = networkMonitor?.status,
            supportedScriptQualities = { platform -> extractScriptPlatformQualities(scripts, platform) }
        )
    }
    single {
        UserPreferencesViewModel(storage = get())
    }
    single {
        ExternalPlaylistImporter(
            repository = get(),
            httpClient = get()
        )
    }
    single {
        ExternalPlaylistImportViewModel(
            importer = get(),
            userPreferencesViewModel = get(),
            scope = get()
        )
    }
    single {
        WebDavClient(
            httpClient = KtorNetworkHttpClient(
                httpClient = createPlatformHttpClient(followRedirects = false),
                redactDetails = true,
                maxResponseBytes = 8 * 1024 * 1024
            )
        )
    }
    single {
        WebDavSyncViewModel(
            webDavClient = get(),
            prefsStorage = get(),
            userPrefsViewModel = get(),
            playerController = get(),
            audioCacheManager = get(),
            scriptStorage = get(),
            sourceViewModel = get(),
            scope = get(),
            restoreStore = get()
        )
    }
    single {
        LocalBackupViewModel(
            prefsStorage = get(),
            userPrefsViewModel = get(),
            playerController = get(),
            audioCacheManager = get(),
            scriptStorage = get(),
            sourceViewModel = get(),
            scope = get(),
            restoreStore = get()
        )
    }
}

private fun reportUnsupportedLxApi(
    crashReporter: CrashReporter?,
    invocation: LxUnsupportedApiInvocation
) {
    crashReporter?.recordRateLimitedEvent(
        category = "lx_unsupported_api",
        key = invocation.api,
        message = "LX 脚本调用暂不支持的 API: ${invocation.api}",
        tags = mapOf("lx_api" to invocation.api),
        extras = buildMap {
            put("script_name", invocation.scriptName.ifBlank { "unknown" })
            if (invocation.scriptVersion.isNotBlank()) {
                put("script_version", invocation.scriptVersion)
            }
            if (invocation.detail.isNotBlank()) {
                put("api_detail", invocation.detail)
            }
        }
    )
}

private fun extractPlayableScriptPlatforms(
    scriptEngine: LxScriptEngine
): Set<com.xmusic.core.model.MusicPlatform>? {
    val sources = scriptEngine.currentInitResult?.sources ?: return null
    return sources.entries
        .filter { (_, cap) -> cap.actions.isEmpty() || "musicUrl" in cap.actions }
        .mapNotNull { (key, _) -> com.xmusic.core.model.MusicPlatform.fromId(key) }
        .toSet()
}

private fun extractScriptPlatformQualities(
    scriptEngine: LxScriptEngine,
    platform: com.xmusic.core.model.MusicPlatform
): Set<com.xmusic.core.model.AudioQuality>? {
    val cap = scriptEngine.currentInitResult?.sources?.get(platform.id) ?: return null
    if (cap.qualities.isEmpty()) return null
    return cap.qualities.mapNotNull { com.xmusic.core.model.AudioQuality.fromLxKey(it) }.toSet()
        .takeIf { it.isNotEmpty() }
}

private fun createPlatformFallbackProvider(
    sourceRepositoryProvider: () -> MusicSourceRepository,
    scriptEngineProvider: () -> LxScriptEngine
): TrackSourceFallbackProvider = PlatformSearches.withResult(
    supportedPlatforms = {
        extractPlayableScriptPlatforms(scriptEngineProvider()).orEmpty()
    },
    includeOriginalPlatform = true,
    supportedQualities = { platform ->
        extractScriptPlatformQualities(scriptEngineProvider(), platform)
    },
    cachedLookup = { track, allowedPlatforms ->
        sourceRepositoryProvider()
            .getCachedSwitchSourceCandidates(track, platforms = allowedPlatforms.toList())
            .map { it.track }
    }
) { track, platform ->
    val result = sourceRepositoryProvider().findSwitchSourceCandidates(track, platforms = listOf(platform))
    when (result) {
        is AppResult.Success -> CandidateSearchResult.Found(result.data.map { it.track })
        is AppResult.Failure -> when (val cause = result.error) {
            is AppError.Network -> if (cause.statusCode == null) CandidateSearchResult.Ignored else CandidateSearchResult.Failed
            is AppError.ScriptInitFailed -> CandidateSearchResult.Ignored
            else -> CandidateSearchResult.Failed
        }
    }
}
