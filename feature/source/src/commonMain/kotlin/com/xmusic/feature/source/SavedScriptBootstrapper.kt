package com.xmusic.feature.source

import com.xmusic.core.model.AppResult
import com.xmusic.core.script.LxScriptEngine
import com.xmusic.core.script.ScriptBootstrapper
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 非 UI 的已保存音源脚本恢复与互斥协调器。
 *
 * - 后台播放/小组件/系统恢复经 [ensureReady] 直接加载已保存的激活脚本，无需实例化 [SourceViewModel]；
 * - [SourceViewModel] 通过 [withLock] 共享同一把互斥锁，并订阅 [readySyncEvents] 同步后台恢复后的就绪状态。
 */
class SavedScriptBootstrapper(
    private val scriptEngine: LxScriptEngine,
    private val storage: ScriptStorage
) : ScriptBootstrapper {

    private val mutex = Mutex()
    private val _readySyncEvents = MutableSharedFlow<String?>(replay = 1, extraBufferCapacity = 4)

    /** 后台 [ensureReady] 实际变更了引擎状态时发射当前就绪的脚本 ID（关闭时发射 `null`）。 */
    val readySyncEvents: SharedFlow<String?> = _readySyncEvents.asSharedFlow()

    /** 在与后台脚本恢复共享的互斥锁内执行脚本管理操作。 */
    suspend fun <T> withLock(action: suspend () -> T): T = mutex.withLock { action() }

    /**
     * 确保本地持久化中记录的激活脚本已在 [scriptEngine] 中初始化完成。
     */
    override suspend fun ensureReady(): Boolean = mutex.withLock {
        val savedActiveId = storage.getActiveScriptId()
        if (savedActiveId == null) {
            if (scriptEngine.currentInitResult != null) {
                scriptEngine.close()
                _readySyncEvents.tryEmit(null)
            }
            return@withLock false
        }
        if (scriptEngine.currentInitResult?.meta?.id == savedActiveId) {
            return@withLock true
        }
        val target = storage.loadAll().firstOrNull { it.id == savedActiveId }
        if (target == null) {
            if (scriptEngine.currentInitResult != null) {
                scriptEngine.close()
                _readySyncEvents.tryEmit(null)
            }
            return@withLock false
        }
        when (scriptEngine.loadScript(target.rawScript, scriptId = target.id)) {
            is AppResult.Success -> {
                val ready = scriptEngine.currentInitResult?.meta?.id == target.id
                if (ready) _readySyncEvents.tryEmit(target.id)
                ready
            }
            is AppResult.Failure -> false
        }
    }
}
