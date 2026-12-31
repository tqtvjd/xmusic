package com.xmusic.bench

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackPreferences
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import com.xmusic.core.network.KtorNetworkHttpClient
import com.xmusic.core.player.AudioDurationProber
import com.xmusic.core.player.AudioPlayerEngine
import com.xmusic.core.player.CandidateSearchResult
import com.xmusic.core.player.DefaultAudioPlayerController
import com.xmusic.core.player.JvmHttpAudioDurationProber
import com.xmusic.core.player.PlatformSearches
import com.xmusic.core.player.PlayUrlResolver
import com.xmusic.core.player.PlaybackCollaborators
import com.xmusic.core.player.PlaybackPolicyConfig
import com.xmusic.core.player.PlayerEngineState
import com.xmusic.core.player.TrackResolveTimingPolicy
import com.xmusic.core.player.TrackSourceFallbackProvider
import com.xmusic.core.script.LxScriptEngine
import com.xmusic.core.script.QuickJsLxScriptEngine
import com.xmusic.core.source.DefaultMusicSourceRepository
import com.xmusic.core.source.MusicSourceRepository
import com.xmusic.core.source.TrackSourceMatcher
import com.xmusic.core.source.kg.KgMetadataProvider
import com.xmusic.core.source.kw.KwMetadataProvider
import com.xmusic.core.source.mg.MgMetadataProvider
import com.xmusic.core.source.tx.TxMetadataProvider
import com.xmusic.core.source.wy.WyMetadataProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.TimeSource

/**
 * 无头内存音频播放引擎：在收到 `prepareAndPlay` 时立即进入 `PLAYING` 状态，
 * 让 `DefaultAudioPlayerController` 与 `TrackResolver` 在纯 JVM 环境下完整走完状态机闭环。
 */
class HeadlessAudioPlayerEngine : AudioPlayerEngine {
    private val _engineState = MutableStateFlow(PlayerEngineState())
    override val engineState: StateFlow<PlayerEngineState> = _engineState.asStateFlow()

    private val instanceCounter = AtomicLong(0L)

    @Volatile
    var lastPreparedTrack: Track? = null
        private set

    @Volatile
    var lastPreparedUrl: ResolvedMusicUrl? = null
        private set

    override fun prepareAndPlay(track: Track, resolvedUrl: ResolvedMusicUrl) {
        prepareAndPlay(track, resolvedUrl, startPositionMs = 0L, playWhenReady = true)
    }

    override fun prepareAndPlay(
        track: Track,
        resolvedUrl: ResolvedMusicUrl,
        startPositionMs: Long,
        playWhenReady: Boolean
    ) {
        lastPreparedTrack = track
        lastPreparedUrl = resolvedUrl
        val nextInstance = instanceCounter.incrementAndGet()
        _engineState.value = PlayerEngineState(
            status = if (playWhenReady) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
            positionMs = startPositionMs,
            durationMs = track.durationMs.coerceAtLeast(1_000L),
            error = null,
            mediaId = track.id,
            instance = nextInstance
        )
    }

    override fun play() {
        val current = _engineState.value
        _engineState.value = current.copy(status = PlaybackStatus.PLAYING)
    }

    override fun pause() {
        val current = _engineState.value
        _engineState.value = current.copy(status = PlaybackStatus.PAUSED)
    }

    override fun seekTo(positionMs: Long) {
        val current = _engineState.value
        _engineState.value = current.copy(positionMs = positionMs)
    }

    override fun stop() {
        lastPreparedTrack = null
        lastPreparedUrl = null
        _engineState.value = PlayerEngineState(
            status = PlaybackStatus.IDLE,
            instance = instanceCounter.incrementAndGet()
        )
    }

    override fun release() {
        stop()
    }

    override fun setOnTrackEndedListener(listener: () -> Unit) = Unit
}

/**
 * 纯 JVM 生产级装配堆栈（严格对齐 `composeApp/.../AppModule.kt` 装配参数）。
 */
class BenchProductionStack(
    val httpClient: KtorNetworkHttpClient,
    val scriptEngine: QuickJsLxScriptEngine,
    val repository: DefaultMusicSourceRepository,
    val controller: DefaultAudioPlayerController,
    val engine: HeadlessAudioPlayerEngine,
    val collector: BenchMetricsCollector,
    val scope: CoroutineScope,
    val sessionDispatcher: ExecutorCoroutineDispatcher
) : AutoCloseable {
    override fun close() {
        runCatching {
            scope.cancel()
        }
        engine.release()
        runCatching { scriptEngine.close() }
        runCatching { sessionDispatcher.close() }
    }
}

/**
 * 与 `composeApp/.../AppModule.kt` 保持一致的装配工厂与压测执行器。
 */
object BenchAssembly {

    /**
     * 创建纯 JVM 生产等价装配堆栈（5 平台元数据 + QuickJS 沙箱 + 流头探测 + `DefaultAudioPlayerController`）。
     */
    fun createProductionStack(
        config: BenchConfig,
        collector: BenchMetricsCollector,
        timingPolicy: TrackResolveTimingPolicy = TrackResolveTimingPolicy()
    ): BenchProductionStack {
        val sessionDispatcher = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "xmusic-bench-session").apply { isDaemon = true }
        }.asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + sessionDispatcher)
        val httpClient = KtorNetworkHttpClient(logger = collector)
        val scriptHttpClient = KtorNetworkHttpClient(
            maxResponseBytes = 2 * 1024 * 1024,
            logger = collector
        )
        val scriptEngine = QuickJsLxScriptEngine(
            networkClient = scriptHttpClient,
            logger = collector
        )
        val repository = DefaultMusicSourceRepository(
            providers = listOf(
                TxMetadataProvider(httpClient),
                KwMetadataProvider(httpClient),
                KgMetadataProvider(httpClient),
                WyMetadataProvider(httpClient),
                MgMetadataProvider(httpClient)
            ),
            scriptEngine = scriptEngine,
            logger = collector
        )
        val urlResolver = object : PlayUrlResolver {
            override suspend fun resolve(
                track: Track,
                preferredQuality: AudioQuality
            ): AppResult<ResolvedMusicUrl> =
                resolve(track, preferredQuality, allowFallback = true)

            override suspend fun resolve(
                track: Track,
                preferredQuality: AudioQuality,
                allowFallback: Boolean
            ): AppResult<ResolvedMusicUrl> {
                if (scriptEngine.currentInitResult == null) {
                    return AppResult.Failure(AppError.ScriptInitFailed("音源尚未就绪"))
                }
                return repository.resolvePlayUrl(
                    track = track,
                    preferredQuality = preferredQuality,
                    allowFallback = allowFallback
                )
            }
        }
        val durationProber: AudioDurationProber = JvmHttpAudioDurationProber(
            logger = collector,
            fallbackDurationProbe = config.simulateFallbackProbeMs?.let { simMs ->
                { _, _ ->
                    if (simMs > 0L) delay(simMs)
                    null
                }
            }
        )
        val engine = HeadlessAudioPlayerEngine()
        val settingsFlow = MutableStateFlow(
            PlaybackPreferences(
                autoSwitchSource = config.mode != com.xmusic.core.model.AutoSwitchSourceMode.DISABLED,
                autoSwitchSourceMode = config.mode,
                smartSkipDurationMismatch = true
            )
        )
        val controller = DefaultAudioPlayerController(
            urlResolver = urlResolver,
            engine = engine,
            scope = scope,
            collaborators = PlaybackCollaborators(
                logger = collector,
                fallbackProvider = createBenchFallbackProvider(
                    sourceRepositoryProvider = { repository },
                    scriptEngineProvider = { scriptEngine }
                ),
                durationProber = durationProber,
                invalidateUrl = { track -> repository.invalidatePlayUrlCache(track) },
                cachedTrackMatchScore = { target, candidate ->
                    TrackSourceMatcher.matchScore(target, candidate, strictDurationFilter = true)
                },
                onSwitchSourceSucceeded = { original, replacement, isManual ->
                    repository.rememberPreferredSwitchSource(original, replacement, isManual)
                }
            ),
            policy = PlaybackPolicyConfig(
                prefetchDelayMs = 2_500L,
                pluginSettings = settingsFlow,
                scriptGeneration = { scriptEngine.currentSessionGeneration },
                scriptChanges = scriptEngine.diagnosticsUpdates
                    .map { scriptEngine.currentSessionGeneration }
                    .distinctUntilChanged(),
                ensureScriptReady = { scriptEngine.currentInitResult != null },
                isAggregateScript = { repository.isAggregateScriptActive() },
                resolveTimingPolicy = timingPolicy
            )
        )
        return BenchProductionStack(
            httpClient = httpClient,
            scriptEngine = scriptEngine,
            repository = repository,
            controller = controller,
            engine = engine,
            collector = collector,
            scope = scope,
            sessionDispatcher = sessionDispatcher
        )
    }

    /**
     * 与 `AppModule.kt` 中 `createPlatformFallbackProvider` 保持完全一致的备选搜索装配。
     */
    fun createBenchFallbackProvider(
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

    private fun extractPlayableScriptPlatforms(
        scriptEngine: LxScriptEngine
    ): Set<MusicPlatform>? {
        val sources = scriptEngine.currentInitResult?.sources ?: return null
        return sources.entries
            .filter { (_, cap) -> cap.actions.isEmpty() || "musicUrl" in cap.actions }
            .mapNotNull { (key, _) -> MusicPlatform.fromId(key) }
            .toSet()
    }

    private fun extractScriptPlatformQualities(
        scriptEngine: LxScriptEngine,
        platform: MusicPlatform
    ): Set<AudioQuality>? {
        val cap = scriptEngine.currentInitResult?.sources?.get(platform.id) ?: return null
        if (cap.qualities.isEmpty()) return null
        return cap.qualities.mapNotNull { AudioQuality.fromLxKey(it) }.toSet()
            .takeIf { it.isNotEmpty() }
    }
}

/**
 * 串行曲目采样与换源指标采集执行器（同时服务线上基准与离线确定性回归）。
 */
class PlaybackBenchRunner(
    private val config: BenchConfig,
    private val controller: DefaultAudioPlayerController,
    private val engine: HeadlessAudioPlayerEngine,
    private val collector: BenchMetricsCollector,
    private val sessionDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val onBeforeTrack: suspend (Track) -> Unit = {}
) {
    /**
     * 对输入曲目列表执行串行采样（单曲内部保留真实多平台并发，曲间按配置冷却防风控）。
     */
    suspend fun run(tracks: List<Track>): BenchReport {
        val limited = tracks.take(config.maxTracks.coerceAtLeast(1))
        val attempts = mutableListOf<BenchAttemptMetrics>()

        withContext(sessionDispatcher) {
            controller.setPreferredQuality(config.resolvedQuality)
        }

        limited.forEachIndexed { idx, track ->
            onBeforeTrack(track)
            collector.drainAttemptEvents()
            val prevErrorRevision = controller.state.value.errorRevision
            val startMark = TimeSource.Monotonic.markNow()

            withContext(sessionDispatcher) {
                engine.stop()
                controller.playTrack(track, listOf(track))
            }
            val terminalState = withTimeoutOrNull(config.perTrackTimeoutMs) {
                controller.state
                    .filter { state ->
                        val isTargetTrack = state.currentTrack?.id == track.id
                        val isPlaying = isTargetTrack && state.status == PlaybackStatus.PLAYING
                        val isFailed = state.status == PlaybackStatus.ERROR &&
                            state.errorRevision > prevErrorRevision
                        isPlaying || isFailed
                    }
                    .first()
            }

            val wallElapsedMs = startMark.elapsedNow().inWholeMilliseconds
            val succeeded = terminalState?.status == PlaybackStatus.PLAYING
            val actualTrack = if (succeeded) {
                engine.lastPreparedTrack ?: terminalState.activeSourceTrack ?: terminalState.currentTrack
            } else {
                null
            }
            val actualQuality = if (succeeded) {
                engine.lastPreparedUrl?.quality?.lxKey ?: terminalState.activeQuality?.lxKey
            } else {
                null
            }
            val errorKind = when {
                succeeded -> null
                terminalState == null -> "BENCH_TIMEOUT"
                else -> terminalState.error?.let { it::class.simpleName } ?: "ERROR"
            }

            withContext(sessionDispatcher) {
                controller.pause()
                controller.clearQueue()
            }
            val events = collector.drainAttemptEvents()
            attempts += BenchMetricsCollector.buildAttemptMetrics(
                index = idx + 1,
                originalPlatform = track.platform.id,
                requestedQuality = config.resolvedQuality.lxKey,
                events = events,
                succeeded = succeeded,
                actualPlatform = actualTrack?.platform?.id,
                actualQuality = actualQuality,
                wallElapsedMs = wallElapsedMs,
                errorKind = errorKind,
                hasFallbackProbe = config.simulateFallbackProbeMs != null
            )

            if (idx < limited.lastIndex && config.cooldownBetweenTracksMs > 0L) {
                delay(config.cooldownBetweenTracksMs)
            }
        }

        return BenchMetricsCollector.summarize(config, attempts)
    }
}
