package com.xmusic.core.script

import com.xmusic.core.model.AppError
import com.xmusic.core.model.ScriptSourceCapability

/** 诊断失败发生的运行阶段。 */
enum class LxScriptFailureStage(val label: String) {
    INITIALIZATION("初始化"),
    REQUEST("播放地址解析")
}

/** 诊断失败分类。 */
enum class LxScriptFailureKind(val label: String) {
    TIMEOUT("超时"),
    SCRIPT_EXCEPTION("脚本异常")
}

/**
 * 一次失败诊断：出错阶段、分类与首行原因。
 */
data class LxScriptDiagnosticFailure(
    val stage: LxScriptFailureStage,
    val kind: LxScriptFailureKind,
    val reason: String
)

/**
 * 引擎的只读诊断快照，用于展示音源初始化与播放地址解析的健康状况。
 */
data class LxScriptDiagnostics(
    /** 当前运行代次，每次加载或关闭都会递增，用于隔离不同实例的诊断。 */
    val generation: Long = 0L,
    /** 最近一次脚本初始化的实测耗时（成功与失败均记录）。 */
    val initElapsedMs: Long? = null,
    /** 最近一次播放地址解析的实测耗时；未执行过解析时为空。 */
    val lastResolveElapsedMs: Long? = null,
    /** 当前已注册的能力列表；未初始化成功时为空。 */
    val capabilities: List<ScriptSourceCapability> = emptyList(),
    /** 最近一次失败的阶段、分类与首行原因；初始化成功后尚未失败时为空。 */
    val failure: LxScriptDiagnosticFailure? = null,
    /** 此快照所属脚本，初始化失败时仍保留。 */
    val scriptId: String? = null
)

/**
 * 健康检查中单个步骤的结果。
 */
data class LxScriptCheckStep(
    val elapsedMs: Long,
    val failure: LxScriptDiagnosticFailure? = null
) {
    val succeeded: Boolean get() = failure == null
}

/**
 * 单源健康检查汇总：初始化结果、可选的播放地址解析结果与脚本声明的能力列表。
 */
data class LxScriptHealthReport(
    val initialization: LxScriptCheckStep,
    val resolution: LxScriptCheckStep? = null,
    val capabilities: List<ScriptSourceCapability> = emptyList()
)

/** 把统一业务异常归类为诊断失败，原因只保留首行并限制长度。 */
internal fun AppError.toDiagnosticFailure(stage: LxScriptFailureStage): LxScriptDiagnosticFailure {
    val kind = if (this is AppError.ScriptTimeout || this is AppError.Timeout) {
        LxScriptFailureKind.TIMEOUT
    } else {
        LxScriptFailureKind.SCRIPT_EXCEPTION
    }
    val reason = message.lineSequence()
        .firstOrNull { it.isNotBlank() }
        ?.trim()
        .orEmpty()
        .ifEmpty { "未知原因" }
        .take(MAX_DIAGNOSTIC_REASON_LENGTH)
    return LxScriptDiagnosticFailure(stage, kind, reason)
}

private const val MAX_DIAGNOSTIC_REASON_LENGTH = 500
