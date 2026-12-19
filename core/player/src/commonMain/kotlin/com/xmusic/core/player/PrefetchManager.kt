package com.xmusic.core.player

import com.xmusic.core.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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

    fun clear(edited: Boolean = false) {
        revokedId = if (edited) plan?.resource?.id ?: revokedId else null
        plan = null
        job?.cancel()
        job = null
    }

    fun schedule(index: Int, track: Track, prepare: suspend () -> Track?) {
        if (plan != null) return
        val next = Plan(index, track)
        plan = next
        job = scope.launch {
            if (delayMs > 0) delay(delayMs)
            val resource = try {
                prepare()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 预置失败保留计划，前台仍可独立尝试。
                null
            }
            if (plan === next) plan = next.copy(resource = resource)
        }
    }
}
