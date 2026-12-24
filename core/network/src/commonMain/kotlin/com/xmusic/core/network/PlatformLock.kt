package com.xmusic.core.network

/**
 * 跨平台轻量互斥锁原语，用于保护网络状态回调线程与协程线程之间的共享状态。
 */
internal expect class PlatformLock() {
    fun <T> withLock(block: () -> T): T
}
