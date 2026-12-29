package com.xmusic.feature.source

import com.xmusic.core.model.ScriptMeta
import com.xmusic.core.model.ScriptSourceCapability
import com.xmusic.core.model.ScriptUpdateAlert

/**
 * 音源管理页面不可变 UI 状态。
 */
data class SourceUiState(
    val scripts: List<ScriptMeta> = emptyList(),
    val activeScriptId: String? = null,
    val activeCapabilities: Map<String, ScriptSourceCapability> = emptyMap(),
    val isLoading: Boolean = false,
    val importToast: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val diagnostics: Map<String, SourceDiagnostics> = emptyMap(),
    val pendingUpdateAlert: ScriptUpdateAlert? = null
) {
    val activeScript: ScriptMeta?
        get() = scripts.firstOrNull { it.id == activeScriptId }

    fun diagnosticFor(scriptId: String): SourceDiagnostics = diagnostics[scriptId] ?: SourceDiagnostics()
}
