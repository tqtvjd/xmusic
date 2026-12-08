package com.xmusic.core.model

/**
 * 跨平台轻量日志接口。
 */
interface AppLogger {
    fun d(tag: String, message: String)
    fun w(tag: String, message: String, throwable: Throwable? = null)
    fun e(tag: String, message: String, throwable: Throwable? = null)
}

/**
 * 默认空日志实现，便于纯单测或未注入日志器时安全使用。
 */
object NoOpAppLogger : AppLogger {
    override fun d(tag: String, message: String) = Unit
    override fun w(tag: String, message: String, throwable: Throwable?) = Unit
    override fun e(tag: String, message: String, throwable: Throwable?) = Unit
}
