package com.xmusic.feature.source

import com.xmusic.core.model.AppError
import com.xmusic.core.script.LxScriptDiagnostics
import com.xmusic.core.script.LxScriptFailureStage

enum class SourceLoadStatus(val label: String) {
    NOT_LOADED("未加载"),
    LOADING("加载中"),
    READY("加载成功"),
    FAILED("初始化失败")
}

data class SourceDiagnosticError(
    val stage: String,
    val message: String,
    val stack: String?
)

data class SourceCheckResult(
    val label: String,
    val elapsedMs: Long? = null,
    val failed: Boolean = false
)

data class SourceHealthCheck(
    val initialization: SourceCheckResult = SourceCheckResult("检查中"),
    val connectivity: SourceCheckResult = SourceCheckResult("等待初始化"),
    val running: Boolean = true,
    val error: SourceDiagnosticError? = null
)

data class SourceDiagnostics(
    val loadStatus: SourceLoadStatus = SourceLoadStatus.NOT_LOADED,
    val recentError: SourceDiagnosticError? = null,
    val health: SourceHealthCheck? = null,
    val runtime: LxScriptDiagnostics? = null
)

internal fun SourceDiagnostics.withReadyRuntime(snapshot: LxScriptDiagnostics?): SourceDiagnostics =
    copy(
        runtime = snapshot,
        recentError = snapshot?.failure?.takeIf { it.stage == LxScriptFailureStage.REQUEST }?.let {
            SourceDiagnosticError("运行 · 播放地址解析", it.reason, null)
        }
    )

internal fun AppError.toDiagnosticError(stage: String): SourceDiagnosticError {
    val summary = message.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
    val stack = (this as? AppError.ScriptExecutionFailed)?.scriptStack
        ?: cause?.stackTraceToString()
        ?: message.takeIf { '\n' in it }
    return SourceDiagnosticError(stage, summary.take(500), stack?.take(8_000))
}
