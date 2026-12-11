package com.xmusic.feature.source

import com.xmusic.core.model.AppError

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
    val running: Boolean = true
)

data class SourceDiagnostics(
    val loadStatus: SourceLoadStatus = SourceLoadStatus.NOT_LOADED,
    val recentError: SourceDiagnosticError? = null,
    val health: SourceHealthCheck? = null
)

internal fun AppError.toDiagnosticError(stage: String): SourceDiagnosticError {
    val summary = message.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
    val stack = (this as? AppError.ScriptExecutionFailed)?.scriptStack
        ?: cause?.stackTraceToString()
        ?: message.takeIf { '\n' in it }
    return SourceDiagnosticError(stage, summary.take(500), stack?.take(8_000))
}
