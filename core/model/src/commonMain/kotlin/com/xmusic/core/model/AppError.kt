package com.xmusic.core.model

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
        val scriptStack: String? = null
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
        override val cause: Throwable? = null
    ) : AppError(message, cause)

    data class Unknown(
        override val message: String,
        override val cause: Throwable? = null
    ) : AppError(message, cause)
}
