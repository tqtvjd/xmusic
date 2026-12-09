package com.xmusic.core.player

import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

private const val TAG = "DefaultAudioPlayerCtrl"

/**
 * 跨平台默认播控协调器：联动队列状态机、链接解析器与底层音频引擎。
 */
class DefaultAudioPlayerController(
    private val urlResolver: PlayUrlResolver,
    private val engine: AudioPlayerEngine,
    private val scope: CoroutineScope,
    private val queueManager: PlaybackQueueManager = PlaybackQueueManager(),
    private val logger: AppLogger = NoOpAppLogger
) : AudioPlayerController {

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private var resolveJob: Job? = null
    private var prefetchJob: Job? = null
    private var isResolving: Boolean = false

    init {
        engine.setOnTrackEndedListener {
            handleTrackEnded()
        }

        scope.launch {
            engine.engineState.collect { engineState ->
                _state.update { current ->
                    val status = if (isResolving) {
                        PlaybackStatus.LOADING
                    } else {
                        engineState.status
                    }
                    val duration = if (engineState.durationMs > 0L) {
                        engineState.durationMs
                    } else {
                        current.currentTrack?.durationMs ?: 0L
                    }
                    current.copy(
                        status = status,
                        positionMs = if (isResolving) 0L else engineState.positionMs,
                        durationMs = duration,
                        error = if (isResolving) null else engineState.error
                    )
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
        queueManager.setQueue(queue, startIndex)
        loadAndPlayCurrentTrack()
    }

    override fun togglePlayPause() {
        when (_state.value.status) {
            PlaybackStatus.PLAYING -> pause()
            PlaybackStatus.PAUSED -> play()
            PlaybackStatus.IDLE,
            PlaybackStatus.ENDED,
            PlaybackStatus.ERROR -> {
                if (queueManager.currentTrack != null) {
                    loadAndPlayCurrentTrack()
                }
            }
            PlaybackStatus.LOADING,
            PlaybackStatus.BUFFERING -> Unit
        }
    }

    override fun play() {
        engine.play()
    }

    override fun pause() {
        engine.pause()
    }

    override fun skipToNext() {
        val next = queueManager.nextIndex(fromAutoEnd = false) ?: return
        queueManager.selectIndex(next)
        loadAndPlayCurrentTrack()
    }

    override fun skipToPrevious() {
        val prev = queueManager.previousIndex() ?: return
        queueManager.selectIndex(prev)
        loadAndPlayCurrentTrack()
    }

    override fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        engine.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    override fun setPlaybackMode(mode: PlaybackMode) {
        queueManager.setPlaybackMode(mode)
        _state.update { it.copy(playbackMode = mode) }
    }

    override fun cyclePlaybackMode() {
        val nextMode = queueManager.cyclePlaybackMode()
        _state.update { it.copy(playbackMode = nextMode) }
    }

    override fun setPreferredQuality(quality: AudioQuality) {
        val previous = _state.value.currentQuality
        if (previous == quality) return
        _state.update { it.copy(currentQuality = quality) }
        val status = _state.value.status
        if (queueManager.currentTrack != null &&
            (status == PlaybackStatus.PLAYING || status == PlaybackStatus.PAUSED || status == PlaybackStatus.BUFFERING)
        ) {
            loadAndPlayCurrentTrack()
        }
    }

    override fun addToQueue(track: Track) {
        val wasEmpty = queueManager.queue.isEmpty()
        queueManager.addToQueue(track)
        syncQueueSnapshot()
        if (wasEmpty) {
            _state.update { it.copy(currentTrack = queueManager.currentTrack) }
        }
    }

    override fun removeFromQueue(index: Int) {
        val wasCurrent = index == queueManager.currentIndex
        val newCurrent = queueManager.removeAt(index)
        syncQueueSnapshot()
        if (queueManager.queue.isEmpty()) {
            resolveJob?.cancel()
            prefetchJob?.cancel()
            isResolving = false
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
        } else if (wasCurrent && newCurrent != null) {
            loadAndPlayCurrentTrack()
        }
    }

    override fun clearQueue() {
        resolveJob?.cancel()
        prefetchJob?.cancel()
        isResolving = false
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
    }

    override fun release() {
        resolveJob?.cancel()
        prefetchJob?.cancel()
        isResolving = false
        engine.release()
    }

    private fun handleTrackEnded() {
        val next = queueManager.nextIndex(fromAutoEnd = true)
        if (next == null) {
            _state.update { it.copy(status = PlaybackStatus.ENDED) }
            return
        }
        queueManager.selectIndex(next)
        loadAndPlayCurrentTrack()
    }

    private fun loadAndPlayCurrentTrack() {
        val track = queueManager.currentTrack ?: return
        resolveJob?.cancel()
        prefetchJob?.cancel()
        isResolving = true
        val quality = _state.value.currentQuality

        _state.update {
            it.copy(
                currentTrack = track,
                queue = queueManager.queue,
                currentIndex = queueManager.currentIndex,
                playbackMode = queueManager.playbackMode,
                status = PlaybackStatus.LOADING,
                positionMs = 0L,
                durationMs = track.durationMs,
                error = null
            )
        }

        resolveJob = scope.launch {
            val resolveStartMark = TimeSource.Monotonic.markNow()
            try {
                when (val result = urlResolver.resolve(track, quality)) {
                    is AppResult.Success -> {
                        val elapsedMs = resolveStartMark.elapsedNow().inWholeMilliseconds
                        logger.d(TAG, "播放链接解析完成 (${track.name}): ${elapsedMs}ms")
                        isResolving = false
                        engine.prepareAndPlay(track, result.data)
                        prefetchNextTrack(quality)
                    }
                    is AppResult.Failure -> {
                        val elapsedMs = resolveStartMark.elapsedNow().inWholeMilliseconds
                        isResolving = false
                        logger.w(TAG, "播放链接解析失败 (${track.name}, ${elapsedMs}ms): ${result.error.message}")
                        engine.stop()
                        _state.update {
                            it.copy(
                                status = PlaybackStatus.ERROR,
                                error = result.error
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                isResolving = false
                throw e
            }
        }
    }

    private fun prefetchNextTrack(quality: AudioQuality) {
        val queue = queueManager.queue
        if (queue.size <= 1) return
        val currentIdx = queueManager.currentIndex
        val nextIndex = when (queueManager.playbackMode) {
            PlaybackMode.ORDER -> if (currentIdx + 1 < queue.size) currentIdx + 1 else null
            PlaybackMode.REPEAT_ALL,
            PlaybackMode.REPEAT_ONE -> (currentIdx + 1) % queue.size
            PlaybackMode.SHUFFLE -> null
        } ?: return

        val nextTrack = queue.getOrNull(nextIndex) ?: return
        if (nextTrack.id == queueManager.currentTrack?.id) return

        prefetchJob = scope.launch {
            try {
                logger.d(TAG, "后台预解析下一首: ${nextTrack.name} (${quality.lxKey})")
                urlResolver.resolve(nextTrack, quality)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 预解析失败静默忽略，不影响当前播放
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
}
