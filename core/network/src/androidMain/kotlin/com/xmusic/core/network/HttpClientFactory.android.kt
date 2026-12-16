package com.xmusic.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/** 全进程共享底层 OkHttp 连接池与 Dispatcher，避免重复创建多套线程池。 */
private val sharedOkHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()
}

/**
 * Android 端基于 OkHttp 引擎的 Ktor 客户端实现。
 */
actual fun createPlatformHttpClient(followRedirects: Boolean): HttpClient {
    return HttpClient(OkHttp) {
        this.followRedirects = followRedirects
        engine {
            preconfigured = sharedOkHttpClient
        }
        install(HttpTimeout)
        install(ContentNegotiation) {
            json(
                Json {
                    ignoreUnknownKeys = true
                    isLenient = true
                }
            )
        }
    }
}
