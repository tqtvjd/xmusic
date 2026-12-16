package com.xmusic.core.network

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.WebDavConfig
import io.ktor.http.encodeURLPathPart
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * 纯 Kotlin 标准 WebDAV 协议客户端（基于 NetworkHttpClient，兼容坚果云、Nextcloud、Alist、群晖 NAS 等）。
 */
class WebDavClient(
    private val httpClient: NetworkHttpClient
) {
    /**
     * 测试 WebDAV 服务器连通性与账号鉴权。
     */
    suspend fun testConnection(config: WebDavConfig, allowInsecureHttp: Boolean = false): AppResult<Unit> {
        if (requiresHttpConfirmation(config, allowInsecureHttp)) return insecureHttpRejected()
        val baseUrl = normalizeServerUrl(config.serverUrl)
            ?: return AppResult.Failure(AppError.UnsupportedAction("请填写以 http:// 或 https:// 开头的服务器地址"))

        val headers = buildAuthHeaders(config) + ("Depth" to "0")
        val spec = HttpRequestSpec(
            url = baseUrl,
            method = "PROPFIND",
            headers = headers,
            timeoutMs = 15_000L
        )
        return when (val res = httpClient.execute(spec)) {
            is AppResult.Failure -> res
            is AppResult.Success -> mapHttpStatus(res.data.statusCode, setOf(200, 207))
        }
    }

    /**
     * 逐级确保远程目录存在，服务器返回 405 表示目录已存在。
     */
    suspend fun ensureDirectory(config: WebDavConfig, allowInsecureHttp: Boolean = false): AppResult<Unit> {
        if (requiresHttpConfirmation(config, allowInsecureHttp)) return insecureHttpRejected()
        val baseUrl = normalizeServerUrl(config.serverUrl)
            ?: return AppResult.Failure(AppError.UnsupportedAction("服务器地址格式无效"))

        val segments = config.remoteDir
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (segments.isEmpty()) return AppResult.Success(Unit)

        var currentUrl = baseUrl.trimEnd('/')
        val authHeaders = buildAuthHeaders(config)
        for (segment in segments) {
            currentUrl = "$currentUrl/$segment"
            val spec = HttpRequestSpec(
                url = "$currentUrl/",
                method = "MKCOL",
                headers = authHeaders,
                timeoutMs = 15_000L
            )
            when (val res = httpClient.execute(spec)) {
                is AppResult.Failure -> return res
                is AppResult.Success -> {
                    val code = res.data.statusCode
                    if (code !in setOf(200, 201, 204, 405)) {
                        return mapHttpStatus(code, setOf(201, 405))
                    }
                }
            }
        }
        return AppResult.Success(Unit)
    }

    /**
     * 上传 UTF-8 文本文件到远程目录（先确保目录存在再 PUT）。
     */
    suspend fun uploadFile(
        config: WebDavConfig,
        fileName: String,
        content: String,
        allowInsecureHttp: Boolean = false
    ): AppResult<Unit> {
        when (val dirRes = ensureDirectory(config, allowInsecureHttp)) {
            is AppResult.Failure -> return dirRes
            is AppResult.Success -> Unit
        }
        val fileUrl = buildFileUrl(config, fileName)
            ?: return AppResult.Failure(AppError.UnsupportedAction("服务器地址格式无效"))

        val headers = buildAuthHeaders(config) + ("Content-Type" to "application/json; charset=utf-8")
        val spec = HttpRequestSpec(
            url = fileUrl,
            method = "PUT",
            headers = headers,
            body = content,
            timeoutMs = 20_000L
        )
        return when (val res = httpClient.execute(spec)) {
            is AppResult.Failure -> res
            is AppResult.Success -> mapHttpStatus(res.data.statusCode, setOf(200, 201, 204))
        }
    }

    /**
     * 从远程目录下载文本文件内容。
     */
    suspend fun downloadFile(
        config: WebDavConfig,
        fileName: String,
        allowInsecureHttp: Boolean = false
    ): AppResult<String> {
        if (requiresHttpConfirmation(config, allowInsecureHttp)) return insecureHttpRejected()
        val fileUrl = buildFileUrl(config, fileName)
            ?: return AppResult.Failure(AppError.UnsupportedAction("服务器地址格式无效"))

        val spec = HttpRequestSpec(
            url = fileUrl,
            method = "GET",
            headers = buildAuthHeaders(config),
            timeoutMs = 20_000L
        )
        return when (val res = httpClient.execute(spec)) {
            is AppResult.Failure -> res
            is AppResult.Success -> {
                val code = res.data.statusCode
                when {
                    code in 200..299 -> AppResult.Success(res.data.body)
                    code == 404 -> AppResult.Failure(AppError.Network("云端暂无备份文件（404）", statusCode = 404))
                    else -> AppResult.Failure(buildHttpError(code))
                }
            }
        }
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun buildAuthHeaders(config: WebDavConfig): Map<String, String> {
        if (config.username.isBlank() && config.password.isBlank()) {
            return emptyMap()
        }
        val token = Base64.encode("${config.username}:${config.password}".encodeToByteArray())
        return mapOf("Authorization" to "Basic $token")
    }

    private fun normalizeServerUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
            return null
        }
        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }

    private fun requiresHttpConfirmation(config: WebDavConfig, confirmed: Boolean): Boolean =
        !confirmed && config.usesInsecureHttp

    private fun insecureHttpRejected() =
        AppResult.Failure(AppError.UnsupportedAction("请先确认使用未加密的 HTTP 连接"))

    private fun buildFileUrl(config: WebDavConfig, fileName: String): String? {
        val baseUrl = normalizeServerUrl(config.serverUrl)?.trimEnd('/') ?: return null
        val dirSegments = config.remoteDir
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (dirSegments.any { it == "." || it == ".." }) return null
        val fileSegments = fileName
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (fileSegments.isEmpty() || fileSegments.any { it == "." || it == ".." }) return null
        val encodedPath = (dirSegments + fileSegments).joinToString("/") { it.encodeURLPathPart() }
        return "$baseUrl/$encodedPath"
    }

    private fun mapHttpStatus(code: Int, successCodes: Set<Int>): AppResult<Unit> {
        if (code in successCodes) return AppResult.Success(Unit)
        return AppResult.Failure(buildHttpError(code))
    }

    private fun buildHttpError(code: Int): AppError.Network {
        val message = when (code) {
            in 300..399 -> "WebDAV 服务器要求重定向（HTTP $code），请填写直接访问的服务器地址"
            401, 403 -> "WebDAV 鉴权失败（HTTP $code），请检查用户名或应用专用密码"
            404 -> "WebDAV 目标路径不存在（HTTP 404）"
            405 -> "WebDAV 服务器不支持该请求方法（HTTP 405）"
            else -> "WebDAV 请求失败（HTTP $code）"
        }
        return AppError.Network(message, statusCode = code)
    }
}
