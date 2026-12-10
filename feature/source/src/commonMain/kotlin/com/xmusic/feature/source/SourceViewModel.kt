package com.xmusic.feature.source

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.ScriptMeta
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.script.LxScriptEngine
import com.xmusic.core.script.LxScriptMetaParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 自定义音源管理 ViewModel，负责脚本导入、激活、删除与持久化恢复。
 */
class SourceViewModel(
    private val scriptEngine: LxScriptEngine,
    private val httpClient: NetworkHttpClient,
    private val storage: ScriptStorage,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(SourceUiState())
    val state: StateFlow<SourceUiState> = _state.asStateFlow()

    private var restoredOnce = false

    fun restoreSavedScripts() {
        if (restoredOnce) return
        restoredOnce = true
        scope.launch {
            restoreSavedScriptsSuspend()
        }
    }

    /**
     * 挂起式恢复已保存的自定义音源脚本并激活当前选中项，便于启动流程顺序等待。
     */
    suspend fun restoreSavedScriptsSuspend() {
        restoredOnce = true
        reloadFromStorage()
    }

    /**
     * 从存储重新加载脚本列表并激活已选脚本（WebDAV 恢复后调用）。
     */
    suspend fun reloadFromStorage() {
        _state.update { it.copy(isLoading = true, errorMessage = null) }
        val saved = storage.loadAll()
        val savedActiveId = storage.getActiveScriptId()
        _state.update { it.copy(scripts = saved, isLoading = false) }
        val target = saved.firstOrNull { it.id == savedActiveId }
        if (target != null) {
            activateInternal(target)
        }
    }

    fun importFromContent(rawScript: String) {
        val trimmed = rawScript.trim()
        if (trimmed.isEmpty()) {
            _state.update { it.copy(errorMessage = "脚本内容不能为空") }
            return
        }
        scope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
            val parsed = LxScriptMetaParser.parse(trimmed)
            val scriptId = buildScriptId(parsed)
            val meta = parsed.copy(id = scriptId)
            storage.save(meta)
            val allScripts = storage.loadAll()
            _state.update { it.copy(scripts = allScripts) }
            activateInternal(meta)
        }
    }

    fun importFromUrl(url: String) {
        val trimmedUrl = url.trim()
        if (!trimmedUrl.startsWith("http://") && !trimmedUrl.startsWith("https://")) {
            _state.update { it.copy(errorMessage = "请输入以 http:// 或 https:// 开头的有效脚本链接") }
            return
        }
        scope.launch {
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
                        val parsed = LxScriptMetaParser.parse(res.data.body)
                        val meta = parsed.copy(id = buildScriptId(parsed))
                        storage.save(meta)
                        _state.update { it.copy(scripts = storage.loadAll()) }
                        activateInternal(meta)
                    }
                }
            }
        }
    }

    fun activateScript(scriptId: String) {
        val target = _state.value.scripts.firstOrNull { it.id == scriptId } ?: return
        scope.launch {
            activateInternal(target)
        }
    }

    fun deleteScript(scriptId: String) {
        scope.launch {
            val wasActive = _state.value.activeScriptId == scriptId
            storage.delete(scriptId)
            if (wasActive) {
                storage.setActiveScriptId(null)
                scriptEngine.close()
            }
            val remaining = storage.loadAll()
            _state.update {
                it.copy(
                    scripts = remaining,
                    activeScriptId = if (wasActive) null else it.activeScriptId,
                    activeCapabilities = if (wasActive) emptyMap() else it.activeCapabilities,
                    statusMessage = "已删除音源脚本"
                )
            }
        }
    }

    fun clearMessage() {
        _state.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private suspend fun activateInternal(meta: ScriptMeta) {
        _state.update { it.copy(isLoading = true, errorMessage = null, statusMessage = null) }
        when (val res = scriptEngine.loadScript(meta.rawScript, scriptId = meta.id)) {
            is AppResult.Success -> {
                storage.setActiveScriptId(meta.id)
                _state.update {
                    it.copy(
                        activeScriptId = meta.id,
                        activeCapabilities = res.data.sources,
                        isLoading = false,
                        statusMessage = "已启用音源：${meta.name}",
                        errorMessage = null
                    )
                }
            }
            is AppResult.Failure -> {
                _state.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "音源初始化失败：${res.error.message}"
                    )
                }
            }
        }
    }

    private fun buildScriptId(meta: ScriptMeta): String {
        val existingCount = _state.value.scripts.size + 1
        val safeName = meta.name
            .lowercase()
            .replace(Regex("[^a-z0-9\\u4e00-\\u9fa5]+"), "_")
            .trim('_')
            .ifBlank { "script" }
        return "${safeName}_$existingCount"
    }
}
