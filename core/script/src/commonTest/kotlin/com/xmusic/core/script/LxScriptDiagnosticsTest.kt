package com.xmusic.core.script

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.HttpResponseData
import com.xmusic.core.network.NetworkHttpClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LxScriptDiagnosticsTest {

    private class NoOpNetworkHttpClient : NetworkHttpClient {
        override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> =
            AppResult.Success(HttpResponseData(200, emptyMap(), "{}"))
    }

    private val readyScript = """
        const { EVENT_NAMES, on, send } = globalThis.lx;
        on(EVENT_NAMES.request, () => Promise.resolve('https://mock.local/diagnostics.mp3'));
        send(EVENT_NAMES.inited, {
          sources: {
            kw: { name: '测试源', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] }
          }
        });
    """.trimIndent()

    private val throwingScript = """
        const { EVENT_NAMES, on, send } = globalThis.lx;
        on(EVENT_NAMES.request, () => { throw new Error('模拟解析异常'); });
        send(EVENT_NAMES.inited, {
          sources: {
            kw: { name: '测试源', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] }
          }
        });
    """.trimIndent()

    /** 只注册监听、不发送 inited，用于制造初始化超时。 */
    private val silentInitScript = """
        const { EVENT_NAMES, on } = globalThis.lx;
        on(EVENT_NAMES.request, () => new Promise(() => {}));
    """.trimIndent()

    /** 初始化成功但解析永不返回，用于制造请求超时。 */
    private val pendingRequestScript = """
        const { EVENT_NAMES, on, send } = globalThis.lx;
        on(EVENT_NAMES.request, () => new Promise(() => {}));
        send(EVENT_NAMES.inited, {
          sources: {
            kw: { name: '测试源', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] }
          }
        });
    """.trimIndent()

    private val track = Track(
        id = "kw_1",
        songMid = "1",
        name = "测试歌曲",
        artist = "测试歌手",
        platform = MusicPlatform.KW
    )

    @Test
    fun `初始化成功记录耗时与能力列表`() = runTest {
        val engine = QuickJsLxScriptEngine(NoOpNetworkHttpClient())
        try {
            assertIs<AppResult.Success<*>>(engine.loadScript(readyScript, scriptId = "diag"))

            val diagnostics = engine.diagnostics
            assertEquals("diag", diagnostics.scriptId)
            assertEquals(engine.currentSessionGeneration, diagnostics.generation)
            val initElapsedMs = assertNotNull(diagnostics.initElapsedMs)
            assertTrue(initElapsedMs >= 0L, "初始化耗时应为非负值，实际 $initElapsedMs")
            assertEquals(listOf("kw"), diagnostics.capabilities.map { it.platformId })
            assertEquals(listOf("128k"), diagnostics.capabilities.first().qualities)
            assertNull(diagnostics.failure)
            assertNull(diagnostics.lastResolveElapsedMs)
        } finally {
            engine.close()
        }
    }

    @Test
    fun `初始化与解析超时均归类为超时`() = runTest {
        val engine = QuickJsLxScriptEngine(NoOpNetworkHttpClient())
        try {
            val initTimeout = assertIs<AppResult.Failure>(
                engine.loadScript(silentInitScript, scriptId = "diag", initTimeoutMs = 200L)
            )
            assertIs<AppError.ScriptTimeout>(initTimeout.error)
            val initFailure = assertNotNull(engine.diagnostics.failure)
            assertEquals(LxScriptFailureStage.INITIALIZATION, initFailure.stage)
            assertEquals(LxScriptFailureKind.TIMEOUT, initFailure.kind)
            assertTrue(initFailure.reason.contains("初始化超时"), "实际原因：${initFailure.reason}")
            assertTrue(engine.diagnostics.capabilities.isEmpty())
            assertNotNull(engine.diagnostics.initElapsedMs)

            assertIs<AppResult.Success<*>>(engine.loadScript(pendingRequestScript, scriptId = "diag"))
            val requestTimeout = assertIs<AppResult.Failure>(
                engine.resolveMusicUrl(track, AudioQuality.STANDARD_128K, timeoutMs = 150L)
            )
            assertIs<AppError.ScriptTimeout>(requestTimeout.error)
            val requestFailure = assertNotNull(engine.diagnostics.failure)
            assertEquals(LxScriptFailureStage.REQUEST, requestFailure.stage)
            assertEquals(LxScriptFailureKind.TIMEOUT, requestFailure.kind)
            assertTrue(requestFailure.reason.contains("解析播放链接超时"), "实际原因：${requestFailure.reason}")
            assertNotNull(engine.diagnostics.lastResolveElapsedMs)
        } finally {
            engine.close()
        }
    }

    @Test
    fun `初始化与解析异常均归类为脚本异常`() = runTest {
        val engine = QuickJsLxScriptEngine(NoOpNetworkHttpClient())
        try {
            val syntaxError = assertIs<AppResult.Failure>(
                engine.loadScript("const broken = ;", scriptId = "diag")
            )
            assertIs<AppError.ScriptInitFailed>(syntaxError.error)
            assertEquals("diag", engine.diagnostics.scriptId)
            assertNull(engine.currentSessionGeneration)
            val initFailure = assertNotNull(engine.diagnostics.failure)
            assertEquals(LxScriptFailureStage.INITIALIZATION, initFailure.stage)
            assertEquals(LxScriptFailureKind.SCRIPT_EXCEPTION, initFailure.kind)
            assertTrue(initFailure.reason.isNotBlank())
            assertTrue('\n' !in initFailure.reason, "失败原因只保留首行")

            assertIs<AppResult.Success<*>>(engine.loadScript(throwingScript, scriptId = "diag"))
            val execError = assertIs<AppResult.Failure>(
                engine.resolveMusicUrl(track, AudioQuality.STANDARD_128K)
            )
            assertIs<AppError.ScriptExecutionFailed>(execError.error)
            val requestFailure = assertNotNull(engine.diagnostics.failure)
            assertEquals(LxScriptFailureStage.REQUEST, requestFailure.stage)
            assertEquals(LxScriptFailureKind.SCRIPT_EXCEPTION, requestFailure.kind)
            assertEquals("模拟解析异常", requestFailure.reason)
            assertNotNull(engine.diagnostics.lastResolveElapsedMs)
        } finally {
            engine.close()
        }
    }

    @Test
    fun `重新加载分配新代次并隔离旧诊断`() = runTest {
        val engine = QuickJsLxScriptEngine(NoOpNetworkHttpClient())
        try {
            assertIs<AppResult.Success<*>>(engine.loadScript(readyScript, scriptId = "diag"))
            val first = engine.diagnostics
            assertNull(first.failure)
            assertIs<AppResult.Success<ResolvedMusicUrl>>(
                engine.resolveMusicUrl(track, AudioQuality.STANDARD_128K)
            )
            assertNotNull(engine.diagnostics.lastResolveElapsedMs)

            assertIs<AppResult.Success<*>>(engine.loadScript(readyScript, scriptId = "diag"))
            val reloaded = engine.diagnostics
            assertTrue(reloaded.generation > first.generation)
            assertNull(reloaded.lastResolveElapsedMs)
            assertNull(reloaded.failure)

            assertIs<AppResult.Failure>(engine.loadScript("const broken = ;", scriptId = "diag"))
            val failed = engine.diagnostics
            assertTrue(failed.generation > reloaded.generation)
            assertNotNull(failed.failure)
            assertTrue(failed.capabilities.isEmpty())

            assertIs<AppResult.Success<*>>(engine.loadScript(readyScript, scriptId = "diag"))
            val recovered = engine.diagnostics
            assertTrue(recovered.generation > failed.generation)
            assertNull(recovered.failure)
            assertEquals(listOf("kw"), recovered.capabilities.map { it.platformId })
        } finally {
            engine.close()
        }
        assertNull(engine.diagnostics.failure)
        assertNull(engine.diagnostics.scriptId)
    }

    @Test
    fun `切走再切回时在途解析无法覆盖新实例的快照`() = runTest {
        val entered = CompletableDeferred<Unit>()
        val http = object : NetworkHttpClient {
            override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
                entered.complete(Unit)
                awaitCancellation()
            }
        }
        val engine = QuickJsLxScriptEngine(http)
        val waiting = pendingRequestScript.replace(
            "new Promise(() => {})",
            "new Promise(resolve => globalThis.lx.request('https://example.invalid/test', {}, resolve))"
        )
        try {
            assertIs<AppResult.Success<*>>(engine.loadScript(waiting, scriptId = "first"))
            val first = engine.diagnostics
            val pending = async { engine.resolveMusicUrl(track, AudioQuality.STANDARD_128K) }
            entered.await()
            assertIs<AppResult.Success<*>>(engine.loadScript(readyScript, scriptId = "second"))
            val second = engine.diagnosticsUpdates.first()
            assertEquals("second", second.scriptId)
            assertNull(second.failure)
            assertNull(second.lastResolveElapsedMs)

            assertIs<AppResult.Success<*>>(engine.loadScript(readyScript, scriptId = "first"))
            assertIs<AppResult.Failure>(pending.await())
            val reloaded = engine.diagnosticsUpdates.first()
            assertEquals("first", reloaded.scriptId)
            assertTrue(reloaded.generation > first.generation)
            assertNull(reloaded.failure)
            assertNull(reloaded.lastResolveElapsedMs)
        } finally {
            engine.close()
        }
    }

    @Test
    fun `调用方初始化超时会清除尚未初始化的诊断和会话`() = runTest {
        val engine = QuickJsLxScriptEngine(
            NoOpNetworkHttpClient(), kotlinx.coroutines.test.StandardTestDispatcher(testScheduler)
        )
        try {
            val result = withTimeoutOrNull(100) { engine.loadScript(silentInitScript, scriptId = "cancelled") }
            assertNull(result)
            assertNull(engine.diagnostics.scriptId)
            assertNull(engine.diagnostics.failure)
            assertNull(engine.currentSessionGeneration)
            assertIs<AppResult.Success<*>>(engine.loadScript(readyScript, scriptId = "next"))
            assertEquals("next", engine.diagnostics.scriptId)
        } finally {
            engine.close()
        }
    }

    @Test
    fun `健康检查成功返回初始化与解析结果且不影响当前实例`() = runTest {
        val engine = QuickJsLxScriptEngine(NoOpNetworkHttpClient())
        try {
            assertIs<AppResult.Success<*>>(engine.loadScript(throwingScript, scriptId = "active"))
            val activeGeneration = engine.currentSessionGeneration

            val report = assertIs<AppResult.Success<LxScriptHealthReport>>(
                engine.healthCheck(readyScript, scriptId = "probe", sampleTracks = listOf(track))
            ).data

            assertTrue(report.initialization.succeeded)
            assertTrue(report.initialization.elapsedMs >= 0L)
            assertEquals(listOf("kw"), report.capabilities.map { it.platformId })
            val resolution = assertNotNull(report.resolution, "提供样例歌曲时应执行解析")
            assertTrue(resolution.succeeded, "解析失败原因：${resolution.failure?.reason}")
            assertTrue(resolution.elapsedMs >= 0L)

            assertEquals(activeGeneration, engine.currentSessionGeneration)
            assertEquals(throwingScript, engine.currentInitResult?.meta?.rawScript)
        } finally {
            engine.close()
        }
    }

    @Test
    fun `健康检查失败返回初始化错误且不影响当前实例`() = runTest {
        val engine = QuickJsLxScriptEngine(NoOpNetworkHttpClient())
        try {
            assertIs<AppResult.Success<*>>(engine.loadScript(readyScript, scriptId = "active"))
            val activeGeneration = engine.currentSessionGeneration

            val syntaxError = assertIs<AppResult.Failure>(
                engine.healthCheck("const broken = ;", scriptId = "probe")
            )
            assertIs<AppError.ScriptInitFailed>(syntaxError.error)

            val timeout = assertIs<AppResult.Failure>(
                engine.healthCheck(silentInitScript, scriptId = "probe", initTimeoutMs = 200L)
            )
            assertIs<AppError.ScriptTimeout>(timeout.error)

            assertEquals(activeGeneration, engine.currentSessionGeneration)
            assertNull(engine.diagnostics.failure)
            assertEquals(listOf("kw"), engine.diagnostics.capabilities.map { it.platformId })
        } finally {
            engine.close()
        }
    }
}
