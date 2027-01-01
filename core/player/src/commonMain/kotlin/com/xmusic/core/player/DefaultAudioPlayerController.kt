package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.PLAY_URL_TTL
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.AutoSwitchSourceMode
import com.xmusic.core.model.MobileNetworkQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.NetworkAvailability
import com.xmusic.core.model.NetworkStatus
import com.xmusic.core.model.NetworkTransport
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackErrorKind
import com.xmusic.core.model.PlaybackSnapshot
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import com.xmusic.core.model.isLocalTrack
import com.xmusic.core.model.PlaybackLogContext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.TimeSource

private const val TAG = "DefaultAudioPlayerCtrl"
internal const val LOADING_SCRIPT_STATUS = "正在加载音源..."
internal const val LOADING_TRACK_STATUS = "正在加载歌曲..."
/** 默认智能跳过时长差异阈值（毫秒）：实际播放时长与标称时长相差达到 30 秒时自动跳过。 */
const val DEFAULT_SMART_SKIP_DURATION_DIFF_MS: Long = 30_000L
/** L2 时长未知兜底放行且 Media3 仍未确认时长时，保留缓存的最短有效播放时长（毫秒）。 */
private const val UNVERIFIED_KEEP_CACHE_MIN_LISTEN_MS: Long = 10_000L
private const val OFFLINE_INTERRUPTED_MESSAGE: String = "网络连接已断开，恢复后将自动续播"
private const val CAPTIVE_PORTAL_INTERRUPTED_MESSAGE: String = "当前 Wi-Fi 需要登录认证，请认证后重试"
private const val NO_INTERNET_INTERRUPTED_MESSAGE: String = "网络已连接但无法访问互联网，请检查网络设置"
/** 离线防抖窗口（800ms）内提前出现的网络报错，若 3 秒内确认断网则自动升级为待续播状态。 */
private const val RECENT_NETWORK_ERROR_GRACE_MS: Long = 3_000L

/** 重试前需要同步清理的本地脏缓存目标，避免与新流读取产生并发竞态。 */
internal data class EvictCacheTarget(
    val trackId: String,
    val platformId: String,
    val qualityKey: String
)

/** 一次曲目装载请求：由各播控入口组合参数，装载流程只消费该结构。 */
internal data class LoadRequest(
    val startPositionMs: Long,
    val playWhenReady: Boolean,
    val resumeFailurePositionMs: Long? = null,
    val preserveSwitchedFlag: Boolean = false,
    val selected: Track? = null,
    val previous: String? = null,
    val retried: Boolean = false,
    val onlineOnly: Boolean = false,
    val alternativesOnly: Boolean = false,
    val excludedPlatforms: Set<MusicPlatform> = emptySet(),
    /** 非空时表示弱网临时降级请求，仅严格按列表（由低到高）解析更低音质，失败无损回滚原音频。 */
    val strictQualityCandidates: List<AudioQuality>? = null,
    /** 容器/格式解码失败重试时的单向降级候选列表（由高到低），严格不反跳回已失败音质。 */
    val fallbackQualityCandidates: List<AudioQuality>? = null,
    /** 解析/开新流前必须先完成清理的脏缓存目标。 */
    val cacheToEvict: EvictCacheTarget? = null,
    /** 仅手动升级音质时为 true，避免缓存回退再次命中当前低音质。 */
    val preferExactCacheQuality: Boolean = false,
    /** HTTP 403 恢复时先核验本地是否已有完整缓存；若有则保留并直切本地播放，避免误删。 */
    val completeCacheFallbackTrack: Track? = null,
    /** 诊断日志标识当前装载动作来源（PLAY / NEXT / PREV / RESUME / RELOAD）。 */
    val action: String = "PLAY",
    /** 是否由用户手动换源触发。 */
    val isManualSwitch: Boolean = false,
    val triedVersions: Set<Pair<MusicPlatform, String>> = emptySet()
)

/**
 * 跨平台默认播控协调器：联动队列状态机、链接解析器、本地缓存兜底、进度快照与底层音频引擎。
 */
class DefaultAudioPlayerController(
    urlResolver: PlayUrlResolver,
    private val engine: AudioPlayerEngine,
    private val scope: CoroutineScope,
    private val queueManager: PlaybackQueueManager = PlaybackQueueManager(),
    private val logger: AppLogger = NoOpAppLogger,
    private val audioCacheManager: AudioCacheManager? = null,
    private val onSaveSnapshot: ((PlaybackSnapshot) -> Unit)? = null,
    isAutoSwitchSourceEnabled: () -> Boolean = { false },
    fallbackProvider: TrackSourceFallbackProvider? = null,
    durationProber: AudioDurationProber? = null,
    platformPriorityTracker: PlatformPriorityTracker = PlatformPriorityTracker(),
    isSmartSkipEnabled: () -> Boolean = { false },
    private val smartSkipDiffThresholdMs: Long = DEFAULT_SMART_SKIP_DURATION_DIFF_MS,
    prefetchDelayMs: Long = 0L,
    private val invalidateUrl: (Track) -> Unit = {},
    private val pluginSettings: StateFlow<com.xmusic.core.model.PlaybackPreferences>? = null,
    private val scriptGeneration: () -> Long? = { null },
    scriptChanges: kotlinx.coroutines.flow.Flow<Long?>? = null,
    private val ensureScriptReady: suspend () -> Boolean = { true },
    coverProvider: TrackCoverProvider? = null,
    private val networkStatus: StateFlow<NetworkStatus>? = null,
    private val networkAutoResumeDelayMs: Long = DEFAULT_NETWORK_AUTO_RESUME_DELAY_MS,
    private val networkAutoResumeWindowMs: Long = DEFAULT_NETWORK_AUTO_RESUME_WINDOW_MS,
    monotonicTimeMs: (() -> Long)? = null,
    cachedTrackMatchScore: (Track, Track) -> Int = { _, _ -> -1 },
    private val isAggregateScript: () -> Boolean = { false },
    localUriReadable: (suspend (Track) -> Boolean)? = null,
    private val onSwitchSourceSucceeded: (suspend (original: Track, replacement: Track, isManual: Boolean) -> Unit)? = null,
    resolveTimingPolicy: TrackResolveTimingPolicy = TrackResolveTimingPolicy()
) : AudioPlayerController {

    /**
     * 推荐构造入口：通过 [PlaybackCollaborators] 与 [PlaybackPolicyConfig] 聚合外部协作者与策略配置。
     */
    constructor(
        urlResolver: PlayUrlResolver,
        engine: AudioPlayerEngine,
        scope: CoroutineScope,
        collaborators: PlaybackCollaborators,
        policy: PlaybackPolicyConfig = PlaybackPolicyConfig()
    ) : this(
        urlResolver = urlResolver,
        engine = engine,
        scope = scope,
        queueManager = collaborators.queueManager,
        logger = collaborators.logger,
        audioCacheManager = collaborators.audioCacheManager,
        onSaveSnapshot = collaborators.onSaveSnapshot,
        isAutoSwitchSourceEnabled = policy.isAutoSwitchSourceEnabled,
        fallbackProvider = collaborators.fallbackProvider,
        durationProber = collaborators.durationProber,
        platformPriorityTracker = collaborators.platformPriorityTracker,
        isSmartSkipEnabled = policy.isSmartSkipEnabled,
        smartSkipDiffThresholdMs = policy.smartSkipDiffThresholdMs,
        prefetchDelayMs = policy.prefetchDelayMs,
        invalidateUrl = collaborators.invalidateUrl,
        pluginSettings = policy.pluginSettings,
        scriptGeneration = policy.scriptGeneration,
        scriptChanges = policy.scriptChanges,
        ensureScriptReady = policy.ensureScriptReady,
        coverProvider = collaborators.coverProvider,
        networkStatus = collaborators.networkStatus,
        networkAutoResumeDelayMs = policy.networkAutoResumeDelayMs,
        networkAutoResumeWindowMs = policy.networkAutoResumeWindowMs,
        monotonicTimeMs = policy.monotonicTimeMs,
        cachedTrackMatchScore = collaborators.cachedTrackMatchScore,
        isAggregateScript = policy.isAggregateScript,
        localUriReadable = collaborators.localUriReadable,
        onSwitchSourceSucceeded = collaborators.onSwitchSourceSucceeded,
        resolveTimingPolicy = policy.resolveTimingPolicy
    )

    private val session = PlaybackCoordinator()
    private val live = PlaybackSessionState()
    private val systemDelivery = SystemResumeDelivery(scope)
    private val coverEnricher = coverProvider?.let {
        TrackCoverEnricher(it, scope, session, ::applyEnrichedCover)
    }
    private var playbackRound = 0L
    private var observedInstance = 0L
    private var observedSeek = 0L
    private val actionsJob: Job
    private var transitionTimeout: Job? = null
    private val stateJob: Job
    private fun bindEnd(requireEnded: Boolean = false) {
        val round = ++playbackRound
        engine.setOnTrackEndedListener {
            session.dispatch {
                if (round != playbackRound || live.isResolving || !live.hasPreparedCurrentTrack || live.waitingForTransition) return@dispatch
                if (requireEnded && engine.engineState.value.status != PlaybackStatus.ENDED) return@dispatch
                playbackRound++
                handleTrackEnded()
            }
        }
    }
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    override var requestId: Long = 0L
        private set
    private var resolveJob: Job? = null
    private val prefetch = PrefetchManager(scope, prefetchDelayMs)

    private class ActiveLoadTrace(
        val reqId: Long,
        val action: String,
        val platform: String,
        val reqQuality: String,
        val autoMode: String,
        var prefetchHit: Boolean,
        val attempt: Int = 1,
        val requestStart: kotlin.time.TimeMark = TimeSource.Monotonic.markNow(),
        val startMark: kotlin.time.TimeMark = TimeSource.Monotonic.markNow()
    ) {
        var resolveEndMark: kotlin.time.TimeMark? = null
        var resolveMs: Long = 0L
        var srcPlatform: String = platform
        var actualQuality: String = reqQuality
        var targetType: String = "NONE"
        var switched: Boolean = false
        var durationVerified: Boolean = false
        var finished: Boolean = false
    }

    private var activeLoadTrace: ActiveLoadTrace? = null

    private var prefetchSequence = 0L

    private fun finishPendingTrace(outcome: String) {
        val trace = activeLoadTrace?.takeUnless { it.finished } ?: return
        trace.finished = true
        logger.playback(TAG, "[PlaybackPerf] event=LOAD_END scope=FRONT reqId=${trace.reqId} " +
            "attempt=${trace.attempt} platform=${trace.platform} outcome=$outcome " +
            "totalMs=${trace.requestStart.elapsedNow().inWholeMilliseconds}")
    }

    private fun beginTrace(trace: ActiveLoadTrace) {
        finishPendingTrace("SUPERSEDED")
        activeLoadTrace = trace
        logger.playback(TAG, "[PlaybackPerf] event=LOAD_START scope=FRONT reqId=${trace.reqId} " +
            "attempt=${trace.attempt} action=${trace.action} platform=${trace.platform} " +
            "reqQuality=${trace.reqQuality} autoMode=${trace.autoMode} prefetchClaimed=${trace.prefetchHit}")
    }
    private val recovery = RecoveryPolicy(SmartSkipPlugin {
        pluginSettings?.value?.smartSkipDurationMismatch ?: isSmartSkipEnabled()
    })
    private val monotonicStart = TimeSource.Monotonic.markNow()
    private val nowElapsedMs: () -> Long = monotonicTimeMs ?: {
        engine.elapsedRealtimeMs() ?: monotonicStart.elapsedNow().inWholeMilliseconds
    }
    private var pausedAtMs: Long? = null

    /** 记录因网络异常中断而等待联网自动续播的会话快照；任何用户主动操作均会清除。 */
    private data class PendingNetworkRecovery(
        val entryId: Long,
        val positionMs: Long,
        val failedAtMs: Long
    )

    private var pendingNetworkRecovery: PendingNetworkRecovery? = null
    /** 记录防抖窗口内提前报错的网络/超时异常，若短时间内收到断网确认则自动升级为 [pendingNetworkRecovery]。 */
    private var recentNetworkError: PendingNetworkRecovery? = null
    private var networkRecoveryJob: Job? = null
    private var prefetchDeferredByNetwork: Boolean = false

    private fun clearPendingNetworkRecovery() {
        pendingNetworkRecovery = null
        recentNetworkError = null
        networkRecoveryJob?.cancel()
        networkRecoveryJob = null
    }

    private fun armPendingNetworkRecovery(positionMs: Long) {
        val entryId = queueManager.currentId ?: return
        recentNetworkError = null
        pendingNetworkRecovery = PendingNetworkRecovery(
            entryId = entryId,
            positionMs = positionMs.coerceAtLeast(0L),
            failedAtMs = nowElapsedMs()
        )
        networkRecoveryJob?.cancel()
        networkRecoveryJob = null
    }

    private fun recordRecentNetworkError(positionMs: Long) {
        val entryId = queueManager.currentId ?: return
        recentNetworkError = PendingNetworkRecovery(
            entryId = entryId,
            positionMs = positionMs.coerceAtLeast(0L),
            failedAtMs = nowElapsedMs()
        )
    }

    private fun isLikelyNetworkError(error: AppError): Boolean =
        (error is AppError.Network && error.statusCode == null) || error is AppError.Timeout

    /** 仅在本次队列项内有效，不写入偏好、快照或下一首的预取计划。 */
    private data class TemporaryQuality(val entryId: Long, val quality: AudioQuality)
    private var temporaryQuality: TemporaryQuality? = null

    private fun currentRequestQuality(): AudioQuality {
        val policy = effectiveRequestQuality()
        val temporary = temporaryQuality?.takeIf { it.entryId == queueManager.currentId }?.quality ?: return policy
        // 临时降级只可降低请求档位，切网后不能反过来抬高移动网络音质。
        return if (policy in temporary.lowerQualitiesAscending()) policy else temporary
    }

    private fun effectiveRequestQuality(): AudioQuality {
        val preferred = _state.value.currentQuality
        val net = networkStatus?.value ?: return preferred
        val isCellularMetered = net.transport == NetworkTransport.CELLULAR && net.isMetered
        val mobilePolicy = pluginSettings?.value?.mobileNetworkQuality ?: MobileNetworkQuality.FOLLOW_PREFERRED
        return mobilePolicy.resolveFor(preferred, isCellularMetered)
    }

    private fun targetQualityOf(target: EnginePlayTarget): AudioQuality = when (target) {
        is EnginePlayTarget.Stream -> target.resolvedUrl.quality
        is EnginePlayTarget.Cached -> target.quality
    }

    private val resolver = TrackResolver(
        urls = urlResolver,
        cache = audioCacheManager,
        prober = durationProber,
        provider = fallbackProvider,
        scores = platformPriorityTracker,
        enabled = { pluginSettings?.value?.effectiveAutoSwitchSourceMode?.let { it != AutoSwitchSourceMode.DISABLED } ?: isAutoSwitchSourceEnabled() },
        invalidateUrl = invalidateUrl,
        autoSwitchMode = {
            pluginSettings?.value?.effectiveAutoSwitchSourceMode
                ?: if (isAutoSwitchSourceEnabled()) AutoSwitchSourceMode.PLAYABLE_FIRST else AutoSwitchSourceMode.DISABLED
        },
        networkStatus = networkStatus,
        scriptGeneration = scriptGeneration,
        ensureScriptReady = ensureScriptReady,
        cachedTrackMatchScore = cachedTrackMatchScore,
        isAggregateScript = isAggregateScript,
        localUriReadable = localUriReadable,
        logger = logger,
        timingPolicy = resolveTimingPolicy
    )

    /** 同步捕获开关与移动网络音质策略的每条边沿，业务逻辑始终交回会话线程。 */
    private val settingsJob = pluginSettings?.let { settings ->
        scope.launch(kotlinx.coroutines.Dispatchers.Unconfined) {
            var currentMode = settings.value.effectiveAutoSwitchSourceMode
            var currentMobileQuality = settings.value.mobileNetworkQuality
            settings.collect { prefs ->
                val nextMode = prefs.effectiveAutoSwitchSourceMode
                val nextMobileQuality = prefs.mobileNetworkQuality
                val modeChanged = currentMode != nextMode
                val mobileQualityChanged = currentMobileQuality != nextMobileQuality
                if (modeChanged || mobileQualityChanged) {
                    val wasEnabled = currentMode != AutoSwitchSourceMode.DISABLED
                    val nextEnabled = nextMode != AutoSwitchSourceMode.DISABLED
                    currentMode = nextMode
                    currentMobileQuality = nextMobileQuality
                    scope.launch {
                        session.dispatch {
                            if (modeChanged) {
                                if (nextEnabled && !wasEnabled) {
                                    resolver.plugin.enable()
                                } else if (!nextEnabled && wasEnabled) {
                                    resolver.plugin.disable()
                                    val plan = prefetch.plan
                                    if (plan?.ready?.eligible?.invoke() == false) refreshPlan(plan.index)
                                } else if (nextEnabled) {
                                    val plan = prefetch.plan
                                    if (plan != null) refreshPlan(plan.index)
                                }
                            }
                            if (mobileQualityChanged) {
                                val plan = prefetch.plan
                                if (plan != null && plan.quality != effectiveRequestQuality()) {
                                    refreshPlan(plan.index)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    private val scriptJob = scriptChanges?.let { changes ->
        scope.launch {
            var previous = scriptGeneration()
            changes.collect { version ->
                if (version != previous) session.dispatch {
                    previous = version
                    prefetch.plan?.let { plan ->
                        if (plan.ready?.target !is EnginePlayTarget.Cached) refreshPlan(plan.index)
                    }
                }
            }
        }
    }
    private val cacheClearJob = audioCacheManager?.let { cache ->
        scope.launch {
            cache.clearEvents.collect {
                session.dispatch {
                    live.invalidateCachedActiveResource()
                    prefetch.plan?.let { plan ->
                        if (plan.ready?.target is EnginePlayTarget.Cached) refreshPlan(plan.index)
                    }
                }
            }
        }
    }
    private val networkJob = networkStatus?.let { statusFlow ->
        var previous = statusFlow.value
        scope.launch {
            statusFlow.collect { current ->
                session.dispatch {
                    val recoveredToOnline = previous.hasConnectivityIssue && current.isOnline
                    val recoveredFromWeak = previous.isWeakNetwork && !current.isWeakNetwork
                    previous = current
                    if (current.hasConnectivityIssue) {
                        networkRecoveryJob?.cancel()
                        networkRecoveryJob = null
                        // 若离线防抖窗口内刚发生过网络/超时失败，收到断网确认后自动升级为待续播，避免漏掉自动续播。
                        val recent = recentNetworkError
                        if (pendingNetworkRecovery == null && recent != null &&
                            _state.value.status == PlaybackStatus.ERROR &&
                            queueManager.currentId == recent.entryId &&
                            (nowElapsedMs() - recent.failedAtMs) <= RECENT_NETWORK_ERROR_GRACE_MS
                        ) {
                            armPendingNetworkRecovery(recent.positionMs)
                            val upgradedError = refineRuntimeErrorWithNetwork(
                                _state.value.error ?: AppError.Network(OFFLINE_INTERRUPTED_MESSAGE),
                                current
                            )
                            _state.update { it.copy(error = upgradedError) }
                        }
                        return@dispatch
                    }

                    val snapshot = pendingNetworkRecovery
                    if (snapshot != null && current.isOnline) {
                        if (networkRecoveryJob?.isActive != true) {
                            networkRecoveryJob = scope.launch {
                                if (networkAutoResumeDelayMs > 0L) delay(networkAutoResumeDelayMs)
                                session.dispatch {
                                    val target = pendingNetworkRecovery ?: return@dispatch
                                    if (target !== snapshot) return@dispatch
                                    if (networkStatus.value.hasConnectivityIssue) return@dispatch
                                    val elapsed = nowElapsedMs() - target.failedAtMs
                                    if (elapsed > networkAutoResumeWindowMs) {
                                        clearPendingNetworkRecovery()
                                        return@dispatch
                                    }
                                    if (_state.value.status != PlaybackStatus.ERROR ||
                                        live.isResolving || systemDelivery.isBusy || live.waitingForTransition ||
                                        queueManager.currentId != target.entryId
                                    ) {
                                        clearPendingNetworkRecovery()
                                        return@dispatch
                                    }
                                    logger.d(TAG, "网络已恢复，自动续播当前曲目（positionMs=${target.positionMs}）")
                                    clearPendingNetworkRecovery()
                                    recovery.reset()
                                    loadAndPlayCurrentTrack(
                                        LoadRequest(
                                            startPositionMs = target.positionMs,
                                            playWhenReady = true,
                                            resumeFailurePositionMs = target.positionMs
                                        )
                                    )
                                }
                            }
                        }
                        return@dispatch
                    }

                    // 偏好也可能在两次网络回调之间变化，直接核对已排入引擎的计划。
                    val plan = prefetch.plan
                    if (plan != null && plan.quality != effectiveRequestQuality()) {
                        refreshPlan(plan.index)
                        return@dispatch
                    }

                    if ((recoveredToOnline || recoveredFromWeak || prefetchDeferredByNetwork) &&
                        !current.isOffline && !current.isWeakNetwork &&
                        _state.value.status == PlaybackStatus.PLAYING &&
                        live.hasPreparedCurrentTrack && !live.isResolving && prefetch.plan == null
                    ) {
                        prefetchNextTrack()
                    }
                }
            }
        }
    }

    private fun refreshPlan(index: Int) {
        // 偏好事件到达前引擎可能已经推进。只有实际窗口相符时才保留这次切入。
        val actual = engine.engineState.value
        prefetch.plan?.let { plan ->
            if (plan.instance > 0 && actual.mediaId?.let { plan.matches(it, actual.instance) } == true) {
                handleEngineMediaItemChanged(actual.mediaId, naturallyEnded = !live.waitingForTransition)
                return
            }
            plan.invalidated = true
        }
        if (live.waitingForTransition) {
            loadAndPlayCurrentTrack(LoadRequest(_state.value.positionMs, live.playAfterResolve))
            return
        }
        clearPreloadedState(queueEdited = true)
        engine.clearUpcoming()
        if (live.hasPreparedCurrentTrack && !live.isResolving) prefetchNextTrack(index)
    }

    private var stopAfterCurrent = false
    private var prefetchAfterSystemResume = false
    private var onNaturalTrackEnded: (() -> Boolean)? = null

    init {
        bindEnd()
        engine.setOnMediaItemChangedListener { id, natural ->
            session.dispatch { handleEngineMediaItemChanged(id, natural) }
        }
        engine.registerControls(
            SessionControls(
                actions = { state.value.actions() },
                play = ::resumeCurrentTrack,
                pause = ::pause,
                seek = ::seekTo,
                next = ::skipToNext,
                previous = ::skipToPrevious,
                stop = ::pause
            )
        )
        actionsJob = scope.launch {
            state.map { it.actions() }.distinctUntilChanged().collect { engine.refreshActions() }
        }
        // 保持对实现旧接口的测试/外部引擎兼容。
        engine.setOnTransportActionsListener(
            onNext = ::skipToNext,
            onPrevious = ::skipToPrevious,
            onStop = ::pause
        )
        engine.setOnSessionReconnectedListener {
            session.dispatch {
                if (live.isResolving || !live.hasPreparedCurrentTrack) return@dispatch
                val track = queueManager.currentTrack ?: return@dispatch
                val wasPlaying = _state.value.status == PlaybackStatus.PLAYING ||
                    _state.value.status == PlaybackStatus.BUFFERING
                logger.d(TAG, "播放服务重连，重建当前曲目: ${track.name}")
                loadAndPlayCurrentTrack(LoadRequest(
                    startPositionMs = if (live.resumePositionUntilPlaying != null) {
                        live.pendingRestorePositionMs ?: _state.value.positionMs
                    } else {
                        _state.value.positionMs
                    },
                    playWhenReady = wasPlaying,
                    selected = live.manualSelection,
                    resumeFailurePositionMs = live.resumePositionUntilPlaying
                ))
            }
        }

        stateJob = scope.launch {
            engine.engineState.collect { engineState ->
                session.dispatch { onEngineState(engineState) }
            }
        }
    }

    private fun onEngineState(engineState: PlayerEngineState) {
        if (!live.hasPreparedCurrentTrack && !live.isResolving && _state.value.status == PlaybackStatus.ENDED) return
        val expectedMediaId = live.activeEngineMediaId ?: _state.value.currentTrack?.id
        if (!live.hasPreparedCurrentTrack && !live.isResolving && _state.value.status == PlaybackStatus.ERROR) return
        if (engineState.mediaId != null &&
            expectedMediaId != null &&
            engineState.mediaId != expectedMediaId
        ) {
            return
        }
        if (engineState.instance > 0L) {
            if (engineState.instance < observedInstance ||
                engineState.instance == observedInstance && engineState.seekRevision < observedSeek
            ) return
            observedInstance = engineState.instance
            observedSeek = engineState.seekRevision
        }
        if (live.waitingForTransition || systemDelivery.isBusy) return
        val wasPlaying = _state.value.status == PlaybackStatus.PLAYING
        val resumePosition = live.resumePositionUntilPlaying
        _state.update { current ->
            val reduced = reduceEngineState(current, engineState, live, queueManager.currentTrack != null)
            if (reduced.pendingRestoreConsumed) live.consumePendingRestore()
            reduced.state
        }
        if (_state.value.status == PlaybackStatus.PAUSED) {
            if (pausedAtMs == null) pausedAtMs = nowElapsedMs()
        } else {
            pausedAtMs = null
        }
        if (live.hasPreparedCurrentTrack && engineState.status == PlaybackStatus.PLAYING) {
            live.recordPlayingProgress(engineState.positionMs)
        }
        if (live.hasPreparedCurrentTrack && !live.isResolving &&
            engineState.status == PlaybackStatus.PLAYING &&
            tryHandleDurationMismatch(engineState)
        ) {
            return
        }
        if (live.hasPreparedCurrentTrack && engineState.status == PlaybackStatus.PLAYING) {
            activeLoadTrace?.takeIf { !it.finished && it.targetType != "NONE" }?.let { trace ->
                trace.finished = true
                val totalMs = trace.requestStart.elapsedNow().inWholeMilliseconds
                val engineMs = trace.resolveEndMark?.elapsedNow()?.inWholeMilliseconds ?: totalMs
                val summary = "[PlaybackPerf] event=PLAYING_READY scope=FRONT reqId=${trace.reqId} attempt=${trace.attempt} action=${trace.action} " +
                        "platform=${trace.platform} srcPlatform=${trace.srcPlatform} switched=${trace.switched} " +
                        "reqQuality=${trace.reqQuality} actualQuality=${trace.actualQuality} targetType=${trace.targetType} " +
                        "prefetchHit=${trace.prefetchHit} durationVerified=${trace.durationVerified} " +
                        "resolveMs=${trace.resolveMs} engineMs=$engineMs totalMs=$totalMs"
                logger.playback(TAG, summary)
            }
            engine.updateLoadingStatus(null)
            clearPendingNetworkRecovery()
            live.clearRollbackOnPlaying()
            queueManager.markPlaying()
            val canGoPrevious = queueManager.hasPlayedPrevious
            if (_state.value.hasPlayedPrevious != canGoPrevious) {
                _state.update { it.copy(hasPlayedPrevious = canGoPrevious) }
            }
            live.clearResumePosition()
            if (prefetchAfterSystemResume) {
                prefetchAfterSystemResume = false
                prefetchNextTrack()
            } else if (prefetchDeferredByNetwork && prefetch.plan == null) {
                prefetchNextTrack()
            }
            if (engineState.durationMs > 0L) recovery.reset()
        } else if (live.hasPreparedCurrentTrack && wasPlaying && engineState.status == PlaybackStatus.PAUSED) {
            engine.updateLoadingStatus(null)
            // 系统暂停和焦点抢占可能绕过应用播控入口，及时保存实际暂停断点。
            persistSnapshot(force = true)
        } else if (live.hasPreparedCurrentTrack &&
            engineState.status == PlaybackStatus.ERROR &&
            !live.hasHandledCurrentError
        ) {
            live.markErrorHandled()
            val net = networkStatus?.value
            val currentPos = live.pendingRestorePositionMs ?: resumePosition ?: engineState.positionMs
            if (live.isQualityDowngradeRollback && live.rollback != null) {
                // 弱网临时降级流在底层引擎解码失败：立即无损回滚原音质，不重试也不污染错误条。
                restoreOrFail(engineState.error ?: AppError.PlaybackError("较低音质解码失败"), currentPos)
            } else if (net?.isOffline == true && live.manualSelection == null) {
                // 播放途中明确断网：不做无意义的在线重试与自动跳曲，保留断点等待网络恢复自动续播。
                if (resumePosition != null) live.retainRestoreAfterFailure(resumePosition)
                val offlineError = AppError.Network(OFFLINE_INTERRUPTED_MESSAGE, cause = engineState.error?.cause)
                failPlayback(offlineError, preservePositionMs = currentPos)
                if (live.playAfterResolve) armPendingNetworkRecovery(currentPos)
            } else if (recovery.mayRetry(live.playAfterResolve, live.manualSelection != null)) {
                val active = live.activeResource
                val errorKind = (engineState.error as? AppError.PlaybackError)?.kind ?: PlaybackErrorKind.GENERIC
                var cacheToEvict: EvictCacheTarget? = null
                var completeCacheFallbackTrack: Track? = null
                if (active != null &&
                    (errorKind == PlaybackErrorKind.HTTP_FORBIDDEN || errorKind == PlaybackErrorKind.UNSUPPORTED_FORMAT)
                ) {
                    val activeTrack = active.track
                    val activeQuality = targetQualityOf(active.target)
                    invalidateUrl(activeTrack)
                    queueManager.currentTrack?.let { current ->
                        if (current.id != activeTrack.id || current.platform != activeTrack.platform) {
                            invalidateUrl(current)
                        }
                    }
                    cacheToEvict = EvictCacheTarget(activeTrack.id, activeTrack.platform.id, activeQuality.lxKey)
                    if (errorKind == PlaybackErrorKind.HTTP_FORBIDDEN) {
                        completeCacheFallbackTrack = activeTrack
                    }
                }
                val fallbackQualities = if (errorKind == PlaybackErrorKind.UNSUPPORTED_FORMAT && active != null) {
                    targetQualityOf(active.target).lowerQualitiesAscending().reversed().takeIf { it.isNotEmpty() }
                } else null
                val excludeSwitchedForbidden = errorKind == PlaybackErrorKind.HTTP_FORBIDDEN &&
                    active != null &&
                    live.isCurrentTrackSwitched &&
                    live.manualSelection == null &&
                    resolver.plugin.begin() != null
                if (excludeSwitchedForbidden) {
                    live.excludePlatform(active.track.platform)
                }
                loadAndPlayCurrentTrack(LoadRequest(
                    startPositionMs = currentPos,
                    playWhenReady = live.playAfterResolve,
                    resumeFailurePositionMs = resumePosition,
                    selected = live.manualSelection,
                    retried = true,
                    onlineOnly = true,
                    alternativesOnly = excludeSwitchedForbidden,
                    excludedPlatforms = if (excludeSwitchedForbidden) live.excludedPlatforms else emptySet(),
                    fallbackQualityCandidates = fallbackQualities,
                    cacheToEvict = cacheToEvict,
                    completeCacheFallbackTrack = completeCacheFallbackTrack
                ))
            } else if (live.manualSelection != null) {
                restoreOrFail(engineState.error ?: AppError.PlaybackError("手选来源解码失败"), engineState.positionMs)
            } else if (resumePosition != null) {
                // 准备或恢复解码失败后，下次仍需从同一断点重新装载。
                live.retainRestoreAfterFailure(resumePosition)
                if (net?.hasConnectivityIssue == true) {
                    val refinedError = refineRuntimeErrorWithNetwork(
                        engineState.error ?: AppError.PlaybackError("播放器装载失败"),
                        net
                    )
                    failPlayback(refinedError, preservePositionMs = resumePosition)
                    if (live.playAfterResolve) armPendingNetworkRecovery(resumePosition)
                } else {
                    val baseError = engineState.error ?: AppError.PlaybackError("播放器装载失败")
                    if (isLikelyNetworkError(baseError) && live.playAfterResolve) {
                        recordRecentNetworkError(resumePosition)
                    }
                    persistSnapshot(force = true)
                }
            } else {
                val baseError = engineState.error ?: AppError.PlaybackError("播放器装载失败")
                val refinedError = refineRuntimeErrorWithNetwork(baseError, net)
                val kind = if (net?.hasConnectivityIssue == true) FailureKind.GLOBAL else FailureKind.UNAVAILABLE
                val reason = recovery.record(Resolution.Failed(refinedError, kind)).kind
                if (!tryAutoSkipOnError(reason)) {
                    failPlayback(refinedError, preservePositionMs = currentPos)
                    if (net?.hasConnectivityIssue == true && live.playAfterResolve) {
                        armPendingNetworkRecovery(currentPos)
                    } else if (isLikelyNetworkError(baseError) && live.playAfterResolve) {
                        recordRecentNetworkError(currentPos)
                    }
                }
            }
        }
    }

    override fun playTrack(track: Track, queue: List<Track>) {
        val targetQueue = queue.ifEmpty { listOf(track) }
        val startIndex = targetQueue.indexOfFirst { it === track }.takeIf { it >= 0 }
            ?: targetQueue.indexOfFirst { it.id == track.id && it.platform == track.platform }.coerceAtLeast(0)
        playQueue(targetQueue, startIndex)
    }

    override fun playTrackInQueue(track: Track) = session.dispatch {
        clearPendingNetworkRecovery()
        recovery.reset()
        queueManager.insertAndSelect(track)
        playSelectedTrack()
    }

    override fun playQueue(queue: List<Track>, startIndex: Int) = session.dispatch {
        clearPendingNetworkRecovery()
        if (queue.isEmpty()) {
            clearQueue()
            return@dispatch
        }
        recovery.reset()
        // 从当前队列点选保留条目身份。列表快照已过期时仍按传入队列播放。
        if (queue === _state.value.queue && startIndex in queue.indices && queue == queueManager.queue) {
            queueManager.selectIndex(startIndex)
        } else {
            queueManager.setQueue(queue, startIndex)
        }
        playSelectedTrack()
    }

    private fun playSelectedTrack(action: String = "PLAY") {
        // 此时队列已选中目标，旧资源的失效处理必须使用切换前的播放快照。
        if (queueManager.currentTrack != _state.value.currentTrack) evictUnverifiedIfShortListened()
        if (tryPlayPrepared(queueManager.currentIndex, action)) return
        loadAndPlayCurrentTrack(
            LoadRequest(startPositionMs = 0L, playWhenReady = true, action = action),
            manualSelection = true
        )
    }

    override fun togglePlayPause() = session.dispatch {
        if (_state.value.status == PlaybackStatus.PLAYING) pause() else resumeCurrentTrack()
    }

    override fun play() = session.dispatch {
        clearPendingNetworkRecovery()
        if (_state.value.status == PlaybackStatus.ENDED || needsStreamRefresh()) {
            resumeCurrentTrack()
            return@dispatch
        }
        if (live.isResolving || systemDelivery.isBusy || live.waitingForTransition) return@dispatch
        live.requestResume(null)
        if (!live.hasPreparedCurrentTrack && queueManager.currentTrack != null) {
            loadAndPlayCurrentTrack(LoadRequest(
                startPositionMs = live.pendingRestorePositionMs ?: 0L,
                playWhenReady = true
            ))
        } else {
            engine.play()
        }
    }

    private fun needsStreamRefresh(): Boolean =
        _state.value.status == PlaybackStatus.PAUSED && live.hasPreparedCurrentTrack &&
            live.activeResource?.target is EnginePlayTarget.Stream &&
            pausedAtMs?.let { nowElapsedMs() - it >= PLAY_URL_TTL.inWholeMilliseconds } == true

    override fun resumeCurrentTrack() = session.dispatch {
        clearPendingNetworkRecovery()
        if (queueManager.currentTrack == null) return@dispatch
        val current = _state.value
        when (current.status) {
            PlaybackStatus.PLAYING, PlaybackStatus.BUFFERING, PlaybackStatus.LOADING -> return@dispatch
            else -> Unit
        }
        val position = live.pendingRestorePositionMs ?: current.positionMs
        if (current.status == PlaybackStatus.ERROR) recovery.reset()
        val failurePosition = if (current.status == PlaybackStatus.ENDED) 0L else live.resumePositionUntilPlaying ?: current.positionMs
        val refresh = needsStreamRefresh()
        if (refresh) {
            // 长暂停后不能依赖旧连接报错再重试，仍允许装载流程优先命中完整本地缓存。
            val active = checkNotNull(live.activeResource).track
            invalidateUrl(active)
            current.currentTrack?.takeIf { it.id != active.id || it.platform != active.platform }?.let(invalidateUrl)
            logger.d(TAG, "长暂停后重新解析在线资源，续播断点=${position}ms")
        }
        if (refresh || !live.hasPreparedCurrentTrack || current.status == PlaybackStatus.ERROR ||
            current.status == PlaybackStatus.ENDED
        ) {
            live.requestPlay()
            loadAndPlayCurrentTrack(LoadRequest(
                startPositionMs = if (current.status == PlaybackStatus.ENDED) 0L else position,
                playWhenReady = true,
                selected = if (refresh) live.manualSelection else null,
                resumeFailurePositionMs = failurePosition
            ))
        } else {
            requestId++
            live.requestResume(failurePosition)
            engine.play()
        }
    }

    override fun cancelPendingPlayback() = cancelStart(null)

    override fun onStartTimeout(owner: Long) = cancelStart(owner)

    private fun cancelStart(timeoutOwner: Long?) = session.dispatch {
        if (timeoutOwner != null && timeoutOwner != requestId) return@dispatch
        clearPendingNetworkRecovery()
        cancelSystemLookup()
        live.leaveTransition()
        if (_state.value.status == PlaybackStatus.PLAYING) return@dispatch
        val position = live.resumePositionUntilPlaying ?: _state.value.positionMs
        if (timeoutOwner != null) finishPendingTrace("START_TIMEOUT")
        abandonLoad()
        clearPreloadedState()
        // 保留手选来源与已交付资源：用户再次续播会经 loadAndPlay 重新设定。
        live.abortLoad(position)
        engine.updateLoadingStatus(null)
        engine.stop()
        _state.update {
            it.copy(status = if (it.currentTrack == null) PlaybackStatus.IDLE else PlaybackStatus.PAUSED,
                positionMs = position,
                error = timeoutOwner?.let { AppError.Timeout("起播超时，请重试") },
                errorRevision = it.errorRevision + if (timeoutOwner != null) 1 else 0)
        }
        persistSnapshot(force = true)
    }

    override fun pause() = session.dispatch {
        clearPendingNetworkRecovery()
        cancelSystemLookup()
        live.requestPause()
        engine.updateLoadingStatus(null)
        engine.pause()
        persistSnapshot(force = true)
    }

    override fun setStopAfterCurrent(enabled: Boolean) = session.dispatch {
        if (enabled == stopAfterCurrent) return@dispatch
        stopAfterCurrent = enabled
        if (live.waitingForTransition) return@dispatch
        if (enabled) {
            clearPreloadedState(queueEdited = true)
            engine.clearUpcoming()
        } else if (live.hasPreparedCurrentTrack) {
            prefetchNextTrack()
        }
    }

    override fun setOnNaturalTrackEndedListener(listener: () -> Boolean) {
        onNaturalTrackEnded = listener
    }

    override fun skipToNext() = session.dispatch {
        clearPendingNetworkRecovery()
        if (queueManager.queue.size <= 1) return@dispatch
        val next = nextTargetIndex() ?: return@dispatch
        logger.d(TAG, "队列下一首：索引 ${queueManager.currentIndex} -> $next，状态 ${state.value.status}")
        recovery.reset()
        queueManager.selectIndex(next)
        playSelectedTrack("NEXT")
    }

    /** 仅同队列的同一条目可直接切入引擎窗口，跨队列只接管解析结果。 */
    private fun tryPlayPrepared(next: Int, action: String): Boolean {
        val plan = prefetch.plan
        val resource = plan?.resource?.takeIf {
            !plan.invalidated && plan.quality == effectiveRequestQuality() && plan.ready?.eligible?.invoke() == true &&
                plan.entryId == queueManager.idAt(next)
        }
        if (!live.waitingForTransition && resource != null && next == plan.index &&
            queueManager.currentTrack == plan.original
        ) {
            live.awaitTransition()
            temporaryQuality = null
            requestId++
            _state.update { it.copy(currentTrack = plan.original, currentIndex = next,
                activeQuality = null, isWeakQualityDowngraded = false,
                hasPlayedPrevious = queueManager.hasPlayedPrevious, status = PlaybackStatus.LOADING, positionMs = 0L, durationMs = plan.original.durationMs,
                isSourceSwitched = false, activeSourcePlatform = null, activeSourceTrack = null, error = null) }
            coverEnricher?.onTrackChanged(plan.original)
            if (engine.playNextInPlaylist(resource.id)) {
                val trace = ActiveLoadTrace(
                    reqId = requestId,
                    action = action,
                    platform = plan.original.platform.id,
                    reqQuality = plan.quality.lxKey,
                    autoMode = (pluginSettings?.value?.effectiveAutoSwitchSourceMode ?: AutoSwitchSourceMode.PLAYABLE_FIRST).name,
                    prefetchHit = true
                ).apply {
                    resolveEndMark = TimeSource.Monotonic.markNow()
                    resolveMs = 0L
                    srcPlatform = resource.platform.id
                    actualQuality = plan.ready?.target?.let(::targetQualityOf)?.lxKey ?: plan.quality.lxKey
                    targetType = when (plan.ready?.target) {
                        is EnginePlayTarget.Cached -> "CACHED"
                        is EnginePlayTarget.Stream -> "STREAM"
                        null -> "STREAM"
                    }
                    switched = resource.platform != plan.original.platform || resource.id != plan.original.id
                    durationVerified = plan.ready?.durationVerified ?: true
                }
                beginTrace(trace)
                val token = requestId
                transitionTimeout?.cancel()
                transitionTimeout = scope.launch {
                    delay(1_500L)
                    session.dispatch {
                        if (live.waitingForTransition && token == requestId) {
                            loadAndPlayCurrentTrack(LoadRequest(_state.value.positionMs, live.playAfterResolve))
                        }
                    }
                }
                return true
            }
            live.leaveTransition()
        }
        return false
    }

    private fun nextTargetIndex(): Int? {
        return when (queueManager.playbackMode) {
            // 随机模式复用预解析时选定的目标，保证预置项与切歌目标一致。
            PlaybackMode.SHUFFLE -> prefetch.plan?.index?.takeUnless { live.waitingForTransition } ?: queueManager.nextIndex(false)
            else -> queueManager.nextIndex(fromAutoEnd = false)
        }
    }

    override fun skipToPrevious() = session.dispatch {
        clearPendingNetworkRecovery()
        if (queueManager.queue.size <= 1) return@dispatch
        recovery.reset()
        if (!queueManager.selectPrevious()) return@dispatch
        playSelectedTrack("PREV")
    }

    override fun seekTo(positionMs: Long) = session.dispatch {
        clearPendingNetworkRecovery()
        val clamped = positionMs.coerceAtLeast(0L)
        if (_state.value.status == PlaybackStatus.ENDED) _state.update { it.copy(status = PlaybackStatus.PAUSED) }
        // 切项等待或尚未交付时，定位只改写断点意图，交给后续装载生效。
        val deferring = (live.waitingForTransition || !live.hasPreparedCurrentTrack) && queueManager.currentTrack != null
        live.requestSeek(clamped, pinPending = deferring)
        if (deferring) {
            if (live.isResolving) queueManager.currentTrack?.let { engine.showTarget(PlaybackTarget(it, clamped, false, ::resumeCurrentTrack)) }
            _state.update { it.copy(positionMs = clamped) }
            persistSnapshot(force = true)
            return@dispatch
        }
        engine.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
        persistSnapshot(force = true)
    }

    override fun setPlaybackMode(mode: PlaybackMode) = session.dispatch {
        if (mode == queueManager.playbackMode) return@dispatch
        queueManager.setPlaybackMode(mode)
        if (live.waitingForTransition) {
            _state.update { it.copy(playbackMode = mode, hasPlayedPrevious = queueManager.hasPlayedPrevious) }
            persistSnapshot(force = true)
            return@dispatch
        }
        if (_state.value.status == PlaybackStatus.PLAYING) queueManager.markPlaying()
        val plan = prefetch.plan
        if (plan != null && mode != PlaybackMode.SHUFFLE && plan.index == queueManager.nextIndex(true) &&
            plan.entryId == queueManager.idAt(plan.index)
        ) {
            _state.update { it.copy(playbackMode = mode, hasPlayedPrevious = queueManager.hasPlayedPrevious) }
            persistSnapshot(force = true)
            return@dispatch
        }
        clearPreloadedState(queueEdited = true)
        _state.update { it.copy(playbackMode = mode, hasPlayedPrevious = queueManager.hasPlayedPrevious) }
        if (live.hasPreparedCurrentTrack) {
            engine.clearUpcoming()
            prefetchNextTrack()
        }
        persistSnapshot(force = true)
    }

    override fun cyclePlaybackMode() {
        setPlaybackMode(queueManager.playbackMode.nextMode)
    }

    override fun setPreferredQuality(quality: AudioQuality) = session.dispatch {
        clearPendingNetworkRecovery()
        val previous = _state.value.currentQuality
        val wasDowngraded = temporaryQuality != null || live.isQualityDowngradeRollback
        if (previous == quality && !wasDowngraded) return@dispatch
        temporaryQuality = null
        _state.update {
            it.copy(
                currentQuality = quality,
                activeQuality = null,
                isWeakQualityDowngraded = false
            )
        }
        val status = _state.value.status
        val activeForUpgrade = live.activeResource
        val preferExactCache = activeForUpgrade != null &&
            quality.ordinal > targetQualityOf(activeForUpgrade.target).ordinal
        if (live.waitingForTransition || live.isResolving && queueManager.currentTrack != null) {
            // 解析或等待切入期间改音质：按新音质重建目标并沿用换源上下文，不能切入旧音质的资源。
            loadAndPlayCurrentTrack(LoadRequest(
                startPositionMs = live.pendingRestorePositionMs ?: _state.value.positionMs,
                playWhenReady = live.playAfterResolve,
                resumeFailurePositionMs = live.resumePositionUntilPlaying,
                preserveSwitchedFlag = live.isCurrentTrackSwitched,
                selected = live.manualSelection,
                previous = live.previousResource,
                preferExactCacheQuality = preferExactCache
            ))
        } else if (live.hasPreparedCurrentTrack &&
            queueManager.currentTrack != null &&
            (status == PlaybackStatus.PLAYING || status == PlaybackStatus.PAUSED || status == PlaybackStatus.BUFFERING)
        ) {
            loadAndPlayCurrentTrack(LoadRequest(
                startPositionMs = _state.value.positionMs,
                playWhenReady = live.playAfterResolve && status != PlaybackStatus.PAUSED,
                selected = live.manualSelection,
                preferExactCacheQuality = preferExactCache
            ))
        } else {
            persistSnapshot(force = true)
        }
    }

    override fun addToQueue(track: Track) = session.dispatch {
        val wasEmpty = queueManager.queue.isEmpty()
        queueManager.addToQueue(track)
        if (!live.waitingForTransition && live.hasPreparedCurrentTrack && queueManager.playbackMode != PlaybackMode.SHUFFLE &&
            prefetch.plan?.index != queueManager.nextIndex(true)
        ) {
            clearPreloadedState(queueEdited = true)
            engine.clearUpcoming()
        }
        if (live.hasPreparedCurrentTrack) prefetchNextTrack()
        syncQueueSnapshot()
        if (wasEmpty) {
            _state.update { it.copy(currentTrack = queueManager.currentTrack) }
            coverEnricher?.onTrackChanged(queueManager.currentTrack)
        }
        persistSnapshot(force = true)
    }

    override fun setPlaybackSpeed(speed: Float) = session.dispatch {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        engine.setPlaybackSpeed(clamped)
        _state.update { it.copy(playbackSpeed = clamped) }
    }

    override fun insertNext(track: Track): Boolean = session.insert {
        val wasEmpty = queueManager.queue.isEmpty()
        val inserted = queueManager.insertNext(track)
        if (!inserted) return@insert false
        syncQueueSnapshot()
        if (wasEmpty) {
            recovery.reset()
            loadAndPlayCurrentTrack(LoadRequest(startPositionMs = 0L, playWhenReady = true))
        } else if (live.waitingForTransition) {
            prefetch.plan?.index = queueManager.currentIndex
            persistSnapshot(force = true)
        } else {
            clearPreloadedState(queueEdited = true)
            engine.clearUpcoming()
            if (live.hasPreparedCurrentTrack && !live.isResolving) {
                prefetchNextTrack()
            }
            persistSnapshot(force = true)
        }
        return@insert true
    }

    override fun removeFromQueue(index: Int) = session.dispatch {
        if (index !in queueManager.queue.indices) return@dispatch
        val wasCurrent = index == queueManager.currentIndex
        val newCurrent = queueManager.removeAt(index)
        syncQueueSnapshot()
        if (queueManager.queue.isEmpty()) {
            coverEnricher?.onTrackChanged(null)
            resetToIdle()
            _state.update {
                it.copy(
                    currentTrack = null,
                    status = PlaybackStatus.IDLE,
                    positionMs = 0L,
                    durationMs = 0L,
                    activeQuality = null,
                    isWeakQualityDowngraded = false,
                    isSourceSwitched = false,
                    activeSourcePlatform = null,
                    activeSourceTrack = null,
                    error = null
                )
            }
            persistSnapshot(force = true)
        } else if (wasCurrent && newCurrent != null) {
            clearPendingNetworkRecovery()
            recovery.reset()
            loadAndPlayCurrentTrack(LoadRequest(startPositionMs = 0L, playWhenReady = true))
        } else {
            if (live.waitingForTransition) {
                prefetch.plan?.index = queueManager.currentIndex
                persistSnapshot(force = true)
                return@dispatch
            }
            val planned = queueManager.nextIndex(true)
            if (planned != null && prefetch.retain(planned, queueManager.idAt(planned))) {
                persistSnapshot(force = true)
                return@dispatch
            }
            clearPreloadedState(queueEdited = true)
            engine.clearUpcoming()
            if (live.hasPreparedCurrentTrack && !live.isResolving) {
                prefetchNextTrack()
            }
            persistSnapshot(force = true)
        }
    }

    override fun clearQueue() = session.dispatch {
        clearPendingNetworkRecovery()
        queueManager.clear()
        coverEnricher?.onTrackChanged(null)
        resetToIdle()
        _state.update {
            it.copy(
                currentTrack = null,
                queue = emptyList(),
                currentIndex = -1,
                status = PlaybackStatus.IDLE,
                positionMs = 0L,
                durationMs = 0L,
                activeQuality = null,
                isWeakQualityDowngraded = false,
                isSourceSwitched = false,
                activeSourcePlatform = null,
                activeSourceTrack = null,
                error = null
            )
        }
        persistSnapshot(force = true)
    }

    override fun updateCurrentTrackMetadata(track: Track) = session.dispatch {
        val current = queueManager.currentTrack ?: return@dispatch
        if (current.id != track.id || current.platform != track.platform) return@dispatch
        queueManager.updateCurrentTrack(track)
        syncQueueSnapshot()
        if (!live.waitingForTransition) publishMetadata(track)
        persistSnapshot(force = true)
    }

    private fun applyEnrichedCover(track: Track, coverUrl: String) {
        val current = queueManager.currentTrack ?: return
        if (current.id != track.id || current.platform != track.platform) return
        if (current.coverUrl == coverUrl && current.coverResolvedByRepository) return
        val updated = current.copy(coverUrl = coverUrl, coverResolvedByRepository = true)
        queueManager.updateCurrentTrack(updated)
        syncQueueSnapshot()
        if (!live.waitingForTransition) publishMetadata(updated)
        persistSnapshot(force = true)
    }

    /** 蓝牙车载 AVRCP 临时展示元数据覆写：(trackKey, title, artist)；切歌时自动失效。 */
    private var sessionMetadataOverride: Triple<String, String, String>? = null

    override fun overrideSessionDisplayMetadata(trackKey: String?, title: String?, artist: String?) = session.dispatch {
        val current = queueManager.currentTrack
        if (trackKey == null || title.isNullOrBlank()) {
            val hadOverride = sessionMetadataOverride != null
            sessionMetadataOverride = null
            if (hadOverride && current != null && !live.waitingForTransition) {
                publishMetadata(current)
            }
            return@dispatch
        }
        if (current == null || current.lyricOffsetKey() != trackKey) return@dispatch
        val nextOverride = Triple(trackKey, title, artist.orEmpty())
        if (sessionMetadataOverride == nextOverride) return@dispatch
        sessionMetadataOverride = nextOverride
        if (!live.waitingForTransition) publishMetadata(current)
    }

    private fun publishMetadata(track: Track) {
        val resource = live.activeResource?.track?.takeIf { it.id == live.activeEngineMediaId }
        val baseMetadata = resource?.copy(
            name = track.name,
            artist = track.artist,
            album = track.album,
            coverUrl = track.coverUrl
        ) ?: track
        if (resource != null) live.relabelActiveResource(baseMetadata)
        val override = sessionMetadataOverride?.takeIf { it.first == track.lyricOffsetKey() }
        val effectiveMetadata = if (override != null) {
            baseMetadata.copy(name = override.second, artist = override.third)
        } else {
            baseMetadata
        }
        engine.updateTrackMetadata(effectiveMetadata)
    }

    override fun switchTrackSource(replacement: Track, targetTrack: Track?) = session.dispatch {
        clearPendingNetworkRecovery()
        val current = queueManager.currentTrack
        recovery.reset()
        val effectiveReplacement = if (replacement.coverUrl.isNullOrBlank()) {
            replacement.copy(coverUrl = (targetTrack ?: current)?.coverUrl)
        } else {
            replacement
        }
        val matchesCurrent = current != null && (
            targetTrack == null ||
                (current.id == targetTrack.id && current.platform == targetTrack.platform)
            )
        if (matchesCurrent) {
            val playing = live.playAfterResolve && (live.isResolving || _state.value.status in
                listOf(PlaybackStatus.PLAYING, PlaybackStatus.BUFFERING))
            val previous = live.activeEngineMediaId.takeIf { live.hasPreparedCurrentTrack }
            val position = live.pendingRestorePositionMs ?: _state.value.positionMs
            if (previous != null) {
                live.armRollback()
                engine.pause()
            }
            loadAndPlayCurrentTrack(
                LoadRequest(
                    startPositionMs = position,
                    playWhenReady = playing,
                    preserveSwitchedFlag = previous != null,
                    selected = effectiveReplacement,
                    previous = previous,
                    isManualSwitch = true
                )
            )
            return@dispatch
        }
        val index = queueManager.queue.indexOfFirst { it.id == targetTrack?.id && it.platform == targetTrack.platform }
        if (index >= 0) queueManager.selectIndex(index)
        else queueManager.setQueue(listOf(targetTrack ?: effectiveReplacement))
        loadAndPlayCurrentTrack(LoadRequest(0, true, selected = effectiveReplacement, isManualSwitch = true))
    }

    override fun downgradeCurrentTrackQuality() = session.dispatch {
        clearPendingNetworkRecovery()
        val current = queueManager.currentTrack ?: return@dispatch
        if (!live.hasPreparedCurrentTrack || live.isResolving || live.waitingForTransition) return@dispatch
        val effectiveQuality = _state.value.activeQuality ?: _state.value.currentQuality
        val lowerCandidates = effectiveQuality.lowerQualitiesAscending()
        if (lowerCandidates.isEmpty()) {
            _state.update {
                it.copy(
                    sourceSwitchNotice = "暂无可用的更低音质，已保持当前音质",
                    sourceSwitchRevision = it.sourceSwitchRevision + 1L
                )
            }
            return@dispatch
        }
        val previous = live.activeEngineMediaId ?: return@dispatch
        val targetSource = live.activeResource?.track ?: current
        val playing = live.playAfterResolve && (_state.value.status in listOf(PlaybackStatus.PLAYING, PlaybackStatus.BUFFERING))
        val position = live.pendingRestorePositionMs ?: _state.value.positionMs
        live.armQualityDowngradeRollback()
        engine.pause()
        recovery.reset()
        loadAndPlayCurrentTrack(
            LoadRequest(
                startPositionMs = position,
                playWhenReady = playing,
                preserveSwitchedFlag = true,
                selected = targetSource,
                previous = previous,
                strictQualityCandidates = lowerCandidates
            )
        )
    }

    override fun restoreSnapshot(snapshot: PlaybackSnapshot, autoPlay: Boolean) = session.dispatch {
        applySnapshot(snapshot, autoPlay)
    }

    private fun applySnapshot(snapshot: PlaybackSnapshot, autoPlay: Boolean) {
        if (snapshot.queue.isEmpty()) return
        temporaryQuality = null
        clearPendingNetworkRecovery()
        abandonLoad()
        bindEnd()

        val safeIndex = snapshot.currentIndex.coerceIn(0, snapshot.queue.lastIndex)
        val safePos = snapshot.positionMs.coerceAtLeast(0L)
        queueManager.setPlaybackMode(snapshot.playbackMode)
        queueManager.setQueue(snapshot.queue, safeIndex, snapshot.entryIds, snapshot.playedEntryIds)
        val restoredTrack = queueManager.currentTrack

        // 不停止引擎：接管系统恢复（adoptResumedSnapshot）时引擎正在播放该曲目。
        live.adoptRestoredPosition(safePos)
        recovery.reset()
        clearPreloadedState()

        _state.update {
            it.copy(
                currentTrack = restoredTrack,
                queue = queueManager.queue,
                currentIndex = queueManager.currentIndex,
                hasPlayedPrevious = queueManager.hasPlayedPrevious,
                playbackMode = queueManager.playbackMode,
                currentQuality = snapshot.preferredQuality,
                activeQuality = null,
                isWeakQualityDowngraded = false,
                positionMs = safePos,
                durationMs = restoredTrack?.durationMs ?: 0L,
                status = if (snapshot.ended) PlaybackStatus.ENDED else PlaybackStatus.PAUSED,
                isSourceSwitched = false,
                activeSourcePlatform = restoredTrack?.platform,
                activeSourceTrack = null,
                error = null
            )
        }
        coverEnricher?.onTrackChanged(restoredTrack)

        if (autoPlay && restoredTrack != null) {
            loadAndPlayCurrentTrack(LoadRequest(startPositionMs = if (snapshot.ended) 0L else safePos, playWhenReady = true))
        }
    }

    override fun ownsResource(mediaId: String): Boolean = live.hasPreparedCurrentTrack && live.activeEngineMediaId == mediaId

    override fun captureSnapshot(): PlaybackSnapshot {
        val current = _state.value
        return PlaybackSnapshot(
            queue = current.queue,
            currentIndex = current.currentIndex,
            positionMs = current.positionMs.coerceAtLeast(0L),
            playbackMode = current.playbackMode,
            preferredQuality = current.currentQuality,
            entryIds = queueManager.entryIds,
            playedEntryIds = queueManager.playedIds,
            ended = current.status == PlaybackStatus.ENDED
        )
    }

    /** 系统负责把返回的媒体项交给播放器，应用不能同时再准备一次。 */
    override suspend fun resolveSystemResume(): PlaybackResumeRequest? {
        val snapshot = captureSnapshot()
        val track = snapshot.queue.getOrNull(snapshot.currentIndex) ?: return null
        if (live.isResolving || systemDelivery.isBusy || live.waitingForTransition) return null
        val token = ++requestId
        systemDelivery.rememberEndPosition(snapshot.positionMs.takeIf { snapshot.ended })
        if (snapshot.ended) _state.update { it.copy(positionMs = 0L) }
        live.requestPlay()
        _state.update { it.copy(status = PlaybackStatus.LOADING, error = null) }
        return systemDelivery.resolve(snapshot, track, token, scriptGeneration(), systemResumeHost)
    }

    private val systemResumeHost = object : SystemResumeDelivery.Host {
        override fun requestId(): Long = this@DefaultAudioPlayerController.requestId
        override fun facts(): SystemResumeFacts {
            val current = this@DefaultAudioPlayerController.state.value
            return SystemResumeFacts(
                requestId = this@DefaultAudioPlayerController.requestId,
                positionMs = current.positionMs.coerceAtLeast(0L),
                playAfterResolve = live.playAfterResolve,
                scriptGeneration = scriptGeneration.invoke(),
                queue = current.queue,
                currentIndex = current.currentIndex,
                preferredQuality = current.currentQuality,
                requestQuality = currentRequestQuality()
            )
        }
        override fun updateLoadingStatus(statusText: String?) = engine.updateLoadingStatus(statusText)
        override suspend fun resolve(
            track: Track,
            quality: AudioQuality,
            onlineOnly: Boolean,
            onLoadingStatus: (String) -> Unit,
            onScriptReadyGeneration: (Long?) -> Unit
        ): Resolution? =
            resolver.resolve(track, quality, auto = true, onlineOnly = onlineOnly,
                allowQualityFallback = temporaryQuality == null,
                position = { state.value.positionMs },
                onLoadingStatus = onLoadingStatus,
                onScriptReadyGeneration = onScriptReadyGeneration)
        override fun reserveWindow(track: Track): String = engine.reserveWindow(track)
        override fun scheduleReject(action: () -> Unit) = session.dispatch(action)
        override fun cancelSystemLookup() = this@DefaultAudioPlayerController.cancelSystemLookup()
        override fun insert(action: () -> Boolean): Boolean = session.insert(action)
        override fun onAccepted(acceptance: SystemResumeAcceptance): Boolean {
            engine.acceptWindow(acceptance.window)
            bindEnd()
            live.acceptSystemResume(acceptance, acceptance.resource.id)
            val acceptedQuality = targetQualityOf(acceptance.result.target)
            recordActiveCacheMetadata(
                resource = acceptance.resource,
                quality = acceptedQuality,
                durationMs = acceptance.result.duration?.takeIf { acceptance.result.durationVerified && it > 0L },
                originTrack = acceptance.original.takeIf { live.isCurrentTrackSwitched }
            )
            val switchNotice = if (live.isCurrentTrackSwitched) {
                live.activeSourcePlatform?.let { "已换源至 ${it.displayName}" }
            } else null
            _state.update {
                it.copy(
                    activeQuality = targetQualityOf(acceptance.result.target),
                    isWeakQualityDowngraded = temporaryQuality != null,
                    isSourceSwitched = live.isCurrentTrackSwitched,
                    activeSourcePlatform = live.activeSourcePlatform,
                    activeSourceTrack = live.activeSourceTrack,
                    sourceSwitchNotice = switchNotice ?: it.sourceSwitchNotice,
                    sourceSwitchRevision = it.sourceSwitchRevision + if (switchNotice != null) 1L else 0L
                )
            }
            prefetchAfterSystemResume = true
            return true
        }
        override fun onRejected() = restoreAfterRejection()
    }

    private fun restoreAfterRejection() {
        val end = systemDelivery.consumeEndPosition()
        _state.update {
            if (end == null) it.copy(status = PlaybackStatus.PAUSED)
            else it.copy(status = PlaybackStatus.ENDED, positionMs = end)
        }
    }

    private fun cancelSystemLookup() {
        if (systemDelivery.cancel { requestId++ }) {
            engine.updateLoadingStatus(null)
            restoreAfterRejection()
        }
    }

    /**
     * 作废在途装载：取消系统恢复查询、退出切项等待、递增会话令牌并取消解析任务。
     * 不触碰引擎绑定与断点，由调用方按场景组合。
     */
    private fun abandonLoad() {
        finishPendingTrace("CANCELLED")
        cancelSystemLookup()
        live.leaveTransition()
        requestId++
        resolveJob?.cancel()
        live.endResolving()
    }

    /** 队列已清空时回到空闲：作废装载、解除引擎绑定、清空断点与预置并停止引擎。 */
    private fun resetToIdle() {
        temporaryQuality = null
        evictUnverifiedIfShortListened()
        abandonLoad()
        live.resetIdle()
        clearPreloadedState()
        engine.updateLoadingStatus(null)
        engine.stop()
    }

    override fun adoptResumedSnapshot(snapshot: PlaybackSnapshot) = session.dispatch {
        applySnapshot(snapshot, autoPlay = false)
        live.adoptSystemPlayback(queueManager.currentTrack?.id, scriptGeneration(), queueManager.currentTrack?.platform)
        prefetchAfterSystemResume = live.hasPreparedCurrentTrack
    }

    override fun release() = session.dispatch {
        clearPendingNetworkRecovery()
        cancelSystemLookup()
        coverEnricher?.cancel()
        persistSnapshot(force = true)
        resolveJob?.cancel()
        live.endResolving()
        prefetch.clear()
        stateJob.cancel()
        actionsJob.cancel()
        transitionTimeout?.cancel()
        settingsJob?.cancel()
        scriptJob?.cancel()
        cacheClearJob?.cancel()
        networkJob?.cancel()
        resolver.plugin.disable()
        requestId++
        session.close()
        engine.updateLoadingStatus(null)
        engine.release()
    }

    private fun reusableResource() = live.activeResource?.takeIf {
        it.eligible() && (it.target is EnginePlayTarget.Cached || live.activeGeneration == scriptGeneration())
    }

    private fun handleTrackEnded() {
        val currentTrack = queueManager.currentTrack
        val engineSnapshot = engine.engineState.value
        val endedPos = maxOf(engineSnapshot.positionMs, _state.value.positionMs)
        // 防线 2：无头流媒体在未确认总时长状态下播到 30 秒左右自然 EOF，按试听片段自愈（清缓存 + 排除当前源重换源）。
        if (currentTrack != null && live.isUnverifiedDuration &&
            endedPos in 1L..TrialClipDetector.MAX_TRIAL_DURATION_MS &&
            (currentTrack.durationMs <= 0L || currentTrack.durationMs > TrialClipDetector.MAX_TRIAL_DURATION_MS)
        ) {
            handleDetectedTrialClip(currentTrack, positionMs = 0L)
            return
        }
        val stopping = stopAfterCurrent
        stopAfterCurrent = false
        val handled = onNaturalTrackEnded?.invoke() == true || stopping
        val next = if (handled) null else prefetch.plan?.index ?: queueManager.nextIndex(fromAutoEnd = true)
        if (next != null && next == queueManager.currentIndex) {
            val ready = reusableResource()
            val loaded = engine.engineState.value
            val track = queueManager.currentTrack
            if (!live.activeCachedInvalidated && live.activeResource == null && track != null && loaded.mediaId == track.id &&
                loaded.durationMs > 0 && track.durationMs > 0 && live.activeGeneration == scriptGeneration() &&
                !TrialClipDetector.isTrialClip(loaded.durationMs, track.durationMs)
            ) {
                requestId++
                recovery.reset()
                live.clearPositions()
                live.requestPlay()
                bindEnd(requireEnded = true)
                engine.seekTo(0L)
                engine.play()
                return
            }
            if (ready != null) {
                clearPreloadedState()
                engine.clearUpcoming()
                requestId++
                recovery.reset()
                live.replayResource()
                val token = requestId
                if (ready.target is EnginePlayTarget.Cached || audioCacheManager == null) {
                    if (dispatchToEngine(token, ready.track, ready.target, 0L, true)) {
                        prefetchNextTrack()
                        return
                    }
                } else {
                    resolveJob?.cancel()
                    resolveJob = scope.launch {
                        val upgraded = upgradeReusableToCachedIfAvailable(ready)
                        session.dispatch {
                            if (token != requestId) return@dispatch
                            if (dispatchToEngine(token, upgraded.track, upgraded.target, 0L, true)) {
                                val gen = if (upgraded.target is EnginePlayTarget.Cached) {
                                    scriptGeneration()
                                } else {
                                    live.activeGeneration
                                }
                                live.commitResource(gen, upgraded)
                                prefetchNextTrack()
                            }
                        }
                    }
                    return
                }
            }
        }
        if (next == null) {
            live.endPlayback()
            engine.updateLoadingStatus(null)
            _state.update { current ->
                current.copy(status = PlaybackStatus.ENDED,
                    positionMs = current.durationMs.takeIf { it > 0L } ?: current.positionMs)
            }
            persistSnapshot(force = true)
            return
        }
        queueManager.selectIndex(next)
        loadAndPlayCurrentTrack(LoadRequest(startPositionMs = 0L, playWhenReady = true, action = "NEXT"))
    }

    /**
     * 底层播放器已切到预置的下一项：按纯决策执行忽略、重建、播完即停或同步切入。
     * 若当前通道正在主动切歌解析（live.isResolving），直接忽略旧队列的自动切项，避免抢占目标曲目。
     */
    private fun handleEngineMediaItemChanged(mediaId: String, naturallyEnded: Boolean) {
        // 防线 2（预置切项路径）：当前曲目以 L2 未验证流起播且已有预置下一项时，
        // 播到 30 秒自然 EOF 会触发 mediaItemChanged 而非 onTrackEnded，此处必须同样拦截并重换源。
        val currentTrack = queueManager.currentTrack
        val previousPos = _state.value.positionMs
        if (naturallyEnded && !live.waitingForTransition && !live.isResolving &&
            live.hasPreparedCurrentTrack && live.isUnverifiedDuration &&
            currentTrack != null && mediaId != live.activeEngineMediaId &&
            previousPos in 1L..TrialClipDetector.MAX_TRIAL_DURATION_MS &&
            (currentTrack.durationMs <= 0L ||
                currentTrack.durationMs > TrialClipDetector.MAX_TRIAL_DURATION_MS &&
                (currentTrack.durationMs - previousPos >= smartSkipDiffThresholdMs || previousPos <= TrialClipDetector.MAX_TRIAL_DURATION_MS))
        ) {
            engine.clearUpcoming()
            handleDetectedTrialClip(currentTrack, positionMs = 0L)
            return
        }
        val transitioned = engine.engineState.value.takeIf { it.mediaId == mediaId }
        val window = transitioned?.instance ?: 0L
        val plan = prefetch.plan?.takeIf { it.matches(mediaId, window) }
        val revoked = prefetch.revoked(mediaId, window)
        val entryIds = queueManager.entryIds
        val decision = decideEngineItemChange(EngineItemChangeInput(
            naturallyEnded = naturallyEnded,
            isResolving = live.isResolving,
            hasPreparedCurrentTrack = live.hasPreparedCurrentTrack,
            transitioned = transitioned != null,
            plan = plan,
            revoked = revoked,
            planIndex = plan?.index?.takeIf { entryIds.getOrNull(it) == plan.entryId },
            revokedIndex = revoked?.let { target -> entryIds.indices.singleOrNull { entryIds[it] == target.entryId } },
            currentQuality = effectiveRequestQuality(),
            leftCurrentItem = mediaId != live.activeEngineMediaId,
            stopAfterCurrent = stopAfterCurrent,
            playAfterResolve = live.playAfterResolve,
            pendingRestorePositionMs = live.pendingRestorePositionMs,
            resumePositionUntilPlaying = live.resumePositionUntilPlaying
        ))
        when (decision) {
            EngineItemChangeDecision.Ignore -> return
            is EngineItemChangeDecision.Rebuild -> {
                engine.pause()
                // 撤销目标已无法定位时，按最新队列重新选取；随机模式下此时才消耗随机数。
                val select = if (decision.followQueue) queueManager.nextIndex(naturallyEnded) else decision.selectIndex
                val sleep = decision.checkNaturalEnded && onNaturalTrackEnded?.invoke() == true
                select?.let(queueManager::selectIndex)
                // 跟随队列时没有可选目标就不起播；其余分支沿用决策给出的播放意图。
                val playWhenReady = if (decision.followQueue) select != null else decision.playWhenReady
                loadAndPlayCurrentTrack(LoadRequest(
                    startPositionMs = decision.positionMs,
                    playWhenReady = playWhenReady && !sleep,
                    resumeFailurePositionMs = decision.resumeFailurePositionMs
                ))
            }
            EngineItemChangeDecision.StopAfterCurrent -> {
                engine.stop()
                live.markUnprepared()
                handleTrackEnded()
            }
            is EngineItemChangeDecision.Enter -> {
                if (decision.clearUpcoming) engine.clearUpcoming()
                enterEngineItem(decision.index, decision.entered, mediaId, naturallyEnded, transitioned)
            }
        }
    }

    /** 执行已确认的引擎切项：同步队列索引、进度、元数据与后续预加载，期间不重建媒体项。 */
    private fun enterEngineItem(
        index: Int,
        entered: PrefetchManager.Plan?,
        mediaId: String,
        naturallyEnded: Boolean,
        transitioned: PlayerEngineState?
    ) {
        recovery.begin(false)
        transitionTimeout?.cancel()
        val requested = live.waitingForTransition
        val seek = live.pendingRestorePositionMs.takeIf { requested }
        live.leaveTransition()
        bindEnd(requireEnded = true)
        val isSameTrack = !requested && index == queueManager.currentIndex
        val preparedResource = entered?.resource
        val switchedFromPrefetch = preparedResource?.id == mediaId &&
            (preparedResource.id != entered.original.id || preparedResource.platform != entered.original.platform)
        val prefetchNotice = if (switchedFromPrefetch) "已自动换源至 ${preparedResource.platform.displayName}" else null
        live.markSourceSwitched(
            switched = switchedFromPrefetch,
            platform = preparedResource?.platform ?: queueManager.queue.getOrNull(index)?.platform,
            sourceTrack = if (switchedFromPrefetch) entered.ready?.track else null
        )
        if (!requested) requestId++
        resolveJob?.cancel()
        clearPreloadedState()
        live.commitPrepared(
            mediaId = mediaId,
            generation = scriptGeneration(),
            resource = entered?.ready?.takeIf { it.track.id == mediaId }?.copy(track = preparedResource ?: entered.original),
            restorePositionMs = seek
        )
        if (!isSameTrack) {
            temporaryQuality = null
            live.clearResumePosition()
            recovery.reset()
            queueManager.selectIndex(index)
        }
        if (switchedFromPrefetch) {
            val currentInQueue = queueManager.currentTrack
            val fallbackCover = preparedResource?.coverUrl?.trim()?.takeIf { it.isNotEmpty() }
            if (currentInQueue != null && currentInQueue.coverUrl.isNullOrBlank() && fallbackCover != null) {
                queueManager.updateCurrentTrack(
                    currentInQueue.copy(coverUrl = fallbackCover, coverResolvedByRepository = true)
                )
            }
        }
        if (transitioned?.status == PlaybackStatus.PLAYING) queueManager.markPlaying()
        val enteredReady = entered?.ready
        val enteredQuality = enteredReady?.target?.let(::targetQualityOf)
        if (enteredReady != null && enteredQuality != null) {
            val enteredResource = preparedResource ?: enteredReady.track
            recordActiveCacheMetadata(
                resource = enteredResource,
                quality = enteredQuality,
                durationMs = enteredReady.duration?.takeIf { enteredReady.durationVerified && it > 0L },
                originTrack = entered.original.takeIf { switchedFromPrefetch }
            )
            rememberSwitchedSourceIfNeeded(
                original = entered.original,
                resource = enteredResource,
                isManual = false,
                durationVerified = enteredReady.durationVerified
            )
        }
        _state.update {
            it.copy(
                currentTrack = queueManager.currentTrack,
                queue = queueManager.queue,
                currentIndex = queueManager.currentIndex,
                hasPlayedPrevious = queueManager.hasPlayedPrevious,
                playbackMode = queueManager.playbackMode,
                activeQuality = enteredQuality,
                isWeakQualityDowngraded = temporaryQuality != null,
                positionMs = seek ?: transitioned?.positionMs?.coerceAtLeast(0L) ?: 0L,
                durationMs = transitioned?.durationMs?.takeIf { duration -> duration > 0L }
                    ?: queueManager.currentTrack?.durationMs ?: 0L,
                isSourceSwitched = live.isCurrentTrackSwitched,
                activeSourcePlatform = live.activeSourcePlatform,
                activeSourceTrack = live.activeSourceTrack,
                sourceSwitchNotice = prefetchNotice ?: it.sourceSwitchNotice,
                sourceSwitchRevision = it.sourceSwitchRevision + if (prefetchNotice != null) 1L else 0L,
                error = null
            )
        }
        // 切项等待时可能补齐封面。条目身份不变，等实际窗口切入后再写入媒体资料。
        queueManager.currentTrack?.takeIf { it != entered?.original }?.let(::publishMetadata)
        coverEnricher?.onTrackChanged(queueManager.currentTrack)
        if (seek != null) {
            engine.seekTo(seek)
            val afterSeek = engine.engineState.value
            if (afterSeek.mediaId == mediaId && afterSeek.positionMs == seek) onEngineState(afterSeek)
        } else if (transitioned != null) onEngineState(transitioned)
        if (requested && !live.playAfterResolve) engine.pause()
        if (naturallyEnded) onNaturalTrackEnded?.invoke()
        persistSnapshot(force = true)
        prefetchNextTrack()
    }

    private fun clearPreloadedState(queueEdited: Boolean = false) {
        prefetch.clear(queueEdited)
        prefetchAfterSystemResume = false
        prefetchDeferredByNetwork = false
    }


    /**
     * 唯一的底层引擎起播出口：校验会话令牌（sessionId == requestId）后才放行，
     * 从根本上保证同一时间只允许一个有效播放会话进入引擎，杜绝多路并发竞争。
     */
    private fun dispatchToEngine(
        sessionId: Long,
        track: Track,
        target: EnginePlayTarget,
        startPositionMs: Long,
        playWhenReady: Boolean
    ): Boolean {
        if (sessionId != requestId) return false
        live.bindEngine(track.id)
        bindEnd()
        val prepared = when (target) {
            is EnginePlayTarget.Stream -> {
                engine.prepareAndPlay(
                    track = track,
                    resolvedUrl = target.resolvedUrl,
                    startPositionMs = live.pendingRestorePositionMs ?: startPositionMs,
                    playWhenReady = playWhenReady && live.playAfterResolve
                )
                true
            }
            is EnginePlayTarget.Cached -> {
                engine.prepareCachedAndPlay(
                    track = track,
                    quality = target.quality,
                    startPositionMs = live.pendingRestorePositionMs ?: startPositionMs,
                    playWhenReady = playWhenReady && live.playAfterResolve
                )
            }
        }
        live.markDelivery(prepared)
        return prepared
    }

    /** 同一曲目按当前播放意图与断点重新装载；默认沿用原请求的手选来源、回滚点与重试标记。 */
    private fun LoadRequest.reload(
        positionMs: Long,
        retried: Boolean = this.retried,
        onlineOnly: Boolean = this.onlineOnly,
        alternativesOnly: Boolean = this.alternativesOnly,
        preserveSwitchedFlag: Boolean = false,
        excludedPlatforms: Set<MusicPlatform> = this.excludedPlatforms
    ): LoadRequest = LoadRequest(
        startPositionMs = positionMs,
        playWhenReady = live.playAfterResolve,
        resumeFailurePositionMs = live.resumePositionUntilPlaying,
        preserveSwitchedFlag = preserveSwitchedFlag,
        selected = selected,
        previous = previous,
        retried = retried,
        onlineOnly = onlineOnly,
        alternativesOnly = alternativesOnly,
        excludedPlatforms = excludedPlatforms,
        strictQualityCandidates = strictQualityCandidates,
        fallbackQualityCandidates = fallbackQualityCandidates,
        action = "RELOAD",
        isManualSwitch = isManualSwitch
    )

    private fun loadAndPlayCurrentTrack(request: LoadRequest, manualSelection: Boolean = false) {
        val track = queueManager.currentTrack ?: return
        pausedAtMs = null
        val selected = request.selected
        val previous = request.previous
        cancelSystemLookup()
        live.leaveTransition()
        val wasPrepared = live.hasPreparedCurrentTrack
        val switchingTrack = live.activeEngineMediaId != null && live.activeEngineMediaId != track.id
        if (switchingTrack && !manualSelection) {
            evictUnverifiedIfShortListened()
        }
        if (!request.retried) {
            requestId++
            if (request.excludedPlatforms.isEmpty()) live.clearExcludedPlatforms()
        }
        recovery.begin(request.retried)
        live.beginSourceSwitch(
            selected = selected,
            previous = previous,
            preserveQualityDowngrade = request.strictQualityCandidates != null
        )
        if (temporaryQuality?.entryId != queueManager.currentId) temporaryQuality = null
        val quality = currentRequestQuality()
        val allowQualityFallback = temporaryQuality == null
        val claimed = if (request.strictQualityCandidates == null && !request.onlineOnly && selected == null &&
            request.startPositionMs == 0L && (manualSelection || switchingTrack)
        ) {
            prefetch.take(queueManager.currentIndex, track, queueManager.currentId, quality, manualSelection)
        } else null
        resolveJob?.cancel()
        clearPreloadedState()
        // 单一通道开新必关旧：清理旧预置项，切不同曲目时立即暂停旧曲目，避免解析期旧进度/自动切歌串台。
        engine.clearUpcoming()
        if (wasPrepared && switchingTrack) {
            engine.pause()
        }
        val safeStartMs = request.startPositionMs.coerceAtLeast(0L)
        live.beginLoad(request.playWhenReady, request.preserveSwitchedFlag, safeStartMs, request.resumeFailurePositionMs)

        _state.update {
            it.copy(
                currentTrack = track,
                queue = queueManager.queue,
                currentIndex = queueManager.currentIndex,
                hasPlayedPrevious = queueManager.hasPlayedPrevious,
                playbackMode = queueManager.playbackMode,
                status = PlaybackStatus.LOADING,
                activeQuality = if (request.preserveSwitchedFlag) it.activeQuality else null,
                isWeakQualityDowngraded = temporaryQuality != null,
                positionMs = request.resumeFailurePositionMs ?: safeStartMs,
                durationMs = track.durationMs,
                isSourceSwitched = live.isCurrentTrackSwitched,
                activeSourcePlatform = live.activeSourcePlatform,
                activeSourceTrack = live.activeSourceTrack,
                error = null
            )
        }
        persistSnapshot(force = true)
        coverEnricher?.onTrackChanged(track)

        engine.showTarget(PlaybackTarget(track, safeStartMs, false, ::resumeCurrentTrack, statusHint = LOADING_TRACK_STATUS))
        engine.updateLoadingStatus(LOADING_TRACK_STATUS)
        val token = requestId
        var resolvedGeneration = scriptGeneration()
        val autoModeName = (pluginSettings?.value?.effectiveAutoSwitchSourceMode
            ?: AutoSwitchSourceMode.PLAYABLE_FIRST).name
        val prior = activeLoadTrace?.takeIf { request.retried && it.reqId == token && !it.finished }
        if (prior != null) finishPendingTrace("RETRY")
        val trace = ActiveLoadTrace(
            reqId = token,
            action = request.action,
            platform = track.platform.id,
            attempt = (prior?.attempt ?: 0) + 1,
            requestStart = prior?.requestStart ?: TimeSource.Monotonic.markNow(),
            reqQuality = quality.lxKey,
            autoMode = autoModeName,
            prefetchHit = claimed != null
        )
        beginTrace(trace)

        fun onResolveFailed(req: LoadRequest, failure: Resolution.Failed) {
            if (activeLoadTrace?.reqId == token) {
                val rMs = trace.startMark.elapsedNow().inWholeMilliseconds
                trace.resolveEndMark = TimeSource.Monotonic.markNow()
                trace.resolveMs = rMs
                logger.playback(
                    TAG,
                    "[PlaybackPerf] event=RESOLVE_DONE scope=FRONT reqId=$token attempt=${trace.attempt} platform=${trace.platform} ok=false resolveMs=$rMs " +
                        "targetType=NONE switched=false srcPlatform=none actualQuality=none " +
                        "durationVerified=false errorKind=${failure.kind.name} budgetExhausted=${failure.exhaustedAggregateRace}"
                )
            }
            val position = live.pendingRestorePositionMs ?: safeStartMs
            val finalFailure = recovery.record(failure)
            val isNetworkFailure = finalFailure.kind == FailureKind.NETWORK_OFFLINE ||
                (networkStatus?.value?.hasConnectivityIssue == true &&
                    (finalFailure.error is AppError.Network || finalFailure.error is AppError.Timeout))
            val skipRetry = failure.exhaustedAggregateRace ||
                finalFailure.kind == FailureKind.NETWORK_OFFLINE ||
                (finalFailure.kind == FailureKind.GLOBAL && isNetworkFailure) ||
                req.strictQualityCandidates != null
            if (finalFailure.kind != FailureKind.MAINTENANCE &&
                !skipRetry &&
                recovery.mayRetry(live.playAfterResolve, req.selected != null)
            ) {
                // 仅自动换源允许跳过已确认的错版或全档无链接原曲。
                val alternativesOnly = req.alternativesOnly || failure.kind == FailureKind.MISMATCH &&
                    req.selected == null && resolver.plugin.begin() != null
                val sameScript = resolvedGeneration == scriptGeneration()
                val tried = if (sameScript) failure.triedVersions else emptySet()
                val skipPrimary = (track.platform to track.id) in tried && req.selected == null && resolver.plugin.begin() != null
                val retry = req.reload(position, retried = true, onlineOnly = true, alternativesOnly = alternativesOnly || skipPrimary)
                loadAndPlayCurrentTrack(if (tried.isEmpty()) retry else retry.copy(triedVersions = tried))
                return
            }
            finishPendingTrace("FAILED")
            live.endResolving()
            if (req.previous != null) {
                engine.updateLoadingStatus(null)
                engine.showTarget(null)
                val previousPlatform = live.rollback?.track?.platform ?: track.platform
                val previousQuality = live.rollback?.target?.let(::targetQualityOf)
                val previousSwitched = req.previous != track.id || previousPlatform != track.platform
                live.rollbackToPrevious(req.previous, switched = previousSwitched, platform = previousPlatform)
                engine.seekTo(position)
                if (live.playAfterResolve) engine.play()
                if (req.strictQualityCandidates != null) {
                    // 弱网临时降级无更低可用音质时静默回滚原音频，仅弹轻提示不挂红底错误条。
                    _state.update {
                        it.copy(
                            status = if (live.playAfterResolve) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                            activeQuality = previousQuality ?: it.activeQuality,
                            isSourceSwitched = live.isCurrentTrackSwitched,
                            activeSourcePlatform = live.activeSourcePlatform,
                            activeSourceTrack = live.activeSourceTrack,
                            sourceSwitchNotice = "暂无可用的更低音质，已保持当前音质",
                            sourceSwitchRevision = it.sourceSwitchRevision + 1L,
                            error = null
                        )
                    }
                } else {
                    val rollbackError = formatSourceSwitchRollbackError(failure.error)
                    _state.update {
                        it.copy(
                            status = if (live.playAfterResolve) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                            activeQuality = previousQuality ?: it.activeQuality,
                            isSourceSwitched = live.isCurrentTrackSwitched,
                            activeSourcePlatform = live.activeSourcePlatform,
                            activeSourceTrack = live.activeSourceTrack,
                            error = rollbackError,
                            errorRevision = it.errorRevision + 1
                        )
                    }
                }
                prefetchNextTrack()
                return
            }
            if (req.selected == null && tryAutoSkipOnError(finalFailure.kind)) return
            restoreOrFail(finalFailure.error, position)
            if (req.selected == null && live.playAfterResolve && _state.value.status == PlaybackStatus.ERROR) {
                if (isNetworkFailure) {
                    armPendingNetworkRecovery(position)
                } else if (isLikelyNetworkError(finalFailure.error)) {
                    recordRecentNetworkError(position)
                }
            }
        }

        fun commitReady(req: LoadRequest, ready: Resolution.Ready) {
            val position = live.pendingRestorePositionMs ?: safeStartMs
            val currentGeneration = scriptGeneration()
            if (!ready.eligible() ||
                ready.target is EnginePlayTarget.Stream && resolvedGeneration != null && resolvedGeneration != currentGeneration
            ) {
                loadAndPlayCurrentTrack(req.reload(position, onlineOnly = false, alternativesOnly = false))
                return
            }
            val switched = ready.track.platform != track.platform || ready.track.id != track.id
            // 始终读取最新队列曲目封面，避免 TrackCoverEnricher 在解析途中先补好的封面被旧闭包覆盖回空白。
            val latestTrack = queueManager.currentTrack?.takeIf { it.id == track.id && it.platform == track.platform } ?: track
            val resolvedCover = latestTrack.coverUrl?.takeIf { it.isNotBlank() } ?: ready.track.coverUrl
            val resource = if (switched) {
                ready.track.copy(coverUrl = resolvedCover, name = latestTrack.name, artist = latestTrack.artist)
            } else {
                ready.track.copy(coverUrl = resolvedCover)
            }
            if (!dispatchToEngine(token, resource, ready.target, position, live.playAfterResolve)) {
                if (ready.target is EnginePlayTarget.Cached && !req.onlineOnly) {
                    loadAndPlayCurrentTrack(req.reload(position, retried = false, onlineOnly = true, alternativesOnly = false))
                } else failPlayback(AppError.PlaybackError("播放器无法接收资源"))
                return
            }
            engine.updateLoadingStatus(null)
            live.commitResource(currentGeneration, ready.copy(track = resource))
            if (!ready.durationVerified && ready.target is EnginePlayTarget.Stream) {
                live.observeUnverifiedDuration(position)
            } else {
                live.confirmDurationVerified()
            }
            val actualQuality = targetQualityOf(ready.target)
            if (activeLoadTrace?.reqId == token) {
                val rMs = trace.startMark.elapsedNow().inWholeMilliseconds
                trace.resolveEndMark = TimeSource.Monotonic.markNow()
                trace.resolveMs = rMs
                trace.srcPlatform = resource.platform.id
                trace.actualQuality = actualQuality.lxKey
                trace.targetType = when {
                    resource.isLocalTrack -> "LOCAL"
                    ready.target is EnginePlayTarget.Cached -> "CACHED"
                    else -> "STREAM"
                }
                trace.switched = switched
                trace.durationVerified = ready.durationVerified
                logger.playback(
                    TAG,
                    "[PlaybackPerf] event=RESOLVE_DONE scope=FRONT reqId=$token attempt=${trace.attempt} platform=${trace.platform} ok=true resolveMs=$rMs " +
                        "targetType=${trace.targetType} switched=$switched srcPlatform=${trace.srcPlatform} " +
                        "actualQuality=${trace.actualQuality} durationVerified=${ready.durationVerified} errorKind=NONE error=NONE"
                )
            }
            recordActiveCacheMetadata(
                resource = resource,
                quality = actualQuality,
                durationMs = ready.duration?.takeIf { ready.durationVerified && it > 0L },
                originTrack = latestTrack.takeIf { switched }
            )
            rememberSwitchedSourceIfNeeded(
                original = latestTrack,
                resource = resource,
                isManual = req.isManualSwitch,
                durationVerified = ready.durationVerified
            )
            val isDowngradeSuccess = req.strictQualityCandidates != null
            if (isDowngradeSuccess) {
                temporaryQuality = queueManager.currentId?.let { TemporaryQuality(it, actualQuality) }
            }
            if (switched) {
                live.markSourceSwitched(true, ready.track.platform, sourceTrack = ready.track)
                val currentInQueue = queueManager.currentTrack
                val fallbackCover = ready.track.coverUrl?.trim()?.takeIf { it.isNotEmpty() }
                if (currentInQueue != null && currentInQueue.coverUrl.isNullOrBlank() && fallbackCover != null) {
                    // 原曲无封面时借用换源命中的封面作为即时兜底，消除通知栏有图而播放页空白的分裂；
                    // 标记 coverResolvedByRepository = true 以便后续仍可按原平台刷新封面。
                    queueManager.updateCurrentTrack(
                        currentInQueue.copy(coverUrl = fallbackCover, coverResolvedByRepository = true)
                    )
                }
                val notice = if (isDowngradeSuccess) {
                    "已为当前曲目切换至${actualQuality.displayName}，不影响默认偏好"
                } else {
                    "已换源至 ${ready.track.platform.displayName}"
                }
                _state.update {
                    it.copy(
                        currentTrack = queueManager.currentTrack,
                        queue = queueManager.queue,
                        activeQuality = actualQuality,
                        isWeakQualityDowngraded = temporaryQuality != null,
                        isSourceSwitched = true,
                        activeSourcePlatform = ready.track.platform,
                        activeSourceTrack = ready.track,
                        sourceSwitchNotice = notice,
                        sourceSwitchRevision = it.sourceSwitchRevision + 1L
                    )
                }
            } else {
                live.markSourceSwitched(false, ready.track.platform, sourceTrack = null)
                _state.update {
                    it.copy(
                        activeQuality = actualQuality,
                        isWeakQualityDowngraded = temporaryQuality != null,
                        isSourceSwitched = false,
                        activeSourcePlatform = ready.track.platform,
                        activeSourceTrack = null,
                        sourceSwitchNotice = if (isDowngradeSuccess) {
                            "已为当前曲目切换至${actualQuality.displayName}，不影响默认偏好"
                        } else {
                            it.sourceSwitchNotice
                        },
                        sourceSwitchRevision = it.sourceSwitchRevision + if (isDowngradeSuccess) 1L else 0L
                    )
                }
            }
            persistSnapshot(force = true)
            prefetchNextTrack()
        }

        resolveJob = scope.launch(PlaybackLogContext(token, background = false)) {
            var effectiveOnlineOnly = request.onlineOnly
            var effectiveAlternativesOnly = request.alternativesOnly
            var effectiveExcludedPlatforms = request.excludedPlatforms
            var effectiveSelected = selected ?: track
            request.cacheToEvict?.let { target ->
                val fallbackTrack = request.completeCacheFallbackTrack
                val hasCompleteValidCache = if (fallbackTrack != null && audioCacheManager != null) {
                    withTimeoutOrNull(1_500L) {
                        runCatching {
                            if (audioCacheManager.isTrackFullyCached(target.trackId, target.platformId, target.qualityKey)) {
                                val measured = audioCacheManager.cachedDurationMs(
                                    target.trackId,
                                    target.platformId,
                                    target.qualityKey
                                )
                                measured != null && !TrialClipDetector.isTrialClip(measured, track.durationMs)
                            } else {
                                false
                            }
                        }.getOrDefault(false)
                    } == true
                } else {
                    false
                }
                if (hasCompleteValidCache && fallbackTrack != null) {
                    // 直链过期（403）但本地已有完整有效缓存：保留缓存并直接走本地缓存通道秒播。
                    effectiveOnlineOnly = false
                    effectiveAlternativesOnly = false
                    effectiveExcludedPlatforms = emptySet()
                    effectiveSelected = fallbackTrack
                } else {
                    withTimeoutOrNull(1_000L) {
                        runCatching {
                            audioCacheManager?.evictTrackCache(target.trackId, target.platformId, target.qualityKey)
                        }
                    }
                }
            }
            val readyNext = claimed?.await()?.takeIf { it.eligible() }
            trace.prefetchHit = readyNext != null
            val result = readyNext ?: resolver.resolve(track, quality, auto = selected == null && effectiveSelected == track,
                selected = effectiveSelected, onlineOnly = effectiveOnlineOnly, alternativesOnly = effectiveAlternativesOnly,
                position = { live.pendingRestorePositionMs ?: safeStartMs },
                excludedPlatforms = effectiveExcludedPlatforms,
                triedVersions = request.triedVersions,
                allowQualityFallback = allowQualityFallback,
                preferExactCacheQuality = request.preferExactCacheQuality,
                strictQualityCandidates = request.strictQualityCandidates ?: request.fallbackQualityCandidates,
                onLoadingStatus = { status -> engine.updateLoadingStatus(status) },
                onScriptReadyGeneration = { gen -> if (gen != null) resolvedGeneration = gen })
            ensureActive()
            session.dispatch {
                if (token != requestId) return@dispatch
                val position = live.pendingRestorePositionMs ?: safeStartMs
                // 在途请求跨网或策略变化后，沿用最新断点和播放意图，禁止旧网络流进入引擎。
                if (request.strictQualityCandidates == null &&
                    request.fallbackQualityCandidates == null &&
                    quality != currentRequestQuality() &&
                    networkStatus?.value?.isOnline == true
                ) {
                    loadAndPlayCurrentTrack(request.reload(position, preserveSwitchedFlag = request.preserveSwitchedFlag))
                    return@dispatch
                }
                val failure = when {
                    result is Resolution.Failed -> result
                    result is Resolution.Ready && result.duration != null && position >= result.duration ->
                        Resolution.Failed(AppError.PlaybackError("当前位置超出可播放范围"), FailureKind.UNKNOWN_DURATION)
                    else -> null
                }
                if (failure != null) onResolveFailed(request, failure) else commitReady(request, result as Resolution.Ready)
            }
        }.also { job -> job.invokeOnCompletion { claimed?.cancel() } }
    }

    private fun restoreOrFail(error: AppError, position: Long) {
        val previous = live.takeRollback()
        val wasQualityDowngrade = live.consumeQualityDowngradeRollback()
        if (wasQualityDowngrade) temporaryQuality = null
        if ((live.manualSelection != null || wasQualityDowngrade) &&
            previous != null && (previous.duration == null || position < previous.duration)
        ) {
            live.beginRollback(position, clearManualSelection = !wasQualityDowngrade)
            if (dispatchToEngine(requestId, previous.track, previous.target, position, live.playAfterResolve)) {
                val currentTrack = queueManager.currentTrack
                val previousSwitched = previous.track.id != currentTrack?.id || previous.track.platform != currentTrack.platform
                val previousQuality = targetQualityOf(previous.target)
                live.rollbackResource(previous, switched = previousSwitched)
                if (wasQualityDowngrade) {
                    _state.update {
                        it.copy(
                            status = if (live.playAfterResolve) PlaybackStatus.BUFFERING else PlaybackStatus.PAUSED,
                            activeQuality = previousQuality,
                            isWeakQualityDowngraded = false,
                            isSourceSwitched = live.isCurrentTrackSwitched,
                            activeSourcePlatform = live.activeSourcePlatform,
                            activeSourceTrack = live.activeSourceTrack,
                            sourceSwitchNotice = "较低音质解码失败，已恢复原音质播放",
                            sourceSwitchRevision = it.sourceSwitchRevision + 1L,
                            error = null
                        )
                    }
                } else {
                    val rollbackError = formatSourceSwitchRollbackError(error)
                    _state.update {
                        it.copy(
                            status = if (live.playAfterResolve) PlaybackStatus.BUFFERING else PlaybackStatus.PAUSED,
                            activeQuality = previousQuality,
                            isSourceSwitched = live.isCurrentTrackSwitched,
                            activeSourcePlatform = live.activeSourcePlatform,
                            activeSourceTrack = live.activeSourceTrack,
                            error = rollbackError,
                            errorRevision = it.errorRevision + 1
                        )
                    }
                }
                prefetchNextTrack()
                return
            }
        }
        failPlayback(error)
    }

    private fun formatSourceSwitchRollbackError(cause: AppError): AppError {
        val reason = cause.message
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            ?.removePrefix("Error:")
            ?.trim()
            .orEmpty()
        val message = if (reason.isNotEmpty() && !reason.contains("已恢复原音源")) {
            "换源失败（$reason），已恢复原音源播放"
        } else {
            "换源失败，已恢复原音源播放"
        }
        return AppError.PlaybackError(message, cause.cause)
    }

    private fun refineRuntimeErrorWithNetwork(error: AppError, status: NetworkStatus?): AppError {
        val current = status ?: return error
        return when (current.availability) {
            NetworkAvailability.OFFLINE -> AppError.Network(OFFLINE_INTERRUPTED_MESSAGE, cause = error.cause)
            NetworkAvailability.CAPTIVE_PORTAL -> AppError.Network(CAPTIVE_PORTAL_INTERRUPTED_MESSAGE, cause = error.cause)
            NetworkAvailability.NO_INTERNET -> AppError.Network(NO_INTERNET_INTERRUPTED_MESSAGE, cause = error.cause)
            NetworkAvailability.ONLINE -> error
        }
    }

    private fun failPlayback(error: AppError, preservePositionMs: Long? = null) {
        finishPendingTrace("ENGINE_FAILED")
        // 保留断点意图：用户通过 play() 或 resumeCurrentTrack() 重试时均从同一位置重新装载。
        live.invalidateActive()
        if (preservePositionMs != null) {
            live.retainPositionOnFailure(preservePositionMs)
        }
        engine.updateLoadingStatus(null)
        engine.stop()
        val displayPosition = preservePositionMs?.coerceAtLeast(0L) ?: _state.value.positionMs
        queueManager.currentTrack?.let { engine.showTarget(PlaybackTarget(it, displayPosition, true, ::resumeCurrentTrack)) }
        _state.update {
            it.copy(
                status = PlaybackStatus.ERROR,
                positionMs = displayPosition,
                error = error,
                errorRevision = it.errorRevision + 1
            )
        }
        persistSnapshot(force = true)
    }

    /** 防线 3：L2 时长未知放行且 Media3 仍未确认时长合格时，听不满 10 秒即切歌则静默清理缓存，不反向换源。 */
    private fun evictUnverifiedIfShortListened() {
        if (!live.isUnverifiedDuration) return
        if (live.unverifiedListenedMs >= UNVERIFIED_KEEP_CACHE_MIN_LISTEN_MS) return
        val active = live.activeResource ?: return
        val stream = active.target as? EnginePlayTarget.Stream ?: return
        val activeTrack = active.track
        invalidateUrl(activeTrack)
        _state.value.currentTrack?.let { current ->
            if (current.id != activeTrack.id || current.platform != activeTrack.platform) {
                invalidateUrl(current)
            }
        }
        audioCacheManager?.let { cache ->
            scope.launch {
                runCatching {
                    cache.evictTrackCache(activeTrack.id, activeTrack.platform.id, stream.resolvedUrl.quality.lxKey)
                }
            }
        }
        live.confirmDurationVerified()
    }

    private fun tryHandleDurationMismatch(engineState: PlayerEngineState): Boolean {
        val track = queueManager.currentTrack ?: return false
        if (engineState.durationMs <= 0L || live.checkedDurationMs == engineState.durationMs) return false
        live.markDurationChecked(engineState.durationMs)
        if (!TrialClipDetector.isTrialClip(engineState.durationMs, track.durationMs, smartSkipDiffThresholdMs)) {
            // Media3 已确认真实时长合格，解除 L2 未验证观察期（此后即使 10 秒内切歌也保留缓存）。
            val wasUnverified = live.isUnverifiedDuration
            live.confirmDurationVerified()
            val active = live.activeResource
            if (active != null && (wasUnverified || active.duration == null)) {
                recordActiveCacheMetadata(
                    resource = active.track,
                    quality = targetQualityOf(active.target),
                    durationMs = engineState.durationMs,
                    originTrack = track.takeIf { active.track.id != track.id || active.track.platform != track.platform }
                )
                if (wasUnverified) {
                    val isManual = live.manualSelection?.let {
                        it.id == active.track.id && it.platform == active.track.platform
                    } == true
                    rememberSwitchedSourceIfNeeded(
                        original = track,
                        resource = active.track,
                        isManual = isManual,
                        durationVerified = true
                    )
                }
            }
            return false
        }
        handleDetectedTrialClip(track, engineState.positionMs)
        return true
    }

    private fun handleDetectedTrialClip(track: Track, positionMs: Long) {
        engine.pause()
        live.confirmDurationVerified()
        // 流式起播期间探测失败时会边播边写缓存；确认试听片段后立即失效直链并淘汰脏分片，避免下次命中坏缓存。
        val activeTrack = live.activeResource?.track ?: track
        val activeQuality = when (val target = live.activeResource?.target) {
            is EnginePlayTarget.Stream -> target.resolvedUrl.quality
            is EnginePlayTarget.Cached -> target.quality
            null -> _state.value.currentQuality
        }
        live.excludePlatform(activeTrack.platform)
        invalidateUrl(activeTrack)
        if (activeTrack.id != track.id || activeTrack.platform != track.platform) {
            invalidateUrl(track)
        }
        audioCacheManager?.let { cache ->
            scope.launch {
                runCatching {
                    cache.evictTrackCache(activeTrack.id, activeTrack.platform.id, activeQuality.lxKey)
                }
            }
        }
        val error = AppError.PlaybackError("音频时长不符合要求")
        recovery.record(Resolution.Failed(error, FailureKind.MISMATCH))
        val hasAutoSwitch = live.manualSelection == null && resolver.plugin.begin() != null
        val canSwitchMorePlatforms = hasAutoSwitch && live.playAfterResolve && live.excludedPlatforms.size < 3
        if (recovery.mayRetry(live.playAfterResolve, live.manualSelection != null) || canSwitchMorePlatforms) {
            loadAndPlayCurrentTrack(LoadRequest(
                startPositionMs = positionMs,
                playWhenReady = live.playAfterResolve,
                resumeFailurePositionMs = live.resumePositionUntilPlaying,
                selected = live.manualSelection,
                retried = true,
                onlineOnly = true,
                alternativesOnly = hasAutoSwitch,
                excludedPlatforms = live.excludedPlatforms
            ))
        } else if (live.manualSelection != null || !tryAutoSkipOnError(FailureKind.MISMATCH)) {
            restoreOrFail(error, positionMs)
        }
    }

    private fun rememberSwitchedSourceIfNeeded(
        original: Track,
        resource: Track,
        isManual: Boolean,
        durationVerified: Boolean
    ) {
        val callback = onSwitchSourceSucceeded ?: return
        if (!durationVerified) return
        if (original.isLocalTrack || resource.isLocalTrack) return
        if (original.id == resource.id && original.platform == resource.platform) return
        scope.launch {
            try {
                callback(original, resource, isManual)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // 异源记忆落盘失败不影响正常播放
            }
        }
    }

    private fun recordActiveCacheMetadata(
        resource: Track,
        quality: AudioQuality,
        durationMs: Long?,
        originTrack: Track?
    ) {
        val cache = audioCacheManager ?: return
        val effectiveOrigin = originTrack?.takeIf { it.id != resource.id || it.platform != resource.platform }
        val safeDuration = durationMs?.takeIf { it > 0L }
        scope.launch {
            runCatching {
                cache.recordTrackMetadata(
                    track = resource,
                    qualityKey = quality.lxKey,
                    durationMs = safeDuration,
                    originTrack = effectiveOrigin
                )
            }
        }
    }

    private fun tryAutoSkipOnError(reason: FailureKind = FailureKind.UNAVAILABLE): Boolean {
        if (!recovery.mayAdvance(queueManager.currentId ?: return false, reason, live.playAfterResolve, stopAfterCurrent,
                restoring = live.resumePositionUntilPlaying != null)
        ) return false
        val next = queueManager.nextAfterFailure(recovery.failedEntries, prefetch.plan?.index) ?: return false
        queueManager.selectIndex(next)
        loadAndPlayCurrentTrack(LoadRequest(startPositionMs = 0L, playWhenReady = true))
        return true
    }

    /**
     * 若复用的在线资源在当前已完整落盘且通过试听时长校验，则直接升级为纯本地缓存目标，避免复用即将过期的直链。
     */
    private suspend fun upgradeReusableToCachedIfAvailable(ready: Resolution.Ready): Resolution.Ready {
        val streamTarget = ready.target as? EnginePlayTarget.Stream ?: return ready
        if (!ready.durationVerified) return ready
        val cache = audioCacheManager ?: return ready
        val quality = streamTarget.resolvedUrl.quality
        val track = ready.track
        val isCached = runCatching {
            withTimeoutOrNull(1_000L) {
                cache.isTrackFullyCached(track.id, track.platform.id, quality.lxKey)
            } == true
        }.getOrDefault(false)
        if (!isCached) return ready
        val measured = runCatching {
            withTimeoutOrNull(1_000L) {
                cache.cachedDurationMs(track.id, track.platform.id, quality.lxKey)
            }
        }.getOrNull() ?: return ready
        val nominalDuration = queueManager.currentTrack?.durationMs?.takeIf { it > 0L } ?: track.durationMs
        if (TrialClipDetector.isTrialClip(measured, nominalDuration)) return ready
        return ready.copy(
            target = EnginePlayTarget.Cached(quality),
            duration = measured,
            durationVerified = true
        )
    }

    /**
     * 预解析并按播放模式把下一首预置到播放器队列，使自动切歌不经过 IDLE。
     */
    private fun prefetchNextTrack(planned: Int? = null) {
        if (live.waitingForTransition || stopAfterCurrent || prefetch.plan != null) return
        if (queueManager.queue.size <= 1 && queueManager.playbackMode != PlaybackMode.REPEAT_ONE) return
        val targetQuality = effectiveRequestQuality()
        val index = planned ?: queueManager.nextIndex(fromAutoEnd = true) ?: return
        val track = queueManager.queue.getOrNull(index) ?: return
        val id = queueManager.idAt(index) ?: return
        val repeat = index == queueManager.currentIndex
        if (repeat && live.activeResource == null) return
        val net = networkStatus?.value
        // 离线或弱网下跳过下一首网络预取（单曲循环复用当前资源不受影响），恢复联网或退出弱网后再按需补预取。
        if (!repeat && net != null && (net.isOffline || net.isWeakNetwork)) {
            prefetchDeferredByNetwork = true
            return
        }
        prefetchDeferredByNetwork = false
        val prefetchId = ++prefetchSequence
        prefetch.schedule(index, track, id, targetQuality, session, resolve = {
            val prefetchMark = TimeSource.Monotonic.markNow()
            // 复用资源时优先升级为本地完整缓存，防止重复走网络或直链 Token 过期。
            if (repeat) reusableResource()?.let { return@schedule upgradeReusableToCachedIfAvailable(it) }
            var resolvedGeneration = scriptGeneration()
            val resolved = withContext(PlaybackLogContext(prefetchId, background = true)) {
                resolver.resolve(
                    track,
                    targetQuality,
                    auto = true,
                    onScriptReadyGeneration = { gen -> if (gen != null) resolvedGeneration = gen }
                ) as? Resolution.Ready
            }
            val pMs = prefetchMark.elapsedNow().inWholeMilliseconds
            if (resolved != null) {
                val pTarget = when (resolved.target) {
                    is EnginePlayTarget.Cached -> "CACHED"
                    is EnginePlayTarget.Stream -> "STREAM"
                }
                val pQuality = targetQualityOf(resolved.target).lxKey
                val pSwitched = resolved.track.platform != track.platform || resolved.track.id != track.id
                logger.playback(
                    TAG,
                    "[PlaybackPerf] event=PREFETCH_DONE scope=PREFETCH prefetchId=$prefetchId platform=${track.platform.id} " +
                        "reqQuality=${targetQuality.lxKey} ok=true ms=$pMs targetType=$pTarget " +
                        "switched=$pSwitched srcPlatform=${resolved.track.platform.id} actualQuality=$pQuality"
                )
            } else {
                logger.playback(
                    TAG,
                    "[PlaybackPerf] event=PREFETCH_DONE scope=PREFETCH prefetchId=$prefetchId platform=${track.platform.id} " +
                        "reqQuality=${targetQuality.lxKey} ok=false ms=$pMs targetType=NONE switched=false srcPlatform=none actualQuality=none"
                )
            }
            resolved?.copy(eligible = {
                resolved.eligible() && (resolved.target is EnginePlayTarget.Cached || resolvedGeneration == scriptGeneration())
            })
        }) { ready ->
            val resource = ready.track.copy(name = track.name, artist = track.artist,
                coverUrl = track.coverUrl ?: ready.track.coverUrl)
            val accepted = when (val target = ready.target) {
                is EnginePlayTarget.Cached -> engine.appendCachedToPlaylist(resource, target.quality)
                is EnginePlayTarget.Stream -> engine.appendToPlaylist(resource, target.resolvedUrl)
            }
            if (accepted) prefetch.plan?.instance = engine.appendedInstance
            resource.takeIf { accepted }
        }
    }

    private fun syncQueueSnapshot() {
        _state.update {
            it.copy(
                queue = queueManager.queue,
                currentIndex = queueManager.currentIndex,
                hasPlayedPrevious = queueManager.hasPlayedPrevious,
                currentTrack = queueManager.currentTrack,
                playbackMode = queueManager.playbackMode
            )
        }
    }

    private fun persistSnapshot(force: Boolean) {
        val callback = onSaveSnapshot ?: return
        if (!force) return
        callback(captureSnapshot())
    }
}
