package com.xmusic.core.player

import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.Track

/**
 * 系统恢复媒体会话时需要的最少播放信息。
 */
data class PlaybackResumeRequest(
    val track: Track,
    val quality: AudioQuality,
    val streamUrl: String?,
    val positionMs: Long,
    val mediaId: String = track.id,
    val accept: () -> Boolean = { true },
    val reject: () -> Unit = {}
)

/**
 * 为 MediaSessionService.onPlaybackResumption 提供可恢复的播放内容。
 *
 * 当前实现位于应用进程；迁移到独立播放进程后由该进程的依赖图注册同一接口的实现。
 */
fun interface PlaybackResumptionProvider {
    suspend fun createResumeRequest(): PlaybackResumeRequest?
}
