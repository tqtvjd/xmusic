package com.xmusic.feature.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.HttpResponseData
import com.xmusic.core.network.NetworkHttpClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.TimeSource

private const val INITIAL_REQUEST_GRACE_MS = 500L

/** 只观察独立沙箱实际发出的请求，不更改地址、请求参数或响应。 */
internal class SourceConnectivityProbe(private val client: NetworkHttpClient) : NetworkHttpClient {
    private val started = MutableStateFlow<TimeSource.Monotonic.ValueTimeMark?>(null)
    private val outcome = MutableStateFlow<Observation?>(null)

    val requested: Boolean get() = started.value != null

    suspend fun awaitInitialRequest(): Boolean {
        if (requested) return true
        // 初始化回调可以先于 HTTP 代理协程完成，留出短暂时间观察已派发的请求。
        return withTimeoutOrNull(INITIAL_REQUEST_GRACE_MS) { started.first { it != null } } != null
    }

    override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
        val mark = TimeSource.Monotonic.markNow()
        started.compareAndSet(null, mark)
        val response = client.execute(request)
        val elapsed = mark.elapsedNow().inWholeMilliseconds
        val status = when (response) {
            is AppResult.Success -> response.data.statusCode
            is AppResult.Failure -> (response.error as? AppError.Network)?.statusCode
        }
        val error = when {
            status != null && status in 200..299 -> null
            status != null -> AppError.Network("服务器响应 HTTP $status", status)
            response is AppResult.Failure -> response.error
            else -> null
        }
        val label = when {
            status != null && error == null -> "连通 · HTTP $status"
            status != null -> "已响应 · HTTP $status"
            error is AppError.Timeout -> "请求超时"
            else -> "连接失败"
        }
        val observation = Observation(SourceCheckResult(label, elapsed, error != null), error)
        // 多请求脚本以一次成功响应确认可达，没有成功响应时保留最近一次失败。
        outcome.update { previous ->
            if (previous?.error == null && previous != null) previous else observation
        }
        return response
    }

    suspend fun awaitObservation(): Observation = outcome.first { it != null }!!

    fun observationAtDeadline(): Observation {
        outcome.value?.let { return it }
        val elapsed = started.value?.elapsedNow()?.inWholeMilliseconds
        return Observation(
            SourceCheckResult("请求超时", elapsed, failed = true),
            AppError.Timeout("音源连通性检查超时")
        )
    }

    data class Observation(val result: SourceCheckResult, val error: AppError?)
}
