package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.NoOpAppLogger
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.ScriptMeta
import com.xmusic.core.model.ScriptSourceCapability
import com.xmusic.core.model.Track
import com.xmusic.core.script.LxScriptEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.TimeSource

class ScriptPlayUrlResolverAdaptiveTest {

    private val track = Track(
        id = "1001",
        name = "测试曲目",
        artist = "歌手",
        album = "专辑",
        durationMs = 240_000L,
        platform = MusicPlatform.KW,
        songMid = "1001"
    )

    @Test
    fun `收紧后元信息包含多音源字样的单后端脚本不应误判为聚合脚本`() {
        val initResult = ScriptInitResult(
            meta = ScriptMeta(
                id = "helloworld",
                name = "Helloworld",
                description = "支持多音源播放的单后端脚本",
                rawScript = "lx.on('request', () => {})"
            ),
            sources = mapOf(
                "kw" to ScriptSourceCapability(platformId = "kw", name = "KW", actions = listOf("musicUrl"), qualities = listOf("128k", "flac")),
                "wy" to ScriptSourceCapability(platformId = "wy", name = "WY", actions = listOf("musicUrl"), qualities = listOf("128k", "flac")),
                "tx" to ScriptSourceCapability(platformId = "tx", name = "TX", actions = listOf("musicUrl"), qualities = listOf("128k", "flac"))
            )
        )
        assertFalse(isAggregateScript(initResult))
    }

    @Test
    fun `isExplicitRouteMiss 应支持大写音质键归一化`() {
        val upper = AppError.ScriptExecutionFailed(
            message = "Error: 所有API均失败(FLAC) [line1: 响应中未找到有效链接|line2: 不支持FLAC]"
        )
        assertTrue(upper.isExplicitRouteMiss())
    }

    @Test
    fun `首曲观测到多上游扇出时应在 3_5s 后无感续等至 8_5s 而非中断重发`() = runTest {
        var calls = 0
        var observedFanout = false
        val fakeEngine = object : LxScriptEngine {
            override val currentInitResult: ScriptInitResult = ScriptInitResult(
                meta = ScriptMeta(id = "plain", name = "PlainName", description = "无明显关键字"),
                sources = mapOf(
                    "kw" to ScriptSourceCapability(
                        platformId = "kw",
                        name = "KW",
                        actions = listOf("musicUrl"),
                        qualities = listOf("320k", "128k")
                    )
                )
            )
            override val currentSessionGeneration: Long = 1L
            override val hasObservedMultiUpstreamFanout: Boolean
                get() = observedFanout

            override suspend fun loadScript(rawScript: String, scriptId: String, initTimeoutMs: Long) =
                AppResult.Success(currentInitResult)

            override suspend fun resolveMusicUrl(
                track: Track,
                quality: AudioQuality,
                timeoutMs: Long
            ): AppResult<ResolvedMusicUrl> {
                calls++
                delay(1_000L)
                observedFanout = true
                delay(3_200L) // 总计 4.2s，超过 3.5s 但在 8.5s 内
                return AppResult.Success(
                    ResolvedMusicUrl(
                        url = "https://cdn.example.com/ok.mp3",
                        quality = quality,
                        platform = track.platform
                    )
                )
            }

            override fun close() = Unit
        }

        val resolver = ScriptPlayUrlResolver(fakeEngine, NoOpAppLogger, TimeSource.Monotonic)
        val result = resolver.resolve(track, AudioQuality.HIGH_320K, allowFallback = true)
        assertIs<AppResult.Success<ResolvedMusicUrl>>(result)
        assertEquals(1, calls)
        assertTrue(resolver.isCurrentScriptAggregate())
    }
}
