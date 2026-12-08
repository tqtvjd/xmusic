package com.xmusic.core.network

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.NoOpAppLogger
import io.ktor.client.HttpClient
import io.ktor.client.request.headers
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout

private const val TAG = "KtorNetworkHttpClient"

/**
 * 基于 Ktor Client 的跨平台 HTTP 请求实现，强制执行超时控制与结构化错误映射。
 */
class KtorNetworkHttpClient(
    private val httpClient: HttpClient = createPlatformHttpClient(),
    private val logger: AppLogger = NoOpAppLogger
) : NetworkHttpClient {

    override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
        return try {
            val responseData = withTimeout(request.timeoutMs) {
                val response = httpClient.request(request.url) {
                    method = HttpMethod.parse(request.method.trim().uppercase())
                    headers {
                        request.headers.forEach { (key, value) ->
                            append(key, value)
                        }
                    }
                    if (!request.body.isNullOrEmpty()) {
                        setBody(request.body)
                    }
                }
                val responseHeaders = response.headers.entries()
                    .associate { (key, values) -> key to values.joinToString(", ") }
                HttpResponseData(
                    statusCode = response.status.value,
                    headers = responseHeaders,
                    body = response.bodyAsText()
                )
            }
            AppResult.Success(responseData)
        } catch (e: TimeoutCancellationException) {
            logger.w(TAG, "请求超时 (${request.timeoutMs}ms): ${request.url}", e)
            AppResult.Failure(AppError.Timeout("网络请求超时（${request.timeoutMs}ms）", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.e(TAG, "网络请求失败: ${request.url}", e)
            AppResult.Failure(AppError.Network(e.message ?: "网络请求失败", cause = e))
        }
    }
}
