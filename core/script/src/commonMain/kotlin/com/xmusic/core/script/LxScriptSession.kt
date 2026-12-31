package com.xmusic.core.script

import com.dokar.quickjs.QuickJs
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.ScriptInitResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** 每次装载独占原生实例及其异步工作，退役后只清理对应实例。 */
internal class LxScriptSession(
    private val dispatcher: CoroutineDispatcher,
    private val logger: AppLogger
) {
    val engine = QuickJs.create(dispatcher).apply {
        memoryLimit = MAX_MEMORY_BYTES
        maxStackSize = MAX_STACK_BYTES
    }
    val evalMutex = Mutex()
    private val closed = MutableStateFlow(false)
    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + dispatcher)
    val inited = CompletableDeferred<ScriptInitResult>(job)
    private val nextRequestId = MutableStateFlow(1L)
    private val pendingDispatches = MutableStateFlow<Map<String, CompletableDeferred<String>>>(emptyMap())
    private val activeTimers = MutableStateFlow<Map<Long, OwnedJob>>(emptyMap())
    private val activeHttpRequests = MutableStateFlow<Map<String, OwnedJob>>(emptyMap())
    private val activeZlibTasks = MutableStateFlow<Map<String, OwnedJob>>(emptyMap())
    private val fanoutTrackedDispatches = MutableStateFlow<Set<String>>(emptySet())
    private val dispatchFanouts = MutableStateFlow<Map<String, DispatchFanoutSnapshot>>(emptyMap())
    val observedMultiUpstream = MutableStateFlow(false)
    private val updateAlertEmitted = MutableStateFlow(false)
    // 所有原生求值在 evalMutex 内。由回调触发的后续求值继承最初的派发。
    private var evaluationOwner: String? = null

    private data class OwnedJob(val dispatchId: String?, val job: Job)
    private data class DispatchFanoutSnapshot(val hosts: Set<String>, val count: Int)

    data class AbortedCallbacks(
        val httpIds: List<String>,
        val timerIds: List<Long>,
        val zlibIds: List<String> = emptyList()
    )

    fun createDispatch(trackFanout: Boolean = true): Pair<String, CompletableDeferred<String>> {
        val id = nextRequestId.getAndUpdate { it + 1 }.toString()
        val result = CompletableDeferred<String>(job)
        pendingDispatches.update { it + (id to result) }
        if (trackFanout) {
            fanoutTrackedDispatches.update { it + id }
        }
        return id to result
    }

    fun removeDispatch(id: String): CompletableDeferred<String>? {
        fanoutTrackedDispatches.update { it - id }
        dispatchFanouts.update { it - id }
        return pendingDispatches.getAndUpdate { it - id }[id]
    }

    fun completeDispatch(id: String, result: String) {
        pendingDispatches.value[id]?.complete(result)
    }

    fun isAbortingOwner(): Boolean = evaluationOwner == ABORTED_OWNER

    fun isDispatchPending(id: String): Boolean = pendingDispatches.value.containsKey(id)

    suspend fun evaluateOwned(dispatchId: String?, code: String) {
        if (closed.value) throw CancellationException("脚本会话已关闭")
        val previous = evaluationOwner
        evaluationOwner = when (dispatchId) {
            ABORTED_OWNER -> ABORTED_OWNER
            else -> dispatchId?.takeIf(pendingDispatches.value::containsKey)
        }
        try {
            engine.evaluate<Any?>(code)
        } finally {
            evaluationOwner = previous
        }
    }

    /** 在原生求值锁内回收工作，确保同一派发不能在清理时注册新的回调。 */
    fun abortDispatch(id: String): AbortedCallbacks {
        removeDispatch(id)?.cancel()
        return AbortedCallbacks(
            httpIds = cancelOwned(activeHttpRequests, id),
            timerIds = cancelOwned(activeTimers, id),
            zlibIds = cancelOwned(activeZlibTasks, id)
        )
    }

    /** 统计单次解析派发内的业务上游请求扇出（排除 HEAD 及 Range 检活请求）。 */
    fun recordUpstreamRequest(
        dispatchId: String?,
        url: String,
        method: String,
        headers: Map<String, String>
    ) {
        if (dispatchId.isNullOrBlank() || observedMultiUpstream.value) return
        if (dispatchId !in fanoutTrackedDispatches.value || !isDispatchPending(dispatchId)) return
        if (method.trim().equals("HEAD", ignoreCase = true)) return
        val isRangeProbe = headers.entries.any { (key, value) ->
            key.equals("Range", ignoreCase = true) && value.trim().startsWith("bytes=0-", ignoreCase = true)
        }
        if (isRangeProbe) return
        val host = extractUrlHost(url) ?: return
        var multi = false
        dispatchFanouts.update { current ->
            if (dispatchId !in fanoutTrackedDispatches.value || !isDispatchPending(dispatchId)) {
                return@update current
            }
            val prev = current[dispatchId]
            val nextHosts = if (prev == null) setOf(host) else prev.hosts + host
            val nextCount = (prev?.count ?: 0) + 1
            if (nextHosts.size >= 2 || nextCount >= 3) {
                multi = true
            }
            current + (dispatchId to DispatchFanoutSnapshot(nextHosts, nextCount))
        }
        if (multi) {
            observedMultiUpstream.value = true
            dispatchFanouts.value = emptyMap()
            fanoutTrackedDispatches.value = emptySet()
        }
    }

    fun launchHttpRequest(id: String, block: suspend (String?) -> Unit): Boolean {
        return launchTracked(activeHttpRequests, id, MAX_ACTIVE_HTTP_REQUESTS, block)
    }

    suspend fun claimHttpForCallback(id: String): Boolean = claimForCallback(activeHttpRequests, id)

    fun cancelHttpRequest(id: String) {
        activeHttpRequests.getAndUpdate { it - id }[id]?.job?.cancel()
    }

    fun launchZlibTask(id: String, block: suspend (String?) -> Unit): Boolean {
        return launchTracked(activeZlibTasks, id, MAX_ACTIVE_ZLIB_TASKS, block)
    }

    suspend fun claimZlibForCallback(id: String): Boolean = claimForCallback(activeZlibTasks, id)

    fun tryMarkUpdateAlertEmitted(): Boolean = updateAlertEmitted.compareAndSet(false, true)

    fun launchTimer(id: Long, block: suspend (String?) -> Unit): Boolean {
        return launchTracked(activeTimers, id, MAX_ACTIVE_TIMERS, block)
    }

    suspend fun claimTimerForCallback(id: Long): Boolean = claimForCallback(activeTimers, id)

    fun cancelTimer(id: Long) {
        activeTimers.getAndUpdate { it - id }[id]?.job?.cancel()
    }

    fun launchDetachedCallback(block: suspend (String?) -> Unit) {
        if (closed.value) return
        val owner = evaluationOwner
        scope.launch { block(owner) }
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        scope.cancel()
        // 原生求值结束后再释放实例，避免切换音源与旧实例求值同时触及已释放资源。
        if (evalMutex.tryLock()) {
            try {
                closeEngine()
            } finally {
                evalMutex.unlock()
            }
        } else {
            CoroutineScope(dispatcher).launch { evalMutex.withLock { closeEngine() } }
        }
    }

    private fun closeEngine() {
        runCatching { engine.close() }
            .onFailure { logger.e("LxScriptSession", "释放音源脚本实例失败", it) }
    }

    private suspend fun <Key> claimForCallback(
        jobs: MutableStateFlow<Map<Key, OwnedJob>>,
        id: Key
    ): Boolean {
        if (closed.value) return false
        val currentJob = currentCoroutineContext()[Job] ?: return false
        while (true) {
            val current = jobs.value
            val owned = current[id] ?: return false
            if (owned.job !== currentJob) return false
            if (jobs.compareAndSet(current, current - id)) return true
        }
    }

    private fun <Key> launchTracked(
        jobs: MutableStateFlow<Map<Key, OwnedJob>>,
        id: Key,
        maxActive: Int,
        block: suspend (String?) -> Unit
    ): Boolean {
        if (closed.value || evaluationOwner == ABORTED_OWNER) return false
        val owner = evaluationOwner
        val job = scope.launch(start = CoroutineStart.LAZY) { block(owner) }
        var accepted = false
        jobs.update { current ->
            if (current.size >= maxActive && id !in current) {
                current
            } else {
                accepted = true
                current + (id to OwnedJob(owner, job))
            }
        }
        if (!accepted) {
            job.cancel()
            return false
        }
        job.invokeOnCompletion {
            jobs.update { if (it[id]?.job === job) it - id else it }
        }
        job.start()
        return true
    }

    private fun <Key> cancelOwned(jobs: MutableStateFlow<Map<Key, OwnedJob>>, id: String): List<Key> {
        val previous = jobs.getAndUpdate { tasks -> tasks.filterValues { it.dispatchId != id } }
        val canceled = previous.filterValues { it.dispatchId == id }
        canceled.values.forEach { it.job.cancel() }
        return canceled.keys.toList()
    }

    companion object {
        const val ABORTED_OWNER: String = "__lx_aborted__"
        const val MAX_MEMORY_BYTES: Long = 32L * 1024L * 1024L
        const val MAX_STACK_BYTES: Long = 512L * 1024L
        const val MAX_ACTIVE_HTTP_REQUESTS: Int = 32
        const val MAX_ACTIVE_TIMERS: Int = 64
        const val MAX_ACTIVE_ZLIB_TASKS: Int = 16
    }
}

internal fun extractUrlHost(url: String): String? {
    val trimmed = url.trim()
    val schemeIdx = trimmed.indexOf("://")
    if (schemeIdx < 0) return null
    val afterScheme = trimmed.substring(schemeIdx + 3)
    val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
    if (authority.isBlank()) return null
    val hostPart = authority.substringAfterLast('@')
    val host = if (hostPart.startsWith("[")) {
        val endIdx = hostPart.indexOf(']')
        if (endIdx > 0) hostPart.substring(0, endIdx + 1) else hostPart
    } else {
        hostPart.substringBefore(':')
    }
    return host.trim().lowercase().takeIf { it.isNotEmpty() }
}
