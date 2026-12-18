package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.SearchHotKeyword
import com.xmusic.core.model.Track
import com.xmusic.core.script.LxScriptEngine
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class SearchDiscoveryParserTest {

    @Test
    fun parseKwHotKeywords_supportsTagValueAndDataArray() {
        val tagValueJson = """
            {"tagvalue":[{"key":"周杰伦"},{"key":"晴天"},{"key":"周杰伦"},{"key":"  稻香 "}]}
        """.trimIndent()
        val result1 = SearchDiscoveryParser.parseKwHotKeywords(tagValueJson)
        val list1 = assertIs<AppResult.Success<List<SearchHotKeyword>>>(result1).data
        assertEquals(listOf("周杰伦", "晴天", "稻香"), list1.map { it.keyword })
        assertEquals("热", list1[0].badge)
        assertEquals("热", list1[1].badge)
        assertEquals(null, list1[2].badge)

        val dataArrayJson = """{"data":["夜曲","青花瓷"]}"""
        val result2 = SearchDiscoveryParser.parseKwHotKeywords(dataArrayJson)
        val list2 = assertIs<AppResult.Success<List<SearchHotKeyword>>>(result2).data
        assertEquals(listOf("夜曲", "青花瓷"), list2.map { it.keyword })
    }

    @Test
    fun parseKwSuggestions_extractsRelwordAndPrioritizesPrefix() {
        val rawBody = """
            HIT=5
            RELWORD=周杰伦
            SNUM=100
            RELWORD=晴天 周杰伦
            RELWORD=周杰伦 稻香
            RELWORD=周杰伦 晴天
            RELWORD=周杰伦 稻香
        """.trimIndent()
        val result = SearchDiscoveryParser.parseKwSuggestions(rawBody, query = "周杰伦")
        val list = assertIs<AppResult.Success<List<String>>>(result).data
        assertEquals(listOf("周杰伦 稻香", "周杰伦 晴天", "晴天 周杰伦"), list)
    }

    @Test
    fun parseWyHotAndSuggestions_parsesBadgesAndMergesEntities() {
        val hotJson = """
            {
              "code": 200,
              "result": {
                "hots": [
                  {"first": "陈奕迅", "iconType": 1},
                  {"first": "告五人", "iconType": 2},
                  {"first": "林俊杰", "iconType": 0}
                ]
              }
            }
        """.trimIndent()
        val hotList = assertIs<AppResult.Success<List<SearchHotKeyword>>>(
            SearchDiscoveryParser.parseWyHotKeywords(hotJson)
        ).data
        assertEquals(
            listOf(
                SearchHotKeyword("陈奕迅", "热"),
                SearchHotKeyword("告五人", "新"),
                SearchHotKeyword("林俊杰", null)
            ),
            hotList
        )

        val suggestJson = """
            {
              "code": 200,
              "result": {
                "songs": [{"name": "晴天", "artists": [{"name": "周杰伦"}]}],
                "artists": [{"name": "晴天小猪"}],
                "albums": [{"name": "晴天精选"}]
              }
            }
        """.trimIndent()
        val suggestions = assertIs<AppResult.Success<List<String>>>(
            SearchDiscoveryParser.parseWySuggestions(suggestJson, query = "晴天")
        ).data
        assertEquals(listOf("晴天 周杰伦", "晴天小猪", "晴天精选"), suggestions)
    }

    @Test
    fun parseTxAndKgHotAndSuggestions_parsesCorrectly() {
        val txHot = """{"data":{"hotkey":[{"k":"周杰伦 "},{"k":"邓紫棋"}]}}"""
        val txList = assertIs<AppResult.Success<List<SearchHotKeyword>>>(
            SearchDiscoveryParser.parseTxHotKeywords(txHot)
        ).data
        assertEquals(listOf("周杰伦", "邓紫棋"), txList.map { it.keyword })

        val txSuggest = """
            {
              "data": {
                "song": {"itemlist": [{"name": "稻香", "singer": "周杰伦"}]},
                "singer": {"itemlist": [{"name": "周杰伦"}]},
                "album": {"itemlist": [{"name": "稻香 Live"}]}
              }
            }
        """.trimIndent()
        val txSug = assertIs<AppResult.Success<List<String>>>(
            SearchDiscoveryParser.parseTxSuggestions(txSuggest, query = "稻香")
        ).data
        assertEquals(listOf("稻香 周杰伦", "稻香 Live", "周杰伦"), txSug)

        val kgHot = """{"data":{"info":[{"keyword":"海阔天空"},{"keyword":"光辉岁月"}]}}"""
        val kgList = assertIs<AppResult.Success<List<SearchHotKeyword>>>(
            SearchDiscoveryParser.parseKgHotKeywords(kgHot)
        ).data
        assertEquals(listOf("海阔天空", "光辉岁月"), kgList.map { it.keyword })

        val kgSuggest = """
            {"data":[{"RecordDatas":[{"HintInfo":"海阔天空 Beyond"},{"HintInfo":"海阔天空 粤语"}]}]}
        """.trimIndent()
        val kgSug = assertIs<AppResult.Success<List<String>>>(
            SearchDiscoveryParser.parseKgSuggestions(kgSuggest, query = "海阔天空")
        ).data
        assertEquals(listOf("海阔天空 Beyond", "海阔天空 粤语"), kgSug)
    }

    @Test
    fun repositoryHotKeywords_cachesWithinTtlAndRefreshesWhenForced() = runTest {
        var now = 1_000L
        var kwCalls = 0
        val kwProvider = FakeDiscoveryProvider(
            platform = MusicPlatform.KW,
            hotBlock = {
                kwCalls += 1
                AppResult.Success(listOf(SearchHotKeyword("热词$kwCalls")))
            },
            suggestBlock = { kw -> AppResult.Success(listOf("$kw 精选", "其他 $kw")) }
        )
        val wyProvider = FakeDiscoveryProvider(
            platform = MusicPlatform.WY,
            hotBlock = { AppResult.Success(listOf(SearchHotKeyword("网易热词"))) },
            suggestBlock = { kw -> AppResult.Success(listOf("$kw Live", "$kw 精选")) }
        )
        val repo = DefaultMusicSourceRepository(
            providers = listOf(kwProvider, wyProvider),
            scriptEngine = NoOpScriptEngine,
            metadataNowEpochMs = { now }
        )

        val first = assertIs<AppResult.Success<List<SearchHotKeyword>>>(
            repo.getHotSearchKeywords(platform = MusicPlatform.KW)
        ).data
        assertEquals(listOf("热词1"), first.map { it.keyword })
        assertEquals(1, kwCalls)

        // TTL 内命中缓存，不重复请求
        now += 60_000L
        val cached = assertIs<AppResult.Success<List<SearchHotKeyword>>>(
            repo.getHotSearchKeywords(platform = MusicPlatform.KW)
        ).data
        assertEquals(listOf("热词1"), cached.map { it.keyword })
        assertEquals(1, kwCalls)

        // 强制刷新绕过缓存
        val refreshed = assertIs<AppResult.Success<List<SearchHotKeyword>>>(
            repo.getHotSearchKeywords(platform = MusicPlatform.KW, forceRefresh = true)
        ).data
        assertEquals(listOf("热词2"), refreshed.map { it.keyword })
        assertEquals(2, kwCalls)

        // 聚合联想去重且前缀优先
        val mergedSuggest = assertIs<AppResult.Success<List<String>>>(
            repo.getSearchSuggestions("晴天", platform = null)
        ).data
        assertEquals(listOf("晴天 精选", "晴天 Live", "其他 晴天"), mergedSuggest)
    }

    private class FakeDiscoveryProvider(
        override val platform: MusicPlatform,
        private val hotBlock: suspend () -> AppResult<List<SearchHotKeyword>>,
        private val suggestBlock: suspend (String) -> AppResult<List<String>>
    ) : MusicMetadataProvider {
        override suspend fun search(keyword: String, page: Int, limit: Int): AppResult<SearchResult> =
            AppResult.Success(SearchResult(emptyList(), 0, page, limit, false))

        override suspend fun getLyric(track: Track): AppResult<LyricData> =
            AppResult.Failure(AppError.UnsupportedAction("unused"))

        override suspend fun getHotSearchKeywords(): AppResult<List<SearchHotKeyword>> = hotBlock()

        override suspend fun getSearchSuggestions(keyword: String): AppResult<List<String>> =
            suggestBlock(keyword)
    }

    private object NoOpScriptEngine : LxScriptEngine {
        override val currentInitResult: ScriptInitResult? = null
        override suspend fun loadScript(
            rawScript: String,
            scriptId: String,
            initTimeoutMs: Long
        ): AppResult<ScriptInitResult> = AppResult.Failure(AppError.UnsupportedAction("unused"))

        override suspend fun resolveMusicUrl(
            track: Track,
            quality: AudioQuality,
            timeoutMs: Long
        ): AppResult<ResolvedMusicUrl> = AppResult.Failure(AppError.UnsupportedAction("unused"))

        override fun close() = Unit
    }
}
