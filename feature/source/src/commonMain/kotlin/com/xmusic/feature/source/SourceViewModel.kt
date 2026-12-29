package com.xmusic.feature.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.ScriptMeta
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.script.DEFAULT_SCRIPT_REQUEST_TIMEOUT_MS
import com.xmusic.core.script.LxScriptEngine
import com.xmusic.core.script.LxScriptMetaParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.TimeSource

/**
 * 自定义音源管理 ViewModel，负责脚本导入、激活、删除与持久化恢复。
 */
class SourceViewModel(
    private val scriptEngine: LxScriptEngine,
    private val httpClient: NetworkHttpClient,
    private val storage: ScriptStorage,
    private val scope: CoroutineScope,
    private val bootstrapper: SavedScriptBootstrapper = SavedScriptBootstrapper(scriptEngine, storage),
    private val createCheckEngine: ((NetworkHttpClient) -> LxScriptEngine)? = null
) {
    private val _state = MutableStateFlow(SourceUiState())
    val state: StateFlow<SourceUiState> = _state.asStateFlow()

    private var importJob: kotlinx.coroutines.Job? = null
    private val healthJobs = mutableMapOf<String, kotlinx.coroutines.Job>()

    init {
        scope.launch {
            bootstrapper.readySyncEvents.collect { readyId ->
                bootstrapper.withLock {
                    val saved = storage.loadAll()
                    val initResult = scriptEngine.currentInitResult?.takeIf { it.meta.id == readyId }
                    if (readyId != null && initResult != null) {
                        _state.update { state ->
                            state.copy(
                                scripts = saved,
                                activeScriptId = readyId,
                                activeCapabilities = initResult.sources,
                                isLoading = false,
                                errorMessage = null,
                                diagnostics = state.diagnostics + (readyId to state.diagnosticFor(readyId)
                                    .copy(loadStatus = SourceLoadStatus.READY)
                                    .withReadyRuntime(scriptEngine.diagnostics.takeIf { runtime -> runtime.scriptId == readyId }))
                            )
                        }
                    } else if (readyId == null && scriptEngine.currentInitResult == null) {
                        _state.update { state ->
                            state.copy(
                                scripts = saved,
                                activeScriptId = null,
                                activeCapabilities = emptyMap(),
                                diagnostics = state.diagnostics.mapValues { (_, diagnostic) ->
                                    if (diagnostic.loadStatus == SourceLoadStatus.READY) {
                                        diagnostic.copy(loadStatus = SourceLoadStatus.NOT_LOADED)
                                    } else diagnostic
                                }
                            )
                        }
                    }
                }
            }
        }
        scope.launch {
            scriptEngine.diagnosticsUpdates.collect {
                bootstrapper.withLock {
                    // 等切源提交后读取最新快照，避免消费切源前排队的事件。
                    val runtime = scriptEngine.diagnostics
                    val id = runtime.scriptId ?: return@withLock
                    if (_state.value.activeScriptId != id) return@withLock
                    updateDiagnostics(id) { diagnostic ->
                        if (diagnostic.runtime?.generation != runtime.generation) return@updateDiagnostics diagnostic
                        diagnostic.withReadyRuntime(runtime)
                    }
                }
            }
        }
        scope.launch {
            scriptEngine.updateAlerts.collect { alert ->
                _state.update { state ->
                    val targetScriptId = scriptEngine.diagnostics.scriptId ?: state.activeScriptId
                    if (targetScriptId != null && alert.scriptId == targetScriptId) {
                        state.copy(pendingUpdateAlert = alert)
                    } else {
                        state
                    }
                }
            }
        }
    }

    fun restoreSavedScripts() {
        scope.launch {
            restoreSavedScriptsSuspend()
        }
    }

    /**
     * 挂起式恢复已保存的自定义音源脚本并激活当前选中项，便于启动流程顺序等待。
     */
    suspend fun restoreSavedScriptsSuspend(): Boolean = bootstrapper.withLock {
        // 读过存储不代表 JS 已就绪。失败、取消或会话被关闭后，后续播放必须重新加载。
        if (!hasReadyScript()) reloadFromStorageLocked(reuseReadyEngine = true)
        hasReadyScript()
    }

    private fun hasReadyScript(): Boolean {
        val active = _state.value.activeScriptId ?: return false
        return scriptEngine.currentInitResult?.meta?.id == active
    }

    /**
     * 从存储重新加载脚本列表并激活已选脚本（WebDAV 恢复后调用）。
     */
    suspend fun reloadFromStorage() = bootstrapper.withLock { reloadFromStorageLocked() }

    /** 等待现有音源操作结束，恢复提交与运行态刷新期间阻止新的脚本修改。 */
    suspend fun <T> reloadAfterRestore(restore: suspend () -> T, committed: (T) -> Boolean): T =
        bootstrapper.withLock {
            val result = restore()
            if (committed(result)) reloadFromStorageLocked()
            result
        }

    private suspend fun reloadFromStorageLocked(reuseReadyEngine: Boolean = false) {
        _state.update { it.copy(isLoading = true, errorMessage = null) }
        val saved = storage.loadAll()
        val savedActiveId = storage.getActiveScriptId()
        _state.update { state ->
            val retainedIds = saved.filter { it in state.scripts }.map { it.id }.toSet()
            state.copy(scripts = saved, isLoading = false, diagnostics = state.diagnostics.filterKeys { it in retainedIds })
        }
        val target = saved.firstOrNull { it.id == savedActiveId }
        if (target != null) {
            val readyInit = scriptEngine.currentInitResult?.takeIf { reuseReadyEngine && it.meta.id == target.id }
            if (readyInit != null) {
                // 后台 ScriptBootstrapper 已提前初始化同一脚本时直接同步 UI 状态，避免重复加载沙箱。
                _state.update { state ->
                    state.copy(
                        activeScriptId = target.id,
                        activeCapabilities = readyInit.sources,
                        isLoading = false,
                        errorMessage = null,
                        diagnostics = state.diagnostics + (target.id to state.diagnosticFor(target.id)
                            .copy(loadStatus = SourceLoadStatus.READY)
                            .withReadyRuntime(scriptEngine.diagnostics.takeIf { runtime -> runtime.scriptId == target.id }))
                    )
                }
            } else {
                activateInternal(target)
            }
        } else {
            scriptEngine.close()
            _state.update { state ->
                state.copy(
                    activeScriptId = null,
                    activeCapabilities = emptyMap(),
                    diagnostics = state.diagnostics.mapValues { (_, diagnostic) ->
                        if (diagnostic.loadStatus == SourceLoadStatus.READY) {
                            diagnostic.copy(loadStatus = SourceLoadStatus.NOT_LOADED)
                        } else diagnostic
                    },
                    pendingUpdateAlert = null
                )
            }
        }
    }

    fun importFromContent(rawScript: String?) {
        if (rawScript == null) {
            _state.update { it.copy(errorMessage = "读取脚本失败或文件超过 2 MB 上限") }
            return
        }
        val trimmed = rawScript.trim()
        if (trimmed.isEmpty()) {
            _state.update { it.copy(errorMessage = "脚本内容不能为空") }
            return
        }
        scope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
            bootstrapper.withLock { saveAndActivate(trimmed) }
        }
    }

    fun importFromUrl(url: String) {
        val trimmedUrl = url.trim()
        if (!trimmedUrl.startsWith("http://") && !trimmedUrl.startsWith("https://")) {
            _state.update { it.copy(errorMessage = "请输入以 http:// 或 https:// 开头的有效脚本链接") }
            return
        }
        importJob?.cancel()
        importJob = scope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
            when (val res = httpClient.execute(HttpRequestSpec(url = trimmedUrl))) {
                is AppResult.Failure -> {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "下载脚本失败：${res.error.message}"
                        )
                    }
                }
                is AppResult.Success -> {
                    if (res.data.statusCode !in 200..299 || res.data.body.isBlank()) {
                        _state.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = "下载脚本失败 (HTTP ${res.data.statusCode})"
                            )
                        }
                    } else {
                        bootstrapper.withLock { saveAndActivate(res.data.body) }
                    }
                }
            }
        }
    }

    fun activateScript(scriptId: String) {
        scope.launch {
            bootstrapper.withLock {
                val target = _state.value.scripts.firstOrNull { it.id == scriptId } ?: return@withLock
                _state.update { state ->
                    if (state.pendingUpdateAlert?.scriptId != scriptId) {
                        state.copy(pendingUpdateAlert = null)
                    } else state
                }
                activateInternal(target)
            }
        }
    }

    fun dismissUpdateAlert() {
        _state.update { it.copy(pendingUpdateAlert = null) }
    }

    fun deleteScript(scriptId: String) {
        healthJobs.remove(scriptId)?.cancel()
        scope.launch {
            bootstrapper.withLock {
                val wasActive = _state.value.activeScriptId == scriptId
                storage.delete(scriptId)
                if (storage.getActiveScriptId() == scriptId) storage.setActiveScriptId(null)
                if (wasActive) scriptEngine.close()
                val remaining = storage.loadAll()
                _state.update {
                    it.copy(
                        scripts = remaining,
                        activeScriptId = if (wasActive) null else it.activeScriptId,
                        activeCapabilities = if (wasActive) emptyMap() else it.activeCapabilities,
                        statusMessage = "已删除音源脚本",
                        diagnostics = it.diagnostics - scriptId,
                        pendingUpdateAlert = it.pendingUpdateAlert?.takeUnless { alert -> alert.scriptId == scriptId }
                    )
                }
            }
        }
    }

    fun checkHealth(scriptId: String, sampleTracks: List<Track>) {
        val job = scope.launch {
            val meta = _state.value.scripts.firstOrNull { it.id == scriptId } ?: return@launch
            var pending = SourceHealthCheck()
            updateDiagnostics(scriptId) { diagnostic ->
                if (diagnostic.health?.running == true) diagnostic else diagnostic.copy(health = pending)
            }
            if (_state.value.diagnostics[scriptId]?.health !== pending) return@launch

            val probe = SourceConnectivityProbe(httpClient)
            val initStart = TimeSource.Monotonic.markNow()
            var engine: LxScriptEngine? = null
            var initialization: SourceCheckResult? = null
            fun finish(init: SourceCheckResult, network: SourceCheckResult, error: SourceDiagnosticError?) {
                updateDiagnostics(scriptId) { diagnostic ->
                    if (diagnostic.health !== pending) diagnostic else diagnostic.copy(
                        health = SourceHealthCheck(init, network, running = false, error = error)
                    )
                }
            }

            try {
                val factory = createCheckEngine ?: run {
                    finish(
                        SourceCheckResult("未配置检查引擎", failed = true),
                        SourceCheckResult("未执行"),
                        AppError.UnsupportedAction("当前环境未注入音源健康检查引擎").toDiagnosticError("健康检查 · 初始化")
                    )
                    return@launch
                }
                val sandbox = factory(probe).also { engine = it }
                val init = sandbox.loadScript(meta.rawScript, scriptId = scriptId)
                val elapsed = sandbox.diagnostics.takeIf { it.scriptId == scriptId }?.initElapsedMs
                    ?: initStart.elapsedNow().inWholeMilliseconds
                if (init is AppResult.Failure) {
                    finish(
                        SourceCheckResult(if (init.error is AppError.ScriptTimeout) "初始化超时" else "初始化失败", elapsed, true),
                        SourceCheckResult("未执行"),
                        init.error.toDiagnosticError("健康检查 · 初始化")
                    )
                    return@launch
                }
                val initResult = (init as AppResult.Success).data
                val initialized = SourceCheckResult("初始化成功", elapsed)
                initialization = initialized
                val checking = pending.copy(initialization = initialized, connectivity = SourceCheckResult("检查中"))
                updateDiagnostics(scriptId) { diagnostic ->
                    if (diagnostic.health === pending) diagnostic.copy(health = checking) else diagnostic
                }
                pending = checking
                if (_state.value.diagnostics[scriptId]?.health !== pending) return@launch

                val networkStart = TimeSource.Monotonic.markNow()
                var resolutionError: AppError? = null
                val completed = withTimeoutOrNull(DEFAULT_SCRIPT_REQUEST_TIMEOUT_MS) {
                    if (!probe.awaitInitialRequest()) {
                        val sample = sampleTracks.firstNotNullOfOrNull { track ->
                            val capability = initResult.sources[track.platform.id]
                            if (capability == null || (capability.actions.isNotEmpty() && "musicUrl" !in capability.actions)) {
                                return@firstNotNullOfOrNull null
                            }
                            val qualities = track.availableQualities.ifEmpty { AudioQuality.entries }
                            val quality = qualities.firstOrNull {
                                capability.qualities.isEmpty() || it.lxKey in capability.qualities
                            }
                            quality?.let { track to it }
                        } ?: return@withTimeoutOrNull SourceConnectivityProbe.Observation(
                            SourceCheckResult("未检测 · 暂无适配歌曲"), null
                        )
                        val resolution = sandbox.resolveMusicUrl(sample.first, sample.second)
                        resolutionError = (resolution as? AppResult.Failure)?.error
                    }
                    if (probe.requested) probe.awaitObservation()
                    else SourceConnectivityProbe.Observation(SourceCheckResult("未检测 · 脚本未发出请求"), null)
                }
                val observation = completed ?: if (probe.requested) {
                    probe.observationAtDeadline()
                } else {
                    resolutionError = AppError.ScriptTimeout("用于连通性检查的歌曲解析超时")
                    SourceConnectivityProbe.Observation(
                        SourceCheckResult("未检测 · 歌曲解析超时", networkStart.elapsedNow().inWholeMilliseconds, true),
                        null
                    )
                }
                val error = observation.error?.toDiagnosticError("健康检查 · 连通性")
                    ?: resolutionError?.toDiagnosticError("健康检查 · 歌曲解析")
                finish(initialized, observation.result, error)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val error = AppError.Unknown(e.message ?: "音源健康检查失败", e)
                finish(
                    initialization ?: SourceCheckResult("初始化失败", initStart.elapsedNow().inWholeMilliseconds, true),
                    if (initialization == null) SourceCheckResult("未执行") else SourceCheckResult("检查失败", failed = true),
                    error.toDiagnosticError("健康检查")
                )
            } finally {
                engine?.close()
                updateDiagnostics(scriptId) { diagnostic ->
                    if (diagnostic.health === pending) diagnostic.copy(health = null) else diagnostic
                }
            }
        }
        healthJobs[scriptId] = job
        job.invokeOnCompletion {
            if (healthJobs[scriptId] === job) healthJobs.remove(scriptId)
        }
    }

    fun clearMessage() {
        _state.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private suspend fun saveAndActivate(rawScript: String) {
        val parsed = LxScriptMetaParser.parse(rawScript)
        val meta = parsed.copy(id = buildScriptId(parsed))
        storage.save(meta)
        val scripts = storage.loadAll()
        _state.update { it.copy(scripts = scripts) }
        activateInternal(meta, imported = true)
    }

    fun clearImportToast() {
        _state.update { it.copy(importToast = null) }
    }

    private suspend fun activateInternal(meta: ScriptMeta, imported: Boolean = false) {
        _state.update { state ->
            val diagnostic = state.diagnostics[meta.id] ?: SourceDiagnostics()
            val previous = state.activeScriptId
            val diagnostics = if (previous != null && previous != meta.id) {
                val previousDiagnostic = state.diagnostics[previous] ?: SourceDiagnostics()
                state.diagnostics + (previous to previousDiagnostic.copy(loadStatus = SourceLoadStatus.NOT_LOADED))
            } else state.diagnostics
            state.copy(
                isLoading = true,
                errorMessage = null,
                statusMessage = null,
                activeScriptId = null,
                activeCapabilities = emptyMap(),
                diagnostics = diagnostics + (meta.id to diagnostic.copy(
                    loadStatus = SourceLoadStatus.LOADING,
                    runtime = null,
                    recentError = null
                ))
            )
        }
        when (val res = scriptEngine.loadScript(meta.rawScript, scriptId = meta.id)) {
            is AppResult.Success -> {
                storage.setActiveScriptId(meta.id)
                _state.update {
                    it.copy(
                        activeScriptId = meta.id,
                        activeCapabilities = res.data.sources,
                        isLoading = false,
                        importToast = if (imported) "音源已导入并启用" else null,
                        errorMessage = null,
                        diagnostics = it.diagnostics + (meta.id to it.diagnosticFor(meta.id)
                            .copy(loadStatus = SourceLoadStatus.READY)
                            .withReadyRuntime(scriptEngine.diagnostics.takeIf { runtime -> runtime.scriptId == meta.id }))
                    )
                }
            }
            is AppResult.Failure -> {
                _state.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "音源初始化失败：${res.error.message}",
                        diagnostics = it.diagnostics + (meta.id to it.diagnosticFor(meta.id).copy(
                            loadStatus = SourceLoadStatus.FAILED,
                            runtime = scriptEngine.diagnostics.takeIf { runtime -> runtime.scriptId == meta.id },
                            recentError = res.error.toDiagnosticError("运行 · 脚本初始化")
                        ))
                    )
                }
            }
        }
    }

    private fun updateDiagnostics(scriptId: String, transform: (SourceDiagnostics) -> SourceDiagnostics) {
        _state.update { state ->
            if (state.scripts.none { it.id == scriptId }) state
            else state.copy(diagnostics = state.diagnostics + (scriptId to transform(state.diagnosticFor(scriptId))))
        }
    }

    private fun buildScriptId(meta: ScriptMeta): String {
        val safeName = meta.name
            .lowercase()
            .replace(Regex("[^a-z0-9\\u4e00-\\u9fa5]+"), "_")
            .trim('_')
            .ifBlank { "script" }
        val scripts = _state.value.scripts
        return generateSequence(scripts.size + 1) { it + 1 }
            .map { "${safeName}_$it" }
            .first { id -> scripts.none { it.id == id } }
    }
}
