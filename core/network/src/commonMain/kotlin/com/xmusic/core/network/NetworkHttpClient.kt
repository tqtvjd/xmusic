package com.xmusic.core.network

import com.xmusic.core.model.AppResult

/**
 * 默认单次 HTTP 请求超时（15 秒）。
 */
const val DEFAULT_HTTP_TIMEOUT_MS: Long = 15_000L

/**
 * 跨平台 HTTP 请求描述对象。
 */
data class HttpRequestSpec(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
    val timeoutMs: Long = DEFAULT_HTTP_TIMEOUT_MS,
    val binaryResponse: Boolean = false,
    val bodyBytesBase64: String? = null
)

/**
 * 跨平台 HTTP 响应数据模型。
 */
data class HttpResponseData(
    val statusCode: Int,
    val headers: Map<String, String>,
    val body: String,
    val statusMessage: String = "",
    val bodyBytesBase64: String? = null
)

/**
 * 统一跨平台网络客户端接口（供元数据层与 JS 脚本请求代理复用）。
 */
interface NetworkHttpClient {
    suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData>
}
