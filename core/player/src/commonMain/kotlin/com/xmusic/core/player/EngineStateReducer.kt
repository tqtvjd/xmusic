package com.xmusic.core.player

import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus

/** 引擎状态归约结果：新的界面状态，以及是否应消费尚未确认的断点意图。 */
internal data class ReducedEngineState(
    val state: PlaybackState,
    val pendingRestoreConsumed: Boolean = false
)

/**
 * 把引擎采样归约为界面状态，只依赖入参，不挂起、不触碰引擎。
 * 尚未确认的断点仅在引擎真正起播（或暂停在已交付资源上）且进度有效时消费。
 */
internal fun reduceEngineState(
    current: PlaybackState,
    engine: PlayerEngineState,
    session: PlaybackSessionState,
    hasCurrentTrack: Boolean
): ReducedEngineState {
    val currentTrackId = session.activeEngineMediaId ?: current.currentTrack?.id
    if (engine.mediaId != null &&
        currentTrackId != null &&
        engine.mediaId != currentTrackId
    ) {
        return ReducedEngineState(current)
    }
    // 解析失败后引擎可能迟到地报告停止，仍需保留本次失败供重试。
    if (!session.isResolving && !session.hasPreparedCurrentTrack && current.error != null &&
        engine.status == PlaybackStatus.IDLE
    ) return ReducedEngineState(current)
    val status = when {
        session.isResolving -> PlaybackStatus.LOADING
        !session.hasPreparedCurrentTrack &&
            hasCurrentTrack &&
            engine.status == PlaybackStatus.IDLE -> PlaybackStatus.PAUSED
        else -> engine.status
    }
    val duration = if (engine.durationMs > 0L) {
        engine.durationMs
    } else {
        current.currentTrack?.durationMs ?: 0L
    }
    val resumePosition = session.resumePositionUntilPlaying
    val rawPending = session.pendingRestorePositionMs
    var consumePending = false
    val position = when {
        resumePosition != null && engine.status != PlaybackStatus.PLAYING -> resumePosition
        session.isResolving -> rawPending ?: 0L
        rawPending != null -> {
            val engineSeekReady = (engine.status == PlaybackStatus.PLAYING ||
                (engine.status == PlaybackStatus.PAUSED && session.hasPreparedCurrentTrack)) &&
                engine.positionMs > 0L
            if (engineSeekReady) {
                consumePending = true
                engine.positionMs
            } else {
                rawPending
            }
        }
        else -> engine.positionMs
    }
    val error = when {
        session.isResolving -> null
        engine.error != null -> engine.error
        current.status != PlaybackStatus.ERROR -> current.error
        else -> null
    }
    val newError = error != null && error != current.error
    return ReducedEngineState(
        state = current.copy(
            status = status,
            positionMs = position,
            durationMs = duration,
            error = error,
            errorRevision = current.errorRevision + if (newError) 1 else 0
        ),
        pendingRestoreConsumed = consumePending
    )
}
