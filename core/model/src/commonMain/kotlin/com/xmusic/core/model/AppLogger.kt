package com.xmusic.core.model

import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext

/** 只传递本次播放的进程内序号，禁止放入曲名、曲目标识、地址或脚本内容。 */
class PlaybackLogContext(private val request: Long, private val background: Boolean) : CoroutineContext.Element {
    companion object Key : CoroutineContext.Key<PlaybackLogContext>
    override val key get() = Key
    val fields = if (background) "scope=PREFETCH prefetchId=$request" else "scope=FRONT reqId=$request"
}

suspend fun playbackLogFields(): String = coroutineContext[PlaybackLogContext]?.fields ?: "scope=OTHER"

/**
 * 跨平台轻量日志接口。
 */
interface AppLogger {
    /** 仅本地记录脱敏播放指标，不送入崩溃上报。 */
    fun playback(tag: String, message: String) = d(tag, message)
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
