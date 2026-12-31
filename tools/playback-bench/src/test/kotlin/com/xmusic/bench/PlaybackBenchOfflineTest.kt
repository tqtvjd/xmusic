package com.xmusic.bench

import com.sun.net.httpserver.HttpServer
import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.AutoSwitchSourceMode
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackPreferences
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import com.xmusic.core.player.CandidateSearchResult
import com.xmusic.core.player.DefaultAudioPlayerController
import com.xmusic.core.player.JvmHttpAudioDurationProber
import com.xmusic.core.player.PlatformSearches
import com.xmusic.core.player.PlayUrlResolver
import com.xmusic.core.player.PlaybackCollaborators
import com.xmusic.core.player.PlaybackPolicyConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.test.runTest
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.Executors
import kotlin.time.Duration.Companion.seconds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackBenchOfflineTest {

    @Test
    fun `慢主源与30秒试听拦截应自动换源并准确统计HEADER与脱敏报表`() = runTest(timeout = 30.seconds) {
        withContext(Dispatchers.Default) {
        val flacHeader = buildFlacHeaderBytes(sampleRate = 44_100, totalSamples = 44_100L * 210L)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/valid.flac") { ex ->
            ex.responseHeaders.add("Content-Type", "audio/flac")
            ex.responseHeaders.add("Content-Range", "bytes 0-${flacHeader.size - 1}/25000000")
            ex.sendResponseHeaders(206, flacHeader.size.toLong())
            ex.responseBody.use { it.write(flacHeader) }
        }
        server.createContext("/trial.mp3") { ex ->
            val body = ByteArray(1024)
            ex.responseHeaders.add("Content-Type", "audio/mpeg")
            ex.responseHeaders.add("Content-Range", "bytes 0-1023/480000")
            ex.sendResponseHeaders(206, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/unknown.ogg") { ex ->
            val body = byteArrayOf(0x4f, 0x67, 0x67, 0x53, 0x00, 0x02) + ByteArray(64)
            ex.responseHeaders.add("Content-Type", "audio/ogg")
            ex.responseHeaders.add("Content-Range", "bytes 0-${body.size - 1}/3500000")
            ex.sendResponseHeaders(206, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()
        val baseUrl = "http://127.0.0.1:${server.address.port}"

        val secretTitleSlow = "机密测试曲目_慢主源"
        val secretTitleTrial = "机密测试曲目_试听拦截"
        val secretTitleUnknown = "机密测试曲目_未知流头"
        val secretScriptPath = "C:/secret/private-source-v9.js"

        val trackSlow = Track(
            id = "kw_101",
            songMid = "kw_101",
            name = secretTitleSlow,
            artist = "测试歌手",
            platform = MusicPlatform.KW,
            durationMs = 210_000L
        )
        val trackSlowAlt = Track(
            id = "wy_201",
            songMid = "wy_201",
            name = secretTitleSlow,
            artist = "测试歌手",
            platform = MusicPlatform.WY,
            durationMs = 210_000L
        )
        val trackTrial = Track(
            id = "tx_102",
            songMid = "tx_102",
            name = secretTitleTrial,
            artist = "测试歌手",
            platform = MusicPlatform.TX,
            durationMs = 210_000L
        )
        val trackTrialAlt = Track(
            id = "wy_202",
            songMid = "wy_202",
            name = secretTitleTrial,
            artist = "测试歌手",
            platform = MusicPlatform.WY,
            durationMs = 210_000L
        )
        val trackUnknown = Track(
            id = "kg_103",
            songMid = "kg_103",
            name = secretTitleUnknown,
            artist = "测试歌手",
            platform = MusicPlatform.KG,
            durationMs = 210_000L
        )

        val collector = BenchMetricsCollector(verboseLog = false)
        val sessionDispatcher1 = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + sessionDispatcher1)
        val engine = HeadlessAudioPlayerEngine()
        val tempDir = Files.createTempDirectory("xmusic-bench-test").toFile()

        try {
            val config = BenchConfig(
                scriptPath = secretScriptPath,
                platforms = listOf("kw", "tx", "kg"),
                mode = AutoSwitchSourceMode.PLAYABLE_FIRST,
                quality = "flac",
                cooldownBetweenTracksMs = 0L,
                perTrackTimeoutMs = 15_000L,
                outputDir = tempDir.absolutePath
            )
            val settingsFlow = MutableStateFlow(
                PlaybackPreferences(
                    autoSwitchSource = true,
                    autoSwitchSourceMode = AutoSwitchSourceMode.PLAYABLE_FIRST,
                    smartSkipDurationMismatch = true
                )
            )
            val urlResolver = object : PlayUrlResolver {
                override suspend fun resolve(track: Track, preferredQuality: AudioQuality) =
                    resolve(track, preferredQuality, allowFallback = true)

                override suspend fun resolve(
                    track: Track,
                    preferredQuality: AudioQuality,
                    allowFallback: Boolean
                ): AppResult<ResolvedMusicUrl> = when (track.id) {
                    "kw_101" -> {
                        delay(5_000L)
                        AppResult.Failure(AppError.ScriptExecutionFailed("timeout"))
                    }
                    "wy_201", "wy_202" -> AppResult.Success(
                        ResolvedMusicUrl(url = "$baseUrl/valid.flac", quality = AudioQuality.FLAC, platform = MusicPlatform.WY)
                    )
                    "tx_102" -> AppResult.Success(
                        ResolvedMusicUrl(url = "$baseUrl/trial.mp3", quality = AudioQuality.STANDARD_128K, platform = MusicPlatform.TX)
                    )
                    "kg_103" -> AppResult.Success(
                        ResolvedMusicUrl(url = "$baseUrl/unknown.ogg", quality = AudioQuality.HIGH_320K, platform = MusicPlatform.KG)
                    )
                    else -> AppResult.Failure(AppError.ScriptExecutionFailed("not_found"))
                }
            }
            val fallbackProvider = PlatformSearches.withResult(
                supportedPlatforms = { setOf(MusicPlatform.KW, MusicPlatform.WY, MusicPlatform.TX, MusicPlatform.KG) },
                includeOriginalPlatform = true
            ) { track, platform ->
                when {
                    track.id == "kw_101" && platform == MusicPlatform.WY -> CandidateSearchResult.Found(listOf(trackSlowAlt))
                    track.id == "tx_102" && platform == MusicPlatform.WY -> CandidateSearchResult.Found(listOf(trackTrialAlt))
                    else -> CandidateSearchResult.Found(emptyList())
                }
            }
            val controller = DefaultAudioPlayerController(
                urlResolver = urlResolver,
                engine = engine,
                scope = scope,
                collaborators = PlaybackCollaborators(
                    logger = collector,
                    fallbackProvider = fallbackProvider,
                    durationProber = JvmHttpAudioDurationProber(logger = collector),
                    cachedTrackMatchScore = { _, _ -> 10 }
                ),
                policy = PlaybackPolicyConfig(
                    pluginSettings = settingsFlow,
                    isAggregateScript = { true }
                )
            )
            withContext(sessionDispatcher1) {
                controller.setPreferredQuality(AudioQuality.FLAC)
            }

            val runner = PlaybackBenchRunner(
                config = config,
                controller = controller,
                engine = engine,
                collector = collector,
                sessionDispatcher = sessionDispatcher1
            )
            val report = runner.run(listOf(trackSlow, trackTrial, trackUnknown))
            val (mdFile, jsonFile) = BenchMetricsCollector.writeReports(report, File(config.outputDir))

            assertEquals(3, report.totalAttempts)
            assertEquals(3, report.succeededAttempts)
            assertEquals(2, report.switchedAttempts)
            assertEquals(2, report.headerProbeCount)
            assertEquals(1, report.unverifiedProbeCount)

            val mdText = mdFile.readText(Charsets.UTF_8)
            val jsonText = jsonFile.readText(Charsets.UTF_8)
            for (sensitive in listOf(secretTitleSlow, secretTitleTrial, secretTitleUnknown, baseUrl, secretScriptPath)) {
                assertFalse(mdText.contains(sensitive), "Markdown 报表不得泄露敏感信息: $sensitive")
                assertFalse(jsonText.contains(sensitive), "JSON 报表不得泄露敏感信息: $sensitive")
            }
            assertTrue(mdText.contains("HEADER=2"))
            assertTrue(mdText.contains("UNVERIFIED_NO_MMR=1"))
        } finally {
            scope.cancel()
            engine.release()
            sessionDispatcher1.close()
            server.stop(0)
            tempDir.deleteRecursively()
        }
        }
    }

    @Test
    fun `限流COOLDOWN与禁止换源失败应正确统计cooldownCount与失败率`() = runTest(timeout = 30.seconds) {
        withContext(Dispatchers.Default) {
        val track = Track(
            id = "kw_999",
            songMid = "kw_999",
            name = "限流测试曲",
            artist = "测试歌手",
            platform = MusicPlatform.KW,
            durationMs = 180_000L
        )
        val collector2 = BenchMetricsCollector(verboseLog = false)
        val sessionDispatcher2 = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + sessionDispatcher2)
        val engine = HeadlessAudioPlayerEngine()
        try {
            val config = BenchConfig(
                scriptPath = "offline.js",
                platforms = listOf("kw"),
                mode = AutoSwitchSourceMode.DISABLED,
                quality = "FLAC",
                cooldownBetweenTracksMs = 0L,
                perTrackTimeoutMs = 10_000L
            )
            val settingsFlow = MutableStateFlow(
                PlaybackPreferences(
                    autoSwitchSource = false,
                    autoSwitchSourceMode = AutoSwitchSourceMode.DISABLED
                )
            )
            val urlResolver = object : PlayUrlResolver {
                override suspend fun resolve(track: Track, preferredQuality: AudioQuality) =
                    resolve(track, preferredQuality, allowFallback = true)

                override suspend fun resolve(
                    track: Track,
                    preferredQuality: AudioQuality,
                    allowFallback: Boolean
                ): AppResult<ResolvedMusicUrl> = AppResult.Failure(
                    AppError.ScriptExecutionFailed("所有可用线路均在冷却中")
                )
            }
            val controller = DefaultAudioPlayerController(
                urlResolver = urlResolver,
                engine = engine,
                scope = scope,
                collaborators = PlaybackCollaborators(
                    logger = collector2,
                    durationProber = JvmHttpAudioDurationProber(logger = collector2)
                ),
                policy = PlaybackPolicyConfig(
                    pluginSettings = settingsFlow,
                    isAggregateScript = { false }
                )
            )
            val runner = PlaybackBenchRunner(
                config = config,
                controller = controller,
                engine = engine,
                collector = collector2,
                sessionDispatcher = sessionDispatcher2
            )
            val report = runner.run(listOf(track))
            assertEquals(1, report.totalAttempts)
            assertEquals(0, report.succeededAttempts)
            assertEquals(0, report.switchedAttempts)
            assertTrue(report.cooldownCount >= 1, "应统计到 COOLDOWN 次数")
            assertEquals(AudioQuality.FLAC, config.resolvedQuality)
            assertEquals(AudioQuality.HIGH_320K, config.copy(quality = "320k").resolvedQuality)
            assertEquals(AudioQuality.STANDARD_128K, config.copy(quality = "128k").resolvedQuality)

            val abMarkdown = BenchMetricsCollector.renderAbComparisonMarkdown(
                listOf(
                    "A_base" to report.copy(totalP50Ms = 2000.0, totalP90Ms = 4000.0),
                    "B_fast" to report.copy(totalP50Ms = 1400.0, totalP90Ms = 2900.0)
                )
            )
            assertTrue(abMarkdown.contains("A_base"))
            assertTrue(abMarkdown.contains("-600 ms / -1100 ms"))
            assertFalse(abMarkdown.contains("offline.js"))
        } finally {
            scope.cancel()
            engine.release()
            sessionDispatcher2.close()
        }
        }
    }

    private fun buildFlacHeaderBytes(sampleRate: Int, totalSamples: Long): ByteArray {
        val out = ByteArray(42)
        out[0] = 'f'.code.toByte()
        out[1] = 'L'.code.toByte()
        out[2] = 'a'.code.toByte()
        out[3] = 'C'.code.toByte()
        out[4] = 0x80.toByte()
        out[7] = 34
        out[18] = ((sampleRate ushr 12) and 0xFF).toByte()
        out[19] = ((sampleRate ushr 4) and 0xFF).toByte()
        out[20] = (((sampleRate and 0x0F) shl 4) or 0x02).toByte()
        out[21] = (0xF0 or ((totalSamples ushr 32) and 0x0F).toInt()).toByte()
        out[22] = ((totalSamples ushr 24) and 0xFF).toByte()
        out[23] = ((totalSamples ushr 16) and 0xFF).toByte()
        out[24] = ((totalSamples ushr 8) and 0xFF).toByte()
        out[25] = (totalSamples and 0xFF).toByte()
        return out
    }
}
