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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.File
import kotlin.test.assertTrue

/**
 * 本地 JVM 音源批量闭环验证工具。
 * 仅在传入 -Dxmusic.verify.config=<json路径> 或 -Dxmusic.verify.script=<路径/URL> 时执行；
 * 常规 testDebugUnitTest 自动跳过，确保 100% 离线。
 */
class LocalSourceVerifyTest {

    @Serializable
    private data class VerifyConfig(
        val platforms: List<String> = listOf("kw", "wy"),
        val keywords: List<String> = listOf("晴天", "海阔天空", "起风了"),
        val tracksPerKeyword: Int = 2,
        val sources: List<VerifySourceEntry> = emptyList()
    )

    @Serializable
    private data class VerifySourceEntry(
        val name: String,
        val script: String
    )

    private data class PlatformSummary(
        val sourceName: String,
        val platform: MusicPlatform,
        val initOk: Boolean,
        val initError: String?,
        val totalTested: Int,
        val playableCount: Int,
        val sampleUrl: String?,
        val sampleError: String?
    )

    private class ConsoleLogger : AppLogger {
        override fun d(tag: String, message: String) = println("[D/$tag] $message")
        override fun w(tag: String, message: String, throwable: Throwable?) =
            println("[W/$tag] $message ${throwable?.message ?: ""}")
        override fun e(tag: String, message: String, throwable: Throwable?) =
            println("[E/$tag] $message ${throwable?.message ?: ""}")
    }

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Test
    fun `verify custom source end to end on local jvm`() = runBlocking {
        val config = loadVerifyConfig() ?: return@runBlocking
        if (config.sources.isEmpty()) {
            error("配置中未包含任何待验证音源 (sources 为空)")
        }

        val logger = ConsoleLogger()
        val httpClient = KtorNetworkHttpClient(logger = logger)
        val summaries = mutableListOf<PlatformSummary>()

        for (entry in config.sources) {
            println("\n==================================================")
            println("开始验证音源: ${entry.name} (${entry.script})")
            println("==================================================")

            val engine = QuickJsLxScriptEngine(networkClient = httpClient, logger = logger)
            try {
                val rawScript = fetchScriptContent(httpClient, entry.script)
                if (rawScript == null) {
                    config.platforms.mapNotNull { MusicPlatform.fromId(it) }.forEach { p ->
                        summaries.add(
                            PlatformSummary(entry.name, p, false, "下载或读取脚本失败", 0, 0, null, null)
                        )
                    }
                    continue
                }

                val initResult = engine.loadScript(rawScript, scriptId = entry.name)
                if (initResult is AppResult.Failure) {
                    println("初始化失败: ${initResult.error.message}")
                    config.platforms.mapNotNull { MusicPlatform.fromId(it) }.forEach { p ->
                        summaries.add(
                            PlatformSummary(entry.name, p, false, initResult.error.message, 0, 0, null, null)
                        )
                    }
                    continue
                }

                val initData = (initResult as AppResult.Success).data
                println("初始化成功: ${initData.meta.name} v${initData.meta.version}, 支持平台=${initData.sources.keys.joinToString()}")

                val repo = DefaultMusicSourceRepository(
                    providers = listOf(KwMetadataProvider(httpClient), WyMetadataProvider(httpClient)),
                    scriptEngine = engine,
                    logger = logger
                )

                for (platformId in config.platforms) {
                    val platform = MusicPlatform.fromId(platformId) ?: continue
                    var totalTested = 0
                    var playableCount = 0
                    var sampleUrl: String? = null
                    var sampleError: String? = null

                    if (!initData.sources.containsKey(platform.id)) {
                        println("[${entry.name}/${platform.id}] 脚本未声明支持该平台，跳过")
                        summaries.add(
                            PlatformSummary(entry.name, platform, true, null, 0, 0, null, "脚本未声明支持该平台")
                        )
                        continue
                    }

                    for (keyword in config.keywords) {
                        val searchRes = repo.search(platform, keyword, page = 1, limit = config.tracksPerKeyword)
                        if (searchRes is AppResult.Failure) {
                            sampleError = sampleError ?: "搜索失败: ${searchRes.error.message}"
                            continue
                        }
                        val tracks = (searchRes as AppResult.Success).data.tracks.take(config.tracksPerKeyword)
                        for (track in tracks) {
                            totalTested++
                            when (val playRes = repo.resolvePlayUrl(track, AudioQuality.HIGH_320K, allowFallback = true)) {
                                is AppResult.Failure -> {
                                    val msg = "${track.name}: 解析失败 -> ${playRes.error.message}"
                                    println("  [FAIL] $msg")
                                    if (sampleError == null) sampleError = msg
                                }
                                is AppResult.Success -> {
                                    val url = playRes.data.url
                                    val probe = httpClient.execute(
                                        HttpRequestSpec(
                                            url = url,
                                            method = "GET",
                                            headers = mapOf("Range" to "bytes=0-1023")
                                        )
                                    )
                                    when (probe) {
                                        is AppResult.Failure -> {
                                            val msg = "${track.name}: 探测异常 -> ${probe.error.message}"
                                            println("  [FAIL] $msg")
                                            if (sampleError == null) sampleError = msg
                                        }
                                        is AppResult.Success -> {
                                            val code = probe.data.statusCode
                                            val contentType = probe.data.headers["Content-Type"]
                                                ?: probe.data.headers["content-type"]
                                            if (code in listOf(200, 206)) {
                                                playableCount++
                                                if (sampleUrl == null) sampleUrl = url
                                                println("  [OK] ${track.name} - ${track.artist} | ${playRes.data.quality.lxKey} | HTTP $code | $contentType")
                                            } else {
                                                val msg = "${track.name}: 音频流 HTTP $code ($url)"
                                                println("  [FAIL] $msg")
                                                if (sampleError == null) sampleError = msg
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    summaries.add(
                        PlatformSummary(
                            sourceName = entry.name,
                            platform = platform,
                            initOk = true,
                            initError = null,
                            totalTested = totalTested,
                            playableCount = playableCount,
                            sampleUrl = sampleUrl,
                            sampleError = sampleError
                        )
                    )
                }
            } finally {
                engine.close()
            }
        }

        println("\n================ 验证汇总报表 ================")
        summaries.forEach { s ->
            val statusText = if (!s.initOk) {
                "初始化失败(${s.initError})"
            } else {
                "可播 ${s.playableCount}/${s.totalTested}"
            }
            println("- [${s.sourceName}] ${s.platform.displayName}(${s.platform.id}): $statusText")
            s.sampleUrl?.let { println("  样例直链: $it") }
            if (s.playableCount == 0 && s.sampleError != null) {
                println("  典型原因: ${s.sampleError}")
            }
        }
        println("==============================================")

        val totalPlayable = summaries.sumOf { it.playableCount }
        assertTrue(totalPlayable > 0, "所有音源均未探测到可播放音频流 (0 首可播)")
    }

    private fun loadVerifyConfig(): VerifyConfig? {
        val configPath = System.getProperty("xmusic.verify.config")?.trim().orEmpty()
        if (configPath.isNotEmpty()) {
            val file = File(configPath)
            if (!file.exists()) error("找不到配置文件: $configPath")
            return json.decodeFromString<VerifyConfig>(file.readText(Charsets.UTF_8))
        }

        val scriptLocation = System.getProperty("xmusic.verify.script")?.trim().orEmpty()
        if (scriptLocation.isNotEmpty()) {
            val platform = System.getProperty("xmusic.verify.platform")?.trim().orEmpty().ifEmpty { "kw" }
            val keyword = System.getProperty("xmusic.verify.keyword")?.trim().orEmpty().ifEmpty { "晴天" }
            return VerifyConfig(
                platforms = listOf(platform),
                keywords = listOf(keyword),
                tracksPerKeyword = 2,
                sources = listOf(VerifySourceEntry(name = "cli-script", script = scriptLocation))
            )
        }
        return null
    }

    private suspend fun fetchScriptContent(httpClient: KtorNetworkHttpClient, location: String): String? {
        return if (location.startsWith("http://") || location.startsWith("https://")) {
            when (val res = httpClient.execute(HttpRequestSpec(url = location))) {
                is AppResult.Failure -> null
                is AppResult.Success -> res.data.body.takeIf { res.data.statusCode in 200..299 && it.isNotBlank() }
            }
        } else {
            val file = File(location)
            if (file.exists()) file.readText(Charsets.UTF_8) else null
        }
    }
}
