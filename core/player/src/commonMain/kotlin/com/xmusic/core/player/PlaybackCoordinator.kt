package com.xmusic.core.player

/**
 * 会话收件箱。调用方与引擎均在同一播放调度线程上运行，后台结果切回会话作用域后投递。
 * 空闲时当场提交，重入的回调留到本次提交结束再处理。收件箱内不挂起、不做 I/O。
 */
internal class PlaybackCoordinator {
    private val pending = ArrayDeque<() -> Unit>()
    private var draining = false
    private var closed = false

    fun dispatch(action: () -> Unit) {
        if (closed) return
        pending.addLast(action)
        if (draining) return
        draining = true
        try {
            while (pending.isNotEmpty()) pending.removeFirst().invoke()
        } finally {
            draining = false
        }
    }

    /** 需要同步返回实际结果的旧接口不可递归调用，也不能阻塞主线程等待队列。 */
    fun insert(action: () -> Boolean): Boolean {
        if (closed || draining) return false
        var result = false
        dispatch { result = action() }
        return result
    }

    fun close() {
        closed = true
        pending.clear()
    }
}

/** 记录本次恢复实际提交到的会话，不依据其他曲目的播放状态确认起播。 */
internal data class StartReceipt(val before: Long, val submitted: Long) {
    val owned: Long? get() = submitted.takeIf { it != before }
}
