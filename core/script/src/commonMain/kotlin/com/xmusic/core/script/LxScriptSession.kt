package com.xmusic.core.script

import com.dokar.quickjs.QuickJs
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.ScriptInitResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
    val engine = QuickJs.create(dispatcher)
    val evalMutex = Mutex()
    private val job = SupervisorJob()
    private val scope = CoroutineScope(job + dispatcher)
    val inited = CompletableDeferred<ScriptInitResult>(job)
    private val nextRequestId = MutableStateFlow(1L)
    private val pendingDispatches = MutableStateFlow<Map<String, CompletableDeferred<String>>>(emptyMap())
    private val activeTimers = MutableStateFlow<Map<Long, OwnedJob>>(emptyMap())
    private val activeHttpRequests = MutableStateFlow<Map<String, OwnedJob>>(emptyMap())
    // 所有原生求值在 evalMutex 内。由回调触发的后续求值继承最初的派发。
    private var evaluationOwner: String? = null

    private data class OwnedJob(val dispatchId: String?, val job: Job)

    data class AbortedCallbacks(val httpIds: List<String>, val timerIds: List<Long>)

    fun createDispatch(): Pair<String, CompletableDeferred<String>> {
        val id = nextRequestId.getAndUpdate { it + 1 }.toString()
        val result = CompletableDeferred<String>(job)
        pendingDispatches.update { it + (id to result) }
        return id to result
    }

    fun removeDispatch(id: String): CompletableDeferred<String>? =
        pendingDispatches.getAndUpdate { it - id }[id]

    fun completeDispatch(id: String, result: String) {
        pendingDispatches.value[id]?.complete(result)
    }

    suspend fun evaluateOwned(dispatchId: String?, code: String) {
        val previous = evaluationOwner
        evaluationOwner = dispatchId?.takeIf(pendingDispatches.value::containsKey)
        try {
            engine.evaluate<Any?>(code)
        } finally {
            evaluationOwner = previous
        }
    }

    /** 在原生求值锁内回收工作，确保同一派发不能在清理时注册新的回调。 */
    fun abortDispatch(id: String): AbortedCallbacks {
        removeDispatch(id)?.cancel()
        return AbortedCallbacks(cancelOwned(activeHttpRequests, id), cancelOwned(activeTimers, id))
    }

    fun launchHttpRequest(id: String, block: suspend (String?) -> Unit) {
        launchTracked(activeHttpRequests, id, block)
    }

    fun cancelHttpRequest(id: String) {
        activeHttpRequests.getAndUpdate { it - id }[id]?.job?.cancel()
    }

    fun launchTimer(id: Long, block: suspend (String?) -> Unit) {
        launchTracked(activeTimers, id, block)
    }

    fun cancelTimer(id: Long) {
        activeTimers.getAndUpdate { it - id }[id]?.job?.cancel()
    }

    fun close() {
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

    private fun <Key> launchTracked(
        jobs: MutableStateFlow<Map<Key, OwnedJob>>,
        id: Key,
        block: suspend (String?) -> Unit
    ) {
        val owner = evaluationOwner
        val job = scope.launch(start = CoroutineStart.LAZY) { block(owner) }
        jobs.update { it + (id to OwnedJob(owner, job)) }
        job.invokeOnCompletion {
            jobs.update { if (it[id]?.job === job) it - id else it }
        }
        job.start()
    }

    private fun <Key> cancelOwned(jobs: MutableStateFlow<Map<Key, OwnedJob>>, id: String): List<Key> {
        val previous = jobs.getAndUpdate { tasks -> tasks.filterValues { it.dispatchId != id } }
        val canceled = previous.filterValues { it.dispatchId == id }
        canceled.values.forEach { it.job.cancel() }
        return canceled.keys.toList()
    }
}
