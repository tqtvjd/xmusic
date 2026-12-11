package com.xmusic.core.network

import io.ktor.client.HttpClient

/**
 * 创建绑定当前平台的 Ktor HttpClient 实例。
 */
expect fun createPlatformHttpClient(followRedirects: Boolean = true): HttpClient
