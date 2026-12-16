package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * 播放模式枚举。
 */
@Serializable
enum class PlaybackMode {
    ORDER,
    REPEAT_ALL,
    REPEAT_ONE,
    SHUFFLE
}

/**
 * 播放器运行状态。
 */
enum class PlaybackStatus {
    IDLE,
    LOADING,
    BUFFERING,
    PLAYING,
    PAUSED,
    ENDED,
    ERROR
}

/**
 * 不可变播放状态快照，供 UI 与媒体控制器订阅。
 */
data class PlaybackState(
    val currentTrack: Track? = null,
    val status: PlaybackStatus = PlaybackStatus.IDLE,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackMode: PlaybackMode = PlaybackMode.REPEAT_ALL,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val currentQuality: AudioQuality = AudioQuality.STANDARD_128K,
    val error: AppError? = null,
    val errorRevision: Long = 0
)
