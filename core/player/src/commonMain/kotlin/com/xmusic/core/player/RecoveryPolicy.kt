package com.xmusic.core.player

/** 每条前台请求只允许重试一次，成功起播或用户重新选歌后重置失败集合。 */
internal class RecoveryPolicy(private val smartSkip: DurationSkipPolicy? = null) {
    private val failed = mutableSetOf<Long>()
    val failedEntries: Set<Long> get() = failed
    private var retried = false

    private var evidence: Resolution.Failed? = null

    /** 后续普通失败不能抹去已确认的时长异常或全局故障。 */
    fun record(failure: Resolution.Failed): Resolution.Failed {
        val strongest = evidence?.takeIf { it.kind > failure.kind } ?: failure
        evidence = strongest
        return strongest
    }

    fun begin(retry: Boolean) {
        if (!retry) evidence = null
        retried = retry
    }

    fun reset() {
        failed.clear()
        evidence = null
        retried = false
    }

    fun mayRetry(play: Boolean, manual: Boolean = false) = !retried && (play || manual)

    fun mayAdvance(
        entry: Long, reason: FailureKind, play: Boolean, stopping: Boolean, restoring: Boolean
    ): Boolean {
        if (!play || stopping || restoring) return false
        when (reason) {
            FailureKind.UNAVAILABLE -> Unit
            FailureKind.MISMATCH -> if (smartSkip?.acceptsMismatch() != true) return false
            else -> return false
        }
        failed += entry
        return true
    }
}
