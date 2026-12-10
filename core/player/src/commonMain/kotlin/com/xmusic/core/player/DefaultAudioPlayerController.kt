package com.xmusic.core.player

import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackSnapshot
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val TAG = "DefaultAudioPlayerCtrl"
private val PROGRESS_SAVE_INTERVAL = 5.seconds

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
    private val onSaveSnapshot: ((PlaybackSnapshot) -> Unit)? = null
) : AudioPlayerController {

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var resolveJob: Job? = null
    private var prefetchJob: Job? = null
    private var isResolving: Boolean = false
    private var hasPreparedCurrentTrack: Boolean = false
    private var pendingRestorePositionMs: Long? = null
    private var lastSavedProgressMark: TimeMark? = null
    private var consecutiveErrorCount: Int = 0
    private var hasHandledCurrentError: Boolean = false

    init {
        engine.setOnTrackEndedListener {
            handleTrackEnded()
        }
        engine.setOnTransportActionsListener(
            onNext = ::skipToNext,
            onPrevious = ::skipToPrevious,
            onStop = ::pause
        )

        scope.launch {
            engine.engineState.collect { engineState ->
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
                if (hasPreparedCurrentTrack && engineState.status == PlaybackStatus.PLAYING) {
                    consecutiveErrorCount = 0
                    persistSnapshot(force = false)
                } else if (hasPreparedCurrentTrack &&
                    engineState.status == PlaybackStatus.ERROR &&
                    !hasHandledCurrentError
                ) {
                    hasHandledCurrentError = true
                    tryAutoSkipOnError()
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
        when (_state.value.status) {
            PlaybackStatus.PLAYING -> pause()
            PlaybackStatus.PAUSED -> play()
            PlaybackStatus.IDLE,
            PlaybackStatus.ENDED,
            PlaybackStatus.ERROR -> {
                if (queueManager.currentTrack != null) {
                    loadAndPlayCurrentTrack(
                        startPositionMs = pendingRestorePositionMs ?: 0L,
                        playWhenReady = true
                    )
                }
            }
            PlaybackStatus.LOADING,
            PlaybackStatus.BUFFERING -> Unit
        }
    }

    override fun play() {
        if (!hasPreparedCurrentTrack && queueManager.currentTrack != null) {
            loadAndPlayCurrentTrack(
                startPositionMs = pendingRestorePositionMs ?: 0L,
                playWhenReady = true
            )
        } else {
            engine.play()
        }
    }

    override fun pause() {
        engine.pause()
        persistSnapshot(force = true)
    }

    override fun skipToNext() {
        val next = queueManager.nextIndex(fromAutoEnd = false) ?: return
        consecutiveErrorCount = 0
        queueManager.selectIndex(next)
        loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
    }

    override fun skipToPrevious() {
        val prev = queueManager.previousIndex() ?: return
        consecutiveErrorCount = 0
        queueManager.selectIndex(prev)
        loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
    }

    override fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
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
        queueManager.setPlaybackMode(mode)
        _state.update { it.copy(playbackMode = mode) }
        persistSnapshot(force = true)
    }

    override fun cyclePlaybackMode() {
        val nextMode = queueManager.cyclePlaybackMode()
        _state.update { it.copy(playbackMode = nextMode) }
        persistSnapshot(force = true)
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
            persistSnapshot(force = true)
        }
    }

    override fun clearQueue() {
        resolveJob?.cancel()
        prefetchJob?.cancel()
        isResolving = false
        hasPreparedCurrentTrack = false
        pendingRestorePositionMs = null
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

    override fun restoreSnapshot(snapshot: PlaybackSnapshot, autoPlay: Boolean) {
        if (snapshot.queue.isEmpty()) return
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
        consecutiveErrorCount = 0
        pendingRestorePositionMs = safePos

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

    override fun release() {
        persistSnapshot(force = true)
        resolveJob?.cancel()
        prefetchJob?.cancel()
        isResolving = false
        engine.release()
    }

    private fun handleTrackEnded() {
        val next = queueManager.nextIndex(fromAutoEnd = true)
        if (next == null) {
            _state.update { it.copy(status = PlaybackStatus.ENDED) }
            persistSnapshot(force = true)
            return
        }
        queueManager.selectIndex(next)
        loadAndPlayCurrentTrack(startPositionMs = 0L, playWhenReady = true)
    }

    private fun loadAndPlayCurrentTrack(
        startPositionMs: Long,
        playWhenReady: Boolean
    ) {
        val track = queueManager.currentTrack ?: return
        resolveJob?.cancel()
        prefetchJob?.cancel()
        isResolving = true
        hasPreparedCurrentTrack = false
        hasHandledCurrentError = false
        val safeStartMs = startPositionMs.coerceAtLeast(0L)
        pendingRestorePositionMs = safeStartMs.takeIf { it > 0L }
        val quality = _state.value.currentQuality

        _state.update {
            it.copy(
                currentTrack = track,
                queue = queueManager.queue,
                currentIndex = queueManager.currentIndex,
                playbackMode = queueManager.playbackMode,
                status = PlaybackStatus.LOADING,
                positionMs = safeStartMs,
                durationMs = track.durationMs,
                error = null
            )
        }
        persistSnapshot(force = true)

        resolveJob = scope.launch {
            val resolveStartMark = TimeSource.Monotonic.markNow()
            try {
                when (val result = urlResolver.resolve(track, quality)) {
                    is AppResult.Success -> {
                        val elapsedMs = resolveStartMark.elapsedNow().inWholeMilliseconds
                        logger.d(TAG, "播放链接解析完成 (${track.name}): ${elapsedMs}ms")
                        isResolving = false
                        hasPreparedCurrentTrack = true
                        engine.prepareAndPlay(
                            track = track,
                            resolvedUrl = result.data,
                            startPositionMs = safeStartMs,
                            playWhenReady = playWhenReady
                        )
                        prefetchNextTrack(quality)
                    }
                    is AppResult.Failure -> {
                        val cachedFallback = findCachedFallbackUrl(track, quality)
                        if (cachedFallback != null) {
                            logger.d(TAG, "直链解析失败但命中本地缓存，离线播放: ${track.name} (${cachedFallback.quality.lxKey})")
                            isResolving = false
                            hasPreparedCurrentTrack = true
                            engine.prepareAndPlay(
                                track = track,
                                resolvedUrl = cachedFallback,
                                startPositionMs = safeStartMs,
                                playWhenReady = playWhenReady
                            )
                        } else {
                            val elapsedMs = resolveStartMark.elapsedNow().inWholeMilliseconds
                            isResolving = false
                            logger.w(TAG, "播放链接解析失败 (${track.name}, ${elapsedMs}ms): ${result.error.message}")
                            if (!tryAutoSkipOnError()) {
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
            } catch (e: CancellationException) {
                isResolving = false
                throw e
            }
        }
    }

    private fun findCachedFallbackUrl(track: Track, preferredQuality: AudioQuality): ResolvedMusicUrl? {
        val cacheManager = audioCacheManager ?: return null
        val candidates = listOf(preferredQuality) + AudioQuality.entries.filterNot { it == preferredQuality }
        for (q in candidates) {
            if (cacheManager.isTrackCached(track.id, track.platform.id, q.lxKey)) {
                return ResolvedMusicUrl(
                    url = "https://xmusic.local/cache/${track.platform.id}/${track.id}/${q.lxKey}",
                    quality = q,
                    platform = track.platform
                )
            }
        }
        return null
    }

    private fun tryAutoSkipOnError(): Boolean {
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

    private fun prefetchNextTrack(quality: AudioQuality) {
        val queue = queueManager.queue
        if (queue.size <= 1) return
        val currentIdx = queueManager.currentIndex.coerceIn(0, queue.lastIndex)
        val candidates = buildList {
            when (queueManager.playbackMode) {
                PlaybackMode.ORDER -> {
                    for (idx in (currentIdx + 1) until queue.size) {
                        add(queue[idx])
                    }
                }
                PlaybackMode.REPEAT_ALL,
                PlaybackMode.REPEAT_ONE,
                PlaybackMode.SHUFFLE -> {
                    for (offset in 1 until queue.size) {
                        add(queue[(currentIdx + offset) % queue.size])
                    }
                }
            }
        }
        if (candidates.isEmpty()) return

        prefetchJob = scope.launch {
            for (candidate in candidates) {
                if (findCachedFallbackUrl(candidate, quality) != null) {
                    logger.d(TAG, "下一首已存在本地缓存，无需预解析: ${candidate.name}")
                    return@launch
                }
                try {
                    logger.d(TAG, "后台预解析下一首: ${candidate.name} (${quality.lxKey})")
                    when (val res = urlResolver.resolve(candidate, quality)) {
                        is AppResult.Success -> {
                            logger.d(TAG, "预解析成功: ${candidate.name}")
                            return@launch
                        }
                        is AppResult.Failure -> {
                            logger.w(TAG, "预解析失败，顺延尝试下一首 (${candidate.name}): ${res.error.message}")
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
