package com.xmusic.core.player

import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackSnapshot
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.Track
import kotlinx.coroutines.flow.StateFlow

/**
 * 供上层 UI / ViewModel 订阅与控制的统一播控接口。
 */
interface AudioPlayerController {
    val state: StateFlow<PlaybackState>

    /** 标识当前播放请求，避免旧恢复任务超时后停止用户刚发起的播放。 */
    val requestId: Long get() = 0L
    fun cancelPendingPlayback() = pause()
    /** 仅结算仍归该命令所有的起播超时。 */
    fun onStartTimeout(owner: Long) {
        if (requestId == owner) cancelPendingPlayback()
    }

    fun playTrack(track: Track, queue: List<Track> = listOf(track))
    /** 将单曲插入当前队列并立即播放（若已在队列中则直接定位播放，不替换原队列）。 */
    fun playTrackInQueue(track: Track) {
        playTrack(track)
    }
    fun playQueue(queue: List<Track>, startIndex: Int = 0)
    fun togglePlayPause()
    fun play()
    /** 尝试续播当前曲目，起播失败时保留曲目和断点。 */
    fun resumeCurrentTrack() = play()
    fun pause()
    fun skipToNext()
    fun skipToPrevious()
    fun seekTo(positionMs: Long)
    fun setPlaybackMode(mode: PlaybackMode)
    fun cyclePlaybackMode()
    fun setPreferredQuality(quality: AudioQuality)
    fun setPlaybackSpeed(speed: Float) {}
    fun addToQueue(track: Track)
    fun insertNext(track: Track): Boolean {
        addToQueue(track)
        return true
    }
    fun removeFromQueue(index: Int)
    fun clearQueue()

    /** 自然结束时调用，返回 true 表示应用已处理暂停，跳过控制器的自动续播。 */
    fun setStopAfterCurrent(enabled: Boolean) {}

    fun setOnNaturalTrackEndedListener(listener: () -> Boolean) {}

    /**
     * 更新当前曲目的元数据（如封面补全），同步到播控状态、队列与通知栏。
     */
    fun updateCurrentTrackMetadata(track: Track) {}

    /**
     * 临时覆写系统媒体会话展示标题与副标题（如蓝牙 AVRCP 车载歌词推送），
     * 自动适配换源后的底层 mediaId 且与封面补全互不覆盖；传入 null 恢复原始曲目元数据。
     */
    fun overrideSessionDisplayMetadata(trackKey: String?, title: String?, artist: String?) {}

    /**
     * 手动换源播放：用其他平台候选曲目替换目标曲目并立即起播。
     */
    fun switchTrackSource(replacement: Track, targetTrack: Track? = null) {}

    /**
     * 弱网下为当前正在播放的曲目临时降低音质（不改动默认偏好音质）：
     * 按由低到高顺序尝试严格低于当前生效音质的可用档位，若全部不可用则无损回滚保持原音频播放。
     */
    fun downgradeCurrentTrackQuality() {}

    fun restoreSnapshot(snapshot: PlaybackSnapshot, autoPlay: Boolean) {}

    /** 系统会话即将装载快照中的媒体项，应用播控接管对应的完整队列。 */
    fun adoptResumedSnapshot(snapshot: PlaybackSnapshot) = restoreSnapshot(snapshot, autoPlay = false)
    fun ownsResource(mediaId: String): Boolean = state.value.currentTrack?.id == mediaId
    suspend fun resolveSystemResume(): PlaybackResumeRequest? = null
    fun captureSnapshot(): PlaybackSnapshot = PlaybackSnapshot()
    fun release()
}
