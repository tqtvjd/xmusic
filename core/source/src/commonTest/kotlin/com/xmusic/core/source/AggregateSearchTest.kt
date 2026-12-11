package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.Track
import com.xmusic.core.script.LxScriptEngine
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AggregateSearchTest {

    private class StubProvider(
        override val platform: MusicPlatform,
        private val resultProvider: (String, Int, Int) -> AppResult<SearchResult>
    ) : MusicMetadataProvider {
        override suspend fun search(keyword: String, page: Int, limit: Int): AppResult<SearchResult> {
            return resultProvider(keyword, page, limit)
        }

        override suspend fun getLyric(track: Track): AppResult<LyricData> {
            return AppResult.Success(LyricData(""))
        }
    }

    private class NoOpScriptEngine : LxScriptEngine {
        override val currentInitResult: ScriptInitResult? = null
        override suspend fun loadScript(rawScript: String, scriptId: String, initTimeoutMs: Long) =
            AppResult.Failure(AppError.UnsupportedAction("unused"))

        override suspend fun resolveMusicUrl(track: Track, quality: AudioQuality, timeoutMs: Long): AppResult<ResolvedMusicUrl> =
            AppResult.Failure(AppError.UnsupportedAction("unused"))

        override fun close() = Unit
    }

    @Test
    fun `聚合排序器优先匹配度高结果并支持跨平台去重与同分交错`() {
        val kwTracks = listOf(
            Track("kw_1", "1", "晴天 (Live)", "周杰伦", platform = MusicPlatform.KW),
            Track("kw_2", "2", "晴天", "周杰伦", platform = MusicPlatform.KW),
            Track("kw_2", "2", "晴天", "周杰伦", platform = MusicPlatform.KW) // 重复项
        )
        val wyTracks = listOf(
            Track("wy_1", "1", "晴天", "周杰伦", platform = MusicPlatform.WY),
            Track("wy_2", "2", "阴天", "莫文蔚", platform = MusicPlatform.WY)
        )

        val merged = AggregateSearchSorter.mergeAndSort(
            keyword = "周杰伦 晴天",
            platformResults = listOf(
                MusicPlatform.KW to kwTracks,
                MusicPlatform.WY to wyTracks
            )
        )

        // 去重后应有 4 条
        assertEquals(4, merged.size)
        // wy_1 歌名精确命中且排名第 0，应排在最前；kw_2 精确命中但排名第 1，紧随其后
        assertEquals("wy_1", merged[0].id)
        assertEquals("kw_2", merged[1].id)
    }

    @Test
    fun `聚合搜索支持并发合并且单平台失败自动容错降级`() = runTest {
        val kwProvider = StubProvider(MusicPlatform.KW) { keyword, page, limit ->
            AppResult.Success(
                SearchResult(
                    tracks = listOf(Track("kw_1", "1", keyword, "歌手A", platform = MusicPlatform.KW)),
                    total = 20,
                    page = page,
                    pageSize = limit,
                    hasMore = true
                )
            )
        }
        val wyProvider = StubProvider(MusicPlatform.WY) { _, _, _ ->
            AppResult.Failure(AppError.Network("网易云超时"))
        }
        val txProvider = StubProvider(MusicPlatform.TX) { keyword, page, limit ->
            AppResult.Success(
                SearchResult(
                    tracks = listOf(Track("tx_1", "1", "$keyword Remix", "歌手B", platform = MusicPlatform.TX)),
                    total = 15,
                    page = page,
                    pageSize = limit,
                    hasMore = false
                )
            )
        }

        val repo = DefaultMusicSourceRepository(
            providers = listOf(kwProvider, wyProvider, txProvider),
            scriptEngine = NoOpScriptEngine()
        )

        val result = repo.searchAll("晴天", page = 1, limit = 20)
        assertIs<AppResult.Success<SearchResult>>(result)
        assertEquals(2, result.data.tracks.size)
        assertEquals(35, result.data.total)
        assertTrue(result.data.hasMore)
        // 精确匹配的 kw_1 排在第一位
        assertEquals("kw_1", result.data.tracks.first().id)
    }

    @Test
    fun `聚合搜索全部平台失败时返回失败结果`() = runTest {
        val kwProvider = StubProvider(MusicPlatform.KW) { _, _, _ ->
            AppResult.Failure(AppError.Network("酷我网络错误"))
        }
        val wyProvider = StubProvider(MusicPlatform.WY) { _, _, _ ->
            AppResult.Failure(AppError.Network("网易云网络错误"))
        }

        val repo = DefaultMusicSourceRepository(
            providers = listOf(kwProvider, wyProvider),
            scriptEngine = NoOpScriptEngine()
        )

        val result = repo.searchAll("晴天")
        assertIs<AppResult.Failure>(result)
        assertEquals("酷我网络错误", result.error.message)
    }

    @Test
    fun `部分平台返回可信空结果时保留空态`() = runTest {
        val emptyProvider = StubProvider(MusicPlatform.KW) { _, page, limit ->
            AppResult.Success(SearchResult(emptyList(), 0, page, limit, false))
        }
        val malformedProvider = StubProvider(MusicPlatform.WY) { _, _, _ ->
            AppResult.Failure(AppError.ParseError("网易云响应结构变更"))
        }
        val repo = DefaultMusicSourceRepository(listOf(emptyProvider, malformedProvider), NoOpScriptEngine())

        val result = assertIs<AppResult.Success<SearchResult>>(repo.searchAll("无匹配曲目"))
        assertTrue(result.data.tracks.isEmpty())
        assertEquals(0, result.data.total)
        assertEquals(false, result.data.hasMore)
    }

    @Test
    fun `单个平台异常退出时保留其他平台的分页结果`() = runTest {
        val brokenProvider = StubProvider(MusicPlatform.KW) { _, _, _ ->
            error("模拟平台解析器异常")
        }
        val workingProvider = StubProvider(MusicPlatform.WY) { keyword, page, limit ->
            AppResult.Success(
                SearchResult(
                    tracks = listOf(Track("wy_1", "1", keyword, "测试歌手", platform = MusicPlatform.WY)),
                    total = 32,
                    page = page,
                    pageSize = limit,
                    hasMore = true
                )
            )
        }
        val repo = DefaultMusicSourceRepository(listOf(brokenProvider, workingProvider), NoOpScriptEngine())

        val result = assertIs<AppResult.Success<SearchResult>>(repo.searchAll("晴天", page = 2))
        assertEquals(listOf(MusicPlatform.WY), result.data.tracks.map(Track::platform))
        assertEquals(2, result.data.page)
        assertTrue(result.data.hasMore)
    }
}
