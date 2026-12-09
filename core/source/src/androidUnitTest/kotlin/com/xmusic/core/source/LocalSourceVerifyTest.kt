package com.xmusic.core.source

import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.KtorNetworkHttpClient
import com.xmusic.core.script.QuickJsLxScriptEngine
import com.xmusic.core.source.kw.KwMetadataProvider
import com.xmusic.core.source.wy.WyMetadataProvider
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.File
import kotlin.test.assertTrue

/**
 * 本地 JVM 全链路验证入口（仅在命令行显式传入 -Dxmusic.verify.script=... 时执行；常规离线测试自动跳过）。
 */
class LocalSourceVerifyTest {

    private class ConsoleLogger : AppLogger {
        override fun d(tag: String, message: String) = println("[D/$tag] $message")
        override fun w(tag: String, message: String, throwable: Throwable?) =
            println("[W/$tag] $message ${throwable?.message ?: ""}")
        override fun e(tag: String, message: String, throwable: Throwable?) =
            println("[E/$tag] $message ${throwable?.message ?: ""}")
    }

    @Test
    fun `verify custom source end to end on local jvm`() = runBlocking {
        val scriptLocation = System.getProperty("xmusic.verify.script")?.trim().orEmpty()
        if (scriptLocation.isEmpty()) {
            // 未传参数时直接跳过，保证常规单元测试 100% 离线
            return@runBlocking
        }

        val platformId = System.getProperty("xmusic.verify.platform")?.trim().orEmpty().ifEmpty { "kw" }
        val keyword = System.getProperty("xmusic.verify.keyword")?.trim().orEmpty().ifEmpty { "晴天" }
        val platform = MusicPlatform.fromId(platformId)
            ?: error("未知平台标识: $platformId")

        val logger = ConsoleLogger()
        val httpClient = KtorNetworkHttpClient(logger = logger)
        val engine = QuickJsLxScriptEngine(networkClient = httpClient, logger = logger)

        try {
            println("=== 1. 获取并加载脚本: $scriptLocation ===")
            val rawScript = if (scriptLocation.startsWith("http://") || scriptLocation.startsWith("https://")) {
                val res = httpClient.execute(HttpRequestSpec(url = scriptLocation))
                when (res) {
                    is AppResult.Failure -> error("下载脚本失败: ${res.error.message}")
                    is AppResult.Success -> {
                        assertTrue(res.data.statusCode in 200..299, "HTTP ${res.data.statusCode}")
                        res.data.body
                    }
                }
            } else {
                File(scriptLocation).readText(Charsets.UTF_8)
            }

            val initResult = engine.loadScript(rawScript, scriptId = "local_verify")
            when (initResult) {
                is AppResult.Failure -> error("脚本初始化失败: ${initResult.error.message}")
                is AppResult.Success -> {
                    println("脚本名称: ${initResult.data.meta.name} v${initResult.data.meta.version}")
                    println("支持源: ${initResult.data.sources.keys.joinToString()}")
                }
            }

            println("=== 2. 搜索元数据 (${platform.displayName} / $keyword) ===")
            val repo = DefaultMusicSourceRepository(
                providers = listOf(KwMetadataProvider(httpClient), WyMetadataProvider(httpClient)),
                scriptEngine = engine,
                logger = logger
            )
            val searchResult = repo.search(platform, keyword, page = 1, limit = 5)
            val tracks = when (searchResult) {
                is AppResult.Failure -> error("搜索失败: ${searchResult.error.message}")
                is AppResult.Success -> searchResult.data.tracks
            }
            assertTrue(tracks.isNotEmpty(), "搜索结果为空")
            tracks.take(3).forEachIndexed { idx, t ->
                println("  [$idx] ${t.name} - ${t.artist} (mid=${t.songMid})")
            }

            val targetTrack = tracks.first()
            println("=== 3. 解析播放直链 (${targetTrack.name}) ===")
            val resolved = when (val playRes = repo.resolvePlayUrl(targetTrack, AudioQuality.HIGH_320K, allowFallback = true)) {
                is AppResult.Failure -> error("解析直链失败: ${playRes.error.message}")
                is AppResult.Success -> playRes.data
            }
            println("解析成功! 音质=${resolved.quality.lxKey}, URL=${resolved.url}")

            println("=== 4. 探测音频流可达性 (Range: bytes=0-1023) ===")
            val probe = httpClient.execute(
                HttpRequestSpec(
                    url = resolved.url,
                    method = "GET",
                    headers = mapOf("Range" to "bytes=0-1023")
                )
            )
            when (probe) {
                is AppResult.Failure -> error("音频流探测失败: ${probe.error.message}")
                is AppResult.Success -> {
                    println("探测状态码: ${probe.data.statusCode}")
                    println("Content-Type: ${probe.data.headers["Content-Type"] ?: probe.data.headers["content-type"]}")
                    println("Content-Range: ${probe.data.headers["Content-Range"] ?: probe.data.headers["content-range"]}")
                    assertTrue(
                        probe.data.statusCode in listOf(200, 206),
                        "音频流返回异常状态码: ${probe.data.statusCode}"
                    )
                }
            }
        } finally {
            engine.close()
        }
    }
}
