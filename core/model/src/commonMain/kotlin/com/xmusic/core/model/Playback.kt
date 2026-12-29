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
    /** 当前曲目实际生效的播放音质（弱网临时降级、移动网络音质限制或自动降级后可能与偏好音质不同）。 */
    val activeQuality: AudioQuality? = null,
    /** 当前曲目是否已通过弱网提示执行过临时降低音质（切歌或手动改选偏好音质后自动重置）。 */
    val isWeakQualityDowngraded: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    /** 当前播放曲目是否已经过自动或手动换源。 */
    val isSourceSwitched: Boolean = false,
    /** 当前实际播放音频流所属平台（未换源时为原曲平台或 null，换源后为实际生效平台）。 */
    val activeSourcePlatform: MusicPlatform? = null,
    /** 当前实际播放音频流对应的目标平台原始曲目（仅换源后非空，保留目标平台真实歌名/歌手/ID 供歌词联动）。 */
    val activeSourceTrack: Track? = null,
    /** 最近一次换源轻提示文案，供 UI 响应并展示 Toast。 */
    val sourceSwitchNotice: String? = null,
    val sourceSwitchRevision: Long = 0L,
    val error: AppError? = null,
    val errorRevision: Long = 0,
    /** 当前队列是否存在可回退的上一首（兼容旧调用方字段）。 */
    val hasPlayedPrevious: Boolean = false
)

/**
 * 播放进度时钟锚点，供桌面歌词与逐字卡拉 OK 歌词在本地渲染帧平滑插值，
 * 避免高频广播全量 [PlaybackState] 引起整树重组与耗电。
 */
data class PlaybackClockAnchor(
    val positionMs: Long = 0L,
    val anchoredRealtimeMs: Long = 0L,
    val speed: Float = 1.0f,
    val isPlaying: Boolean = false
) {
    /**
     * 基于单调时钟 [nowRealtimeMs] 推算当前精确播放位置（毫秒）。
     */
    fun estimatedPositionMs(nowRealtimeMs: Long): Long {
        val base = positionMs.coerceAtLeast(0L)
        if (!isPlaying || anchoredRealtimeMs <= 0L) return base
        val elapsedMs = (nowRealtimeMs - anchoredRealtimeMs).coerceAtLeast(0L)
        val safeSpeed = speed.coerceIn(0.5f, 2.0f)
        return (base + (elapsedMs * safeSpeed).toLong()).coerceAtLeast(0L)
    }
}
