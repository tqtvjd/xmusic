package com.xmusic.core.player

import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** 倒计时期间的剩余时间刷新间隔。 */
private val REMAINING_REFRESH_INTERVAL = 1.seconds

/** 判定「已播到结尾」的进度容差，需大于底层进度轮询间隔。 */
private const val TRACK_END_TOLERANCE_MS = 2_000L

/** 判定播放位置回跳（单曲循环重播）的容差。 */
private const val POSITION_WRAP_TOLERANCE_MS = 3_000L

/**
 * 睡眠定时预设：固定时长或「播完当前曲目」。
 */
enum class SleepTimerPreset(val duration: Duration?) {
    MINUTES_15(15.minutes),
    MINUTES_30(30.minutes),
    MINUTES_60(60.minutes),
    END_OF_CURRENT_TRACK(null);

    /** 是否为「播完当前曲目」模式。 */
    val isEndOfCurrentTrack: Boolean get() = duration == null
}

/**
 * 睡眠定时状态快照。
 *
 * @property preset 当前生效的预设，`null` 表示未开启。
 * @property remainingMs 预计剩余毫秒数，「播完当前曲目」模式按当前曲目剩余时长估算；未知时为 `null`。
 */
data class SleepTimerState(
    val preset: SleepTimerPreset? = null,
    val remainingMs: Long? = null
) {
    /** 是否存在生效中的定时。 */
    val isActive: Boolean get() = preset != null
}

/**
 * 进程内睡眠定时内核：基于单调时钟计时，到期后统一调用 [AudioPlayerController.pause]。
 *
 * 说明：
 * - 仅维护进程内状态，不持久化，进程重建后自然清空。
 * - 计时与播放状态解耦：暂停播放不会中断倒计时。
 * - 「播完当前曲目」模式通过观测 [AudioPlayerController.state] 判定曲目自然结束；
 *   用户手动切歌时改为跟随新曲目继续等待。
 */
class SleepTimer(
    private val controller: AudioPlayerController,
    private val scope: CoroutineScope,
    private val timeSource: TimeSource = TimeSource.Monotonic
) {

    private val _state = MutableStateFlow(SleepTimerState())

    /** 对外暴露的定时状态，供后续 UI 展示剩余时间。 */
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    private var countdownJob: Job? = null
    private var startedAt: TimeMark? = null
    private var totalDuration: Duration? = null

    private var observedTrackId: String? = null
    private var observedPositionMs: Long = 0L
    private var observedAtEnd: Boolean = false

    init {
        scope.launch {
            controller.state.collect(::onPlaybackStateChanged)
        }
    }

    /**
     * 设置睡眠定时。重复设置会取消旧定时，以本次为准。
     */
    fun setPreset(preset: SleepTimerPreset) {
        stopCountdown()
        if (preset.isEndOfCurrentTrack) {
            armEndOfCurrentTrack(controller.state.value)
            _state.value = SleepTimerState(
                preset = preset,
                remainingMs = remainingOfTrack(controller.state.value)
            )
            return
        }
        startedAt = timeSource.markNow()
        totalDuration = preset.duration
        _state.value = SleepTimerState(
            preset = preset,
            remainingMs = preset.duration?.inWholeMilliseconds
        )
        countdownJob = scope.launch { runCountdown() }
    }

    /**
     * 取消睡眠定时，之后不再触发暂停。
     */
    fun cancel() {
        stopCountdown()
        clearObservation()
        _state.value = SleepTimerState()
    }

    /**
     * 重置当前预设：固定时长从此刻重新计时，「播完当前曲目」按当前曲目重新等待。
     */
    fun reset() {
        val preset = _state.value.preset ?: return
        setPreset(preset)
    }

    private suspend fun runCountdown() {
        while (true) {
            val remaining = remainingDuration() ?: return
            if (remaining <= Duration.ZERO) {
                expire()
                return
            }
            _state.value = SleepTimerState(
                preset = _state.value.preset,
                remainingMs = remaining.inWholeMilliseconds
            )
            delay(minOf(remaining, REMAINING_REFRESH_INTERVAL))
        }
    }

    private fun remainingDuration(): Duration? {
        val start = startedAt ?: return null
        val total = totalDuration ?: return null
        return total - start.elapsedNow()
    }

    /**
     * 到期：先清空定时状态再暂停，避免暂停引发的状态回调再次触发。
     */
    private fun expire() {
        val preset = _state.value.preset
        countdownJob = null
        startedAt = null
        totalDuration = null
        clearObservation()
        _state.value = SleepTimerState()
        if (preset != null) {
            controller.pause()
        }
    }

    private fun stopCountdown() {
        countdownJob?.cancel()
        countdownJob = null
        startedAt = null
        totalDuration = null
    }

    private fun clearObservation() {
        observedTrackId = null
        observedPositionMs = 0L
        observedAtEnd = false
    }

    /**
     * 「播完当前曲目」模式下观测播放状态：自然结束即暂停，手动切歌则重新等待。
     */
    private fun onPlaybackStateChanged(playback: PlaybackState) {
        if (_state.value.preset != SleepTimerPreset.END_OF_CURRENT_TRACK) return

        val trackId = playback.currentTrack?.id
        if (trackId == null) {
            clearObservation()
            return
        }

        // 队列播完（如顺序播放到最后一首）由播放器直接上报 ENDED。
        if (playback.status == PlaybackStatus.ENDED) {
            expire()
            return
        }

        val previousPositionMs = observedPositionMs
        val trackChanged = trackId != observedTrackId
        val positionWrapped = !trackChanged &&
            playback.positionMs + POSITION_WRAP_TOLERANCE_MS < previousPositionMs

        val finishedNaturally = observedAtEnd && (trackChanged || positionWrapped)
        if (finishedNaturally) {
            expire()
            return
        }

        if (trackChanged) {
            // 手动切歌：跟随新曲目继续等待。
            observedTrackId = trackId
            observedAtEnd = false
        }
        observedPositionMs = playback.positionMs
        if (reachedEnd(playback)) {
            observedAtEnd = true
        }
        _state.value = SleepTimerState(
            preset = SleepTimerPreset.END_OF_CURRENT_TRACK,
            remainingMs = remainingOfTrack(playback)
        )
    }

    private fun armEndOfCurrentTrack(playback: PlaybackState) {
        observedTrackId = playback.currentTrack?.id
        observedPositionMs = playback.positionMs
        observedAtEnd = reachedEnd(playback)
    }

    private fun reachedEnd(playback: PlaybackState): Boolean {
        return playback.durationMs > 0L &&
            playback.positionMs >= playback.durationMs - TRACK_END_TOLERANCE_MS
    }

    private fun remainingOfTrack(playback: PlaybackState): Long? {
        if (playback.durationMs <= 0L) return null
        return (playback.durationMs - playback.positionMs).coerceAtLeast(0L)
    }
}
