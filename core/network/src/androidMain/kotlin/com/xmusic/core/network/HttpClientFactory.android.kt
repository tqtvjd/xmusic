package com.xmusic.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/**
 * Android 端基于 OkHttp 引擎的 Ktor 客户端实现。
 */
actual fun createPlatformHttpClient(followRedirects: Boolean): HttpClient {
    return HttpClient(OkHttp) {
        this.followRedirects = followRedirects
        engine {
            config {
                followRedirects(false)
                followSslRedirects(false)
            }
        }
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
