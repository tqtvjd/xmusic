package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackSnapshot
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val TAG = "DefaultAudioPlayerCtrl"
private const val MAX_PREFETCH_CANDIDATES = 2
private const val PREFETCH_RESOLVE_TIMEOUT_MS = 4_000L
private const val AUTO_SWITCH_PRIMARY_TIMEOUT_MS = 3_500L
private const val AUTO_SWITCH_HEDGE_DELAY_MS = 1_200L
private const val MAX_AUTO_SWITCH_CANDIDATES = 4
private const val AUTO_SWITCH_PARALLELISM = 2
private const val AUTO_SWITCH_SEARCH_TIMEOUT_MS = 3_500L
private const val AUTO_SWITCH_RESOLVE_TIMEOUT_MS = 4_000L
/** 默认智能跳过时长差异阈值（毫秒）：实际播放时长与标称时长相差超过 30 秒时自动跳过。 */
const val DEFAULT_SMART_SKIP_DURATION_DIFF_MS: Long = 30_000L

/**
 * 跨平台默认播控协调器：联动队列状态机、链接解析器、本地缓存兜底、进度快照与底层音频引擎。
 */
class DefaultAudioPlayerController(
    private val urlResolver: PlayUrlResolver,
    private val engine: AudioPlayerEngine,
    private val scope: CoroutineScope,
    private val queueManager: PlaybackQueueManager = PlaybackQueueManager(),
    private val logger: AppLogger = NoOpAppLogger,
    private val audioCacheManager: AudioCacheManager? = null,
    private val onSaveSnapshot: ((PlaybackSnapshot) -> Unit)? = null,
    private val isAutoSwitchSourceEnabled: () -> Boolean = { false },
    private val fallbackProvider: TrackSourceFallbackProvider? = null,
    private val durationProber: AudioDurationProber? = null,
    private val platformPriorityTracker: PlatformPriorityTracker = PlatformPriorityTracker(),
    private val isSmartSkipEnabled: () -> Boolean = { false },
    private val smartSkipDiffThresholdMs: Long = DEFAULT_SMART_SKIP_DURATION_DIFF_MS,
    private val prefetchDelayMs: Long = 0L
) : AudioPlayerController {

    private val session = PlaybackCoordinator()
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    override var requestId: Long = 0L
        private set
    private var resolveJob: Job? = null
    private var prefetchJob: Job? = null
    private var isResolving: Boolean = false
    private var playAfterResolve = true
    private var hasPreparedCurrentTrack: Boolean = false
    /** 当前已交付或预期交付底层引擎的唯一曲目 ID，用于丢弃旧曲目残留回调。 */
    private var activeEngineMediaId: String? = null
    private var pendingRestorePositionMs: Long? = null
    private var resumePositionUntilPlaying: Long? = null
    private var consecutiveErrorCount: Int = 0
    private var hasHandledCurrentError: Boolean = false
    private var checkedDurationTrackId: String? = null
    private var isCurrentTrackSwitched: Boolean = false
    private var preloadedTrackId: String? = null
    private var invalidatedPreloadId: String? = null
    private var preloadedIndex: Int = -1
    private var preloadedSwitchedTrackId: String? = null
    private var preloadedSwitchNotice: String? = null
    private var pendingNextIndex: Int? = null
    private var prefetchAfterSystemResume = false
    private var onNaturalTrackEnded: (() -> Boolean)? = null

    init {
        engine.setOnTrackEndedListener {
            session.dispatch { handleTrackEnded() }
        }
        engine.setOnMediaItemChangedListener { id, natural ->
            session.dispatch { handleEngineMediaItemChanged(id, natural) }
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
                    resumeFailurePositionMs = resumePositionUntilPlaying
                )
            }
        }

        scope.launch {
            engine.engineState.collect { engineState ->
                session.dispatch { onEngineState(engineState) }
            }
        }
    }

    private fun onEngineState(engineState: PlayerEngineState) {
        val expectedMediaId = _state.value.currentTrack?.id
        if (engineState.mediaId != null &&
            expectedMediaId != null &&
            engineState.mediaId != expectedMediaId
        ) {
            return
        }
        val wasPlaying = _state.value.status == PlaybackStatus.PLAYING
        val resumePosition = resumePositionUntilPlaying
        _state.update { current ->
            val currentTrackId = current.currentTrack?.id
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
            val error = if (isResolving) null else engineState.error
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
            resumePositionUntilPlaying = null
            if (prefetchAfterSystemResume) {
                prefetchAfterSystemResume = false
                prefetchNextTrack(_state.value.currentQuality)
            }
            consecutiveErrorCount = 0
        } else if (hasPreparedCurrentTrack && wasPlaying && engineState.status == PlaybackStatus.PAUSED) {
            // 系统暂停和焦点抢占可能绕过应用播控入口，及时保存实际暂停断点。
            persistSnapshot(force = true)
        } else if (hasPreparedCurrentTrack &&
            engineState.status == PlaybackStatus.ERROR &&
            !hasHandledCurrentError
        ) {
            hasHandledCurrentError = true
            if (resumePosition != null) {
                // 准备或恢复解码失败后，下次仍需从同一断点重新装载。
                hasPreparedCurrentTrack = false
                pendingRestorePositionMs = pendingRestorePositionMs ?: resumePosition
                persistSnapshot(force = true)
            } else {
                tryAutoSkipOnError()
            }
        }
    }

    override fun playTrack(track: Track, queue: List<Track>) {
        val targetQueue = queue.ifEmpty { listOf(track) }
        val startIndex = targetQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        playQueue(targetQueue, startIndex)
    }

    override fun playQueue(queue: List<Track>, startIndex: Int) = session.dispatch {
        if (queue.isEmpty()) {
            clearQueue()
            return@dispatch
        }
        consecutiveErrorCount = 0
        queueManager.setQueue(queue, startIndex)
        loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
    }

    override fun togglePlayPause() {
        if (_state.value.status == PlaybackStatus.PLAYING) pause() else resumeCurrentTrack()
    }

    override fun play() = session.dispatch {
        if (isResolving) return@dispatch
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
        playAfterResolve = true
        val failurePosition = resumePositionUntilPlaying ?: current.positionMs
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

    override fun cancelPendingPlayback() = session.dispatch {
        if (_state.value.status == PlaybackStatus.PLAYING) return@dispatch
        requestId++
        val position = resumePositionUntilPlaying ?: _state.value.positionMs
        resolveJob?.cancel()
        prefetchJob?.cancel()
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
                positionMs = position, error = null)
        }
        persistSnapshot(force = true)
    }

    override fun pause() = session.dispatch {
        playAfterResolve = false
        engine.pause()
        persistSnapshot(force = true)
    }

    override fun setOnNaturalTrackEndedListener(listener: () -> Boolean) {
        onNaturalTrackEnded = listener
    }

    override fun skipToNext() = session.dispatch {
        val next = nextTargetIndex() ?: return@dispatch
        consecutiveErrorCount = 0
        // 已预置的下一项与目标一致时，直接让播放器内部切换，避免重建媒体项进入 IDLE。
        val targetId = queueManager.queue.getOrNull(next)?.id
        if (next == preloadedIndex && targetId != null && targetId == preloadedTrackId &&
            engine.playNextInPlaylist(targetId)
        ) {
            return@dispatch
        }
        queueManager.selectIndex(next)
        loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
    }

    private fun nextTargetIndex(): Int? {
        return when (queueManager.playbackMode) {
            // 随机模式复用预解析时选定的目标，保证预置项与切歌目标一致。
            PlaybackMode.SHUFFLE -> pendingNextIndex ?: queueManager.nextIndex(fromAutoEnd = false)
            else -> queueManager.nextIndex(fromAutoEnd = false)
        }
    }

    override fun skipToPrevious() = session.dispatch {
        val prev = queueManager.previousIndex() ?: return@dispatch
        consecutiveErrorCount = 0
        queueManager.selectIndex(prev)
        loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
    }

    override fun seekTo(positionMs: Long) = session.dispatch {
        val clamped = positionMs.coerceAtLeast(0L)
        if (resumePositionUntilPlaying != null) resumePositionUntilPlaying = clamped
        if (!hasPreparedCurrentTrack && queueManager.currentTrack != null) {
            pendingRestorePositionMs = clamped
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
        prefetchJob?.cancel()
        clearPreloadedState(queueEdited = true)
        queueManager.setPlaybackMode(mode)
        _state.update { it.copy(playbackMode = mode) }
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
        if (isResolving && queueManager.currentTrack != null) {
            loadAndPlayCurrentTrack(
                startPositionMs = pendingRestorePositionMs ?: _state.value.positionMs,
                playWhenReady = playAfterResolve,
                resumeFailurePositionMs = resumePositionUntilPlaying,
                preserveSwitchedFlag = isCurrentTrackSwitched
            )
        } else if (hasPreparedCurrentTrack &&
            queueManager.currentTrack != null &&
            (status == PlaybackStatus.PLAYING || status == PlaybackStatus.PAUSED || status == PlaybackStatus.BUFFERING)
        ) {
            loadAndPlayCurrentTrack(
                startPositionMs = _state.value.positionMs,
                playWhenReady = status == PlaybackStatus.PLAYING || status == PlaybackStatus.BUFFERING
            )
        } else {
            persistSnapshot(force = true)
        }
    }

    override fun addToQueue(track: Track) = session.dispatch {
        val wasEmpty = queueManager.queue.isEmpty()
        queueManager.addToQueue(track)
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
            consecutiveErrorCount = 0
            loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
        } else {
            prefetchJob?.cancel()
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
        val wasCurrent = index == queueManager.currentIndex
        val newCurrent = queueManager.removeAt(index)
        syncQueueSnapshot()
        if (queueManager.queue.isEmpty()) {
            requestId++
            resolveJob?.cancel()
            prefetchJob?.cancel()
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
            consecutiveErrorCount = 0
            loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
        } else {
            // 非当前项变更可能影响已预置的下一首索引或曲目，强制刷新预加载队列。
            prefetchJob?.cancel()
            clearPreloadedState(queueEdited = true)
            engine.clearUpcoming()
            if (hasPreparedCurrentTrack && !isResolving) {
                prefetchNextTrack(_state.value.currentQuality)
            }
            persistSnapshot(force = true)
        }
    }

    override fun clearQueue() = session.dispatch {
        requestId++
        resolveJob?.cancel()
        prefetchJob?.cancel()
        isResolving = false
        hasPreparedCurrentTrack = false
        activeEngineMediaId = null
        pendingRestorePositionMs = null
        resumePositionUntilPlaying = null
        checkedDurationTrackId = null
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
        engine.updateTrackMetadata(track)
        persistSnapshot(force = true)
    }

    override fun switchTrackSource(replacement: Track, targetTrack: Track?) = session.dispatch {
        val current = queueManager.currentTrack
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
            queueManager.updateCurrentTrack(effectiveReplacement)
            isCurrentTrackSwitched = true
            _state.update {
                it.copy(
                    currentTrack = effectiveReplacement,
                    queue = queueManager.queue,
                    isSourceSwitched = true,
                    sourceSwitchNotice = "已换源至 ${effectiveReplacement.platform.displayName} 播放",
                    sourceSwitchRevision = it.sourceSwitchRevision + 1L
                )
            }
            loadAndPlayCurrentTrack(
                startPositionMs = 0L,
                playWhenReady = true,
                preserveSwitchedFlag = true
            )
            return@dispatch
        }
        val queue = queueManager.queue
        val targetIdx = if (targetTrack != null) {
            queue.indexOfFirst { it.id == targetTrack.id && it.platform == targetTrack.platform }
        } else {
            -1
        }
        if (targetIdx >= 0) {
            queueManager.selectIndex(targetIdx)
            queueManager.updateCurrentTrack(effectiveReplacement)
        } else {
            queueManager.setQueue(listOf(effectiveReplacement), 0)
        }
        isCurrentTrackSwitched = true
        _state.update {
            it.copy(
                currentTrack = effectiveReplacement,
                queue = queueManager.queue,
                currentIndex = queueManager.currentIndex,
                isSourceSwitched = true,
                sourceSwitchNotice = "已换源至 ${effectiveReplacement.platform.displayName} 播放",
                sourceSwitchRevision = it.sourceSwitchRevision + 1L
            )
        }
        loadAndPlayCurrentTrack(
            startPositionMs = 0L,
            playWhenReady = true,
            preserveSwitchedFlag = true
        )
    }

    override fun restoreSnapshot(snapshot: PlaybackSnapshot, autoPlay: Boolean) = session.dispatch {
        applySnapshot(snapshot, autoPlay)
    }

    private fun applySnapshot(snapshot: PlaybackSnapshot, autoPlay: Boolean) {
        if (snapshot.queue.isEmpty()) return
        requestId++
        resolveJob?.cancel()
        prefetchJob?.cancel()
        isResolving = false

        val safeIndex = snapshot.currentIndex.coerceIn(0, snapshot.queue.lastIndex)
        val safePos = snapshot.positionMs.coerceAtLeast(0L)
        queueManager.setPlaybackMode(snapshot.playbackMode)
        queueManager.setQueue(snapshot.queue, safeIndex)
        val restoredTrack = queueManager.currentTrack

        hasPreparedCurrentTrack = false
        activeEngineMediaId = null
        hasHandledCurrentError = false
        checkedDurationTrackId = null
        isCurrentTrackSwitched = false
        consecutiveErrorCount = 0
        pendingRestorePositionMs = safePos
        resumePositionUntilPlaying = null
        clearPreloadedState()

        _state.update {
            it.copy(
                currentTrack = restoredTrack,
                queue = queueManager.queue,
                currentIndex = queueManager.currentIndex,
                playbackMode = queueManager.playbackMode,
                currentQuality = snapshot.preferredQuality,
                positionMs = safePos,
                durationMs = restoredTrack?.durationMs ?: 0L,
                status = PlaybackStatus.PAUSED,
                error = null
            )
        }

        if (autoPlay && restoredTrack != null) {
            loadAndPlayCurrentTrack(startPositionMs = safePos, playWhenReady = true)
        }
    }

    override fun captureSnapshot(): PlaybackSnapshot {
        val current = _state.value
        return PlaybackSnapshot(
            queue = current.queue,
            currentIndex = current.currentIndex,
            positionMs = current.positionMs.coerceAtLeast(0L),
            playbackMode = current.playbackMode,
            preferredQuality = current.currentQuality
        )
    }

    override fun adoptResumedSnapshot(snapshot: PlaybackSnapshot) = session.dispatch {
        applySnapshot(snapshot, autoPlay = false)
        hasPreparedCurrentTrack = queueManager.currentTrack != null
        activeEngineMediaId = queueManager.currentTrack?.id
        prefetchAfterSystemResume = hasPreparedCurrentTrack
    }

    override fun release() = session.dispatch {
        persistSnapshot(force = true)
        resolveJob?.cancel()
        prefetchJob?.cancel()
        isResolving = false
        session.close()
        engine.release()
    }

    private fun handleTrackEnded() {
        val handled = onNaturalTrackEnded?.invoke() == true
        val next = if (handled) null else queueManager.nextIndex(fromAutoEnd = true)
        if (next == null) {
            _state.update { it.copy(status = PlaybackStatus.ENDED) }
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
        val index = if (mediaId == preloadedTrackId && queue.getOrNull(preloadedIndex)?.id == mediaId) {
            preloadedIndex
        } else {
            // 改模式或插队时，服务可能在清除预置前已经真正推进。仅凭回调或同曲通知不能改队列。
            if (transitioned == null || mediaId == activeEngineMediaId || mediaId != invalidatedPreloadId) return
            val actual = queue.indices.singleOrNull { queue[it].id == mediaId }
            if (actual == null) {
                // 已删除或重复 ID 的目标无法可靠定位，按最新队列重新选取。
                engine.pause()
                val next = queueManager.nextIndex(fromAutoEnd = naturallyEnded)
                val sleep = naturallyEnded && onNaturalTrackEnded?.invoke() == true
                if (next != null) queueManager.selectIndex(next)
                loadAndPlayCurrentTrack(0L, playWhenReady = next != null && !sleep)
                return
            }
            engine.clearUpcoming()
            actual
        }
        val isSameTrack = index == queueManager.currentIndex
        val switchedFromPrefetch = !isSameTrack && preloadedSwitchedTrackId == mediaId
        val prefetchNotice = if (switchedFromPrefetch) preloadedSwitchNotice else null
        requestId++
        resolveJob?.cancel()
        prefetchJob?.cancel()
        clearPreloadedState()
        isResolving = false
        hasPreparedCurrentTrack = true
        activeEngineMediaId = queue[index].id
        hasHandledCurrentError = false
        checkedDurationTrackId = null
        pendingRestorePositionMs = null
        if (!isSameTrack) {
            resumePositionUntilPlaying = null
            consecutiveErrorCount = 0
            isCurrentTrackSwitched = switchedFromPrefetch
            queueManager.selectIndex(index)
        }
        _state.update {
            it.copy(
                currentTrack = queueManager.currentTrack,
                queue = queueManager.queue,
                currentIndex = queueManager.currentIndex,
                playbackMode = queueManager.playbackMode,
                positionMs = transitioned?.positionMs?.coerceAtLeast(0L) ?: 0L,
                durationMs = transitioned?.durationMs?.takeIf { duration -> duration > 0L }
                    ?: queueManager.currentTrack?.durationMs ?: 0L,
                isSourceSwitched = isCurrentTrackSwitched,
                sourceSwitchNotice = prefetchNotice ?: it.sourceSwitchNotice,
                sourceSwitchRevision = it.sourceSwitchRevision + if (prefetchNotice != null) 1L else 0L,
                error = null
            )
        }
        if (naturallyEnded) onNaturalTrackEnded?.invoke()
        persistSnapshot(force = true)
        prefetchNextTrack(_state.value.currentQuality)
    }

    private fun clearPreloadedState(queueEdited: Boolean = false) {
        invalidatedPreloadId = if (queueEdited) preloadedTrackId ?: invalidatedPreloadId else null
        prefetchAfterSystemResume = false
        preloadedTrackId = null
        preloadedIndex = -1
        preloadedSwitchedTrackId = null
        preloadedSwitchNotice = null
        pendingNextIndex = null
    }

    private sealed interface EnginePlayTarget {
        data class Stream(val resolvedUrl: com.xmusic.core.model.ResolvedMusicUrl) : EnginePlayTarget
        data class Cached(val quality: AudioQuality) : EnginePlayTarget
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
        preserveSwitchedFlag: Boolean = false
    ) {
        val track = queueManager.currentTrack ?: return
        val wasPrepared = hasPreparedCurrentTrack
        val switchingTrack = activeEngineMediaId != null && activeEngineMediaId != track.id
        requestId++
        resolveJob?.cancel()
        prefetchJob?.cancel()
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
        checkedDurationTrackId = null
        if (!preserveSwitchedFlag) {
            isCurrentTrackSwitched = false
        }
        val safeStartMs = startPositionMs.coerceAtLeast(0L)
        resumePositionUntilPlaying = resumeFailurePositionMs
        pendingRestorePositionMs = safeStartMs.takeIf { it > 0L || resumeFailurePositionMs != null }
        val quality = _state.value.currentQuality

        _state.update {
            it.copy(
                currentTrack = track,
                queue = queueManager.queue,
                currentIndex = queueManager.currentIndex,
                playbackMode = queueManager.playbackMode,
                status = PlaybackStatus.LOADING,
                positionMs = resumeFailurePositionMs ?: safeStartMs,
                durationMs = track.durationMs,
                isSourceSwitched = isCurrentTrackSwitched,
                error = null
            )
        }
        persistSnapshot(force = true)

        val myRequestId = requestId
        resolveJob = scope.launch {
            val resolveStartMark = TimeSource.Monotonic.markNow()
            val canAutoSwitch = playAfterResolve &&
                !isCurrentTrackSwitched &&
                isAutoSwitchSourceEnabled() &&
                fallbackProvider != null

            // 激进调度档位 1：原平台已连续失败进入短期熔断（<= -2），直接跳过原平台优先走高分平台换源。
            if (canAutoSwitch && platformPriorityTracker.isCircuitBroken(track.platform)) {
                logger.d(
                    TAG,
                    "原平台 ${track.platform.displayName} 处于短期熔断，直切高优平台换源 (${track.name})；平台分: ${platformPriorityTracker.summary()}"
                )
                val switched = tryResolveFallbackCandidate(
                    originalTrack = track,
                    quality = quality,
                    myRequestId = myRequestId,
                    startPositionMs = safeStartMs,
                    noticePrefix = "已优先换源至"
                )
                ensureActive()
                if (myRequestId != requestId) return@launch
                if (switched) {
                    isResolving = false
                    return@launch
                }
                logger.w(TAG, "熔断直切未能命中其他平台，降级回退尝试原平台 (${track.platform.displayName})")
            }

            // 激进调度档位 2 & 3：
            // - 原平台健康分 < 0（刚失败过 1 次）：0ms 延迟与换源同时并行发车；
            // - 原平台健康分 >= 0（正常）：原平台先跑，1.2s 未返回或提前失败/试听则立刻拉起换源并行竞速。
            if (canAutoSwitch && !platformPriorityTracker.isCircuitBroken(track.platform)) {
                val hedgeDelayMs = if (platformPriorityTracker.scoreOf(track.platform) < 0) {
                    0L
                } else {
                    AUTO_SWITCH_HEDGE_DELAY_MS
                }
                val raceOutcome = racePrimaryAndFallback(
                    track = track,
                    quality = quality,
                    myRequestId = myRequestId,
                    hedgeDelayMs = hedgeDelayMs
                )
                ensureActive()
                if (myRequestId != requestId) return@launch
                when (raceOutcome) {
                    is RaceOutcome.PrimarySuccess -> {
                        val elapsedMs = resolveStartMark.elapsedNow().inWholeMilliseconds
                        logger.d(TAG, "播放链接解析完成 (${track.name}): ${elapsedMs}ms")
                        if (dispatchToEngine(
                                sessionId = myRequestId,
                                track = track,
                                target = EnginePlayTarget.Stream(raceOutcome.resolvedUrl),
                                startPositionMs = safeStartMs,
                                playWhenReady = playAfterResolve
                            )
                        ) {
                            prefetchNextTrack(quality)
                        }
                        return@launch
                    }
                    is RaceOutcome.FallbackSuccess -> {
                        applySwitchedFallbackTrack(
                            sessionId = myRequestId,
                            mergedTrack = raceOutcome.mergedTrack,
                            resolvedUrl = raceOutcome.resolvedUrl,
                            quality = quality,
                            startPositionMs = safeStartMs,
                            noticePrefix = if (raceOutcome.primaryWasTrial) {
                                "检测到试听片段，已自动换源至"
                            } else {
                                "已自动换源至"
                            }
                        )
                        if (raceOutcome.primaryWasTrial) {
                            evictTrialCacheSilently(track, quality)
                        }
                        return@launch
                    }
                    is RaceOutcome.AllFailed -> {
                        // 原平台和换源均失败：若原平台是 30 秒试听且开启智能跳过，则跳过；否则走离线缓存/报错兜底
                        val primaryTrialUrl = raceOutcome.primaryTrialUrl
                        if (primaryTrialUrl != null) {
                            if (isSmartSkipEnabled()) {
                                isResolving = false
                                if (skipToNextOnDurationMismatch(track, 0L, smartSkipDiffThresholdMs + 1L)) {
                                    return@launch
                                }
                            }
                            if (dispatchToEngine(
                                    sessionId = myRequestId,
                                    track = track,
                                    target = EnginePlayTarget.Stream(primaryTrialUrl),
                                    startPositionMs = safeStartMs,
                                    playWhenReady = playAfterResolve
                                )
                            ) {
                                prefetchNextTrack(quality)
                            }
                            return@launch
                        }
                        handleResolveFailure(
                            track = track,
                            quality = quality,
                            myRequestId = myRequestId,
                            safeStartMs = safeStartMs,
                            resolveStartMark = resolveStartMark,
                            error = raceOutcome.primaryError ?: AppError.PlaybackError("播放链接解析失败"),
                            allowFallbackAgain = false
                        )
                        return@launch
                    }
                }
            }

            // 未开启自动换源，或熔断直切全失败后的原平台兜底路径
            val result = try {
                withTimeoutOrNull(PLAYBACK_START_TIMEOUT_MS) { urlResolver.resolve(track, quality) }
                    ?: AppResult.Failure(AppError.PlaybackError("播放链接解析超时"))
            } catch (error: CancellationException) {
                ensureActive()
                AppResult.Failure(AppError.PlaybackError("播放链接解析中断"))
            } catch (error: Exception) {
                logger.e(TAG, "播放链接解析异常", error)
                AppResult.Failure(AppError.PlaybackError("播放链接解析失败"))
            }
            ensureActive()
            if (myRequestId != requestId) return@launch
            when (result) {
                is AppResult.Success -> {
                    val elapsedMs = resolveStartMark.elapsedNow().inWholeMilliseconds
                    val isTrial = playAfterResolve &&
                        !isCurrentTrackSwitched &&
                        isSmartSkipEnabled() &&
                        isTrialResolvedUrl(track, result.data)
                    ensureActive()
                    if (myRequestId != requestId) return@launch
                    if (isTrial) {
                        platformPriorityTracker.recordFailure(track.platform)
                        isResolving = false
                        if (skipToNextOnDurationMismatch(track, 0L, smartSkipDiffThresholdMs + 1L)) {
                            return@launch
                        }
                    } else {
                        platformPriorityTracker.recordSuccess(track.platform)
                    }
                    logger.d(TAG, "播放链接解析完成 (${track.name}): ${elapsedMs}ms")
                    if (dispatchToEngine(
                            sessionId = myRequestId,
                            track = track,
                            target = EnginePlayTarget.Stream(result.data),
                            startPositionMs = safeStartMs,
                            playWhenReady = playAfterResolve
                        )
                    ) {
                        prefetchNextTrack(quality)
                    }
                }
                is AppResult.Failure -> {
                    platformPriorityTracker.recordFailure(track.platform)
                    handleResolveFailure(
                        track = track,
                        quality = quality,
                        myRequestId = myRequestId,
                        safeStartMs = safeStartMs,
                        resolveStartMark = resolveStartMark,
                        error = result.error,
                        allowFallbackAgain = canAutoSwitch
                    )
                }
            }
        }
    }

    private sealed interface RaceOutcome {
        data class PrimarySuccess(val resolvedUrl: com.xmusic.core.model.ResolvedMusicUrl) : RaceOutcome
        data class FallbackSuccess(
            val mergedTrack: Track,
            val resolvedUrl: com.xmusic.core.model.ResolvedMusicUrl,
            val primaryWasTrial: Boolean = false
        ) : RaceOutcome
        data class AllFailed(
            val primaryError: AppError? = null,
            val primaryTrialUrl: com.xmusic.core.model.ResolvedMusicUrl? = null
        ) : RaceOutcome
    }

    /**
     * 原平台与换源并行/对冲竞速：
     * - hedgeDelayMs == 0：原平台与跨平台高优换源同时发车，谁先拿到有效完整版立即胜出并取消另一路；
     * - hedgeDelayMs > 0：原平台先跑，若在 hedgeDelayMs 内未返回或提前失败/试听，立即拉起换源竞速。
     */
    private suspend fun racePrimaryAndFallback(
        track: Track,
        quality: AudioQuality,
        myRequestId: Long,
        hedgeDelayMs: Long
    ): RaceOutcome = coroutineScope {
        val resultChannel = Channel<RaceOutcome?>(capacity = 2)
        val primaryDoneOrFailed = CompletableDeferred<Unit>()
        var primaryError: AppError? = null
        var primaryTrialUrl: com.xmusic.core.model.ResolvedMusicUrl? = null
        var primaryWasTrial = false

        val primaryJob = launch {
            val outcome: RaceOutcome? = try {
                val res = withTimeoutOrNull(AUTO_SWITCH_PRIMARY_TIMEOUT_MS) {
                    urlResolver.resolve(track, quality)
                } ?: AppResult.Failure(AppError.PlaybackError("原平台解析超时(${AUTO_SWITCH_PRIMARY_TIMEOUT_MS}ms)"))
                if (myRequestId != requestId) {
                    null
                } else {
                    when (res) {
                        is AppResult.Success -> {
                            val isTrial = isTrialResolvedUrl(track, res.data)
                            if (isTrial) {
                                platformPriorityTracker.recordFailure(track.platform)
                                primaryWasTrial = true
                                primaryTrialUrl = res.data
                                logger.w(TAG, "起播前探测到试听片段 (${track.name})，唤醒换源竞速；平台分: ${platformPriorityTracker.summary()}")
                                null
                            } else {
                                platformPriorityTracker.recordSuccess(track.platform)
                                RaceOutcome.PrimarySuccess(res.data)
                            }
                        }
                        is AppResult.Failure -> {
                            platformPriorityTracker.recordFailure(track.platform)
                            primaryError = res.error
                            null
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                platformPriorityTracker.recordFailure(track.platform)
                primaryError = AppError.PlaybackError(e.message ?: "原平台解析异常")
                null
            } finally {
                primaryDoneOrFailed.complete(Unit)
            }
            resultChannel.trySend(outcome)
        }

        val fallbackJob = launch {
            if (hedgeDelayMs > 0L) {
                withTimeoutOrNull(hedgeDelayMs) { primaryDoneOrFailed.await() }
            }
            if (myRequestId != requestId) {
                resultChannel.trySend(null)
                return@launch
            }
            if (hedgeDelayMs == 0L) {
                logger.d(TAG, "原平台低分(${platformPriorityTracker.scoreOf(track.platform)})，0延迟并行启动换源竞速 (${track.name})")
            } else if (!primaryDoneOrFailed.isCompleted) {
                logger.d(TAG, "原平台超过 ${hedgeDelayMs}ms 未返回，提前拉起换源对冲竞速 (${track.name})")
            }
            val hit = findFallbackTrackAndUrl(track, quality, myRequestId)
            val outcome = hit?.let { (merged, url) ->
                RaceOutcome.FallbackSuccess(merged, url, primaryWasTrial = primaryWasTrial)
            }
            resultChannel.trySend(outcome)
        }

        var winner: RaceOutcome? = null
        try {
            repeat(2) {
                val item = resultChannel.receive()
                if (item != null && winner == null) {
                    winner = item
                    primaryJob.cancel()
                    fallbackJob.cancel()
                    return@coroutineScope item
                }
            }
        } finally {
            primaryJob.cancel()
            fallbackJob.cancel()
            resultChannel.close()
        }
        RaceOutcome.AllFailed(primaryError = primaryError, primaryTrialUrl = primaryTrialUrl)
    }

    private suspend fun handleResolveFailure(
        track: Track,
        quality: AudioQuality,
        myRequestId: Long,
        safeStartMs: Long,
        resolveStartMark: TimeMark,
        error: AppError,
        allowFallbackAgain: Boolean
    ) {
        val cachedQuality = findFullyCachedQuality(track, quality)
        val suspectedTrialCache = cachedQuality != null && isSuspectedTrialCached(track, cachedQuality)
        currentCoroutineContext().ensureActive()
        if (myRequestId != requestId) return
        if (cachedQuality != null && !suspectedTrialCache) {
            if (dispatchToEngine(
                    sessionId = myRequestId,
                    track = track,
                    target = EnginePlayTarget.Cached(cachedQuality),
                    startPositionMs = safeStartMs,
                    playWhenReady = playAfterResolve
                )
            ) {
                logger.d(TAG, "直链解析失败但命中完整缓存，离线播放: ${cachedQuality.lxKey}")
                return
            }
        }
        if (allowFallbackAgain) {
            isResolving = true
            val switched = tryResolveFallbackCandidate(
                originalTrack = track,
                quality = quality,
                myRequestId = myRequestId,
                startPositionMs = safeStartMs,
                noticePrefix = if (suspectedTrialCache) {
                    "检测到旧版试听缓存，已自动换源至"
                } else {
                    "原音源不可用，已自动换源至"
                }
            )
            currentCoroutineContext().ensureActive()
            if (myRequestId != requestId) return
            isResolving = false
            if (switched) {
                if (suspectedTrialCache && cachedQuality != null) {
                    evictTrialCacheSilently(track, cachedQuality)
                }
                return
            }
        }
        isResolving = false
        if (cachedQuality != null && suspectedTrialCache) {
            if (dispatchToEngine(
                    sessionId = myRequestId,
                    track = track,
                    target = EnginePlayTarget.Cached(cachedQuality),
                    startPositionMs = safeStartMs,
                    playWhenReady = playAfterResolve
                )
            ) {
                logger.d(TAG, "在线换源不可用，回退播放本地缓存: ${cachedQuality.lxKey}")
                return
            }
        }
        val elapsedMs = resolveStartMark.elapsedNow().inWholeMilliseconds
        logger.w(TAG, "播放链接解析失败 (${track.name}, ${elapsedMs}ms): ${error.message}")
        if (!playAfterResolve || !tryAutoSkipOnError()) {
            engine.stop()
            _state.update {
                it.copy(
                    status = PlaybackStatus.ERROR,
                    error = error,
                    errorRevision = it.errorRevision + 1
                )
            }
        }
    }

    private fun applySwitchedFallbackTrack(
        sessionId: Long,
        mergedTrack: Track,
        resolvedUrl: com.xmusic.core.model.ResolvedMusicUrl,
        quality: AudioQuality,
        startPositionMs: Long,
        noticePrefix: String
    ) {
        if (sessionId != requestId) return
        queueManager.updateCurrentTrack(mergedTrack)
        isCurrentTrackSwitched = true
        hasHandledCurrentError = false
        checkedDurationTrackId = null
        val notice = "$noticePrefix ${mergedTrack.platform.displayName}"
        _state.update {
            it.copy(
                currentTrack = mergedTrack,
                queue = queueManager.queue,
                isSourceSwitched = true,
                sourceSwitchNotice = notice,
                sourceSwitchRevision = it.sourceSwitchRevision + 1L,
                error = null
            )
        }
        persistSnapshot(force = true)
        logger.d(TAG, "$notice (${mergedTrack.name})")
        if (dispatchToEngine(
                sessionId = sessionId,
                track = mergedTrack,
                target = EnginePlayTarget.Stream(resolvedUrl),
                startPositionMs = startPositionMs,
                playWhenReady = playAfterResolve
            )
        ) {
            prefetchNextTrack(quality)
        }
    }

    private suspend fun findFullyCachedQuality(track: Track, preferredQuality: AudioQuality): AudioQuality? {
        val cacheManager = audioCacheManager ?: return null
        return try {
            cacheManager.cachedQuality(track, preferredQuality)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            logger.w(TAG, "无法读取本地缓存，继续处理原播放请求：${error.message}")
            null
        }
    }

    private suspend fun isTrialResolvedUrl(track: Track, resolved: com.xmusic.core.model.ResolvedMusicUrl): Boolean {
        val prober = durationProber ?: return false
        val probedMs = try {
            prober.probeDurationMs(resolved.url, resolved.headers)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return false
        return TrialClipDetector.isTrialClip(
            probedDurationMs = probedMs,
            nominalDurationMs = track.durationMs,
            mismatchThresholdMs = smartSkipDiffThresholdMs
        )
    }

    private suspend fun isSuspectedTrialCached(track: Track, quality: AudioQuality): Boolean {
        val cacheManager = audioCacheManager ?: return false
        val cachedBytes = try {
            cacheManager.getCachedContentLength(track.id, track.platform.id, quality.lxKey)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return false
        return TrialClipDetector.isSuspectedTrialCacheSize(cachedBytes, track.durationMs, quality)
    }

    private suspend fun evictTrialCacheSilently(track: Track, quality: AudioQuality) {
        val cacheManager = audioCacheManager ?: return
        try {
            cacheManager.evictTrackCache(track.id, track.platform.id, quality.lxKey)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.w(TAG, "清理试听脏缓存失败 (${track.name}): ${e.message}")
        }
    }

    /**
     * 跨平台搜索并按平台健康度动态排序，采用「每批 2 路并行竞速」筛选第一条可用且非试听的完整版直链：
     * 谁先返回完整版立刻胜出并取消同批其他在途请求，单候选超时 5 秒。
     */
    private suspend fun findFallbackTrackAndUrl(
        originalTrack: Track,
        quality: AudioQuality,
        myRequestId: Long
    ): Pair<Track, com.xmusic.core.model.ResolvedMusicUrl>? {
        val provider = fallbackProvider ?: return null
        val rawCandidates = try {
            withTimeoutOrNull(AUTO_SWITCH_SEARCH_TIMEOUT_MS) {
                provider.findFallbackCandidates(originalTrack)
            }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.w(TAG, "自动换源搜索候选异常: ${e.message}")
            emptyList()
        }
        currentCoroutineContext().ensureActive()
        if (myRequestId != requestId || rawCandidates.isEmpty()) return null

        // 每个平台保留最佳 1 条参与竞速，按平台健康分从高到低排序，最多 2 批 × 2 路并行
        val orderedCandidates = platformPriorityTracker
            .sortCandidatesByPriority(rawCandidates.distinctBy { it.platform })
            .take(MAX_AUTO_SWITCH_CANDIDATES)
        if (orderedCandidates.isEmpty()) return null

        val batches = orderedCandidates.chunked(AUTO_SWITCH_PARALLELISM)
        for ((batchIdx, batch) in batches.withIndex()) {
            currentCoroutineContext().ensureActive()
            if (myRequestId != requestId) return null
            val batchDesc = batch.joinToString(", ") {
                val s = platformPriorityTracker.scoreOf(it.platform)
                "${it.platform.displayName}(${if (s > 0) "+$s" else s})"
            }
            logger.d(TAG, "换源竞速第 ${batchIdx + 1} 批(并行${batch.size}): [$batchDesc]")

            val winner = raceFallbackBatch(
                originalTrack = originalTrack,
                batch = batch,
                quality = quality,
                myRequestId = myRequestId
            )
            currentCoroutineContext().ensureActive()
            if (myRequestId != requestId) return null
            if (winner != null) {
                return winner
            }
        }
        return null
    }

    /**
     * 对同一批候选并行发起「解析直链 + 时长校验」，返回第一个通过校验的完整版并立刻取消同批其余协程。
     */
    private suspend fun raceFallbackBatch(
        originalTrack: Track,
        batch: List<Track>,
        quality: AudioQuality,
        myRequestId: Long
    ): Pair<Track, com.xmusic.core.model.ResolvedMusicUrl>? = coroutineScope {
        val channel = Channel<Pair<Track, com.xmusic.core.model.ResolvedMusicUrl>?>(capacity = batch.size)
        val jobs = batch.map { candidate ->
            launch {
                val hit = try {
                    val resolved = withTimeoutOrNull(AUTO_SWITCH_RESOLVE_TIMEOUT_MS) {
                        urlResolver.resolve(candidate, quality)
                    }
                    if (resolved is AppResult.Success && myRequestId == requestId) {
                        if (isTrialResolvedUrl(candidate, resolved.data)) {
                            platformPriorityTracker.recordFailure(candidate.platform)
                            logger.d(TAG, "自动换源候选仍为试听片段: ${candidate.platform.displayName}")
                            null
                        } else {
                            platformPriorityTracker.recordSuccess(candidate.platform)
                            // 自动换源静默保底：优先保留原曲已有封面，避免迷你播放器切歌期间封面反复跳变。
                            val mergedTrack = if (!originalTrack.coverUrl.isNullOrBlank()) {
                                candidate.copy(
                                    coverUrl = originalTrack.coverUrl,
                                    coverResolvedByRepository = originalTrack.coverResolvedByRepository
                                )
                            } else {
                                candidate
                            }
                            mergedTrack to resolved.data
                        }
                    } else {
                        platformPriorityTracker.recordFailure(candidate.platform)
                        null
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    platformPriorityTracker.recordFailure(candidate.platform)
                    null
                }
                channel.trySend(hit)
            }
        }

        var winner: Pair<Track, com.xmusic.core.model.ResolvedMusicUrl>? = null
        try {
            repeat(batch.size) {
                val outcome = channel.receive()
                if (outcome != null && winner == null) {
                    winner = outcome
                    jobs.forEach { it.cancel() }
                    return@coroutineScope winner
                }
            }
        } finally {
            jobs.forEach { it.cancel() }
            channel.close()
        }
        winner
    }

    /**
     * 在当前曲目解析失败或检测到 30 秒试听片段时，按优先级尝试跨平台候选曲目并起播。
     */
    private suspend fun tryResolveFallbackCandidate(
        originalTrack: Track,
        quality: AudioQuality,
        myRequestId: Long,
        startPositionMs: Long,
        noticePrefix: String
    ): Boolean {
        val hit = findFallbackTrackAndUrl(originalTrack, quality, myRequestId) ?: return false
        val (mergedTrack, resolvedUrl) = hit
        applySwitchedFallbackTrack(
            sessionId = myRequestId,
            mergedTrack = mergedTrack,
            resolvedUrl = resolvedUrl,
            quality = quality,
            startPositionMs = startPositionMs,
            noticePrefix = noticePrefix
        )
        return myRequestId == requestId
    }

    /**
     * 探测实际播放时长与歌曲元数据标称时长的差异：
     * 差值超过阈值（默认 30 秒）时，若开启「自动换源播放」优先尝试跨平台换源；
     * 若换源失败或未开启自动换源，且开启「智能跳过」，则自动跳到下一首。
     */
    private fun tryHandleDurationMismatch(engineState: PlayerEngineState): Boolean {
        val autoSwitch = isAutoSwitchSourceEnabled() && fallbackProvider != null && !isCurrentTrackSwitched
        val smartSkip = isSmartSkipEnabled()
        if (!autoSwitch && !smartSkip) return false
        val currentTrack = queueManager.currentTrack ?: return false
        if (engineState.durationMs <= 0L) return false
        if (engineState.mediaId != null && engineState.mediaId != currentTrack.id) return false
        if (checkedDurationTrackId == currentTrack.id) return false
        checkedDurationTrackId = currentTrack.id
        if (!TrialClipDetector.isTrialClip(engineState.durationMs, currentTrack.durationMs, smartSkipDiffThresholdMs)) {
            return false
        }
        val diffMs = if (currentTrack.durationMs > 0L) abs(engineState.durationMs - currentTrack.durationMs) else engineState.durationMs

        if (autoSwitch) {
            requestId++
            val myRequestId = requestId
            val quality = _state.value.currentQuality
            resolveJob?.cancel()
            prefetchJob?.cancel()
            clearPreloadedState()
            engine.clearUpcoming()
            engine.pause()
            activeEngineMediaId = null
            hasPreparedCurrentTrack = false
            isResolving = true
            resolveJob = scope.launch {
                val switched = tryResolveFallbackCandidate(
                    originalTrack = currentTrack,
                    quality = quality,
                    myRequestId = myRequestId,
                    startPositionMs = 0L,
                    noticePrefix = "检测到试听片段，已自动换源至"
                )
                ensureActive()
                if (myRequestId != requestId) return@launch
                isResolving = false
                if (switched) {
                    // 若当前曲目曾命中老版本 30 秒试听缓存，顺手自愈清理。
                    evictTrialCacheSilently(currentTrack, quality)
                } else if (isSmartSkipEnabled()) {
                    skipToNextOnDurationMismatch(currentTrack, engineState.durationMs, diffMs)
                } else {
                    activeEngineMediaId = currentTrack.id
                    hasPreparedCurrentTrack = true
                    if (playAfterResolve) engine.play()
                    else _state.update { it.copy(status = PlaybackStatus.PAUSED) }
                }
            }
            return true
        }

        return skipToNextOnDurationMismatch(currentTrack, engineState.durationMs, diffMs)
    }

    private fun skipToNextOnDurationMismatch(
        currentTrack: Track,
        actualDurationMs: Long,
        diffMs: Long
    ): Boolean {
        val queue = queueManager.queue
        if (queue.size <= 1 || consecutiveErrorCount >= queue.size - 1) {
            logger.w(
                TAG,
                "实际时长(${actualDurationMs}ms)与标称时长(${currentTrack.durationMs}ms)相差 ${diffMs}ms，但队列无可跳过目标"
            )
            return false
        }
        val next = queueManager.nextIndex(fromAutoEnd = false) ?: return false
        if (next == queueManager.currentIndex) return false
        consecutiveErrorCount++
        val nextTrack = queue.getOrNull(next)
        logger.w(
            TAG,
            "实际时长(${actualDurationMs}ms)与标称时长(${currentTrack.durationMs}ms)相差 ${diffMs}ms，" +
                "智能跳过至下一首 (${consecutiveErrorCount}/${queue.size - 1}): ${nextTrack?.name}"
        )
        queueManager.selectIndex(next)
        loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
        return true
    }

    private fun tryAutoSkipOnError(): Boolean {
        if (resumePositionUntilPlaying != null) return false
        val queue = queueManager.queue
        if (queue.size <= 1 || consecutiveErrorCount >= queue.size - 1) {
            return false
        }
        val next = queueManager.nextIndex(fromAutoEnd = false) ?: return false
        if (next == queueManager.currentIndex) return false
        consecutiveErrorCount++
        val nextTrack = queue.getOrNull(next)
        logger.w(TAG, "当前歌曲播放/解析失败，自动切换到下一首 (${consecutiveErrorCount}/${queue.size - 1}): ${nextTrack?.name}")
        queueManager.selectIndex(next)
        loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
        return true
    }

    /**
     * 预解析并按播放模式把下一首预置到播放器队列，使自动切歌不经过 IDLE。
     */
    private fun prefetchNextTrack(quality: AudioQuality) {
        val queue = queueManager.queue
        if (queue.size <= 1) {
            pendingNextIndex = null
            return
        }
        val firstIndex = queueManager.nextIndex(fromAutoEnd = true) ?: run {
            pendingNextIndex = null
            return
        }
        pendingNextIndex = firstIndex
        val candidates = buildList {
            add(firstIndex)
            // 顺序与列表循环保留顺延能力；随机与单曲循环不做顺延，保持切歌目标可预期。
            when (queueManager.playbackMode) {
                PlaybackMode.ORDER -> addAll((firstIndex + 1)..queue.lastIndex)
                PlaybackMode.REPEAT_ALL -> {
                    var idx = firstIndex
                    repeat(queue.size - 1) {
                        idx = (idx + 1) % queue.size
                        add(idx)
                    }
                }
                PlaybackMode.REPEAT_ONE, PlaybackMode.SHUFFLE -> Unit
            }
        }.distinct().take(MAX_PREFETCH_CANDIDATES)

        val myRequestId = requestId
        prefetchJob = scope.launch {
            if (prefetchDelayMs > 0L) {
                delay(prefetchDelayMs)
                ensureActive()
                if (myRequestId != requestId) return@launch
            }
            for (index in candidates) {
                if (myRequestId != requestId) return@launch
                val candidate = queue.getOrNull(index) ?: continue
                val cachedQuality = findFullyCachedQuality(candidate, quality)
                val suspectedTrialCache = cachedQuality != null && isSuspectedTrialCached(candidate, cachedQuality)
                ensureActive()
                if (myRequestId != requestId) return@launch
                if (cachedQuality != null && !suspectedTrialCache &&
                    engine.appendCachedToPlaylist(candidate, cachedQuality)
                ) {
                    preloadedTrackId = candidate.id
                    preloadedIndex = index
                    logger.d(TAG, "下一首已预置本地缓存: ${candidate.name} (${cachedQuality.lxKey})")
                    return@launch
                }
                val canAutoSwitch = isAutoSwitchSourceEnabled() && fallbackProvider != null
                val primaryCircuitBroken = canAutoSwitch && platformPriorityTracker.isCircuitBroken(candidate.platform)
                try {
                    logger.d(TAG, "后台预解析并预置下一首: ${candidate.name} (${quality.lxKey})")
                    val resolved = if ((suspectedTrialCache || primaryCircuitBroken) && canAutoSwitch) {
                        AppResult.Failure(
                            AppError.PlaybackError(
                                if (primaryCircuitBroken) "原平台已熔断，优先预加载高分平台" else "疑似老版本试听缓存，优先尝试在线换源"
                            )
                        )
                    } else {
                        withTimeoutOrNull(PREFETCH_RESOLVE_TIMEOUT_MS) {
                            urlResolver.resolve(candidate, quality)
                        } ?: AppResult.Failure(AppError.Timeout("后台预解析超时"))
                    }
                    val resolvedSuccess = (resolved as? AppResult.Success)?.data
                    val isTrial = resolvedSuccess != null &&
                        (canAutoSwitch || isSmartSkipEnabled()) &&
                        isTrialResolvedUrl(candidate, resolvedSuccess)
                    ensureActive()
                    if (myRequestId != requestId) return@launch
                    if (resolvedSuccess != null && !isTrial) {
                        platformPriorityTracker.recordSuccess(candidate.platform)
                        if (engine.appendToPlaylist(candidate, resolvedSuccess)) {
                            preloadedTrackId = candidate.id
                            preloadedIndex = index
                            logger.d(TAG, "预解析并预置成功: ${candidate.name}")
                            return@launch
                        }
                    } else {
                        if (!suspectedTrialCache) {
                            platformPriorityTracker.recordFailure(candidate.platform)
                        }
                        if (canAutoSwitch && index == firstIndex) {
                            val fallbackHit = findFallbackTrackAndUrl(candidate, quality, myRequestId)
                            ensureActive()
                            if (myRequestId != requestId) return@launch
                            if (fallbackHit != null) {
                                val (switchedTrack, switchedUrl) = fallbackHit
                                if (suspectedTrialCache && cachedQuality != null) {
                                    evictTrialCacheSilently(candidate, cachedQuality)
                                }
                                if (engine.appendToPlaylist(switchedTrack, switchedUrl)) {
                                    queueManager.replaceAt(index, switchedTrack)
                                    syncQueueSnapshot()
                                    preloadedTrackId = switchedTrack.id
                                    preloadedIndex = index
                                    preloadedSwitchedTrackId = switchedTrack.id
                                    preloadedSwitchNotice = "已自动换源至 ${switchedTrack.platform.displayName}"
                                    logger.d(TAG, "预加载自动换源并预置成功: ${switchedTrack.name} (${switchedTrack.platform.displayName})")
                                    return@launch
                                }
                            }
                        }
                        if (cachedQuality != null && suspectedTrialCache &&
                            engine.appendCachedToPlaylist(candidate, cachedQuality)
                        ) {
                            preloadedTrackId = candidate.id
                            preloadedIndex = index
                            logger.d(TAG, "预加载换源不可用，回退预置本地缓存: ${candidate.name}")
                            return@launch
                        }
                        logger.w(TAG, "预解析未命中完整版，顺延尝试下一首 (${candidate.name})")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logger.w(TAG, "预解析异常，顺延尝试下一首 (${candidate.name}): ${e.message}")
                }
            }
        }
    }

    private fun syncQueueSnapshot() {
        _state.update {
            it.copy(
                queue = queueManager.queue,
                currentIndex = queueManager.currentIndex,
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
