package com.xmusic.core.player

import com.xmusic.core.model.AudioQuality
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
    class Plan(var index: Int, val original: Track, val entryId: Long, val quality: AudioQuality) {
        var ready: Resolution.Ready? = null
        var resource: Track? = null
        var instance: Long = 0L
        var invalidated = false

        fun matches(id: String, window: Long) =
            resource?.id == id && (instance == 0L || instance == window)
    }

    /** 只有真实条目仍是同一条时，索引变化才可以沿用资源。 */
    fun retain(index: Int, entryId: Long?): Boolean {
        val current = plan ?: return false
        if (current.entryId != entryId || current.ready?.eligible?.invoke() == false) return false
        current.index = index
        return true
    }
    var plan: Plan? = null
        private set
    // 仅跟踪本次装载期间最近撤销的少量窗口，不把重复歌曲视作同一条目。
    private val revoked = ArrayDeque<Plan>()
    fun revoked(id: String, window: Long): Plan? = revoked.lastOrNull { it.matches(id, window) }
    private var job: Job? = null
    private var lookup: Deferred<Resolution.Ready?>? = null

    /** 前台接管正在查询或已就绪的资源，预置的追加动作失效。 */
    fun take(
        index: Int, track: Track, id: Long?, quality: AudioQuality, manualSelection: Boolean
    ): Deferred<Resolution.Ready?>? {
        val next = plan ?: return null
        if (next.invalidated || next.quality != quality || next.ready?.eligible?.invoke() == false) return null
        // 点选可能重建队列，只转移解析任务，不沿用旧条目、播放历史或引擎窗口。
        if (!manualSelection && (next.entryId != id || next.index != index)) return null
        if (next.original != track) {
            if (!manualSelection) return null
            // 封面补全不会改变音频；版本、时长、可用音质与脚本参数仍须一致。
            val updated = next.original.copy(
                coverUrl = track.coverUrl,
                coverResolvedByRepository = track.coverResolvedByRepository
            )
            if (updated != track) return null
        }
        val claimed = lookup ?: return null
        lookup = null
        return claimed
    }

    fun clear(edited: Boolean = false) {
        if (!edited) revoked.clear()
        else plan?.takeIf { it.resource != null }?.let {
            revoked.addLast(it)
            if (revoked.size > 8) revoked.removeFirst()
        }
        plan = null
        job?.cancel()
        job = null
        lookup?.cancel()
        lookup = null
    }

    fun schedule(
        index: Int, track: Track, entryId: Long, quality: AudioQuality, session: PlaybackCoordinator,
        resolve: suspend () -> Resolution.Ready?, append: (Resolution.Ready) -> Track?
    ) {
        if (plan != null) return
        val next = Plan(index, track, entryId, quality)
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
            session.dispatch {
                if (plan !== next || !ready.eligible()) return@dispatch
                next.ready = ready
                next.resource = append(ready)
            }
        }
    }
}
