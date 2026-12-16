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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val TAG = "DefaultAudioPlayerCtrl"
private val PROGRESS_SAVE_INTERVAL = 5.seconds
private const val MAX_PREFETCH_CANDIDATES = 3
private const val PREFETCH_RESOLVE_TIMEOUT_MS = 10_000L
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
    private val isSmartSkipEnabled: () -> Boolean = { false },
    private val smartSkipDiffThresholdMs: Long = DEFAULT_SMART_SKIP_DURATION_DIFF_MS
) : AudioPlayerController {

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    override var requestId: Long = 0L
        private set
    private var resolveJob: Job? = null
    private var prefetchJob: Job? = null
    private var isResolving: Boolean = false
    private var playAfterResolve = true
    private var hasPreparedCurrentTrack: Boolean = false
    private var pendingRestorePositionMs: Long? = null
    private var resumePositionUntilPlaying: Long? = null
    private var lastSavedProgressMark: TimeMark? = null
    private var consecutiveErrorCount: Int = 0
    private var hasHandledCurrentError: Boolean = false
    private var checkedDurationTrackId: String? = null
    private var preloadedTrackId: String? = null
    private var preloadedIndex: Int = -1
    private var pendingNextIndex: Int? = null
    private var prefetchAfterSystemResume = false
    private var onNaturalTrackEnded: (() -> Boolean)? = null

    init {
        engine.setOnTrackEndedListener {
            handleTrackEnded()
        }
        engine.setOnMediaItemChangedListener(::handleEngineMediaItemChanged)
        engine.setOnTransportActionsListener(
            onNext = ::skipToNext,
            onPrevious = ::skipToPrevious,
            onStop = ::pause
        )
        engine.setOnSessionReconnectedListener {
            if (isResolving || !hasPreparedCurrentTrack) return@setOnSessionReconnectedListener
            val track = queueManager.currentTrack ?: return@setOnSessionReconnectedListener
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

        scope.launch {
            engine.engineState.collect { engineState ->
                val wasPlaying = _state.value.status == PlaybackStatus.PLAYING
                val resumePosition = resumePositionUntilPlaying
                _state.update { current ->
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
                    trySmartSkipDurationMismatch(engineState)
                ) {
                    return@collect
                }
                if (hasPreparedCurrentTrack && engineState.status == PlaybackStatus.PLAYING) {
                    resumePositionUntilPlaying = null
                    if (prefetchAfterSystemResume) {
                        prefetchAfterSystemResume = false
                        prefetchNextTrack(_state.value.currentQuality)
                    }
                    consecutiveErrorCount = 0
                    persistSnapshot(force = false)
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
        }
    }

    override fun playTrack(track: Track, queue: List<Track>) {
        val targetQueue = queue.ifEmpty { listOf(track) }
        val startIndex = targetQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        playQueue(targetQueue, startIndex)
    }

    override fun playQueue(queue: List<Track>, startIndex: Int) {
        if (queue.isEmpty()) {
            clearQueue()
            return
        }
        consecutiveErrorCount = 0
        queueManager.setQueue(queue, startIndex)
        loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
    }

    override fun togglePlayPause() {
        if (_state.value.status == PlaybackStatus.PLAYING) pause() else resumeCurrentTrack()
    }

    override fun play() {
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

    override fun resumeCurrentTrack() {
        if (queueManager.currentTrack == null) return
        val current = _state.value
        when (current.status) {
            PlaybackStatus.PLAYING, PlaybackStatus.BUFFERING, PlaybackStatus.LOADING -> return
            else -> Unit
        }
        val position = pendingRestorePositionMs ?: current.positionMs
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

    override fun cancelPendingPlayback() {
        if (_state.value.status == PlaybackStatus.PLAYING) return
        requestId++
        val position = resumePositionUntilPlaying ?: _state.value.positionMs
        resolveJob?.cancel()
        prefetchJob?.cancel()
        clearPreloadedState()
        isResolving = false
        playAfterResolve = false
        hasPreparedCurrentTrack = false
        resumePositionUntilPlaying = null
        pendingRestorePositionMs = position
        engine.stop()
        _state.update {
            it.copy(status = if (it.currentTrack == null) PlaybackStatus.IDLE else PlaybackStatus.PAUSED,
                positionMs = position, error = null)
        }
        persistSnapshot(force = true)
    }

    override fun pause() {
        if (isResolving) playAfterResolve = false
        engine.pause()
        persistSnapshot(force = true)
    }

    override fun setOnNaturalTrackEndedListener(listener: () -> Boolean) {
        onNaturalTrackEnded = listener
    }

    override fun skipToNext() {
        val next = nextTargetIndex() ?: return
        consecutiveErrorCount = 0
        // 已预置的下一项与目标一致时，直接让播放器内部切换，避免重建媒体项进入 IDLE。
        if (next == preloadedIndex &&
            queueManager.queue.getOrNull(next)?.id == preloadedTrackId &&
            engine.playNextInPlaylist()
        ) {
            return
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

    override fun skipToPrevious() {
        val prev = queueManager.previousIndex() ?: return
        consecutiveErrorCount = 0
        queueManager.selectIndex(prev)
        loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
    }

    override fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        if (resumePositionUntilPlaying != null) resumePositionUntilPlaying = clamped
        if (!hasPreparedCurrentTrack && queueManager.currentTrack != null) {
            pendingRestorePositionMs = clamped
            _state.update { it.copy(positionMs = clamped) }
            persistSnapshot(force = true)
            return
        }
        engine.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
        persistSnapshot(force = true)
    }

    override fun setPlaybackMode(mode: PlaybackMode) {
        if (mode == queueManager.playbackMode) return
        prefetchJob?.cancel()
        clearPreloadedState()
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

    override fun setPreferredQuality(quality: AudioQuality) {
        val previous = _state.value.currentQuality
        if (previous == quality) return
        _state.update { it.copy(currentQuality = quality) }
        val status = _state.value.status
        if (hasPreparedCurrentTrack &&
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

    override fun addToQueue(track: Track) {
        val wasEmpty = queueManager.queue.isEmpty()
        queueManager.addToQueue(track)
        syncQueueSnapshot()
        if (wasEmpty) {
            _state.update { it.copy(currentTrack = queueManager.currentTrack) }
        }
        persistSnapshot(force = true)
    }

    override fun removeFromQueue(index: Int) {
        val wasCurrent = index == queueManager.currentIndex
        val newCurrent = queueManager.removeAt(index)
        syncQueueSnapshot()
        if (queueManager.queue.isEmpty()) {
            resolveJob?.cancel()
            prefetchJob?.cancel()
            isResolving = false
            hasPreparedCurrentTrack = false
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
            preloadedTrackId = null
            preloadedIndex = -1
            pendingNextIndex = null
            engine.clearUpcoming()
            if (hasPreparedCurrentTrack && !isResolving) {
                prefetchNextTrack(_state.value.currentQuality)
            }
            persistSnapshot(force = true)
        }
    }

    override fun clearQueue() {
        requestId++
        resolveJob?.cancel()
        prefetchJob?.cancel()
        isResolving = false
        hasPreparedCurrentTrack = false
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

    override fun updateCurrentTrackMetadata(track: Track) {
        val current = queueManager.currentTrack ?: return
        if (current.id != track.id || current.platform != track.platform) return
        queueManager.updateCurrentTrack(track)
        syncQueueSnapshot()
        engine.updateTrackMetadata(track)
        persistSnapshot(force = true)
    }

    override fun restoreSnapshot(snapshot: PlaybackSnapshot, autoPlay: Boolean) {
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
        hasHandledCurrentError = false
        checkedDurationTrackId = null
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

    override fun adoptResumedSnapshot(snapshot: PlaybackSnapshot) {
        restoreSnapshot(snapshot, autoPlay = false)
        hasPreparedCurrentTrack = queueManager.currentTrack != null
        prefetchAfterSystemResume = hasPreparedCurrentTrack
    }

    override fun release() {
        persistSnapshot(force = true)
        resolveJob?.cancel()
        prefetchJob?.cancel()
        isResolving = false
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
     */
    private fun handleEngineMediaItemChanged(mediaId: String, naturallyEnded: Boolean) {
        val queue = queueManager.queue
        val index = preloadedIndex.takeIf { it in queue.indices && queue[it].id == mediaId }
            ?: queue.indexOfFirst { it.id == mediaId }
        if (index < 0) return
        val isSameTrack = index == queueManager.currentIndex
        clearPreloadedState()
        isResolving = false
        hasPreparedCurrentTrack = true
        hasHandledCurrentError = false
        checkedDurationTrackId = null
        pendingRestorePositionMs = null
        if (!isSameTrack) {
            resumePositionUntilPlaying = null
            consecutiveErrorCount = 0
            queueManager.selectIndex(index)
        }
        _state.update {
            it.copy(
                currentTrack = queueManager.currentTrack,
                queue = queueManager.queue,
                currentIndex = queueManager.currentIndex,
                playbackMode = queueManager.playbackMode,
                positionMs = 0L,
                durationMs = queueManager.currentTrack?.durationMs ?: 0L,
                error = null
            )
        }
        if (naturallyEnded) onNaturalTrackEnded?.invoke()
        persistSnapshot(force = true)
        prefetchNextTrack(_state.value.currentQuality)
    }

    private fun clearPreloadedState() {
        prefetchAfterSystemResume = false
        preloadedTrackId = null
        preloadedIndex = -1
        pendingNextIndex = null
    }

    private fun loadAndPlayCurrentTrack(
        startPositionMs: Long,
        playWhenReady: Boolean,
        resumeFailurePositionMs: Long? = null
    ) {
        val track = queueManager.currentTrack ?: return
        requestId++
        resolveJob?.cancel()
        prefetchJob?.cancel()
        clearPreloadedState()
        isResolving = true
        playAfterResolve = playWhenReady
        hasPreparedCurrentTrack = false
        hasHandledCurrentError = false
        checkedDurationTrackId = null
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
                error = null
            )
        }
        persistSnapshot(force = true)

        val myRequestId = requestId
        resolveJob = scope.launch {
            val resolveStartMark = TimeSource.Monotonic.markNow()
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
                    logger.d(TAG, "播放链接解析完成 (${track.name}): ${elapsedMs}ms")
                    isResolving = false
                    hasPreparedCurrentTrack = true
                    engine.prepareAndPlay(
                        track = track,
                        resolvedUrl = result.data,
                        startPositionMs = safeStartMs,
                        playWhenReady = playAfterResolve
                    )
                    prefetchNextTrack(quality)
                }
                is AppResult.Failure -> {
                    val cachedQuality = findFullyCachedQuality(track, quality)
                    ensureActive()
                    if (myRequestId != requestId) return@launch
                    isResolving = false
                    if (cachedQuality != null) {
                        hasPreparedCurrentTrack = true
                        hasPreparedCurrentTrack = engine.prepareCachedAndPlay(
                            track = track,
                            quality = cachedQuality,
                            startPositionMs = safeStartMs,
                            playWhenReady = playAfterResolve
                        )
                        if (hasPreparedCurrentTrack) {
                            logger.d(TAG, "直链解析失败但命中完整缓存，离线播放: ${cachedQuality.lxKey}")
                            return@launch
                        }
                    }
                    val elapsedMs = resolveStartMark.elapsedNow().inWholeMilliseconds
                    logger.w(TAG, "播放链接解析失败 (${track.name}, ${elapsedMs}ms): ${result.error.message}")
                    if (!playAfterResolve || !tryAutoSkipOnError()) {
                        engine.stop()
                        _state.update {
                            it.copy(
                                status = PlaybackStatus.ERROR,
                                error = result.error,
                                errorRevision = it.errorRevision + 1
                            )
                        }
                    }
                }
            }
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

    /**
     * 探测实际播放时长与歌曲元数据标称时长的差异：
     * 开启「智能跳过」且差值超过阈值（默认 30 秒）时，自动跳到下一首；
     * 若队列只有 1 首或已连续跳过一轮，则停止跳过防止死循环。
     */
    private fun trySmartSkipDurationMismatch(engineState: PlayerEngineState): Boolean {
        if (!isSmartSkipEnabled()) return false
        val currentTrack = queueManager.currentTrack ?: return false
        if (currentTrack.durationMs <= 0L || engineState.durationMs <= 0L) return false
        if (engineState.mediaId != null && engineState.mediaId != currentTrack.id) return false
        if (checkedDurationTrackId == currentTrack.id) return false
        checkedDurationTrackId = currentTrack.id
        val diffMs = abs(engineState.durationMs - currentTrack.durationMs)
        if (diffMs <= smartSkipDiffThresholdMs) return false

        val queue = queueManager.queue
        if (queue.size <= 1 || consecutiveErrorCount >= queue.size - 1) {
            logger.w(
                TAG,
                "实际时长(${engineState.durationMs}ms)与标称时长(${currentTrack.durationMs}ms)相差 ${diffMs}ms，但队列无可跳过目标"
            )
            return false
        }
        val next = queueManager.nextIndex(fromAutoEnd = false) ?: return false
        if (next == queueManager.currentIndex) return false
        consecutiveErrorCount++
        val nextTrack = queue.getOrNull(next)
        logger.w(
            TAG,
            "实际时长(${engineState.durationMs}ms)与标称时长(${currentTrack.durationMs}ms)相差 ${diffMs}ms，" +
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
            for (index in candidates) {
                if (myRequestId != requestId) return@launch
                val candidate = queue.getOrNull(index) ?: continue
                val cachedQuality = findFullyCachedQuality(candidate, quality)
                ensureActive()
                if (myRequestId != requestId) return@launch
                if (cachedQuality != null &&
                    engine.appendCachedToPlaylist(candidate, cachedQuality)
                ) {
                    preloadedTrackId = candidate.id
                    preloadedIndex = index
                    logger.d(TAG, "下一首已预置本地缓存: ${candidate.name} (${cachedQuality.lxKey})")
                    return@launch
                }
                try {
                    logger.d(TAG, "后台预解析并预置下一首: ${candidate.name} (${quality.lxKey})")
                    val resolved = withTimeoutOrNull(PREFETCH_RESOLVE_TIMEOUT_MS) {
                        urlResolver.resolve(candidate, quality)
                    } ?: AppResult.Failure(AppError.Timeout("后台预解析超时"))
                    when (resolved) {
                        is AppResult.Success -> {
                            ensureActive()
                            if (myRequestId != requestId) return@launch
                            if (engine.appendToPlaylist(candidate, resolved.data)) {
                                preloadedTrackId = candidate.id
                                preloadedIndex = index
                                logger.d(TAG, "预解析并预置成功: ${candidate.name}")
                                return@launch
                            }
                        }
                        is AppResult.Failure -> {
                            logger.w(TAG, "预解析失败，顺延尝试下一首 (${candidate.name}): ${resolved.error.message}")
                        }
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
        val nowMark = lastSavedProgressMark
        if (!force && nowMark != null && nowMark.elapsedNow() < PROGRESS_SAVE_INTERVAL) {
            return
        }
        lastSavedProgressMark = TimeSource.Monotonic.markNow()
        callback(captureSnapshot())
    }
}
