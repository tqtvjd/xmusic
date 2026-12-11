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
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuickJsLxScriptSessionTest {
    private class PendingHttp : NetworkHttpClient {
        val started = CompletableDeferred<String>()
        val cancelled = CompletableDeferred<Unit>()

        override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
            started.complete(request.url)
            try {
                awaitCancellation()
            } finally {
                cancelled.complete(Unit)
            }
        }
    }

    private val track = Track("kw_1", "1", "测试歌曲", "测试歌手", platform = MusicPlatform.KW)
    private val quality = AudioQuality.STANDARD_128K

    @Test
    fun `同一脚本重载也分配新代次且失败与关闭清除代次`() = runTest {
        val engine = QuickJsLxScriptEngine(PendingHttp())
        try {
            assertNull(engine.currentSessionGeneration)
            assertIs<AppResult.Success<*>>(engine.loadScript(fixture("ready"), scriptId = "s"))
            val first = assertNotNull(engine.currentSessionGeneration)
            assertIs<AppResult.Success<*>>(engine.loadScript(fixture("ready"), scriptId = "s"))
            val reloaded = assertNotNull(engine.currentSessionGeneration)
            assertTrue(reloaded > first)

            val failed = assertIs<AppResult.Failure>(engine.loadScript("const invalid = ;", scriptId = "s"))
            assertIs<AppError.ScriptInitFailed>(failed.error)
            assertNull(engine.currentSessionGeneration)
            assertNull(engine.currentInitResult)

            assertIs<AppResult.Success<*>>(engine.loadScript(fixture("ready"), scriptId = "s"))
            assertTrue(assertNotNull(engine.currentSessionGeneration) > reloaded)
            engine.close()
            assertNull(engine.currentSessionGeneration)
            assertNull(engine.currentInitResult)
        } finally {
            engine.close()
        }
    }

    @Test
    fun `同一脚本重载会终止旧请求且新实例仍可解析`() = runTest {
        val network = PendingHttp()
        val engine = QuickJsLxScriptEngine(network)
        try {
            assertIs<AppResult.Success<*>>(engine.loadScript(fixture("pendingRequest"), scriptId = "s"))
            val pending = async { engine.resolveMusicUrl(track, quality) }
            assertEquals("https://mock.local/session-request", network.started.await())

            assertIs<AppResult.Success<*>>(engine.loadScript(fixture("ready"), scriptId = "s"))
            network.cancelled.await()
            assertIs<AppError.ScriptInitFailed>(assertIs<AppResult.Failure>(pending.await()).error)
            assertEquals("https://mock.local/session-ready.mp3", resolvedUrl(engine))
        } finally {
            engine.close()
        }
    }

    @Test
    fun `初始化切换后旧实例晚到的取消不关闭新实例`() = runTest {
        val network = PendingHttp()
        val engine = QuickJsLxScriptEngine(network)
        try {
            val pending = async { engine.loadScript(fixture("pendingInit"), scriptId = "old") }
            assertEquals("https://mock.local/session-init", network.started.await())
            assertNull(engine.currentSessionGeneration)

            assertIs<AppResult.Success<*>>(engine.loadScript(fixture("ready"), scriptId = "new"))
            network.cancelled.await()
            assertIs<AppError.ScriptInitFailed>(assertIs<AppResult.Failure>(pending.await()).error)
            assertEquals("new", engine.currentInitResult?.meta?.id)
            assertEquals("https://mock.local/session-ready.mp3", resolvedUrl(engine))
        } finally {
            engine.close()
        }
    }

    private fun fixture(mode: String): String {
        val stream = checkNotNull(javaClass.getResourceAsStream("/fixtures/mock-script-session.js"))
        return "const sessionMode = '$mode';\n" + stream.bufferedReader().use { it.readText() }
    }

    private suspend fun resolvedUrl(engine: QuickJsLxScriptEngine): String =
        assertIs<AppResult.Success<ResolvedMusicUrl>>(engine.resolveMusicUrl(track, quality)).data.url
}
