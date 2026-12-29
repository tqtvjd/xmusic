package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LeaderboardItem
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ResolvedScriptLyric
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.ScriptMeta
import com.xmusic.core.model.ScriptSourceCapability
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.SongListSort
import com.xmusic.core.model.Track
import com.xmusic.core.script.LxScriptEngine
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ScriptLyricAndCoverFallbackTest {

    private class StubProvider(
        override val platform: MusicPlatform,
        private val lyricResult: AppResult<LyricData>,
        private val coverResult: AppResult<String>
    ) : MusicMetadataProvider {
        override suspend fun search(keyword: String, page: Int, limit: Int): AppResult<SearchResult> =
            AppResult.Success(SearchResult(emptyList(), 0, page, limit, false))

        override suspend fun getLyric(track: Track): AppResult<LyricData> = lyricResult
        override suspend fun getCover(track: Track): AppResult<String> = coverResult
        override suspend fun getSongLists(sort: SongListSort, page: Int, limit: Int, sortId: String?, tagId: String?): AppResult<SongListPage> =
            AppResult.Failure(AppError.UnsupportedAction("unused"))
        override suspend fun getSongListDetail(listId: String, page: Int, limit: Int): AppResult<SongListDetail> =
            AppResult.Failure(AppError.UnsupportedAction("unused"))
        override fun getLeaderboards(): List<LeaderboardItem> = emptyList()
        override suspend fun getLeaderboardTracks(bangId: String, page: Int, limit: Int): AppResult<SearchResult> =
            AppResult.Failure(AppError.UnsupportedAction("unused"))
    }

    private class StubScriptEngine(
        actions: List<String>,
        var lyricOutcome: AppResult<ResolvedScriptLyric>,
        private val picOutcome: AppResult<String>
    ) : LxScriptEngine {
        var lyricCalls = 0
        var picCalls = 0

        override val currentInitResult: ScriptInitResult = ScriptInitResult(
            meta = ScriptMeta(id = "s1", name = "测试源"),
            sources = mapOf("kw" to ScriptSourceCapability("kw", "酷我", actions = actions))
        )

        override suspend fun loadScript(rawScript: String, scriptId: String, initTimeoutMs: Long) =
            AppResult.Success(currentInitResult)

        override suspend fun resolveMusicUrl(track: Track, quality: AudioQuality, timeoutMs: Long): AppResult<ResolvedMusicUrl> =
            AppResult.Failure(AppError.UnsupportedAction("unused"))

        override suspend fun resolveLyric(track: Track, timeoutMs: Long): AppResult<ResolvedScriptLyric> {
            lyricCalls++
            return lyricOutcome
        }

        override suspend fun resolvePic(track: Track, timeoutMs: Long): AppResult<String> {
            picCalls++
            return picOutcome
        }

        override fun close() = Unit
    }

    private fun sampleTrack() = Track(
        id = "kw_1",
        songMid = "1",
        name = "测试曲",
        artist = "歌手",
        platform = MusicPlatform.KW
    )

    @Test
    fun `内置歌词缺失时使用自定义脚本 lyric 兜底，内置有词时不误调脚本`() = runTest {
        val scriptEngine = StubScriptEngine(
            actions = listOf("musicUrl", "lyric"),
            lyricOutcome = AppResult.Success(
                ResolvedScriptLyric(
                    lyric = "[00:01.00]Script Line",
                    tlyric = "[00:01.00]脚本译文"
                )
            ),
            picOutcome = AppResult.Failure(AppError.UnsupportedAction("unused"))
        )
        val fallbackRepo = DefaultMusicSourceRepository(
            providers = listOf(
                StubProvider(
                    platform = MusicPlatform.KW,
                    lyricResult = AppResult.Failure(AppError.Network("无歌词", statusCode = 404)),
                    coverResult = AppResult.Success("")
                )
            ),
            scriptEngine = scriptEngine
        )

        val fallbackRes = fallbackRepo.getLyric(sampleTrack())
        assertIs<AppResult.Success<LyricData>>(fallbackRes)
        assertEquals(1, scriptEngine.lyricCalls)
        assertEquals("Script Line", fallbackRes.data.lines.single().text)
        assertEquals("脚本译文", fallbackRes.data.lines.single().translation)

        // 内置已有歌词时不应该调用脚本
        val primaryRepo = DefaultMusicSourceRepository(
            providers = listOf(
                StubProvider(
                    platform = MusicPlatform.KW,
                    lyricResult = AppResult.Success(LrcParser.parse("[00:02.00]Built-in")),
                    coverResult = AppResult.Success("https://builtin.example.com/c.jpg")
                )
            ),
            scriptEngine = scriptEngine
        )
        val primaryRes = primaryRepo.getLyric(sampleTrack())
        assertIs<AppResult.Success<LyricData>>(primaryRes)
        assertEquals(1, scriptEngine.lyricCalls)
        assertEquals("Built-in", primaryRes.data.lines.single().text)
    }

    @Test
    fun `内置封面缺失时使用自定义脚本 pic 兜底`() = runTest {
        val scriptEngine = StubScriptEngine(
            actions = listOf("musicUrl", "pic"),
            lyricOutcome = AppResult.Failure(AppError.UnsupportedAction("unused")),
            picOutcome = AppResult.Success("https://script.example.com/cover.png")
        )
        val repo = DefaultMusicSourceRepository(
            providers = listOf(
                StubProvider(
                    platform = MusicPlatform.KW,
                    lyricResult = AppResult.Failure(AppError.Network("no", statusCode = 404)),
                    coverResult = AppResult.Success("")
                )
            ),
            scriptEngine = scriptEngine
        )

        val res = repo.getCover(sampleTrack())
        assertIs<AppResult.Success<String>>(res)
        assertEquals(1, scriptEngine.picCalls)
        assertEquals("https://script.example.com/cover.png", res.data)
    }

    @Test
    fun `自定义脚本返回 lxlyric 逐字格式时正确解析为逐字歌词并合并译文`() = runTest {
        val scriptEngine = StubScriptEngine(
            actions = listOf("musicUrl", "lyric"),
            lyricOutcome = AppResult.Success(
                ResolvedScriptLyric(
                    lxlyric = "[1000,2000](1000,1000,0)你(2000,1000,0)好",
                    tlyric = "[00:01.00]Hello"
                )
            ),
            picOutcome = AppResult.Failure(AppError.UnsupportedAction("unused"))
        )
        val repo = DefaultMusicSourceRepository(
            providers = listOf(
                StubProvider(
                    platform = MusicPlatform.KW,
                    lyricResult = AppResult.Failure(AppError.Network("无歌词", statusCode = 404)),
                    coverResult = AppResult.Success("")
                )
            ),
            scriptEngine = scriptEngine
        )

        val res = repo.getLyric(sampleTrack())
        assertIs<AppResult.Success<LyricData>>(res)
        assertEquals(1, scriptEngine.lyricCalls)
        assertTrue(res.data.isWordByWord)
        val line = res.data.lines.single()
        assertEquals("你好", line.text)
        assertEquals(2, line.words.size)
        assertEquals("Hello", line.translation)
    }

    @Test
    fun `脚本歌词兜底超时或临时失败时不写入负缓存，恢复后可重新命中`() = runTest {
        val scriptEngine = StubScriptEngine(
            actions = listOf("musicUrl", "lyric"),
            lyricOutcome = AppResult.Failure(AppError.ScriptTimeout("脚本超时")),
            picOutcome = AppResult.Failure(AppError.UnsupportedAction("unused"))
        )
        val repo = DefaultMusicSourceRepository(
            providers = listOf(
                StubProvider(
                    platform = MusicPlatform.KW,
                    lyricResult = AppResult.Success(LyricData("", emptyList())),
                    coverResult = AppResult.Success("")
                )
            ),
            scriptEngine = scriptEngine
        )

        // 首次：内置返回空且脚本超时失败，不应写入负缓存
        val first = repo.getLyric(sampleTrack())
        assertIs<AppResult.Success<LyricData>>(first)
        assertEquals(0, first.data.lines.size)
        assertEquals(1, scriptEngine.lyricCalls)

        // 恢复后再次请求应重新调用脚本并成功命中
        scriptEngine.lyricOutcome = AppResult.Success(
            ResolvedScriptLyric(lyric = "[00:01.00]Recovered Lyric")
        )
        val second = repo.getLyric(sampleTrack())
        assertIs<AppResult.Success<LyricData>>(second)
        assertEquals(2, scriptEngine.lyricCalls)
        assertEquals("Recovered Lyric", second.data.lines.single().text)
    }
}
