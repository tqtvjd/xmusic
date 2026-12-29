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
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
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

    @OptIn(ExperimentalEncodingApi::class)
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
                    if (!request.bodyBytesBase64.isNullOrEmpty()) {
                        setBody(Base64.decode(request.bodyBytesBase64))
                    } else if (!request.body.isNullOrEmpty()) {
                        setBody(request.body)
                    }
                }.execute { response ->
                    val responseHeaders = response.headers.entries()
                        .associate { (key, values) -> key to values.joinToString(", ") }
                    val statusMessage = response.status.description
                    if (request.binaryResponse) {
                        val effectiveLimit = maxResponseBytes ?: DEFAULT_BINARY_MAX_BYTES
                        val channel = response.bodyAsChannel()
                        val data = try {
                            val bytes = channel.readRemaining(effectiveLimit.toLong() + 1L).readByteArray()
                            if (bytes.size > effectiveLimit) throw ResponseTooLarge()
                            bytes
                        } finally {
                            channel.cancel(null)
                        }
                        HttpResponseData(
                            statusCode = response.status.value,
                            headers = responseHeaders,
                            body = "",
                            statusMessage = statusMessage,
                            bodyBytesBase64 = Base64.encode(data)
                        )
                    } else {
                        val rangeReadLimit = maxResponseBytes?.let { limit ->
                            extractRangeReadLimit(request.headers, limit)
                        }
                        val body = maxResponseBytes?.let { limit ->
                            val channel = response.bodyAsChannel()
                            try {
                                if (request.method.equals("GET", ignoreCase = true) &&
                                    rangeReadLimit != null &&
                                    response.status.value in setOf(200, 206) &&
                                    isMediaContentType(responseHeaders)
                                ) {
                                    val data = channel.readRemaining(rangeReadLimit.toLong()).readByteArray()
                                    data.decodeToString(throwOnInvalidSequence = false)
                                } else {
                                    val data = channel.readRemaining(limit.toLong() + 1L).readByteArray()
                                    if (data.size > limit) throw ResponseTooLarge()
                                    data.decodeToString(throwOnInvalidSequence = false)
                                }
                            } finally {
                                channel.cancel(null)
                            }
                        } ?: response.bodyAsText()
                        HttpResponseData(
                            statusCode = response.status.value,
                            headers = responseHeaders,
                            body = body,
                            statusMessage = statusMessage
                        )
                    }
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
        private const val DEFAULT_BINARY_MAX_BYTES = 8 * 1024 * 1024
        private const val MIN_RANGE_READ_BYTES = 2048
        private const val OPEN_RANGE_READ_BYTES = 64 * 1024
        private val CLOSED_RANGE_REGEX = Regex("""bytes=(\d+)-(\d+)""", RegexOption.IGNORE_CASE)
        private val OPEN_RANGE_REGEX = Regex("""bytes=\d+-""", RegexOption.IGNORE_CASE)

        /**
         * 从请求头提取 Range 探测窗口的读取上限，避免上游 CDN 忽略 Range 返回整首音频时触发响应超限。
         */
        internal fun extractRangeReadLimit(headers: Map<String, String>, maxResponseBytes: Int): Int? {
            if (maxResponseBytes <= 0) return null
            val rangeHeader = headers.entries.firstOrNull { it.key.equals("Range", ignoreCase = true) }?.value?.trim()
                ?: return null
            CLOSED_RANGE_REGEX.find(rangeHeader)?.let { match ->
                val start = match.groupValues[1].toLongOrNull() ?: return null
                val end = match.groupValues[2].toLongOrNull() ?: return null
                if (end < start) return null
                val requestedBytes = (end - start + 1L).coerceAtMost(maxResponseBytes.toLong()).toInt()
                return requestedBytes.coerceIn(minOf(MIN_RANGE_READ_BYTES, maxResponseBytes), maxResponseBytes)
            }
            if (OPEN_RANGE_REGEX.containsMatchIn(rangeHeader)) {
                return minOf(OPEN_RANGE_READ_BYTES, maxResponseBytes)
            }
            return null
        }

        private fun isMediaContentType(headers: Map<String, String>): Boolean {
            val contentType = headers.entries
                .firstOrNull { it.key.equals("Content-Type", ignoreCase = true) }
                ?.value
                ?.lowercase()
                ?: return false
            return contentType.startsWith("audio/") ||
                contentType.startsWith("video/") ||
                contentType.startsWith("application/octet-stream") ||
                contentType.startsWith("binary/octet-stream") ||
                contentType.startsWith("application/ogg")
        }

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
