package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.ScriptMeta
import com.xmusic.core.model.ScriptSourceCapability
import com.xmusic.core.model.Track
import com.xmusic.core.script.LxScriptEngine
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DefaultMusicSourceRepositoryTest {

    private class FakeProvider(override val platform: MusicPlatform) : MusicMetadataProvider {
        var searchCalled = false
        override suspend fun search(keyword: String, page: Int, limit: Int): AppResult<SearchResult> {
            searchCalled = true
            return AppResult.Success(
                SearchResult(
                    tracks = listOf(Track("${platform.id}_1", "1", keyword, "歌手", platform = platform)),
                    total = 1,
                    page = page,
                    pageSize = limit,
                    hasMore = false
                )
            )
        }

        override suspend fun getLyric(track: Track): AppResult<LyricData> {
            return AppResult.Success(LyricData(rawLrc = "[00:00.00]歌词"))
        }
    }

    private class FakeScriptEngine(
        override val currentInitResult: ScriptInitResult? = null,
        private val resolver: (Track, AudioQuality) -> AppResult<ResolvedMusicUrl>
    ) : LxScriptEngine {
        val attemptedQualities = mutableListOf<AudioQuality>()

        override suspend fun loadScript(rawScript: String, scriptId: String, initTimeoutMs: Long) =
            AppResult.Failure(AppError.UnsupportedAction("unused"))

        override suspend fun resolveMusicUrl(
            track: Track,
            quality: AudioQuality,
            timeoutMs: Long
        ): AppResult<ResolvedMusicUrl> {
            attemptedQualities.add(quality)
            return resolver(track, quality)
        }

        override fun close() = Unit
    }

    private val kwTrack = Track("kw_1", "1", "测试", "歌手", platform = MusicPlatform.KW)

    @Test
    fun `空关键词不请求网络且未支持平台返回 UnsupportedAction`() = runTest {
        val kwProvider = FakeProvider(MusicPlatform.KW)
        val engine = FakeScriptEngine { _, _ -> AppResult.Failure(AppError.ScriptInitFailed("未初始化")) }
        val repo = DefaultMusicSourceRepository(listOf(kwProvider), engine)

        val emptyRes = repo.search(MusicPlatform.KW, "   ")
        assertIs<AppResult.Success<SearchResult>>(emptyRes)
        assertTrue(emptyRes.data.tracks.isEmpty())
        assertTrue(!kwProvider.searchCalled)

        val unsupported = repo.search(MusicPlatform.TX, "测试")
        assertIs<AppResult.Failure>(unsupported)
        assertIs<AppError.UnsupportedAction>(unsupported.error)
    }

    @Test
    fun `高音质解析失败时自动降级到可用音质`() = runTest {
        val initResult = ScriptInitResult(
            meta = ScriptMeta("s1", "测试源"),
            sources = mapOf(
                "kw" to ScriptSourceCapability(
                    platformId = "kw",
                    name = "酷我",
                    actions = listOf("musicUrl"),
                    qualities = listOf("128k", "320k", "flac")
                )
            )
        )
        val engine = FakeScriptEngine(initResult) { track, quality ->
            if (quality == AudioQuality.HIGH_320K) {
                AppResult.Success(ResolvedMusicUrl("https://mock.local/320.mp3", quality, track.platform))
            } else {
                AppResult.Failure(AppError.ScriptExecutionFailed("该音质暂不可用"))
            }
        }
        val repo = DefaultMusicSourceRepository(listOf(FakeProvider(MusicPlatform.KW)), engine)

        val result = repo.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.FLAC, allowFallback = true)

        assertIs<AppResult.Success<ResolvedMusicUrl>>(result)
        assertEquals(AudioQuality.HIGH_320K, result.data.quality)
        assertEquals(listOf(AudioQuality.FLAC, AudioQuality.HIGH_320K), engine.attemptedQualities)
    }

    @Test
    fun `禁用降级或脚本未初始化时不重试`() = runTest {
        val noFallbackEngine = FakeScriptEngine { _, _ ->
            AppResult.Failure(AppError.ScriptExecutionFailed("失败"))
        }
        val repo1 = DefaultMusicSourceRepository(listOf(FakeProvider(MusicPlatform.KW)), noFallbackEngine)
        val r1 = repo1.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.FLAC, allowFallback = false)
        assertIs<AppResult.Failure>(r1)
        assertEquals(listOf(AudioQuality.FLAC), noFallbackEngine.attemptedQualities)

        val uninitEngine = FakeScriptEngine { _, _ ->
            AppResult.Failure(AppError.ScriptInitFailed("尚未初始化"))
        }
        val repo2 = DefaultMusicSourceRepository(listOf(FakeProvider(MusicPlatform.KW)), uninitEngine)
        val r2 = repo2.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.FLAC, allowFallback = true)
        assertIs<AppResult.Failure>(r2)
        assertIs<AppError.ScriptInitFailed>(r2.error)
        assertEquals(listOf(AudioQuality.FLAC), uninitEngine.attemptedQualities)
    }

    @Test
    fun `相同歌曲与音质命中直链缓存且失效后重新解析`() = runTest {
        var callCount = 0
        val engine = FakeScriptEngine { track, quality ->
            callCount++
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${track.id}_$callCount.mp3", quality, track.platform))
        }
        val repo = DefaultMusicSourceRepository(listOf(FakeProvider(MusicPlatform.KW)), engine)

        val first = repo.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.STANDARD_128K)
        assertIs<AppResult.Success<ResolvedMusicUrl>>(first)
        assertEquals(1, callCount)

        val second = repo.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.STANDARD_128K)
        assertIs<AppResult.Success<ResolvedMusicUrl>>(second)
        assertEquals(1, callCount)
        assertEquals(first.data.url, second.data.url)

        repo.invalidatePlayUrlCache(kwTrack, AudioQuality.STANDARD_128K)

        val third = repo.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.STANDARD_128K)
        assertIs<AppResult.Success<ResolvedMusicUrl>>(third)
        assertEquals(2, callCount)
    }
}
