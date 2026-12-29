package com.xmusic.feature.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.ScriptMeta
import com.xmusic.core.model.ScriptSourceCapability
import com.xmusic.core.model.ScriptUpdateAlert
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.HttpResponseData
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.script.LxScriptEngine
import com.xmusic.core.script.LxScriptDiagnosticFailure
import com.xmusic.core.script.LxScriptDiagnostics
import com.xmusic.core.script.LxScriptFailureKind
import com.xmusic.core.script.LxScriptFailureStage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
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
        var shouldFail: Boolean = false,
        private val onLoad: suspend () -> Unit = {}
    ) : LxScriptEngine {
        var closedCount = 0
        override var currentInitResult: ScriptInitResult? = null
        override var diagnostics = LxScriptDiagnostics()
            private set
        override val diagnosticsUpdates = MutableSharedFlow<LxScriptDiagnostics>(replay = 1)
        override val updateAlerts = MutableSharedFlow<ScriptUpdateAlert>(extraBufferCapacity = 4)

        fun report(snapshot: LxScriptDiagnostics, current: Boolean = true) {
            if (current) diagnostics = snapshot
            check(diagnosticsUpdates.tryEmit(snapshot))
        }

        override suspend fun loadScript(
            rawScript: String,
            scriptId: String,
            initTimeoutMs: Long
        ): AppResult<ScriptInitResult> {
            onLoad()
            val initialized = LxScriptDiagnostics(
                generation = diagnostics.generation + 1, scriptId = scriptId, initElapsedMs = 24
            )
            if (shouldFail) {
                report(initialized.copy(failure = LxScriptDiagnosticFailure(
                    LxScriptFailureStage.INITIALIZATION, LxScriptFailureKind.SCRIPT_EXCEPTION, "模拟初始化失败"
                )))
                return AppResult.Failure(AppError.ScriptInitFailed("模拟初始化失败", IllegalStateException("模拟堆栈")))
            }
            val result = ScriptInitResult(
                meta = ScriptMeta(id = scriptId, name = "测试源"),
                sources = mapOf(
                    "kw" to ScriptSourceCapability("kw", "酷我音乐", qualities = listOf("128k", "320k"))
                )
            )
            currentInitResult = result
            report(initialized)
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

    @Test
    fun `冷启动初始化失败后下次恢复重试且就绪后不重复加载`() = runTest {
        var calls = 0
        val engine = FakeEngine(shouldFail = true) { calls++ }
        val storage = InMemoryScriptStorage()
        val saved = ScriptMeta(id = "saved", name = "测试源")
        storage.save(saved)
        storage.setActiveScriptId(saved.id)
        val vm = SourceViewModel(engine, FakeHttpClient(""), storage, backgroundScope)
        assertEquals(false, vm.restoreSavedScriptsSuspend())
        assertNull(vm.state.value.activeScriptId)
        engine.shouldFail = false
        assertTrue(vm.restoreSavedScriptsSuspend())
        assertTrue(vm.restoreSavedScriptsSuspend())
        assertEquals(2, calls)
        assertEquals(saved.id, vm.state.value.activeScriptId)
        engine.close()
        assertTrue(vm.restoreSavedScriptsSuspend())
        assertEquals(3, calls)
    }

    @Test
    fun `桌面和应用并发恢复共享同一个已经就绪的会话`() = runTest {
        var calls = 0
        val engine = FakeEngine { calls++; delay(100) }
        val storage = InMemoryScriptStorage()
        storage.save(ScriptMeta(id = "saved", name = "测试源"))
        storage.setActiveScriptId("saved")
        val vm = SourceViewModel(engine, FakeHttpClient(""), storage, backgroundScope)
        val first = launch { assertTrue(vm.restoreSavedScriptsSuspend()) }
        val second = launch { assertTrue(vm.restoreSavedScriptsSuspend()) }
        first.join()
        second.join()
        assertEquals(1, calls)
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
        assertEquals("音源已导入并启用", state.importToast)
        assertNull(state.statusMessage)
        vm.clearImportToast()
        assertNull(vm.state.value.importToast)

        // 删除当前激活脚本后应关闭引擎并清空激活态
        vm.deleteScript(state.activeScriptId!!)
        runCurrent()

        assertTrue(vm.state.value.scripts.isEmpty())
        assertNull(vm.state.value.activeScriptId)
        assertEquals(1, engine.closedCount)
    }

    @Test
    fun `手动启用已保存音源不再显示导入或启用提示`() = runTest {
        val vm = SourceViewModel(FakeEngine(), FakeHttpClient(""), InMemoryScriptStorage(), backgroundScope)
        vm.importFromContent("/* @name 演示源 */")
        runCurrent()
        vm.clearImportToast()
        val id = vm.state.value.scripts.single().id
        vm.activateScript(id)
        runCurrent()
        assertEquals(id, vm.state.value.activeScriptId)
        assertNull(vm.state.value.importToast)
        assertNull(vm.state.value.statusMessage)
    }

    @Test
    fun `脚本初始化失败时展示清晰中文错误`() = runTest {
        val storage = InMemoryScriptStorage()
        val vm = SourceViewModel(FakeEngine(shouldFail = true), FakeHttpClient(""), storage, backgroundScope)

        vm.importFromContent("/* @name 失败源 */")
        runCurrent()

        assertNull(vm.state.value.activeScriptId)
        assertNull(vm.state.value.importToast)
        assertTrue(vm.state.value.errorMessage.orEmpty().contains("模拟初始化失败"))
        val id = vm.state.value.scripts.single().id
        val diagnostic = vm.state.value.diagnosticFor(id)
        assertEquals(SourceLoadStatus.FAILED, diagnostic.loadStatus)
        val snapshot = assertNotNull(diagnostic.runtime)
        assertEquals(id, snapshot.scriptId)
        assertEquals(24L, snapshot.initElapsedMs)
        assertNull(snapshot.lastResolveElapsedMs)
        assertEquals(LxScriptFailureStage.INITIALIZATION, snapshot.failure?.stage)
        assertEquals(LxScriptFailureKind.SCRIPT_EXCEPTION, snapshot.failure?.kind)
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
        assertTrue(health.error?.stack.orEmpty().contains("模拟堆栈"))
        assertNull(diagnostic.recentError)
        assertEquals(id, vm.state.value.activeScriptId)
    }

    @Test
    fun `解析超时独立于健康检查且切走再切回后旧派发无法污染新代次`() = runTest {
        val engine = FakeEngine()
        val storage = InMemoryScriptStorage()
        val first = ScriptMeta(id = "first", name = "慢音源")
        val second = ScriptMeta(id = "second", name = "备用音源")
        storage.save(first)
        storage.save(second)
        storage.setActiveScriptId(first.id)
        val vm = SourceViewModel(engine, FakeHttpClient(""), storage, backgroundScope) { FakeEngine(shouldFail = true) }
        vm.restoreSavedScriptsSuspend()
        val timeout = engine.diagnostics.copy(
            lastResolveElapsedMs = 15_000,
            failure = LxScriptDiagnosticFailure(LxScriptFailureStage.REQUEST, LxScriptFailureKind.TIMEOUT, "模拟解析超时")
        )
        engine.report(timeout)
        runCurrent()
        val timedOut = vm.state.value.diagnosticFor(first.id)
        assertEquals(timeout, timedOut.runtime)
        assertEquals("运行 · 播放地址解析", timedOut.recentError?.stage)

        vm.checkHealth(first.id, emptyList())
        runCurrent()
        assertEquals(timedOut.recentError, vm.state.value.diagnosticFor(first.id).recentError)
        assertEquals("健康检查 · 初始化", vm.state.value.diagnosticFor(first.id).health?.error?.stage)

        vm.activateScript(second.id)
        runCurrent()
        engine.report(timeout, current = false)
        runCurrent()
        val switched = vm.state.value.diagnosticFor(second.id)
        assertEquals(second.id, vm.state.value.activeScriptId)
        assertEquals(second.id, switched.runtime?.scriptId)
        assertNull(switched.runtime?.lastResolveElapsedMs)
        assertNull(switched.recentError)
        assertNull(switched.health)

        vm.activateScript(first.id)
        runCurrent()
        engine.report(timeout, current = false)
        runCurrent()
        val reloaded = vm.state.value.diagnosticFor(first.id)
        assertEquals(first.id, vm.state.value.activeScriptId)
        assertTrue(assertNotNull(reloaded.runtime).generation > timeout.generation)
        assertNull(reloaded.runtime.lastResolveElapsedMs)
        assertNull(reloaded.recentError)
        assertEquals("健康检查 · 初始化", reloaded.health?.error?.stage)
    }

    @Test
    fun `后台 SavedScriptBootstrapper 独立恢复后 SourceViewModel 复用已就绪引擎不重复加载`() = runTest {
        var loadCount = 0
        val engine = FakeEngine(onLoad = { loadCount++ })
        val storage = InMemoryScriptStorage()
        val saved = ScriptMeta(id = "bg_script", name = "后台音源", rawScript = "/* @name 后台音源 */")
        storage.save(saved)
        storage.setActiveScriptId(saved.id)

        val bootstrapper = SavedScriptBootstrapper(engine, storage)
        assertTrue(bootstrapper.ensureReady())
        assertEquals(1, loadCount)
        assertEquals(saved.id, engine.currentInitResult?.meta?.id)

        // 再次调用应直接命中已就绪引擎
        assertTrue(bootstrapper.ensureReady())
        assertEquals(1, loadCount)

        // 后续 UI 打开实例化 SourceViewModel 并恢复时，复用已有引擎不重复 loadScript
        val vm = SourceViewModel(engine, FakeHttpClient(""), storage, backgroundScope, bootstrapper = bootstrapper)
        assertTrue(vm.restoreSavedScriptsSuspend())
        assertEquals(1, loadCount)
        assertEquals(saved.id, vm.state.value.activeScriptId)
        assertEquals(SourceLoadStatus.READY, vm.state.value.diagnosticFor(saved.id).loadStatus)
    }

    @Test
    fun `SourceViewModel 首次初始化失败后后台 SavedScriptBootstrapper 恢复成功时自动同步 UI 状态`() = runTest {
        val engine = FakeEngine(shouldFail = true)
        val storage = InMemoryScriptStorage()
        val saved = ScriptMeta(id = "retry_script", name = "待恢复音源", rawScript = "/* @name 待恢复音源 */")
        storage.save(saved)
        storage.setActiveScriptId(saved.id)

        val bootstrapper = SavedScriptBootstrapper(engine, storage)
        val vm = SourceViewModel(engine, FakeHttpClient(""), storage, backgroundScope, bootstrapper = bootstrapper)
        assertEquals(false, vm.restoreSavedScriptsSuspend())
        assertNull(vm.state.value.activeScriptId)
        assertEquals(SourceLoadStatus.FAILED, vm.state.value.diagnosticFor(saved.id).loadStatus)

        // 模拟网络恢复后播放解析触发后台 ensureReady 成功，已实例化的 SourceViewModel 应自动同步为 READY
        engine.shouldFail = false
        assertTrue(bootstrapper.ensureReady())
        runCurrent()
        assertEquals(saved.id, vm.state.value.activeScriptId)
        assertEquals(SourceLoadStatus.READY, vm.state.value.diagnosticFor(saved.id).loadStatus)
    }

    @Test
    fun `收到脚本 updateAlert 时展示弹窗并在切源、删除或手动关闭后清理`() = runTest {
        val engine = FakeEngine()
        val storage = InMemoryScriptStorage()
        val s1 = ScriptMeta(id = "s1", name = "源一")
        val s2 = ScriptMeta(id = "s2", name = "源二")
        storage.save(s1)
        storage.save(s2)
        storage.setActiveScriptId(s1.id)

        val vm = SourceViewModel(engine, FakeHttpClient(""), storage, backgroundScope)
        runCurrent()
        assertTrue(vm.restoreSavedScriptsSuspend())
        runCurrent()

        val alert1 = ScriptUpdateAlert(scriptId = "s1", scriptName = "源一", log = "v1.1 更新日志", updateUrl = "https://example.com/1")
        assertTrue(engine.updateAlerts.tryEmit(alert1))
        runCurrent()
        assertEquals(alert1, vm.state.value.pendingUpdateAlert)

        // 手动关闭弹窗
        vm.dismissUpdateAlert()
        assertNull(vm.state.value.pendingUpdateAlert)

        // 再次收到后切换至另一脚本，旧弹窗应被清理
        assertTrue(engine.updateAlerts.tryEmit(alert1))
        runCurrent()
        assertEquals(alert1, vm.state.value.pendingUpdateAlert)
        vm.activateScript(s2.id)
        runCurrent()
        assertNull(vm.state.value.pendingUpdateAlert)

        // 收到当前脚本 s2 的弹窗后删除 s2，弹窗同步清理
        val alert2 = ScriptUpdateAlert(scriptId = "s2", scriptName = "源二", log = "v2.0")
        assertTrue(engine.updateAlerts.tryEmit(alert2))
        runCurrent()
        assertEquals(alert2, vm.state.value.pendingUpdateAlert)
        vm.deleteScript(s2.id)
        runCurrent()
        assertNull(vm.state.value.pendingUpdateAlert)
    }
}
