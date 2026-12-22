package com.xmusic.core.player

import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus

/** 三端只读取当前选择对应的手动操作，自动结束由队列策略决定。 */
data class PlaybackActions(val previous: Boolean, val next: Boolean, val toggle: Boolean)

fun playbackActions(
    size: Int,
    index: Int,
    mode: PlaybackMode,
    status: PlaybackStatus,
    hasHistoryPrevious: Boolean = false
): PlaybackActions {
    val valid = index in 0 until size
    val wrap = mode != PlaybackMode.ORDER
    return PlaybackActions(
        previous = valid && size > 1 && (wrap || index > 0 || hasHistoryPrevious),
        next = valid && size > 1 && (wrap || index < size - 1),
        toggle = valid && status != PlaybackStatus.LOADING && status != PlaybackStatus.BUFFERING
    )
}

fun PlaybackState.actions() = playbackActions(queue.size, currentIndex, playbackMode, status, hasPlayedPrevious)

class SessionControls(
    val actions: () -> PlaybackActions,
    val play: () -> Unit,
    val pause: () -> Unit,
    val seek: (Long) -> Unit,
    val next: (() -> Unit)? = null,
    val previous: (() -> Unit)? = null,
    val stop: (() -> Unit)? = null
)
