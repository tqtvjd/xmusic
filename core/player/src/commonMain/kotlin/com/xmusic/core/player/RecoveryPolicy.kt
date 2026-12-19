package com.xmusic.core.player

/** 每条前台请求只允许重试一次，成功起播或用户重新选歌后重置失败集合。 */
internal class RecoveryPolicy(private val smartSkip: SmartSkipPlugin) {
    private val failed = mutableSetOf<Int>()
    val failedIndices: Set<Int> get() = failed
    private var retried = false

    fun begin(retry: Boolean) {
        retried = retry
    }

    fun reset() {
        failed.clear()
        retried = false
    }

    fun mayRetry(play: Boolean, manual: Boolean = false) = !retried && (play || manual)

    fun mayAdvance(
        index: Int, reason: FailureKind, play: Boolean, stopping: Boolean, restoring: Boolean
    ): Boolean {
        if (!play || stopping || restoring || !smartSkip.accepts(reason)) return false
        failed += index
        return true
    }
}
