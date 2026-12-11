package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.Track
import com.xmusic.core.script.LxScriptEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource

class ScriptPlayUrlCacheTest {
    private class TestScriptEngine : LxScriptEngine {
        override val currentInitResult: ScriptInitResult? = null
        override var currentSessionGeneration: Long? = 1
        var requestCount = 0
            private set
        var beforeResponse: suspend (Int) -> Unit = {}
        var failedQuality: AudioQuality? = null

        override suspend fun loadScript(rawScript: String, scriptId: String, initTimeoutMs: Long) =
            AppResult.Failure(AppError.UnsupportedAction("测试实例不接受脚本"))

        override fun close() {
            currentSessionGeneration = null
        }

        override suspend fun resolveMusicUrl(
            track: Track,
            quality: AudioQuality,
            timeoutMs: Long
        ): AppResult<ResolvedMusicUrl> {
            val generation = currentSessionGeneration
                ?: return AppResult.Failure(AppError.ScriptInitFailed("尚未加载并初始化音源脚本"))
            val request = ++requestCount
            beforeResponse(request)
            if (quality == failedQuality) {
                return AppResult.Failure(AppError.ScriptExecutionFailed("指定音质暂不可用"))
            }
            return AppResult.Success(ResolvedMusicUrl(
                url = "https://mock.local/session-$generation/request-$request",
                quality = quality,
                platform = track.platform
            ))
        }
    }

    private val track = Track("1", "1", "测试歌曲", "测试歌手", platform = MusicPlatform.KW)
    private val low = AudioQuality.STANDARD_128K
    private val high = AudioQuality.HIGH_320K

    @Test
    fun `相同代次命中而切换重载和关闭立即隔离旧结果`() = runTest {
        val engine = TestScriptEngine()
        val repo = DefaultMusicSourceRepository(emptyList(), engine)
        val first = repo.resolvePlayUrl(track, low)
        assertIs<AppResult.Success<ResolvedMusicUrl>>(first)
        assertEquals(first, repo.resolvePlayUrl(track, low))

        engine.currentSessionGeneration = 2
        val second = repo.resolvePlayUrl(track, low)
        assertIs<AppResult.Success<ResolvedMusicUrl>>(second)
        assertNotEquals(first.data.url, second.data.url)

        engine.close()
        val unavailable = assertIs<AppResult.Failure>(repo.resolvePlayUrl(track, low))
        assertEquals("尚未加载并初始化音源脚本", unavailable.error.message)

        engine.currentSessionGeneration = 3
        val third = assertIs<AppResult.Success<ResolvedMusicUrl>>(repo.resolvePlayUrl(track, low))
        assertNotEquals(second.data.url, third.data.url)
        assertEquals(3, engine.requestCount)
    }

    @Test
    fun `降级缓存与严格音质隔离并可按请求或实际音质失效`() = runTest {
        val engine = TestScriptEngine().apply { failedQuality = high }
        val repo = DefaultMusicSourceRepository(emptyList(), engine)
        val first = assertIs<AppResult.Success<ResolvedMusicUrl>>(repo.resolvePlayUrl(track, high))
        assertEquals(low, first.data.quality)
        assertIs<AppResult.Failure>(repo.resolvePlayUrl(track, high, allowFallback = false))
        assertEquals(first, repo.resolvePlayUrl(track, high))
        assertEquals(3, engine.requestCount)

        repo.invalidatePlayUrlCache(track, low)
        val second = assertIs<AppResult.Success<ResolvedMusicUrl>>(repo.resolvePlayUrl(track, high))
        assertNotEquals(first.data.url, second.data.url)

        repo.invalidatePlayUrlCache(track, high)
        val third = assertIs<AppResult.Success<ResolvedMusicUrl>>(repo.resolvePlayUrl(track, high))
        assertNotEquals(second.data.url, third.data.url)

        engine.failedQuality = null
        val strict = assertIs<AppResult.Success<ResolvedMusicUrl>>(
            repo.resolvePlayUrl(track, high, allowFallback = false)
        )
        assertEquals(high, strict.data.quality)
    }

    @Test
    fun `相同曲目标识跨平台互不命中且清理时保留其他平台`() = runTest {
        val engine = TestScriptEngine()
        val repo = DefaultMusicSourceRepository(emptyList(), engine)
        val otherPlatform = track.copy(platform = MusicPlatform.WY)
        val first = assertIs<AppResult.Success<ResolvedMusicUrl>>(repo.resolvePlayUrl(track, low))
        val other = assertIs<AppResult.Success<ResolvedMusicUrl>>(repo.resolvePlayUrl(otherPlatform, low))
        assertNotEquals(first.data.url, other.data.url)
        assertEquals(MusicPlatform.WY, other.data.platform)

        repo.invalidatePlayUrlCache(track)
        assertEquals(other, repo.resolvePlayUrl(otherPlatform, low))
        assertNotEquals(first, repo.resolvePlayUrl(track, low))
    }

    @Test
    fun `单调时钟到达十五分钟即使期间命中也重新解析`() = runTest {
        val clock = TestTimeSource()
        val engine = TestScriptEngine()
        val repo = DefaultMusicSourceRepository(emptyList(), engine, playUrlTimeSource = clock)
        val first = repo.resolvePlayUrl(track, low)

        clock += 15.minutes - 1.milliseconds
        assertEquals(first, repo.resolvePlayUrl(track, low))
        clock += 1.milliseconds
        assertNotEquals(first, repo.resolvePlayUrl(track, low))
        assertEquals(2, engine.requestCount)
    }

    @Test
    fun `容量超过两百五十六项时淘汰最久未使用项`() = runTest {
        val engine = TestScriptEngine()
        val repo = DefaultMusicSourceRepository(emptyList(), engine)
        val tracks = List(257) { index -> track.copy(id = index.toString()) }
        val first = repo.resolvePlayUrl(tracks[0], low)
        val second = repo.resolvePlayUrl(tracks[1], low)
        for (index in 2..255) repo.resolvePlayUrl(tracks[index], low)
        assertEquals(first, repo.resolvePlayUrl(tracks[0], low))

        repo.resolvePlayUrl(tracks[256], low)
        assertEquals(first, repo.resolvePlayUrl(tracks[0], low))
        assertNotEquals(second, repo.resolvePlayUrl(tracks[1], low))
        assertEquals(258, engine.requestCount)
    }

    @Test
    fun `切换时丢弃旧在途解析且保留新代次结果`() = runTest {
        val oldResponse = CompletableDeferred<Unit>()
        val engine = TestScriptEngine().apply {
            beforeResponse = { if (it == 1) oldResponse.await() }
        }
        val repo = DefaultMusicSourceRepository(emptyList(), engine)
        val old = async(start = CoroutineStart.UNDISPATCHED) { repo.resolvePlayUrl(track, low) }

        engine.currentSessionGeneration = 2
        val fresh = assertIs<AppResult.Success<ResolvedMusicUrl>>(repo.resolvePlayUrl(track, low))
        oldResponse.complete(Unit)
        val discarded = assertIs<AppResult.Failure>(old.await())
        assertIs<AppError.ScriptInitFailed>(discarded.error)
        assertEquals(fresh, repo.resolvePlayUrl(track, low))
        assertEquals(2, engine.requestCount)
    }

    @Test
    fun `缓存失效期间的在途结果不能重新填充`() = runTest {
        val response = CompletableDeferred<Unit>()
        val engine = TestScriptEngine().apply { beforeResponse = { if (it == 1) response.await() } }
        val repo = DefaultMusicSourceRepository(emptyList(), engine)
        val pending = async(start = CoroutineStart.UNDISPATCHED) { repo.resolvePlayUrl(track, low) }

        repo.invalidatePlayUrlCache(track, low)
        response.complete(Unit)
        val old = assertIs<AppResult.Success<ResolvedMusicUrl>>(pending.await())
        val fresh = assertIs<AppResult.Success<ResolvedMusicUrl>>(repo.resolvePlayUrl(track, low))
        assertNotEquals(old.data.url, fresh.data.url)
        assertEquals(fresh, repo.resolvePlayUrl(track, low))
        assertEquals(2, engine.requestCount)
    }

    @Test
    fun `解析调用取消后晚到的结果不写入缓存`() = runTest {
        val response = CompletableDeferred<Unit>()
        val engine = TestScriptEngine().apply {
            beforeResponse = { if (it == 1) withContext(NonCancellable) { response.await() } }
        }
        val repo = DefaultMusicSourceRepository(emptyList(), engine)
        val pending = async(start = CoroutineStart.UNDISPATCHED) { repo.resolvePlayUrl(track, low) }
        pending.cancel()
        response.complete(Unit)
        pending.join()

        assertTrue(pending.isCancelled)
        val fresh = assertIs<AppResult.Success<ResolvedMusicUrl>>(repo.resolvePlayUrl(track, low))
        assertEquals("https://mock.local/session-1/request-2", fresh.data.url)
        assertEquals(fresh, repo.resolvePlayUrl(track, low))
        assertEquals(2, engine.requestCount)
    }
}
