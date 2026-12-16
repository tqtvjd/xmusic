package com.xmusic.core.network

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val RELEASES = "https://github.com/tqtvjd/xmusic/releases"
private val manifestJson = Json { ignoreUnknownKeys = true }

/** 仅接受本仓库正式版的固定格式下载地址。 */
@Serializable
data class ReleaseUpdate(
    val versionCode: Int,
    val versionName: String,
    val channel: String,
    val changelog: String,
    val apk: Apk
) {
    @Serializable
    data class Apk(val abi: String, val url: String, val size: Long, val sha256: String)

    internal fun validate() {
        require(channel == "stable" && versionCode > 0)
        require(Regex("""\d+\.\d+\.\d+""").matches(versionName))
        require(apk.abi == "arm64-v8a" && apk.size > 0)
        require(Regex("[0-9a-f]{64}").matches(apk.sha256))
        val tag = "v$versionName"
        require(apk.url == "$RELEASES/download/$tag/xmusic-$tag-arm64-v8a.apk")
    }
}

/** 自动检查按尝试时间限频。手动检查始终允许，包括已跳过的版本。 */
data class UpdatePolicy(
    val enabled: Boolean = true,
    val lastAttemptMs: Long? = null,
    val skippedCode: Int? = null,
    val route: UpdateRoute = UpdateRoute.FAST
) {
    fun shouldCheck(nowMs: Long, manual: Boolean): Boolean =
        manual || (enabled && (lastAttemptMs == null || nowMs < lastAttemptMs ||
            nowMs - lastAttemptMs >= 86_400_000L))

    fun shouldNotify(installedCode: Int, remoteCode: Int, manual: Boolean): Boolean =
        remoteCode > installedCode && (manual || remoteCode != skippedCode)
}

/** 下载地址只能由内置前缀与已校验的官方地址组成。 */
enum class UpdateRoute(val host: String, val label: String) {
    FAST("ghfast.top", "加速线路一"),
    BACKUP("gh-proxy.org", "加速线路二"),
    OFFICIAL("github.com", "GitHub 官方直连");

    fun url(official: String): String {
        require(official.startsWith("$RELEASES/"))
        return if (this == OFFICIAL) official else "https://$host/$official"
    }

    companion object {
        fun fromHost(host: String?) = entries.firstOrNull { it.host == host } ?: FAST

        /** 校验更新下载跳转链接，仅放行内置线路允许的 HTTPS 地址。 */
        fun isAllowedDownloadUrl(rawUrl: String): Boolean {
            val url = rawUrl.trim()
            if (!url.startsWith("https://", ignoreCase = true)) return false
            val afterScheme = url.substring("https://".length)
            val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
            if (authority.isEmpty() || '@' in authority) return false
            val host = authority.substringBefore(':').lowercase()
            return entries.any { it.host.equals(host, ignoreCase = true) }
        }
    }
}

fun interface ManifestVerifier {
    fun verify(payload: String, signature: String): Boolean
}

@Serializable
private data class SignedManifest(val signedPayload: String, val signature: String)

/** 官方先发，慢请求由两个镜像依次并发补位。无效响应不能抢先结束检查。 */
class ReleaseUpdates(
    private val verifier: ManifestVerifier,
    private val client: NetworkHttpClient = KtorNetworkHttpClient(maxResponseBytes = 65536),
    private val installedCode: Int = 0
) {
    suspend fun fetch(): AppResult<ReleaseUpdate> = coroutineScope {
        val routes = listOf(UpdateRoute.OFFICIAL, UpdateRoute.FAST, UpdateRoute.BACKUP)
        val responses = Channel<Pair<UpdateRoute, AppResult<ReleaseUpdate>>>(routes.size)
        val jobs = routes.mapIndexed { index, route ->
            launch {
                delay(index * 1500L)
                val request = HttpRequestSpec(route.url("$RELEASES/latest/download/update.json"))
                responses.send(route to when (val result = client.execute(request)) {
                    is AppResult.Failure -> result
                    is AppResult.Success -> decode(result.data)
                })
            }
        }
        var failure: AppResult.Failure? = null
        var current: AppResult.Success<ReleaseUpdate>? = null
        try {
            repeat(routes.size) {
                val (source, result) = responses.receive()
                when (result) {
                    is AppResult.Success -> {
                        // 旧缓存不能盖过其他线路上的新版本。
                        if (result.data.versionCode > installedCode ||
                            (source == UpdateRoute.OFFICIAL && result.data.versionCode == installedCode)
                        ) return@coroutineScope result
                        if (result.data.versionCode == installedCode) current = result
                    }
                    is AppResult.Failure -> {
                        if (failure == null || result.error is AppError.ParseError) failure = result
                    }
                }
            }
            current ?: failure ?: AppResult.Failure(AppError.Network("版本清单已过期"))
        } finally {
            jobs.forEach { it.cancel() }
            responses.cancel()
        }
    }

    private fun decode(response: HttpResponseData): AppResult<ReleaseUpdate> {
        if (response.statusCode != 200) {
            return AppResult.Failure(AppError.Network("无法获取版本信息", response.statusCode))
        }
        return try {
            val envelope = manifestJson.decodeFromString<SignedManifest>(response.body)
            require(verifier.verify(envelope.signedPayload, envelope.signature))
            val update = manifestJson.decodeFromString<ReleaseUpdate>(envelope.signedPayload)
            require(update == manifestJson.decodeFromString<ReleaseUpdate>(response.body))
            update.validate()
            AppResult.Success(update)
        } catch (error: IllegalArgumentException) {
            AppResult.Failure(AppError.ParseError("版本清单验签失败", error))
        }
    }
}
