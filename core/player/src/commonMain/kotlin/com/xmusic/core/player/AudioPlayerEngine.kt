package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import kotlinx.coroutines.flow.StateFlow

/**
 * 底层音频播放引擎状态快照。
 */
data class PlayerEngineState(
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val error: AppError? = null
)

/**
 * 平台无关的底层音频播放引擎抽象（Android 由 Media3 实现）。
 */
interface AudioPlayerEngine {
    val engineState: StateFlow<PlayerEngineState>

    fun prepareAndPlay(track: Track, resolvedUrl: ResolvedMusicUrl)
    fun prepareAndPlay(
        track: Track,
        resolvedUrl: ResolvedMusicUrl,
        startPositionMs: Long,
        playWhenReady: Boolean
    ) = prepareAndPlay(track, resolvedUrl)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun stop()
    fun release()
    fun setOnTrackEndedListener(listener: () -> Unit)
    fun setOnTransportActionsListener(
        onNext: () -> Unit,
        onPrevious: () -> Unit,
        onStop: () -> Unit
    ) {}
}
