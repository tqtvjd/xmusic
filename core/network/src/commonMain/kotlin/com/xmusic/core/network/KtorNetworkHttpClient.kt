package com.xmusic.core.network

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.NoOpAppLogger
import io.ktor.client.HttpClient
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.timeout
import io.ktor.client.request.headers
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpMethod
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlin.time.TimeSource

private const val TAG = "KtorNetworkHttpClient"

/**
 * 基于 Ktor Client 的跨平台 HTTP 请求实现，强制执行超时控制与结构化错误映射。
 */
class KtorNetworkHttpClient(
    private val httpClient: HttpClient = createPlatformHttpClient(),
    private val logger: AppLogger = NoOpAppLogger,
    private val redactDetails: Boolean = false,
    private val maxResponseBytes: Int? = null,
    private val onHttpObserved: ((durationMs: Long, timedOut: Boolean) -> Unit)? = null
) : NetworkHttpClient {

    override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
        val startMark = TimeSource.Monotonic.markNow()
        return try {
            val responseData = withTimeout(request.timeoutMs) {
                httpClient.prepareRequest(request.url) {
                    method = HttpMethod.parse(request.method.trim().uppercase())
                    timeout {
                        requestTimeoutMillis = request.timeoutMs
                        connectTimeoutMillis = request.timeoutMs
                        socketTimeoutMillis = request.timeoutMs
                    }
                    headers {
                        request.headers.forEach { (key, value) ->
                            append(key, value)
                        }
                    }
                    if (!request.body.isNullOrEmpty()) {
                        setBody(request.body)
                    }
                }.execute { response ->
                    val responseHeaders = response.headers.entries()
                        .associate { (key, values) -> key to values.joinToString(", ") }
                    val body = maxResponseBytes?.let { limit ->
                        val channel = response.bodyAsChannel()
                        try {
                            val data = channel.readRemaining(limit.toLong() + 1L).readByteArray()
                            if (data.size > limit) throw ResponseTooLarge()
                            data.decodeToString(throwOnInvalidSequence = false)
                        } finally {
                            channel.cancel(null)
                        }
                    } ?: response.bodyAsText()
                    HttpResponseData(response.status.value, responseHeaders, body)
                }
            }
            onHttpObserved?.invoke(startMark.elapsedNow().inWholeMilliseconds, false)
            AppResult.Success(responseData)
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            onHttpObserved?.invoke(startMark.elapsedNow().inWholeMilliseconds, true)
            if (redactDetails) return AppResult.Failure(AppError.Timeout("网络请求超时（${request.timeoutMs}ms）"))
            logger.w(TAG, "请求超时 (${request.timeoutMs}ms): ${sanitizeUrlForLog(request.url)}", e)
            AppResult.Failure(AppError.Timeout("网络请求超时（${request.timeoutMs}ms）", e))
        } catch (e: HttpRequestTimeoutException) {
            onHttpObserved?.invoke(startMark.elapsedNow().inWholeMilliseconds, true)
            if (redactDetails) return AppResult.Failure(AppError.Timeout("网络请求超时（${request.timeoutMs}ms）"))
            logger.w(TAG, "请求超时 (${request.timeoutMs}ms): ${sanitizeUrlForLog(request.url)}", e)
            AppResult.Failure(AppError.Timeout("网络请求超时（${request.timeoutMs}ms）", e))
        } catch (e: ConnectTimeoutException) {
            onHttpObserved?.invoke(startMark.elapsedNow().inWholeMilliseconds, true)
            if (redactDetails) return AppResult.Failure(AppError.Timeout("网络连接超时（${request.timeoutMs}ms）"))
            logger.w(TAG, "连接超时 (${request.timeoutMs}ms): ${sanitizeUrlForLog(request.url)}", e)
            AppResult.Failure(AppError.Timeout("网络连接超时（${request.timeoutMs}ms）", e))
        } catch (e: SocketTimeoutException) {
            onHttpObserved?.invoke(startMark.elapsedNow().inWholeMilliseconds, true)
            if (redactDetails) return AppResult.Failure(AppError.Timeout("网络读取超时（${request.timeoutMs}ms）"))
            logger.w(TAG, "读取超时 (${request.timeoutMs}ms): ${sanitizeUrlForLog(request.url)}", e)
            AppResult.Failure(AppError.Timeout("网络读取超时（${request.timeoutMs}ms）", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ResponseTooLarge) {
            AppResult.Failure(AppError.Network("服务器响应超过允许大小"))
        } catch (e: Exception) {
            if (redactDetails) return AppResult.Failure(AppError.Network("网络请求失败，请检查服务器地址和连接"))
            logger.e(TAG, "网络请求失败: ${sanitizeUrlForLog(request.url)}", e)
            AppResult.Failure(AppError.Network(e.message ?: "网络请求失败", cause = e))
        }
    }

    private class ResponseTooLarge : Exception()

    companion object {
        /** 脱敏日志中的 URL，剥离 userinfo、query 参数与 fragment，避免凭证泄漏到 Logcat。 */
        internal fun sanitizeUrlForLog(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            val schemeEnd = trimmed.indexOf("://")
            if (schemeEnd < 0) return trimmed.substringBefore('?').substringBefore('#')
            val scheme = trimmed.substring(0, schemeEnd + 3)
            val rest = trimmed.substring(schemeEnd + 3)
            val withoutQuery = rest.substringBefore('?').substringBefore('#')
            val slashIdx = withoutQuery.indexOf('/')
            val authority = if (slashIdx >= 0) withoutQuery.substring(0, slashIdx) else withoutQuery
            val path = if (slashIdx >= 0) withoutQuery.substring(slashIdx) else ""
            val cleanAuthority = authority.substringAfterLast('@')
            return "$scheme$cleanAuthority$path"
        }
    }
}
