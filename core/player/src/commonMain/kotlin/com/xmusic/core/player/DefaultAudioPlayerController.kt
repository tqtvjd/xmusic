package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackSnapshot
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "DefaultAudioPlayerCtrl"
/** 默认智能跳过时长差异阈值（毫秒）：实际播放时长与标称时长相差达到 30 秒时自动跳过。 */
const val DEFAULT_SMART_SKIP_DURATION_DIFF_MS: Long = 30_000L

/**
 * 跨平台默认播控协调器：联动队列状态机、链接解析器、本地缓存兜底、进度快照与底层音频引擎。
 */
class DefaultAudioPlayerController(
    urlResolver: PlayUrlResolver,
    private val engine: AudioPlayerEngine,
    private val scope: CoroutineScope,
    private val queueManager: PlaybackQueueManager = PlaybackQueueManager(),
    private val logger: AppLogger = NoOpAppLogger,
    audioCacheManager: AudioCacheManager? = null,
    private val onSaveSnapshot: ((PlaybackSnapshot) -> Unit)? = null,
    isAutoSwitchSourceEnabled: () -> Boolean = { false },
    fallbackProvider: TrackSourceFallbackProvider? = null,
    durationProber: AudioDurationProber? = null,
    platformPriorityTracker: PlatformPriorityTracker = PlatformPriorityTracker(),
    isSmartSkipEnabled: () -> Boolean = { false },
    private val smartSkipDiffThresholdMs: Long = DEFAULT_SMART_SKIP_DURATION_DIFF_MS,
    prefetchDelayMs: Long = 0L,
    invalidateUrl: (Track) -> Unit = {},
    pluginSettings: StateFlow<com.xmusic.core.model.PlaybackPreferences>? = null,
    private val scriptGeneration: () -> Long? = { null },
    scriptChanges: kotlinx.coroutines.flow.Flow<Long?>? = null
) : AudioPlayerController {

    private val session = PlaybackCoordinator()
    private var playbackRound = 0L
    private var observedInstance = 0L
    private var observedSeek = 0L
    private var waitingForTransition = false
    private val actionsJob: Job
    private var transitionTimeout: Job? = null
    private val stateJob: Job
    private fun bindEnd(requireEnded: Boolean = false) {
        val round = ++playbackRound
        engine.setOnTrackEndedListener {
            session.dispatch {
                if (round != playbackRound || isResolving || !hasPreparedCurrentTrack || waitingForTransition) return@dispatch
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
    private var isResolving: Boolean = false
    private var playAfterResolve = true
    private var hasPreparedCurrentTrack: Boolean = false
    /** 当前已交付或预期交付底层引擎的唯一曲目 ID，用于丢弃旧曲目残留回调。 */
    private var activeEngineMediaId: String? = null
    private var pendingRestorePositionMs: Long? = null
    private var resumePositionUntilPlaying: Long? = null
    private val recovery = RecoveryPolicy(SmartSkipPlugin {
        pluginSettings?.value?.smartSkipDurationMismatch ?: isSmartSkipEnabled()
    })
    private var manualSelection: Track? = null
    private var previousResource: String? = null
    private var activeResource: Resolution.Ready? = null
    private var activeGeneration: Long? = null
    private var rollback: Resolution.Ready? = null
    private val resolver = TrackResolver(urlResolver, audioCacheManager, durationProber, fallbackProvider,
        platformPriorityTracker, { pluginSettings?.value?.autoSwitchSource ?: isAutoSwitchSourceEnabled() }, invalidateUrl)

    /** 同步捕获开关的每条边沿，业务逻辑始终交回会话线程。 */
    private val settingsJob = pluginSettings?.let { settings ->
        scope.launch(kotlinx.coroutines.Dispatchers.Unconfined) {
            var enabled = settings.value.autoSwitchSource
            settings.collect { prefs ->
                val next = prefs.autoSwitchSource
                if (enabled != next) {
                    enabled = next
                    scope.launch {
                        session.dispatch {
                            if (next) resolver.plugin.enable() else {
                                resolver.plugin.disable()
                                val plan = prefetch.plan
                                if (plan?.ready?.eligible?.invoke() == false) refreshPlan(plan.index)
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

    private fun refreshPlan(index: Int) {
        // 偏好事件到达前引擎可能已经推进。只有实际窗口相符时才保留这次切入。
        val actual = engine.engineState.value
        prefetch.plan?.let { plan ->
            if (plan.instance > 0 && actual.mediaId?.let { plan.matches(it, actual.instance) } == true) {
                handleEngineMediaItemChanged(actual.mediaId, naturallyEnded = !waitingForTransition)
                return
            }
            plan.invalidated = true
        }
        if (waitingForTransition) {
            loadAndPlayCurrentTrack(_state.value.positionMs, playAfterResolve)
            return
        }
        clearPreloadedState(queueEdited = true)
        engine.clearUpcoming()
        if (hasPreparedCurrentTrack && !isResolving) prefetchNextTrack(_state.value.currentQuality, index)
    }

    private var hasHandledCurrentError: Boolean = false
    private var checkedDurationMs: Long? = null
    private var isCurrentTrackSwitched: Boolean = false
    private var stopAfterCurrent = false
    private var prefetchAfterSystemResume = false
    private var onNaturalTrackEnded: (() -> Boolean)? = null

    init {
        bindEnd()
        engine.setOnMediaItemChangedListener { id, natural ->
            session.dispatch { handleEngineMediaItemChanged(id, natural) }
        }
        engine.registerControls(SessionControls({ state.value.actions() }, ::resumeCurrentTrack, ::pause, ::seekTo))
        actionsJob = scope.launch {
            state.map { it.actions() }.distinctUntilChanged().collect { engine.refreshActions() }
        }
        engine.setOnTransportActionsListener(
            onNext = ::skipToNext,
            onPrevious = ::skipToPrevious,
            onStop = ::pause
        )
        engine.setOnSessionReconnectedListener {
            session.dispatch {
                if (isResolving || !hasPreparedCurrentTrack) return@dispatch
                val track = queueManager.currentTrack ?: return@dispatch
                val wasPlaying = _state.value.status == PlaybackStatus.PLAYING ||
                    _state.value.status == PlaybackStatus.BUFFERING
                logger.d(TAG, "播放服务重连，重建当前曲目: ${track.name}")
                loadAndPlayCurrentTrack(
                    startPositionMs = if (resumePositionUntilPlaying != null) {
                        pendingRestorePositionMs ?: _state.value.positionMs
                    } else {
                        _state.value.positionMs
                    },
                    playWhenReady = wasPlaying,
                    selected = manualSelection,
                    resumeFailurePositionMs = resumePositionUntilPlaying
                )
            }
        }

        stateJob = scope.launch {
            engine.engineState.collect { engineState ->
                session.dispatch { onEngineState(engineState) }
            }
        }
    }

    private fun onEngineState(engineState: PlayerEngineState) {
        if (!hasPreparedCurrentTrack && !isResolving && _state.value.status == PlaybackStatus.ENDED) return
        val expectedMediaId = activeEngineMediaId ?: _state.value.currentTrack?.id
        if (!hasPreparedCurrentTrack && !isResolving && _state.value.status == PlaybackStatus.ERROR) return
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
        if (waitingForTransition || systemLookup != null || delivery != null) return
        val wasPlaying = _state.value.status == PlaybackStatus.PLAYING
        val resumePosition = resumePositionUntilPlaying
        _state.update { current ->
            val currentTrackId = activeEngineMediaId ?: current.currentTrack?.id
            if (engineState.mediaId != null &&
                currentTrackId != null &&
                engineState.mediaId != currentTrackId
            ) {
                return@update current
            }
            // 解析失败后引擎可能迟到地报告停止，仍需保留本次失败供重试。
            if (!isResolving && !hasPreparedCurrentTrack && current.error != null &&
                engineState.status == PlaybackStatus.IDLE
            ) return@update current
            val status = when {
                isResolving -> PlaybackStatus.LOADING
                !hasPreparedCurrentTrack &&
                    queueManager.currentTrack != null &&
                    engineState.status == PlaybackStatus.IDLE -> PlaybackStatus.PAUSED
                else -> engineState.status
            }
            val duration = if (engineState.durationMs > 0L) {
                engineState.durationMs
            } else {
                current.currentTrack?.durationMs ?: 0L
            }
            val rawPending = pendingRestorePositionMs
            val position = when {
                resumePosition != null && engineState.status != PlaybackStatus.PLAYING -> resumePosition
                isResolving -> rawPending ?: 0L
                rawPending != null -> {
                    val engineSeekReady = (engineState.status == PlaybackStatus.PLAYING ||
                        (engineState.status == PlaybackStatus.PAUSED && hasPreparedCurrentTrack)) &&
                        engineState.positionMs > 0L
                    if (engineSeekReady) {
                        pendingRestorePositionMs = null
                        engineState.positionMs
                    } else {
                        rawPending
                    }
                }
                else -> engineState.positionMs
            }
            val error = when {
                isResolving -> null
                engineState.error != null -> engineState.error
                current.status != PlaybackStatus.ERROR -> current.error
                else -> null
            }
            val newError = error != null && error != current.error
            current.copy(
                status = status,
                positionMs = position,
                durationMs = duration,
                error = error,
                errorRevision = current.errorRevision + if (newError) 1 else 0
            )
        }
        if (hasPreparedCurrentTrack && !isResolving &&
            engineState.status == PlaybackStatus.PLAYING &&
            tryHandleDurationMismatch(engineState)
        ) {
            return
        }
        if (hasPreparedCurrentTrack && engineState.status == PlaybackStatus.PLAYING) {
            queueManager.markPlaying()
            resumePositionUntilPlaying = null
            if (prefetchAfterSystemResume) {
                prefetchAfterSystemResume = false
                prefetchNextTrack(_state.value.currentQuality)
            }
            if (engineState.durationMs > 0L) recovery.reset()
        } else if (hasPreparedCurrentTrack && wasPlaying && engineState.status == PlaybackStatus.PAUSED) {
            // 系统暂停和焦点抢占可能绕过应用播控入口，及时保存实际暂停断点。
            persistSnapshot(force = true)
        } else if (hasPreparedCurrentTrack &&
            engineState.status == PlaybackStatus.ERROR &&
            !hasHandledCurrentError
        ) {
            hasHandledCurrentError = true
            if (recovery.mayRetry(playAfterResolve, manualSelection != null)) {
                loadAndPlayCurrentTrack(pendingRestorePositionMs ?: resumePosition ?: engineState.positionMs,
                    playAfterResolve, resumePosition, selected = manualSelection, retried = true, onlineOnly = true)
            } else if (manualSelection != null) {
                restoreOrFail(engineState.error ?: AppError.PlaybackError("手选来源解码失败"), engineState.positionMs)
            } else if (resumePosition != null) {
                // 准备或恢复解码失败后，下次仍需从同一断点重新装载。
                hasPreparedCurrentTrack = false
                pendingRestorePositionMs = pendingRestorePositionMs ?: resumePosition
                persistSnapshot(force = true)
            } else {
                val error = engineState.error ?: AppError.PlaybackError("播放器装载失败")
                val reason = recovery.record(Resolution.Failed(error)).kind
                if (!tryAutoSkipOnError(reason)) failPlayback(error)
            }
        }
    }

    override fun playTrack(track: Track, queue: List<Track>) {
        val targetQueue = queue.ifEmpty { listOf(track) }
        val startIndex = targetQueue.indexOfFirst { it === track }.takeIf { it >= 0 }
            ?: targetQueue.indexOfFirst { it.id == track.id && it.platform == track.platform }.coerceAtLeast(0)
        playQueue(targetQueue, startIndex)
    }

    override fun playQueue(queue: List<Track>, startIndex: Int) = session.dispatch {
        if (queue.isEmpty()) {
            clearQueue()
            return@dispatch
        }
        recovery.reset()
        queueManager.setQueue(queue, startIndex)
        loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
    }

    override fun togglePlayPause() {
        if (_state.value.status == PlaybackStatus.PLAYING) pause() else resumeCurrentTrack()
    }

    override fun play() = session.dispatch {
        if (_state.value.status == PlaybackStatus.ENDED) {
            resumeCurrentTrack()
            return@dispatch
        }
        if (isResolving || systemLookup != null || delivery != null || waitingForTransition) return@dispatch
        playAfterResolve = true
        resumePositionUntilPlaying = null
        if (!hasPreparedCurrentTrack && queueManager.currentTrack != null) {
            loadAndPlayCurrentTrack(
                startPositionMs = pendingRestorePositionMs ?: 0L,
                playWhenReady = true
            )
        } else {
            engine.play()
        }
    }

    override fun resumeCurrentTrack() = session.dispatch {
        if (queueManager.currentTrack == null) return@dispatch
        val current = _state.value
        when (current.status) {
            PlaybackStatus.PLAYING, PlaybackStatus.BUFFERING, PlaybackStatus.LOADING -> return@dispatch
            else -> Unit
        }
        val position = pendingRestorePositionMs ?: current.positionMs
        if (current.status == PlaybackStatus.ERROR) recovery.reset()
        playAfterResolve = true
        val failurePosition = if (current.status == PlaybackStatus.ENDED) 0L else resumePositionUntilPlaying ?: current.positionMs
        if (!hasPreparedCurrentTrack || current.status == PlaybackStatus.ERROR ||
            current.status == PlaybackStatus.ENDED
        ) {
            loadAndPlayCurrentTrack(
                startPositionMs = if (current.status == PlaybackStatus.ENDED) 0L else position,
                playWhenReady = true,
                resumeFailurePositionMs = failurePosition
            )
        } else {
            requestId++
            resumePositionUntilPlaying = failurePosition
            engine.play()
        }
    }

    override fun cancelPendingPlayback() = cancelStart(null)

    override fun onStartTimeout(owner: Long) = cancelStart(owner)

    private fun cancelStart(timeoutOwner: Long?) = session.dispatch {
        if (timeoutOwner != null && timeoutOwner != requestId) return@dispatch
        cancelSystemLookup()
        waitingForTransition = false
        if (_state.value.status == PlaybackStatus.PLAYING) return@dispatch
        requestId++
        val position = resumePositionUntilPlaying ?: _state.value.positionMs
        resolveJob?.cancel()
        clearPreloadedState()
        isResolving = false
        playAfterResolve = false
        hasPreparedCurrentTrack = false
        activeEngineMediaId = null
        resumePositionUntilPlaying = null
        pendingRestorePositionMs = position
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
        cancelSystemLookup()
        playAfterResolve = false
        engine.pause()
        persistSnapshot(force = true)
    }

    override fun setStopAfterCurrent(enabled: Boolean) = session.dispatch {
        if (enabled == stopAfterCurrent) return@dispatch
        stopAfterCurrent = enabled
        if (waitingForTransition) return@dispatch
        if (enabled) {
            clearPreloadedState(queueEdited = true)
            engine.clearUpcoming()
        } else if (hasPreparedCurrentTrack) {
            prefetchNextTrack(_state.value.currentQuality)
        }
    }

    override fun setOnNaturalTrackEndedListener(listener: () -> Boolean) {
        onNaturalTrackEnded = listener
    }

    override fun skipToNext() = session.dispatch {
        if (queueManager.queue.size <= 1) return@dispatch
        val next = nextTargetIndex() ?: return@dispatch
        logger.d(TAG, "队列下一首：索引 ${queueManager.currentIndex} -> $next，状态 ${state.value.status}")
        recovery.reset()
        // 已预置的下一项与目标一致时，直接让播放器内部切换，避免重建媒体项进入 IDLE。
        val plan = prefetch.plan
        val resource = plan?.resource?.takeIf {
            plan.quality == _state.value.currentQuality && plan.ready?.eligible?.invoke() == true &&
                plan.entryId == queueManager.idAt(next)
        }
        if (!waitingForTransition && resource != null && next == plan.index &&
            queueManager.queue.getOrNull(next) == plan.original
        ) {
            waitingForTransition = true
            pendingRestorePositionMs = null
            resumePositionUntilPlaying = null
            queueManager.selectIndex(next)
            requestId++
            playAfterResolve = true
            _state.update { it.copy(currentTrack = plan.original, currentIndex = next,
                hasPlayedPrevious = queueManager.hasPlayedPrevious, status = PlaybackStatus.LOADING, positionMs = 0L, durationMs = plan.original.durationMs,
                isSourceSwitched = false, error = null) }
            if (engine.playNextInPlaylist(resource.id)) {
                val token = requestId
                transitionTimeout?.cancel()
                transitionTimeout = scope.launch {
                    delay(1_500L)
                    session.dispatch {
                        if (waitingForTransition && token == requestId) {
                            loadAndPlayCurrentTrack(_state.value.positionMs, playAfterResolve)
                        }
                    }
                }
                return@dispatch
            }
            waitingForTransition = false
        }
        queueManager.selectIndex(next)
        loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
    }

    private fun nextTargetIndex(): Int? {
        return when (queueManager.playbackMode) {
            // 随机模式复用预解析时选定的目标，保证预置项与切歌目标一致。
            PlaybackMode.SHUFFLE -> prefetch.plan?.index?.takeUnless { waitingForTransition } ?: queueManager.nextIndex(false)
            else -> queueManager.nextIndex(fromAutoEnd = false)
        }
    }

    override fun skipToPrevious() = session.dispatch {
        if (queueManager.queue.size <= 1) return@dispatch
        recovery.reset()
        if (!queueManager.selectPrevious()) return@dispatch
        loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
    }

    override fun seekTo(positionMs: Long) = session.dispatch {
        val clamped = positionMs.coerceAtLeast(0L)
        if (_state.value.status == PlaybackStatus.ENDED) _state.update { it.copy(status = PlaybackStatus.PAUSED) }
        if (resumePositionUntilPlaying != null) resumePositionUntilPlaying = clamped
        if ((waitingForTransition || !hasPreparedCurrentTrack) && queueManager.currentTrack != null) {
            pendingRestorePositionMs = clamped
            if (isResolving) queueManager.currentTrack?.let { engine.showTarget(PlaybackTarget(it, clamped, false, ::resumeCurrentTrack)) }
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
        if (waitingForTransition) {
            _state.update { it.copy(playbackMode = mode, hasPlayedPrevious = false) }
            persistSnapshot(force = true)
            return@dispatch
        }
        if (_state.value.status == PlaybackStatus.PLAYING) queueManager.markPlaying()
        val plan = prefetch.plan
        if (plan != null && mode != PlaybackMode.SHUFFLE && plan.index == queueManager.nextIndex(true) &&
            plan.entryId == queueManager.idAt(plan.index)
        ) {
            _state.update { it.copy(playbackMode = mode, hasPlayedPrevious = false) }
            persistSnapshot(force = true)
            return@dispatch
        }
        clearPreloadedState(queueEdited = true)
        _state.update { it.copy(playbackMode = mode, hasPlayedPrevious = false) }
        if (hasPreparedCurrentTrack) {
            engine.clearUpcoming()
            prefetchNextTrack(_state.value.currentQuality)
        }
        persistSnapshot(force = true)
    }

    override fun cyclePlaybackMode() {
        setPlaybackMode(queueManager.playbackMode.nextMode)
    }

    override fun setPreferredQuality(quality: AudioQuality) = session.dispatch {
        val previous = _state.value.currentQuality
        if (previous == quality) return@dispatch
        _state.update { it.copy(currentQuality = quality) }
        val status = _state.value.status
        if (waitingForTransition) {
            // 预置项按旧音质解析；等待切入期间改音质需按新音质重建目标，不能切入旧资源。
            loadAndPlayCurrentTrack(
                startPositionMs = pendingRestorePositionMs ?: _state.value.positionMs,
                playWhenReady = playAfterResolve,
                resumeFailurePositionMs = resumePositionUntilPlaying,
                preserveSwitchedFlag = isCurrentTrackSwitched,
                selected = manualSelection, previous = previousResource
            )
        } else if (isResolving && queueManager.currentTrack != null) {
            loadAndPlayCurrentTrack(
                startPositionMs = pendingRestorePositionMs ?: _state.value.positionMs,
                playWhenReady = playAfterResolve,
                resumeFailurePositionMs = resumePositionUntilPlaying,
                preserveSwitchedFlag = isCurrentTrackSwitched,
                selected = manualSelection, previous = previousResource
            )
        } else if (hasPreparedCurrentTrack &&
            queueManager.currentTrack != null &&
            (status == PlaybackStatus.PLAYING || status == PlaybackStatus.PAUSED || status == PlaybackStatus.BUFFERING)
        ) {
            loadAndPlayCurrentTrack(
                startPositionMs = _state.value.positionMs,
                playWhenReady = playAfterResolve && status != PlaybackStatus.PAUSED,
                selected = manualSelection
            )
        } else {
            persistSnapshot(force = true)
        }
    }

    override fun addToQueue(track: Track) = session.dispatch {
        val wasEmpty = queueManager.queue.isEmpty()
        queueManager.addToQueue(track)
        if (!waitingForTransition && hasPreparedCurrentTrack && queueManager.playbackMode != PlaybackMode.SHUFFLE &&
            prefetch.plan?.index != queueManager.nextIndex(true)
        ) {
            clearPreloadedState(queueEdited = true)
            engine.clearUpcoming()
        }
        if (hasPreparedCurrentTrack) prefetchNextTrack(_state.value.currentQuality)
        syncQueueSnapshot()
        if (wasEmpty) {
            _state.update { it.copy(currentTrack = queueManager.currentTrack) }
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
            loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
        } else if (waitingForTransition) {
            prefetch.plan?.index = queueManager.currentIndex
            persistSnapshot(force = true)
        } else {
            clearPreloadedState(queueEdited = true)
            engine.clearUpcoming()
            if (hasPreparedCurrentTrack && !isResolving) {
                prefetchNextTrack(_state.value.currentQuality)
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
            cancelSystemLookup()
            waitingForTransition = false
            clearPreloadedState()
            requestId++
            resolveJob?.cancel()
            isResolving = false
            hasPreparedCurrentTrack = false
            activeEngineMediaId = null
            pendingRestorePositionMs = null
            engine.stop()
            _state.update {
                it.copy(
                    currentTrack = null,
                    status = PlaybackStatus.IDLE,
                    positionMs = 0L,
                    durationMs = 0L,
                    error = null
                )
            }
            persistSnapshot(force = true)
        } else if (wasCurrent && newCurrent != null) {
            recovery.reset()
            loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
        } else {
            if (waitingForTransition) {
                prefetch.plan?.index = queueManager.currentIndex
                persistSnapshot(force = true)
                return@dispatch
            }
            val planned = if (queueManager.playbackMode == PlaybackMode.SHUFFLE) {
                queueManager.entryIds.indexOf(prefetch.plan?.entryId).takeIf { it >= 0 }
            } else queueManager.nextIndex(true)
            if (planned != null && prefetch.retain(planned, queueManager.idAt(planned))) {
                persistSnapshot(force = true)
                return@dispatch
            }
            clearPreloadedState(queueEdited = true)
            engine.clearUpcoming()
            if (hasPreparedCurrentTrack && !isResolving) {
                prefetchNextTrack(_state.value.currentQuality)
            }
            persistSnapshot(force = true)
        }
    }

    override fun clearQueue() = session.dispatch {
        waitingForTransition = false
        cancelSystemLookup()
        requestId++
        resolveJob?.cancel()
        isResolving = false
        hasPreparedCurrentTrack = false
        activeEngineMediaId = null
        pendingRestorePositionMs = null
        resumePositionUntilPlaying = null
        checkedDurationMs = null
        clearPreloadedState()
        queueManager.clear()
        engine.stop()
        _state.update {
            it.copy(
                currentTrack = null,
                queue = emptyList(),
                currentIndex = -1,
                status = PlaybackStatus.IDLE,
                positionMs = 0L,
                durationMs = 0L,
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
        if (!waitingForTransition) publishMetadata(track)
        persistSnapshot(force = true)
    }

    private fun publishMetadata(track: Track) {
        val resource = activeResource?.track?.takeIf { it.id == activeEngineMediaId }
        val metadata = resource?.copy(name = track.name, artist = track.artist,
            album = track.album, coverUrl = track.coverUrl) ?: track
        if (resource != null) activeResource = activeResource?.copy(track = metadata)
        engine.updateTrackMetadata(metadata)
    }

    override fun switchTrackSource(replacement: Track, targetTrack: Track?) = session.dispatch {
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
            val playing = playAfterResolve && (isResolving || _state.value.status in
                listOf(PlaybackStatus.PLAYING, PlaybackStatus.BUFFERING))
            val previous = activeEngineMediaId.takeIf { hasPreparedCurrentTrack }
            val position = pendingRestorePositionMs ?: _state.value.positionMs
            if (previous != null) {
                rollback = activeResource
                engine.pause()
            }
            loadAndPlayCurrentTrack(position, playing, selected = effectiveReplacement, previous = previous)
            return@dispatch
        }
        val index = queueManager.queue.indexOfFirst { it.id == targetTrack?.id && it.platform == targetTrack.platform }
        if (index >= 0) queueManager.selectIndex(index)
        else queueManager.setQueue(listOf(targetTrack ?: effectiveReplacement))
        loadAndPlayCurrentTrack(0, true, selected = effectiveReplacement)
    }

    override fun restoreSnapshot(snapshot: PlaybackSnapshot, autoPlay: Boolean) = session.dispatch {
        applySnapshot(snapshot, autoPlay)
    }

    private fun applySnapshot(snapshot: PlaybackSnapshot, autoPlay: Boolean) {
        if (snapshot.queue.isEmpty()) return
        cancelSystemLookup()
        waitingForTransition = false
        bindEnd()
        manualSelection = null
        rollback = null
        activeResource = null
        requestId++
        resolveJob?.cancel()
        isResolving = false

        val safeIndex = snapshot.currentIndex.coerceIn(0, snapshot.queue.lastIndex)
        val safePos = snapshot.positionMs.coerceAtLeast(0L)
        queueManager.setPlaybackMode(snapshot.playbackMode)
        queueManager.setQueue(snapshot.queue, safeIndex, snapshot.entryIds, snapshot.playedEntryIds)
        val restoredTrack = queueManager.currentTrack

        hasPreparedCurrentTrack = false
        activeEngineMediaId = null
        hasHandledCurrentError = false
        checkedDurationMs = null
        isCurrentTrackSwitched = false
        recovery.reset()
        pendingRestorePositionMs = safePos
        resumePositionUntilPlaying = null
        clearPreloadedState()

        _state.update {
            it.copy(
                currentTrack = restoredTrack,
                queue = queueManager.queue,
                currentIndex = queueManager.currentIndex,
                hasPlayedPrevious = queueManager.hasPlayedPrevious,
                playbackMode = queueManager.playbackMode,
                currentQuality = snapshot.preferredQuality,
                positionMs = safePos,
                durationMs = restoredTrack?.durationMs ?: 0L,
                status = if (snapshot.ended) PlaybackStatus.ENDED else PlaybackStatus.PAUSED,
                error = null
            )
        }

        if (autoPlay && restoredTrack != null) {
            loadAndPlayCurrentTrack(startPositionMs = if (snapshot.ended) 0L else safePos, playWhenReady = true)
        }
    }

    override fun ownsResource(mediaId: String): Boolean = hasPreparedCurrentTrack && activeEngineMediaId == mediaId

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
        if (isResolving || systemLookup != null || waitingForTransition || delivery != null) return null
        val token = ++requestId
        systemEndPosition = snapshot.positionMs.takeIf { snapshot.ended }
        if (snapshot.ended) _state.update { it.copy(positionMs = 0L) }
        playAfterResolve = true
        _state.update { it.copy(status = PlaybackStatus.LOADING, error = null) }
        val generation = scriptGeneration()
        val task = scope.async {
            repeat(2) { attempt ->
                val result = resolver.resolve(track, snapshot.preferredQuality, auto = true, onlineOnly = attempt > 0,
                    position = { _state.value.positionMs })
                if (result is Resolution.Ready) return@async result
            }
            null
        }
        systemLookup = task
        try {
            val result = task.await()
            currentCoroutineContext().ensureActive()
            if (systemLookup !== task || !playAfterResolve || result == null) return null
            val latest = captureSnapshot()
            if (requestId != token || latest.currentIndex != snapshot.currentIndex ||
                latest.queue != snapshot.queue || latest.preferredQuality != snapshot.preferredQuality
            ) return null
            if (result.duration == null || latest.positionMs < result.duration) {
                val resource = result.track.copy(name = track.name, artist = track.artist,
                    coverUrl = track.coverUrl ?: result.track.coverUrl)
                val request = when (val target = result.target) {
                    is EnginePlayTarget.Cached -> PlaybackResumeRequest(resource, target.quality, null, latest.positionMs)
                    is EnginePlayTarget.Stream -> PlaybackResumeRequest(resource, target.resolvedUrl.quality,
                        target.resolvedUrl.url, latest.positionMs)
                }
                if (!result.eligible() || result.target is EnginePlayTarget.Stream && generation != scriptGeneration()) return null
                val window = engine.reserveWindow(resource)
                delivery = token
                fun reject() = session.dispatch {
                    if (delivery == token) cancelSystemLookup()
                }
                deliveryTimeout = scope.launch {
                    delay(PLAYBACK_START_TIMEOUT_MS)
                    reject()
                }
                return request.copy(mediaId = window, reject = ::reject, accept = {
                    session.insert {
                        if (delivery != token || requestId != token || !playAfterResolve ||
                            !result.eligible() || result.target is EnginePlayTarget.Stream && generation != scriptGeneration() ||
                            state.value.positionMs != latest.positionMs
                        ) {
                            reject()
                            return@insert false
                        }
                        delivery = null
                        deliveryTimeout?.cancel()
                        systemEndPosition = null
                        engine.acceptWindow(window)
                        bindEnd()
                        activeGeneration = generation
                        activeResource = result.copy(track = resource)
                        pendingRestorePositionMs = latest.positionMs
                        resumePositionUntilPlaying = latest.positionMs
                        hasPreparedCurrentTrack = true
                        activeEngineMediaId = resource.id
                        isCurrentTrackSwitched = resource.platform != track.platform
                        _state.update { it.copy(isSourceSwitched = isCurrentTrackSwitched) }
                        prefetchAfterSystemResume = true
                        true
                    }
                })
            }
            return null
        } catch (cancel: CancellationException) {
            currentCoroutineContext().ensureActive()
            return null
        } finally {
            task.cancel()
            if (systemLookup === task) {
                systemLookup = null
                if (delivery == null && requestId == token) {
                    restoreAfterRejection()
                }
            }
        }
    }

    private var systemEndPosition: Long? = null

    private fun restoreAfterRejection() {
        val end = systemEndPosition
        systemEndPosition = null
        _state.update {
            if (end == null) it.copy(status = PlaybackStatus.PAUSED)
            else it.copy(status = PlaybackStatus.ENDED, positionMs = end)
        }
    }

    private var delivery: Long? = null
    private var deliveryTimeout: Job? = null
    private var systemLookup: Deferred<Resolution.Ready?>? = null

    private fun cancelSystemLookup() {
        val task = systemLookup
        if (task == null && delivery == null) return
        delivery = null
        deliveryTimeout?.cancel()
        systemLookup = null
        requestId++
        task?.cancel()
        restoreAfterRejection()
    }

    override fun adoptResumedSnapshot(snapshot: PlaybackSnapshot) = session.dispatch {
        applySnapshot(snapshot, autoPlay = false)
        hasPreparedCurrentTrack = queueManager.currentTrack != null
        activeEngineMediaId = queueManager.currentTrack?.id
        activeGeneration = scriptGeneration()
        prefetchAfterSystemResume = hasPreparedCurrentTrack
    }

    override fun release() = session.dispatch {
        cancelSystemLookup()
        persistSnapshot(force = true)
        resolveJob?.cancel()
        isResolving = false
        prefetch.clear()
        stateJob.cancel()
        actionsJob.cancel()
        transitionTimeout?.cancel()
        settingsJob?.cancel()
        scriptJob?.cancel()
        resolver.plugin.disable()
        requestId++
        session.close()
        engine.release()
    }

    private fun reusableResource() = activeResource?.takeIf {
        it.eligible() && (it.target is EnginePlayTarget.Cached || activeGeneration == scriptGeneration())
    }

    private fun handleTrackEnded() {
        val stopping = stopAfterCurrent
        stopAfterCurrent = false
        val handled = onNaturalTrackEnded?.invoke() == true || stopping
        val next = if (handled) null else prefetch.plan?.index ?: queueManager.nextIndex(fromAutoEnd = true)
        if (next != null && next == queueManager.currentIndex) {
            val ready = reusableResource()
            val loaded = engine.engineState.value
            val track = queueManager.currentTrack
            if (activeResource == null && track != null && loaded.mediaId == track.id &&
                loaded.durationMs > 0 && track.durationMs > 0 && activeGeneration == scriptGeneration() &&
                !TrialClipDetector.isTrialClip(loaded.durationMs, track.durationMs)
            ) {
                requestId++
                recovery.reset()
                pendingRestorePositionMs = null
                resumePositionUntilPlaying = null
                playAfterResolve = true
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
                checkedDurationMs = null
                pendingRestorePositionMs = null
                playAfterResolve = true
                if (dispatchToEngine(requestId, ready.track, ready.target, 0L, true)) {
                    prefetchNextTrack(_state.value.currentQuality)
                    return
                }
            }
        }
        if (next == null) {
            hasPreparedCurrentTrack = false
            playAfterResolve = false
            activeEngineMediaId = null
            pendingRestorePositionMs = null
            _state.update { current ->
                current.copy(status = PlaybackStatus.ENDED,
                    positionMs = current.durationMs.takeIf { it > 0L } ?: current.positionMs)
            }
            persistSnapshot(force = true)
            return
        }
        queueManager.selectIndex(next)
        loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
    }

    /**
     * 底层播放器已切到预置的下一项：同步队列索引、进度与后续预加载，期间不重建媒体项。
     * 若当前通道正在主动切歌解析（isResolving），直接忽略旧队列的自动切项，避免抢占目标曲目。
     */
    private fun handleEngineMediaItemChanged(mediaId: String, naturallyEnded: Boolean) {
        if (isResolving || !hasPreparedCurrentTrack) return
        val queue = queueManager.queue
        val transitioned = engine.engineState.value.takeIf { it.mediaId == mediaId }
        val window = transitioned?.instance ?: 0L
        val plan = prefetch.plan?.takeIf { it.matches(mediaId, window) }
        if (plan != null && plan.quality != _state.value.currentQuality) {
            // 预置资源按旧音质解析，切入后按最新偏好音质重建，避免界面与实际音频不一致。
            engine.pause()
            if (queueManager.idAt(plan.index) == plan.entryId) queueManager.selectIndex(plan.index)
            loadAndPlayCurrentTrack(pendingRestorePositionMs ?: 0L, playAfterResolve,
                resumeFailurePositionMs = resumePositionUntilPlaying)
            return
        }
        val revoked = prefetch.revoked(mediaId, window)
        if (naturallyEnded && stopAfterCurrent && transitioned != null && revoked != null &&
            (mediaId != activeEngineMediaId || revoked.instance != 0L)
        ) {
            engine.stop()
            hasPreparedCurrentTrack = false
            handleTrackEnded()
            return
        }
        val index = if (plan != null && queueManager.idAt(plan.index) == plan.entryId) {
            plan.index
        } else {
            // 改模式或插队时，服务可能在清除预置前已经真正推进。仅凭回调或同曲通知不能改队列。
            if (transitioned == null || revoked == null ||
                mediaId == activeEngineMediaId && revoked.instance == 0L
            ) return
            val actual = queue.indices.singleOrNull { queueManager.idAt(it) == revoked.entryId }
            if (actual == null) {
                // 已删除或重复 ID 的目标无法可靠定位，按最新队列重新选取。
                engine.pause()
                val next = queueManager.nextIndex(fromAutoEnd = naturallyEnded)
                val sleep = naturallyEnded && onNaturalTrackEnded?.invoke() == true
                if (next != null) queueManager.selectIndex(next)
                loadAndPlayCurrentTrack(0L, playWhenReady = next != null && !sleep)
                return
            }
            if (revoked.invalidated) {
                engine.pause()
                queueManager.selectIndex(actual)
                loadAndPlayCurrentTrack(0L, playAfterResolve)
                return
            }
            if (revoked.quality != _state.value.currentQuality) {
                engine.pause()
                queueManager.selectIndex(actual)
                loadAndPlayCurrentTrack(pendingRestorePositionMs ?: 0L, playAfterResolve,
                    resumeFailurePositionMs = resumePositionUntilPlaying)
                return
            }
            engine.clearUpcoming()
            actual
        }
        recovery.begin(false)
        transitionTimeout?.cancel()
        val requested = waitingForTransition
        val seek = pendingRestorePositionMs.takeIf { requested }
        waitingForTransition = false
        bindEnd(requireEnded = true)
        val isSameTrack = !requested && index == queueManager.currentIndex
        val entered = plan ?: revoked
        val preparedResource = entered?.resource
        val switchedFromPrefetch = preparedResource?.id == mediaId &&
            (preparedResource.id != entered.original.id || preparedResource.platform != entered.original.platform)
        val prefetchNotice = if (switchedFromPrefetch) "已自动换源至 ${preparedResource.platform.displayName}" else null
        isCurrentTrackSwitched = switchedFromPrefetch
        if (!requested) requestId++
        resolveJob?.cancel()
        clearPreloadedState()
        isResolving = false
        hasPreparedCurrentTrack = true
        activeEngineMediaId = mediaId
        activeGeneration = scriptGeneration()
        activeResource = entered?.ready?.takeIf { it.track.id == mediaId }?.copy(track = preparedResource ?: entered.original)
        manualSelection = null
        rollback = null
        hasHandledCurrentError = false
        checkedDurationMs = null
        pendingRestorePositionMs = seek
        if (!isSameTrack) {
            resumePositionUntilPlaying = null
            recovery.reset()
            isCurrentTrackSwitched = switchedFromPrefetch
            queueManager.selectIndex(index)
        }
        _state.update {
            it.copy(
                currentTrack = queueManager.currentTrack,
                queue = queueManager.queue,
                currentIndex = queueManager.currentIndex,
                hasPlayedPrevious = queueManager.hasPlayedPrevious,
                playbackMode = queueManager.playbackMode,
                positionMs = seek ?: transitioned?.positionMs?.coerceAtLeast(0L) ?: 0L,
                durationMs = transitioned?.durationMs?.takeIf { duration -> duration > 0L }
                    ?: queueManager.currentTrack?.durationMs ?: 0L,
                isSourceSwitched = isCurrentTrackSwitched,
                sourceSwitchNotice = prefetchNotice ?: it.sourceSwitchNotice,
                sourceSwitchRevision = it.sourceSwitchRevision + if (prefetchNotice != null) 1L else 0L,
                error = null
            )
        }
        // 切项等待时可能补齐封面。条目身份不变，等实际窗口切入后再写入媒体资料。
        queueManager.currentTrack?.takeIf { it != entered?.original }?.let(::publishMetadata)
        if (transitioned?.status == PlaybackStatus.PLAYING) queueManager.markPlaying()
        if (seek != null) {
            engine.seekTo(seek)
            val afterSeek = engine.engineState.value
            if (afterSeek.mediaId == mediaId && afterSeek.positionMs == seek) onEngineState(afterSeek)
        } else if (transitioned != null) onEngineState(transitioned)
        if (requested && !playAfterResolve) engine.pause()
        if (naturallyEnded) onNaturalTrackEnded?.invoke()
        persistSnapshot(force = true)
        prefetchNextTrack(_state.value.currentQuality)
    }

    private fun clearPreloadedState(queueEdited: Boolean = false) {
        prefetch.clear(queueEdited)
        prefetchAfterSystemResume = false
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
        isResolving = false
        activeEngineMediaId = track.id
        bindEnd()
        val prepared = when (target) {
            is EnginePlayTarget.Stream -> {
                engine.prepareAndPlay(
                    track = track,
                    resolvedUrl = target.resolvedUrl,
                    startPositionMs = pendingRestorePositionMs ?: startPositionMs,
                    playWhenReady = playWhenReady && playAfterResolve
                )
                true
            }
            is EnginePlayTarget.Cached -> {
                engine.prepareCachedAndPlay(
                    track = track,
                    quality = target.quality,
                    startPositionMs = pendingRestorePositionMs ?: startPositionMs,
                    playWhenReady = playWhenReady && playAfterResolve
                )
            }
        }
        hasPreparedCurrentTrack = prepared
        if (!prepared) {
            activeEngineMediaId = null
        }
        return prepared
    }

    private fun loadAndPlayCurrentTrack(
        startPositionMs: Long,
        playWhenReady: Boolean,
        resumeFailurePositionMs: Long? = null,
        preserveSwitchedFlag: Boolean = false,
        selected: Track? = null,
        previous: String? = null,
        retried: Boolean = false,
        onlineOnly: Boolean = false,
        alternativesOnly: Boolean = false
    ) {
        val track = queueManager.currentTrack ?: return
        cancelSystemLookup()
        waitingForTransition = false
        val wasPrepared = hasPreparedCurrentTrack
        val switchingTrack = activeEngineMediaId != null && activeEngineMediaId != track.id
        if (!retried) requestId++
        recovery.begin(retried)
        if (selected == null) rollback = null
        manualSelection = selected
        previousResource = previous
        val quality = _state.value.currentQuality
        val claimed = if (!onlineOnly && selected == null && startPositionMs == 0L && switchingTrack) {
            prefetch.take(queueManager.currentIndex, track, queueManager.currentId, quality)
        } else null
        resolveJob?.cancel()
        clearPreloadedState()
        // 单一通道开新必关旧：清理旧预置项，切不同曲目时立即暂停旧曲目，避免解析期旧进度/自动切歌串台。
        engine.clearUpcoming()
        if (wasPrepared && switchingTrack) {
            engine.pause()
        }
        isResolving = true
        playAfterResolve = playWhenReady
        hasPreparedCurrentTrack = false
        activeEngineMediaId = null
        hasHandledCurrentError = false
        checkedDurationMs = null
        if (!preserveSwitchedFlag) {
            isCurrentTrackSwitched = false
        }
        val safeStartMs = startPositionMs.coerceAtLeast(0L)
        resumePositionUntilPlaying = resumeFailurePositionMs
        pendingRestorePositionMs = safeStartMs.takeIf { it > 0L || resumeFailurePositionMs != null }

        _state.update {
            it.copy(
                currentTrack = track,
                queue = queueManager.queue,
                currentIndex = queueManager.currentIndex,
                hasPlayedPrevious = queueManager.hasPlayedPrevious,
                playbackMode = queueManager.playbackMode,
                status = PlaybackStatus.LOADING,
                positionMs = resumeFailurePositionMs ?: safeStartMs,
                durationMs = track.durationMs,
                isSourceSwitched = isCurrentTrackSwitched,
                error = null
            )
        }
        persistSnapshot(force = true)

        engine.showTarget(PlaybackTarget(track, safeStartMs, false, ::resumeCurrentTrack))
        val token = requestId
        val generation = scriptGeneration()
        resolveJob = scope.launch {
            val readyNext = claimed?.await()?.takeIf { it.eligible() }
            val result = readyNext ?: resolver.resolve(track, quality, auto = selected == null,
                selected = selected ?: track, onlineOnly = onlineOnly, alternativesOnly = alternativesOnly,
                position = { pendingRestorePositionMs ?: safeStartMs })
            ensureActive()
            session.dispatch {
                if (token != requestId) return@dispatch
                val position = pendingRestorePositionMs ?: safeStartMs
                val failure = when {
                    result is Resolution.Failed -> result
                    result is Resolution.Ready && result.duration != null && position >= result.duration ->
                        Resolution.Failed(AppError.PlaybackError("当前位置超出可播放范围"), FailureKind.UNKNOWN_DURATION)
                    else -> null
                }
                if (failure != null) {
                    val finalFailure = recovery.record(failure)
                    if (finalFailure.kind != FailureKind.MAINTENANCE && recovery.mayRetry(playAfterResolve, selected != null)) {
                        loadAndPlayCurrentTrack(position, playAfterResolve, resumePositionUntilPlaying,
                            selected = selected, retried = true, previous = previous,
                            onlineOnly = true, alternativesOnly = alternativesOnly || failure.kind == FailureKind.MISMATCH &&
                                selected == null && resolver.plugin.begin() != null)
                        return@dispatch
                    }
                    isResolving = false
                    if (previous != null) {
                        engine.showTarget(null)
                        activeEngineMediaId = previous
                        manualSelection = null
                        isCurrentTrackSwitched = previous != track.id
                        rollback = null
                        hasPreparedCurrentTrack = true
                        pendingRestorePositionMs = null
                        engine.seekTo(position)
                        if (playAfterResolve) engine.play()
                        _state.update { it.copy(status = if (playAfterResolve) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                            error = failure.error, errorRevision = it.errorRevision + 1) }
                        prefetchNextTrack(quality)
                        return@dispatch
                    }
                    if (selected == null && tryAutoSkipOnError(finalFailure.kind)) return@dispatch
                    restoreOrFail(finalFailure.error, position)
                    return@dispatch
                }
                val ready = result as Resolution.Ready
                if (!ready.eligible() || ready.target is EnginePlayTarget.Stream && generation != scriptGeneration()) {
                    loadAndPlayCurrentTrack(position, playAfterResolve, resumePositionUntilPlaying,
                        selected = selected, previous = previous, retried = retried)
                    return@dispatch
                }
                val switched = ready.track.platform != track.platform || ready.track.id != track.id
                val resource = if (switched) ready.track.copy(coverUrl = track.coverUrl ?: ready.track.coverUrl,
                    name = track.name, artist = track.artist) else ready.track
                if (!dispatchToEngine(token, resource, ready.target, position, playAfterResolve)) {
                    if (ready.target is EnginePlayTarget.Cached && !onlineOnly) {
                        loadAndPlayCurrentTrack(position, playAfterResolve, resumePositionUntilPlaying,
                            selected = selected, onlineOnly = true, previous = previous)
                    } else failPlayback(AppError.PlaybackError("播放器无法接收资源"))
                    return@dispatch
                }
                activeGeneration = scriptGeneration()
                activeResource = ready.copy(track = resource)
                if (switched || selected != null) {
                    isCurrentTrackSwitched = true
                    _state.update { it.copy(currentTrack = queueManager.currentTrack, queue = queueManager.queue,
                        isSourceSwitched = true, sourceSwitchNotice = "已换源至 ${ready.track.platform.displayName}",
                        sourceSwitchRevision = it.sourceSwitchRevision + 1L) }
                }
                persistSnapshot(force = true)
                prefetchNextTrack(quality)
            }
        }.also { job -> job.invokeOnCompletion { claimed?.cancel() } }
    }

    private fun restoreOrFail(error: AppError, position: Long) {
        val previous = rollback
        rollback = null
        if (manualSelection != null && previous != null && (previous.duration == null || position < previous.duration)) {
            manualSelection = null
            checkedDurationMs = null
            hasHandledCurrentError = false
            pendingRestorePositionMs = position
            if (dispatchToEngine(requestId, previous.track, previous.target, position, playAfterResolve)) {
                activeResource = previous
                isCurrentTrackSwitched = previous.track.id != queueManager.currentTrack?.id
                _state.update { it.copy(status = if (playAfterResolve) PlaybackStatus.BUFFERING else PlaybackStatus.PAUSED,
                    isSourceSwitched = isCurrentTrackSwitched, error = error,
                    errorRevision = it.errorRevision + 1) }
                prefetchNextTrack(_state.value.currentQuality)
                return
            }
        }
        failPlayback(error)
    }

    private fun failPlayback(error: AppError) {
        isResolving = false
        hasPreparedCurrentTrack = false
        activeEngineMediaId = null
        engine.stop()
        queueManager.currentTrack?.let { engine.showTarget(PlaybackTarget(it, _state.value.positionMs, true, ::resumeCurrentTrack)) }
        _state.update { it.copy(status = PlaybackStatus.ERROR, error = error, errorRevision = it.errorRevision + 1) }
        persistSnapshot(force = true)
    }

    private fun tryHandleDurationMismatch(engineState: PlayerEngineState): Boolean {
        val track = queueManager.currentTrack ?: return false
        if (engineState.durationMs <= 0L || checkedDurationMs == engineState.durationMs) return false
        checkedDurationMs = engineState.durationMs
        if (!TrialClipDetector.isTrialClip(engineState.durationMs, track.durationMs, smartSkipDiffThresholdMs)) return false
        engine.pause()
        val error = AppError.PlaybackError("音频时长不符合要求")
        recovery.record(Resolution.Failed(error, FailureKind.MISMATCH))
        if (recovery.mayRetry(playAfterResolve, manualSelection != null)) {
            loadAndPlayCurrentTrack(engineState.positionMs, playAfterResolve, resumePositionUntilPlaying,
                selected = manualSelection, retried = true, onlineOnly = true,
                alternativesOnly = manualSelection == null && resolver.plugin.begin() != null)
        } else if (manualSelection != null || !tryAutoSkipOnError(FailureKind.MISMATCH)) {
            restoreOrFail(error, engineState.positionMs)
        }
        return true
    }

    private fun tryAutoSkipOnError(reason: FailureKind = FailureKind.UNAVAILABLE): Boolean {
        if (!recovery.mayAdvance(queueManager.currentId ?: return false, reason, playAfterResolve, stopAfterCurrent,
                restoring = resumePositionUntilPlaying != null)
        ) return false
        val next = queueManager.nextAfterFailure(recovery.failedEntries, prefetch.plan?.index) ?: return false
        queueManager.selectIndex(next)
        loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
        return true
    }

    /**
     * 预解析并按播放模式把下一首预置到播放器队列，使自动切歌不经过 IDLE。
     */
    private fun prefetchNextTrack(quality: AudioQuality, planned: Int? = null) {
        if (waitingForTransition || stopAfterCurrent || prefetch.plan != null || queueManager.queue.size <= 1) return
        val index = planned ?: queueManager.nextIndex(fromAutoEnd = true) ?: return
        val track = queueManager.queue.getOrNull(index) ?: return
        val id = queueManager.idAt(index) ?: return
        val repeat = index == queueManager.currentIndex
        if (repeat && activeResource == null) return
        prefetch.schedule(index, track, id, quality, session, resolve = {
            val generation = scriptGeneration()
            // 直接交付已有资源，避免每轮循环再嵌套一层有效性闭包。
            if (repeat) reusableResource()?.let { return@schedule it }
            val resolved = resolver.resolve(track, quality, auto = true) as? Resolution.Ready
            resolved?.copy(eligible = {
                resolved.eligible() && (resolved.target is EnginePlayTarget.Cached || generation == scriptGeneration())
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
