package com.xmusic.core.player

import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

const val PLAYBACK_START_TIMEOUT_MS = 25_000L

enum class StartResult { PLAYING, SUPERSEDED, FAILED, CANCELLED }

/** 已被接管的命令既没有起播，也不应报错或取消接管者。 */
suspend fun AudioPlayerController.awaitStartResult(start: () -> Unit): StartResult {
    val initial = requestId
    var owned: Long? = null
    var completed = false
    try {
        val result = withTimeoutOrNull(PLAYBACK_START_TIMEOUT_MS) {
            start()
            owned = StartReceipt(initial, requestId).owned
            if (owned == null) return@withTimeoutOrNull if (state.value.status == PlaybackStatus.PLAYING)
                StartResult.PLAYING else StartResult.CANCELLED
            val observed = state.first {
                owned != requestId || it.status == PlaybackStatus.PLAYING || it.status == PlaybackStatus.ERROR
            }
            when {
                owned != requestId -> StartResult.SUPERSEDED
                observed.status == PlaybackStatus.PLAYING -> StartResult.PLAYING
                else -> StartResult.FAILED
            }
        }
        completed = result != null
        return result ?: if (owned != requestId) StartResult.SUPERSEDED else StartResult.FAILED
    } finally {
        if (!completed && owned == requestId) cancelPendingPlayback()
    }
}

suspend fun AudioPlayerController.awaitPlaybackStart(start: () -> Unit): Boolean =
    awaitStartResult(start) == StartResult.PLAYING

/** 系统媒体恢复和应用播放共用完整缓存的音质优先级。 */
suspend fun AudioCacheManager.cachedQuality(track: Track, preferred: AudioQuality): AudioQuality? =
    (listOf(preferred) + AudioQuality.entries).distinct().firstOrNull {
        isTrackFullyCached(track.id, track.platform.id, it.lxKey)
    }

/** 命令到达时直接采样平台播放器，避免以桌面上的旧图标决定播放方向。 */
data class PlaybackSessionSnapshot(
    val mediaId: String?,
    val positionMs: Long,
    val prepared: Boolean,
    val playing: Boolean
)

/** 已装载的媒体项直接接管；没有媒体项时只恢复队列，让续播命令负责解析一次。 */
fun AudioPlayerController.reconcileSession(session: PlaybackSessionSnapshot, restored: Boolean) {
    val current = state.value
    if (current.queue.isEmpty() || current.status == PlaybackStatus.LOADING) return
    if (!restored && session.prepared && session.mediaId != null &&
        current.currentTrack?.id != session.mediaId && ownsResource(session.mediaId)
    ) return
    val index = if (current.currentTrack?.id == session.mediaId) current.currentIndex
        else current.queue.indexOfFirst { it.id == session.mediaId }
    val stale = (current.status == PlaybackStatus.PLAYING) != session.playing
    if (session.prepared && index in current.queue.indices) {
        if (restored || stale || current.currentIndex != index || current.status == PlaybackStatus.IDLE) {
            adoptResumedSnapshot(captureSnapshot().copy(
                currentIndex = index,
                positionMs = session.positionMs.coerceAtLeast(0L)
            ))
        }
    } else if (!restored && !session.playing && current.status != PlaybackStatus.ERROR &&
        current.status != PlaybackStatus.ENDED
    ) {
        restoreSnapshot(captureSnapshot(), autoPlay = false)
    }
}
