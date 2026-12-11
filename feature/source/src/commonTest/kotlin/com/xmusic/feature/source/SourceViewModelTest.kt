package com.xmusic.feature.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.ScriptMeta
import com.xmusic.core.model.ScriptSourceCapability
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.HttpResponseData
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.script.LxScriptEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SourceViewModelTest {

    private class FakeEngine(
        private val shouldFail: Boolean = false,
        private val onLoad: suspend () -> Unit = {}
    ) : LxScriptEngine {
        var closedCount = 0
        override var currentInitResult: ScriptInitResult? = null

        override suspend fun loadScript(
            rawScript: String,
            scriptId: String,
            initTimeoutMs: Long
        ): AppResult<ScriptInitResult> {
            onLoad()
            if (shouldFail) {
                return AppResult.Failure(AppError.ScriptInitFailed("模拟初始化失败", IllegalStateException("模拟堆栈")))
            }
            val result = ScriptInitResult(
                meta = ScriptMeta(id = scriptId, name = "测试源"),
                sources = mapOf(
                    "kw" to ScriptSourceCapability("kw", "酷我音乐", qualities = listOf("128k", "320k"))
                )
            )
            currentInitResult = result
            return AppResult.Success(result)
        }

        override suspend fun resolveMusicUrl(
            track: Track,
            quality: AudioQuality,
            timeoutMs: Long
        ): AppResult<ResolvedMusicUrl> = AppResult.Failure(AppError.UnsupportedAction("unused"))

        override fun close() {
            closedCount++
            currentInitResult = null
        }
    }

    private class FakeHttpClient(private val body: String) : NetworkHttpClient {
        override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
            return AppResult.Success(HttpResponseData(200, emptyMap(), body))
        }
    }

    @Test
    fun `导入脚本文本后自动保存并激活`() = runTest {
        val storage = InMemoryScriptStorage()
        val engine = FakeEngine()
        val vm = SourceViewModel(engine, FakeHttpClient(""), storage, backgroundScope)

        val script = """
            /**
             * @name 离线测试源
             * @version 1.0.0
             */
            console.log('ok');
        """.trimIndent()

        vm.importFromContent(script)
        runCurrent()

        val state = vm.state.value
        assertEquals(1, state.scripts.size)
        assertNotNull(state.activeScriptId)
        assertTrue(state.activeCapabilities.containsKey("kw"))
        assertNull(state.errorMessage)

        // 删除当前激活脚本后应关闭引擎并清空激活态
        vm.deleteScript(state.activeScriptId!!)
        runCurrent()

        assertTrue(vm.state.value.scripts.isEmpty())
        assertNull(vm.state.value.activeScriptId)
        assertEquals(1, engine.closedCount)
    }

    @Test
    fun `脚本初始化失败时展示清晰中文错误`() = runTest {
        val storage = InMemoryScriptStorage()
        val vm = SourceViewModel(FakeEngine(shouldFail = true), FakeHttpClient(""), storage, backgroundScope)

        vm.importFromContent("/* @name 失败源 */")
        runCurrent()

        assertNull(vm.state.value.activeScriptId)
        assertTrue(vm.state.value.errorMessage.orEmpty().contains("模拟初始化失败"))
        val id = vm.state.value.scripts.single().id
        val diagnostic = vm.state.value.diagnosticFor(id)
        assertEquals(SourceLoadStatus.FAILED, diagnostic.loadStatus)
        assertTrue(diagnostic.recentError?.stack.orEmpty().contains("模拟堆栈"))
    }

    @Test
    fun `健康检查结果按音源隔离且不重载播放沙箱`() = runTest {
        val storage = InMemoryScriptStorage()
        val first = ScriptMeta(id = "first", name = "已启用音源")
        val second = ScriptMeta(id = "second", name = "待检查音源")
        storage.save(first)
        storage.save(second)
        storage.setActiveScriptId(first.id)
        val activeEngine = FakeEngine()
        var checkEngine: FakeEngine? = null
        val vm = SourceViewModel(activeEngine, FakeHttpClient(""), storage, backgroundScope) { probe ->
            FakeEngine(onLoad = {
                backgroundScope.launch {
                    delay(100)
                    probe.execute(HttpRequestSpec("https://example.invalid"))
                }
            }).also { checkEngine = it }
        }
        vm.restoreSavedScriptsSuspend()
        vm.checkHealth(second.id, emptyList())
        runCurrent()
        assertTrue(vm.state.value.diagnosticFor(second.id).health?.running == true)
        assertNull(vm.state.value.diagnosticFor(first.id).health)
        advanceTimeBy(100)
        runCurrent()
        val diagnostic = vm.state.value.diagnosticFor(second.id)
        val health = assertNotNull(diagnostic.health)
        assertEquals(SourceLoadStatus.NOT_LOADED, diagnostic.loadStatus)
        assertEquals(false, health.running)
        assertEquals("初始化成功", health.initialization.label)
        assertEquals("连通 · HTTP 200", health.connectivity.label)
        assertNotNull(health.connectivity.elapsedMs)
        assertEquals(first.id, vm.state.value.activeScriptId)
        assertEquals(0, activeEngine.closedCount)
        assertEquals(1, checkEngine?.closedCount)
    }

    @Test
    fun `初始化失败时跳过连通性检查并保留报错堆栈`() = runTest {
        val vm = SourceViewModel(FakeEngine(), FakeHttpClient(""), InMemoryScriptStorage(), backgroundScope) {
            FakeEngine(shouldFail = true)
        }
        vm.importFromContent("/* @name 待检查源 */")
        runCurrent()
        val id = vm.state.value.scripts.single().id
        vm.checkHealth(id, emptyList())
        runCurrent()
        val diagnostic = vm.state.value.diagnosticFor(id)
        val health = assertNotNull(diagnostic.health)
        assertEquals(SourceLoadStatus.READY, diagnostic.loadStatus)
        assertEquals("初始化失败", health.initialization.label)
        assertEquals("未执行", health.connectivity.label)
        assertTrue(diagnostic.recentError?.stack.orEmpty().contains("模拟堆栈"))
        assertEquals(id, vm.state.value.activeScriptId)
    }
}
