package com.xmusic.core.network

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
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
    val skippedCode: Int? = null
) {
    fun shouldCheck(nowMs: Long, manual: Boolean): Boolean =
        manual || (enabled && (lastAttemptMs == null || nowMs < lastAttemptMs ||
            nowMs - lastAttemptMs >= 86_400_000L))

    fun shouldNotify(installedCode: Int, remoteCode: Int, manual: Boolean): Boolean =
        remoteCode > installedCode && (manual || remoteCode != skippedCode)
}

/** 调用方复用同一实例，使用支持 GitHub 重定向的客户端。 */
class ReleaseUpdates(
    private val client: NetworkHttpClient = KtorNetworkHttpClient(maxResponseBytes = 65536)
) {
    suspend fun fetch(): AppResult<ReleaseUpdate> {
        val request = HttpRequestSpec("$RELEASES/latest/download/update.json")
        return when (val result = client.execute(request)) {
            is AppResult.Failure -> result
            is AppResult.Success -> {
                val response = result.data
                if (response.statusCode != 200) {
                    return AppResult.Failure(AppError.Network("无法获取版本信息", response.statusCode))
                }
                try {
                    val update = manifestJson.decodeFromString<ReleaseUpdate>(response.body)
                    update.validate()
                    AppResult.Success(update)
                } catch (error: IllegalArgumentException) {
                    AppResult.Failure(AppError.ParseError("版本信息无效", error))
                }
            }
        }
    }
}
