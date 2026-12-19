package com.xmusic.core.player

import com.xmusic.core.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 一轮只准备一个确定的队列条目。资源身份可与用户选定的条目不同。 */
internal class PrefetchManager(private val scope: CoroutineScope, private val delayMs: Long) {
    data class Plan(val index: Int, val original: Track, val resource: Track? = null)
    var plan: Plan? = null
        private set
    var revokedId: String? = null
        private set
    private var job: Job? = null
    private var lookup: Deferred<Resolution.Ready?>? = null

    /** 前台接管正在查询或已就绪的资源，预置的追加动作失效。 */
    fun take(index: Int, track: Track): Deferred<Resolution.Ready?>? {
        val next = plan ?: return null
        if (next.index != index || next.original != track) return null
        val claimed = lookup ?: return null
        lookup = null
        return claimed
    }

    fun clear(edited: Boolean = false) {
        revokedId = if (edited) plan?.resource?.id ?: revokedId else null
        plan = null
        job?.cancel()
        job = null
        lookup?.cancel()
        lookup = null
    }

    fun schedule(
        index: Int, track: Track, resolve: suspend () -> Resolution.Ready?, append: (Resolution.Ready) -> Track?
    ) {
        if (plan != null) return
        val next = Plan(index, track)
        plan = next
        job = scope.launch {
            if (delayMs > 0) delay(delayMs)
            val task = scope.async {
                try {
                    resolve()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 保留计划，前台仍有完整的重试机会。
                    null
                }
            }
            lookup = task
            val ready = task.await() ?: return@launch
            if (plan !== next) return@launch
            val resource = append(ready)
            if (plan === next) plan = next.copy(resource = resource)
        }
    }
}
