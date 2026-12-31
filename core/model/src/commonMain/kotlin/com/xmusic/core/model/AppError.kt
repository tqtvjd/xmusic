package com.xmusic.core.model

/**
 * 底层播放器运行时错误分类，用于驱动音质降级、缓存清理与换源兜底。
 */
enum class PlaybackErrorKind {
    GENERIC,
    HTTP_FORBIDDEN,
    UNSUPPORTED_FORMAT
}

/**
 * 统一业务异常模型，禁止空 catch 吞异常。
 */
sealed class AppError(
    open val message: String,
    open val cause: Throwable? = null
) {
    data class Network(
        override val message: String,
        val statusCode: Int? = null,
        override val cause: Throwable? = null
    ) : AppError(message, cause)

    data class Timeout(
        override val message: String,
        override val cause: Throwable? = null
    ) : AppError(message, cause)

    data class ScriptInitFailed(
        override val message: String,
        override val cause: Throwable? = null
    ) : AppError(message, cause)

    data class ScriptExecutionFailed(
        override val message: String,
        override val cause: Throwable? = null,
        val scriptStack: String? = null,
        /** 本次所有已尝试音质均明确无链接，不含网络、超时和未知故障。 */
        val routesExhausted: Boolean = false
    ) : AppError(message, cause)

    data class ScriptTimeout(
        override val message: String,
        override val cause: Throwable? = null
    ) : AppError(message, cause)

    data class UnsupportedAction(
        override val message: String
    ) : AppError(message, null)

    data class ParseError(
        override val message: String,
        override val cause: Throwable? = null
    ) : AppError(message, cause)

    data class PlaybackError(
        override val message: String,
        override val cause: Throwable? = null,
        val kind: PlaybackErrorKind = PlaybackErrorKind.GENERIC
    ) : AppError(message, cause)

    data class Unknown(
        override val message: String,
        override val cause: Throwable? = null
    ) : AppError(message, cause)
}

/** LX 未规定维护错误码。仅识别明确指向整个音源的脚本错误，单曲、单平台故障仍可回退。 */
fun AppError.isSourceMaintenance(): Boolean {
    if (this !is AppError.ScriptExecutionFailed) return false
    val reason = message.trimStart().removePrefix("Error:").trimStart()
    return reason.startsWith("音源正在维护") || reason.startsWith("音源维护中") ||
        reason.startsWith("当前音源正在维护") || reason.startsWith("当前音源维护中")
}

/** 识别脚本返回的同平台全线路冷却/限流错误，避免同曲或同平台其余版本继续撞墙。 */
fun AppError.isSourceCooldown(): Boolean {
    if (this !is AppError.ScriptExecutionFailed) return false
    val reason = message.trimStart().removePrefix("Error:").trimStart()
    return reason.contains("所有可用线路均在冷却") || reason.contains("线路均在冷却中")
}
