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
        private val shouldFail: Boolean = false
    ) : LxScriptEngine {
        var closedCount = 0
        override var currentInitResult: ScriptInitResult? = null

        override suspend fun loadScript(
            rawScript: String,
            scriptId: String,
            initTimeoutMs: Long
        ): AppResult<ScriptInitResult> {
            if (shouldFail) {
                return AppResult.Failure(AppError.ScriptInitFailed("模拟初始化失败"))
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
    }
}
