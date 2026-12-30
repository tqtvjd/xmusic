package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.PlaybackClockAnchor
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
    val error: AppError? = null,
    /** 当前引擎装载的曲目 ID，用于防止切歌瞬间旧曲目时长串台。 */
    val mediaId: String? = null,
    /** 按引擎单调递增，隔离同曲不同装载和定位之前的旧采样。 */
    val instance: Long = 0L,
    val seekRevision: Long = 0L
)

/**
 * 平台无关的底层音频播放引擎抽象（Android 由 Media3 实现）。
 */
interface AudioPlayerEngine {
    /** 平台支持时提供包含深度休眠时间的单调时钟。 */
    fun elapsedRealtimeMs(): Long? = null

    /** 最近一次确认追加的装载编号。零表示引擎没有编号能力。 */
    val appendedInstance: Long get() = 0L

    fun registerControls(controls: SessionControls) {}
    fun refreshActions() {}
    fun reserveWindow(track: Track): String = track.id
    fun acceptWindow(id: String) {}

    /** 音频未就绪时供系统面板展示的歌曲，空值撤销展示。 */
    fun showTarget(target: PlaybackTarget?) {}

    /** 更新系统媒体通知栏上的加载状态提示（位于应用名称后，传 null 清除）。 */
    fun updateLoadingStatus(statusText: String?) {}

    val engineState: StateFlow<PlayerEngineState>

    fun prepareAndPlay(track: Track, resolvedUrl: ResolvedMusicUrl)
    fun prepareAndPlay(
        track: Track,
        resolvedUrl: ResolvedMusicUrl,
        startPositionMs: Long,
        playWhenReady: Boolean
    ) = prepareAndPlay(track, resolvedUrl)

    /** 接受只从本地音频缓存读取的播放请求。 */
    fun prepareCachedAndPlay(
        track: Track,
        quality: AudioQuality,
        startPositionMs: Long,
        playWhenReady: Boolean
    ): Boolean = false

    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    /** 设置播放倍速（默认 1.0f，支持 0.5f..2.0f）。 */
    fun setPlaybackSpeed(speed: Float) {}
    /** 通知引擎宿主界面前后台状态：等价于更新 [ProgressDemandSource.APP_FOREGROUND] 消费者。 */
    fun setUiForeground(foreground: Boolean) {
        setProgressDemandActive(ProgressDemandSource.APP_FOREGROUND, foreground)
    }
    /**
     * 按消费者来源更新定时进度锚点校准门控（如应用前台、桌面悬浮歌词）。
     * 只要至少有一个消费者活跃且播放中，就会保持定时进度锚点刷新。
     */
    fun setProgressDemandActive(source: ProgressDemandSource, active: Boolean) {}
    /** 读取最新播放进度时钟锚点，供桌面歌词或逐字卡拉 OK 在渲染帧内本地平滑插值。 */
    fun currentClockAnchor(): PlaybackClockAnchor = PlaybackClockAnchor(
        positionMs = engineState.value.positionMs,
        isPlaying = engineState.value.status == PlaybackStatus.PLAYING
    )
    /** 返回基于当前单调时钟推算的精确播放位置（毫秒），跨平台免依赖 Android SystemClock。 */
    fun currentEstimatedPositionMs(): Long = engineState.value.positionMs
    /** 清除预置的后续媒体项，保留当前曲目和进度。 */
    fun clearUpcoming() {}
    fun stop()
    fun release()

    /**
     * 仅更新当前曲目的展示元数据，不打断播放。
     */
    fun updateTrackMetadata(track: Track) {}

    /**
     * 将已解析的下一首追加到播放器队列，切歌时无需重建媒体项，避免进入 IDLE。
     */
    fun appendToPlaylist(track: Track, resolvedUrl: ResolvedMusicUrl): Boolean = false

    /**
     * 追加只从本地音频缓存读取的下一首，作用同 [appendToPlaylist]。
     */
    fun appendCachedToPlaylist(track: Track, quality: AudioQuality): Boolean = false

    /**
     * 仅在播放器下一项与目标一致时切换，否则返回 false 由调用方重建。
     */
    fun playNextInPlaylist(targetMediaId: String): Boolean = false

    /**
     * 底层播放器切换媒体项时回调媒体 ID，并区分曲目自然结束和主动切换。
     */
    fun setOnMediaItemChangedListener(listener: (mediaId: String, naturallyEnded: Boolean) -> Unit) {}

    fun setOnTrackEndedListener(listener: () -> Unit)
    fun setOnTransportActionsListener(
        onNext: () -> Unit,
        onPrevious: () -> Unit,
        onStop: () -> Unit
    ) {}

    /**
     * 与播放服务的连接断开并重新建立后回调，用于重建会话内容。
     */
    fun setOnSessionReconnectedListener(listener: () -> Unit) {}
}

data class PlaybackTarget(
    val track: Track,
    val positionMs: Long,
    val failed: Boolean,
    val retry: () -> Unit,
    val statusHint: String? = null
)
