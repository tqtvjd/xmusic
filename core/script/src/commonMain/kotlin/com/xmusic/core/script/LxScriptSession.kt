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
    private val activeTimers = MutableStateFlow<Map<Long, Job>>(emptyMap())
    private val activeHttpRequests = MutableStateFlow<Map<String, Job>>(emptyMap())

    fun createDispatch(): Pair<String, CompletableDeferred<String>> {
        val id = nextRequestId.getAndUpdate { it + 1 }.toString()
        val result = CompletableDeferred<String>(job)
        pendingDispatches.update { it + (id to result) }
        return id to result
    }

    fun removeDispatch(id: String): CompletableDeferred<String>? =
        pendingDispatches.getAndUpdate { it - id }[id]

    fun launchHttpRequest(id: String, block: suspend () -> Unit) {
        launchTracked(activeHttpRequests, id, block)
    }

    fun cancelHttpRequest(id: String) {
        activeHttpRequests.getAndUpdate { it - id }[id]?.cancel()
    }

    fun launchTimer(id: Long, block: suspend () -> Unit) {
        launchTracked(activeTimers, id, block)
    }

    fun cancelTimer(id: Long) {
        activeTimers.getAndUpdate { it - id }[id]?.cancel()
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
        jobs: MutableStateFlow<Map<Key, Job>>,
        id: Key,
        block: suspend () -> Unit
    ) {
        val job = scope.launch(start = CoroutineStart.LAZY) { block() }
        jobs.update { it + (id to job) }
        job.invokeOnCompletion {
            jobs.update { if (it[id] === job) it - id else it }
        }
        job.start()
    }
}
