package com.xmusic.feature.player

import com.xmusic.core.model.PlaybackStatus

/**
 * 播放器加载转圈防闪烁门控常量与纯计算逻辑：
 * - 200ms 内即可起播时不显示转圈；
 * - 一旦显现转圈，至少驻留 450ms 防止一闪而过；
 * - 错误、空闲或无曲目时立即清除转圈；
 * - 转圈显示期间，迷你条圆形歌曲进度条归零（0%）。
 */
object PlaybackLoadingSpinnerPolicy {
    const val SHOW_DELAY_MS: Long = 200L
    const val MIN_VISIBLE_MS: Long = 450L

    fun isLoadingStatus(status: PlaybackStatus): Boolean =
        status == PlaybackStatus.LOADING || status == PlaybackStatus.BUFFERING

    fun shouldClearImmediately(status: PlaybackStatus, hasTrack: Boolean): Boolean =
        !hasTrack || status == PlaybackStatus.ERROR || status == PlaybackStatus.IDLE

    /**
     * 计算当前转圈在退出加载后还需补足的最小驻留时长（毫秒）。
     */
    fun remainingMinVisibleMs(shownAtMs: Long, nowMs: Long): Long {
        if (shownAtMs <= 0L) return 0L
        val elapsed = (nowMs - shownAtMs).coerceAtLeast(0L)
        return (MIN_VISIBLE_MS - elapsed).coerceAtLeast(0L)
    }

    /**
     * 计算迷你条圆形歌曲进度条比例：转圈显示期间固定为 0%。
     */
    fun resolveMiniRingProgress(
        positionMs: Long,
        durationMs: Long,
        showLoadingSpinner: Boolean
    ): Float {
        if (showLoadingSpinner || durationMs <= 0L) return 0f
        return (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    }
}
