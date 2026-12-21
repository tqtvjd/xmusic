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
    val playbackSpeed: Float = 1.0f,
    /** 当前播放曲目是否已经过自动或手动换源。 */
    val isSourceSwitched: Boolean = false,
    /** 最近一次换源轻提示文案，供 UI 响应并展示 Toast。 */
    val sourceSwitchNotice: String? = null,
    val sourceSwitchRevision: Long = 0L,
    val error: AppError? = null,
    val errorRevision: Long = 0,
    /** 当前队列是否存在可回退的上一首（兼容旧调用方字段）。 */
    val hasPlayedPrevious: Boolean = false
)
