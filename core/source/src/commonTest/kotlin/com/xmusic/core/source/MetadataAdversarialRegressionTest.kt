package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.OtherSourceMapping
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.ScriptMeta
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.SongListSort
import com.xmusic.core.model.SwitchSourceCandidate
import com.xmusic.core.model.Track
import com.xmusic.core.model.parseTrackArtistRefs
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.HttpResponseData
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.script.LxScriptEngine
import com.xmusic.core.source.kg.KgMetadataProvider
import com.xmusic.core.source.kw.KwMetadataProvider
import com.xmusic.core.source.mg.MgMetadataProvider
import com.xmusic.core.source.tx.TxMetadataProvider
import com.xmusic.core.source.wy.WyMetadataProvider
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 针对原始 JSON 提前丢弃坏记录、分页中断、身份错配、缓存绕过与合唱歌手错位的永久对抗回归测试。
 */
class MetadataAdversarialRegressionTest {

    private class RoutingHttpClient(
        private val handler: suspend (HttpRequestSpec) -> HttpResponseData
    ) : NetworkHttpClient {
        override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> =
            AppResult.Success(handler(request))
    }

    private class NoOpScriptEngine : LxScriptEngine {
        override val currentInitResult: ScriptInitResult? = null
        override suspend fun loadScript(
            rawScript: String,
            scriptId: String,
            initTimeoutMs: Long
        ): AppResult<ScriptInitResult> =
            AppResult.Failure(AppError.UnsupportedAction("unused"))
        override suspend fun resolveMusicUrl(
            track: Track,
            quality: AudioQuality,
            timeoutMs: Long
        ): AppResult<ResolvedMusicUrl> = AppResult.Failure(AppError.UnsupportedAction("unused"))
        override fun close() = Unit
    }

    private class InMemoryCacheStorage : TrackMetadataCacheStorage {
        val covers = mutableMapOf<String, TrackMetadataCacheEntry<String>>()
        val otherSources = mutableMapOf<String, TrackMetadataCacheEntry<OtherSourceMapping>>()

        override suspend fun loadCover(trackKey: String, nowEpochMs: Long) = covers[trackKey]
        override suspend fun saveCover(trackKey: String, entry: TrackMetadataCacheEntry<String>) {
            covers[trackKey] = entry
        }
        override suspend fun loadOtherSources(trackKey: String, nowEpochMs: Long) = otherSources[trackKey]
        override suspend fun saveOtherSources(trackKey: String, entry: TrackMetadataCacheEntry<OtherSourceMapping>) {
            otherSources[trackKey] = entry
        }
    }

    private fun buildRepo(
        cacheStorage: TrackMetadataCacheStorage = NoOpTrackMetadataCacheStorage,
        handler: suspend (HttpRequestSpec) -> String
    ): DefaultMusicSourceRepository {
        val client = RoutingHttpClient { req ->
            HttpResponseData(statusCode = 200, headers = emptyMap(), body = handler(req))
        }
        return DefaultMusicSourceRepository(
            providers = listOf(
                KwMetadataProvider(client),
                KgMetadataProvider(client),
                WyMetadataProvider(client),
                TxMetadataProvider(client),
                MgMetadataProvider(client)
            ),
            scriptEngine = NoOpScriptEngine(),
            metadataCacheStorage = cacheStorage
        )
    }

    @Test
    fun `五大平台原始JSON全为坏记录且total为0时必须返回解析失败`() = runTest {
        val repo = buildRepo { req ->
            val url = req.url
            when {
                // KW
                "kbangserver.kuwo.cn" in url -> """{"num":"0","musiclist":[{"id":"","name":"坏"}]}"""
                "wapi.kuwo.cn" in url -> """{"data":{"total":"0","data":[{"id":"1","name":""}]}}"""
                "search.kuwo.cn" in url && "ft=playlist" in url -> """{"TOTAL":"0","abslist":[{"playlistid":"1","name":""}]}"""
                "search.kuwo.cn" in url -> """{"TOTAL":"0","abslist":[{"MUSICRID":"MUSIC_","SONGNAME":"坏"}]}"""
                "nplserver.kuwo.cn" in url -> """{"total":"0","musiclist":[{"id":"1","name":""}]}"""
                // KG
                "api/v3/rank/song" in url -> """{"errcode":0,"data":{"total":0,"info":[{"hash":"","songname":"坏"}]}}"""
                "api/v3/special/song" in url -> """{"errcode":0,"data":{"total":0,"info":[{"hash":"","songname":"坏"}]}}"""
                "m.kugou.com/plist/list" in url -> """{"list":{"list":{"info":[{"hash":"","songname":"坏"}]}}}"""
                "special/getSpecial" in url -> """{"plist":{"list":{"total":0,"info":[{"specialid":"1","specialname":""}]}}}"""
                "api/v3/search/special" in url -> """{"data":{"total":0,"info":[{"specialid":"1","specialname":""}]}}"""
                "song_search_v2" in url -> """{"data":{"total":0,"lists":[{"FileHash":"","SongName":"坏"}]}}"""
                // WY
                "api/v6/playlist/detail" in url -> """{"code":200,"playlist":{"id":"1","name":"榜","trackCount":0,"tracks":[{"id":"","name":"坏"}],"trackIds":[{"id":"0"}]}}"""
                "api/playlist/list" in url -> """{"code":200,"total":0,"playlists":[{"id":"1","name":""}]}"""
                "api/cloudsearch/pc" in url && "type=1000" in (req.body ?: "") -> """{"code":200,"result":{"playlistCount":0,"playlists":[{"id":"1","name":""}]}}"""
                "api/cloudsearch/pc" in url -> """{"code":200,"result":{"songCount":0,"songs":[{"id":"","name":"坏"}]}}"""
                // TX
                "fcg_ucc_getcdinfo_byids_cp.fcg" in url -> """{"cdlist":[{"dissid":"1","dissname":"坏","songlist":[{"mid":"","title":"坏"}]}]}"""
                "u.y.qq.com" in url -> {
                    val body = req.body.orEmpty()
                    when {
                        "GetDetail" in body -> """{"detail":{"data":{"data":{"totalNum":0},"songInfoList":[{"mid":"","title":"坏"}]}}}"""
                        "uniform_get_Dissinfo" in body -> """{"req_0":{"data":{"dirinfo":{"id":"1","title":"单","songnum":0},"songlist":[{"mid":"","title":"坏"}]}}}"""
                        "GetRecommendWhole" in body || "get_category_content" in body -> """{"code":0,"playlist":{"code":0,"data":{"FeedRsp":{"FromLimit":0,"HasMore":false,"List":[{"Playlist":{"basic":{"tid":"","title":"坏"}}}]}}}}"""
                        "DoSearchForQQMusicMobile" in body && "\"search_type\":3" in body -> """{"req_0":{"data":{"meta":{"sum":0},"body":{"songlist":{"list":[{"dissid":"","dissname":"坏"}]}}}}}"""
                        else -> """{"req_0":{"data":{"meta":{"sum":0},"body":{"song":{"list":[{"mid":"","title":"坏"}]}}}}}"""
                    }
                }
                // MG
                "querycontentbyId.do" in url -> """{"code":"000000","columnInfo":{"contents":[{"objectInfo":{"songId":"","songName":"坏"}}]}}"""
                "playlist/song/v2.0" in url -> """{"data":{"totalCount":0,"songList":[{"copyrightId":"","songName":"坏"}]}}"""
                "playlist-square-recommend" in url -> """{"data":{"contents":[{"resType":"2021","resId":"","txt":"坏"}]}}"""
                "search_all.do" in url && "songlist%22%3A1" in url -> """{"songListResultData":{"totalCount":0,"result":[{"id":"","name":"坏"}]}}"""
                "search_all.do" in url -> """{"songResultData":{"totalCount":0,"resultList":[{"copyrightId":"","name":"坏"}]}}"""
                else -> "{}"
            }
        }

        for (platform in listOf(MusicPlatform.KW, MusicPlatform.KG, MusicPlatform.WY, MusicPlatform.TX, MusicPlatform.MG)) {
            assertIs<AppResult.Failure>(repo.loadLeaderboard(platform, "1"), "${platform.id} 排行榜全坏必须失败")
            assertIs<AppResult.Failure>(repo.getSongListDetail(platform, "1", 1, 20), "${platform.id} 歌单详情全坏必须失败")
            assertIs<AppResult.Failure>(
                loadSongListPage(1) { p -> repo.getSongLists(platform, SongListSort.HOT, p, 20) },
                "${platform.id} 歌单列表全坏必须失败"
            )
            assertIs<AppResult.Failure>(
                loadSongListPage(1) { p -> repo.searchSongLists(platform, "周杰伦", p, 20) },
                "${platform.id} 歌单搜索全坏必须失败"
            )
            assertIs<AppResult.Failure>(
                loadTrackPage(1) { p -> repo.search(platform, "周杰伦", p, 20) },
                "${platform.id} 歌曲搜索全坏必须失败"
            )
        }
    }

    @Test
    fun `五大平台原始JSON合法空数组仍正常返回成功空列表`() = runTest {
        val repo = buildRepo { req ->
            val url = req.url
            when {
                "kbangserver.kuwo.cn" in url -> """{"num":"0","musiclist":[]}"""
                "wapi.kuwo.cn" in url -> """{"data":{"total":"0","data":[]}}"""
                "search.kuwo.cn" in url && "ft=playlist" in url -> """{"TOTAL":"0","abslist":[]}"""
                "search.kuwo.cn" in url -> """{"TOTAL":"0","abslist":[]}"""
                "nplserver.kuwo.cn" in url -> """{"total":"0","musiclist":[]}"""
                "api/v3/rank/song" in url -> """{"errcode":0,"data":{"total":0,"info":[]}}"""
                "api/v3/special/song" in url -> """{"errcode":0,"data":{"total":0,"info":[]}}"""
                "special/getSpecial" in url -> """{"plist":{"list":{"total":0,"info":[]}}}"""
                "api/v3/search/special" in url -> """{"data":{"total":0,"info":[]}}"""
                "song_search_v2" in url -> """{"data":{"total":0,"lists":[]}}"""
                "api/v6/playlist/detail" in url -> """{"code":200,"playlist":{"id":"1","name":"空","trackCount":0,"tracks":[],"trackIds":[]}}"""
                "api/playlist/list" in url -> """{"code":200,"total":0,"playlists":[]}"""
                "api/cloudsearch/pc" in url && "type=1000" in (req.body ?: "") -> """{"code":200,"result":{"playlistCount":0,"playlists":[]}}"""
                "api/cloudsearch/pc" in url -> """{"code":200,"result":{"songCount":0,"songs":[]}}"""
                "fcg_ucc_getcdinfo_byids_cp.fcg" in url -> """{"cdlist":[{"dissid":"1","dissname":"空","songlist":[]}]}"""
                "u.y.qq.com" in url -> {
                    val body = req.body.orEmpty()
                    when {
                        "GetDetail" in body -> """{"detail":{"data":{"data":{"totalNum":0},"songInfoList":[]}}}"""
                        "uniform_get_Dissinfo" in body -> """{"req_0":{"data":{"dirinfo":{"id":"1","title":"空","songnum":0},"songlist":[]}}}"""
                        "GetRecommendWhole" in body || "get_category_content" in body -> """{"code":0,"playlist":{"code":0,"data":{"FeedRsp":{"FromLimit":0,"HasMore":false,"List":[]}}}}"""
                        "DoSearchForQQMusicMobile" in body && "\"search_type\":3" in body -> """{"req_0":{"data":{"meta":{"sum":0},"body":{"songlist":{"list":[]}}}}}"""
                        else -> """{"req_0":{"data":{"meta":{"sum":0},"body":{"song":{"list":[]}}}}}"""
                    }
                }
                "querycontentbyId.do" in url -> """{"code":"000000","columnInfo":{"contents":[]}}"""
                "playlist/song/v2.0" in url -> """{"data":{"totalCount":0,"songList":[]}}"""
                "playlist-square-recommend" in url -> """{"data":{"contents":[{"resType":"100","contents":[]}]}}"""
                "search_all.do" in url && "songlist%22%3A1" in url -> """{"songListResultData":{"totalCount":0,"result":[]}}"""
                "search_all.do" in url -> """{"songResultData":{"totalCount":0,"resultList":[]}}"""
                else -> "{}"
            }
        }

        for (platform in listOf(MusicPlatform.KW, MusicPlatform.KG, MusicPlatform.WY, MusicPlatform.TX, MusicPlatform.MG)) {
            assertTrue(assertIs<AppResult.Success<List<Track>>>(repo.loadLeaderboard(platform, "1"), "${platform.id} 榜单合法空失败").data.isEmpty())
            assertTrue(assertIs<AppResult.Success<*>>(repo.getSongListDetail(platform, "1", 1, 20), "${platform.id} 歌单详情合法空失败").let { true })
            assertTrue(assertIs<AppResult.Success<*>>(repo.getSongLists(platform, SongListSort.HOT, 1, 20), "${platform.id} 歌单列表合法空失败").let { true })
            assertTrue(assertIs<AppResult.Success<*>>(repo.searchSongLists(platform, "空", 1, 20), "${platform.id} 歌单搜索合法空失败").let { true })
            assertTrue(assertIs<AppResult.Success<SearchResult>>(repo.search(platform, "空", 1, 20), "${platform.id} 搜索合法空失败").data.tracks.isEmpty())
        }
    }

    @Test
    fun `原始JSON多页中间页全坏跳过并保护异常页尾`() = runTest {
        val repo = buildRepo { req ->
            val url = req.url
            when {
                "api/v3/rank/song" in url -> {
                    val page = Regex("""[?&]page=(\d+)""").find(url)?.groupValues?.get(1)?.toIntOrNull() ?: 1
                    when (page) {
                        1 -> """{"errcode":0,"data":{"total":250,"info":[{"hash":"h1","songname":"第一首"}]}}"""
                        2 -> """{"errcode":0,"data":{"total":250,"info":[{"hash":"","songname":"坏记录"}]}}"""
                        else -> """{"errcode":0,"data":{"total":250,"info":[{"hash":"h3","songname":"第三首"}]}}"""
                    }
                }
                "api/cloudsearch/pc" in url -> {
                    val offset = Regex("""offset=(\d+)""").find(req.body.orEmpty())?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    when (offset) {
                        0 -> """{"code":200,"result":{"songCount":60,"songs":[{"id":"","name":"坏"}]}}"""
                        20 -> """{"code":200,"result":{"songCount":60,"songs":[{"id":"2","name":"第二页好歌"}]}}"""
                        else -> """{"code":200,"result":{"songCount":0,"songs":[]}}"""
                    }
                }
                "song_search_v2" in url -> {
                    val page = Regex("""[?&]page=(\d+)""").find(url)?.groupValues?.get(1)?.toIntOrNull() ?: 1
                    when (page) {
                        1 -> """{"data":{"total":40,"lists":[{"FileHash":"","SongName":"坏"}]}}"""
                        else -> """{"data":{"total":0,"lists":[]}}"""
                    }
                }
                else -> "{}"
            }
        }

        val board = assertIs<AppResult.Success<List<Track>>>(repo.loadLeaderboard(MusicPlatform.KG, "1")).data
        assertEquals(listOf("kg_h1", "kg_h3"), board.map { it.id })

        val wyPage = assertIs<AppResult.Success<SearchResult>>(
            loadTrackPage(1) { p -> repo.search(MusicPlatform.WY, "test", page = p, limit = 20) }
        ).data
        assertEquals(2, wyPage.page)
        assertEquals(listOf("wy_2"), wyPage.tracks.map { it.id })

        val tailFailure = loadTrackPage(1) { p -> repo.search(MusicPlatform.KG, "test", page = p, limit = 20) }
        assertIs<AppResult.Failure>(tailFailure)
    }

    @Test
    fun `回归歌单曲目去重与身份校验与封面缓存与合唱歌手不错位`() = runTest {
        // 1. 歌单与曲目重复 ID 去重
        val items = listOf("1", "42", " 42 ").map { SongListItem(it, "歌单", platform = MusicPlatform.WY) }
        assertEquals(listOf("1", "42"), MetadataNormalizer.songLists(items, MusicPlatform.WY).map { it.id })

        val dupTracks = listOf(
            Track("wy_10", "10", "歌", "甲", platform = MusicPlatform.WY),
            Track(" wy_10 ", " 10 ", "歌", "甲", platform = MusicPlatform.WY)
        )
        assertEquals(listOf("wy_10"), MetadataNormalizer.tracks(dupTracks, MusicPlatform.WY).map { it.id })

        // 2. 曲目身份校验（id/songMid/KG hash 必须一致）
        val mismatch = Track("kw_999", "1", "歌", "甲", platform = MusicPlatform.KW)
        assertTrue(MetadataNormalizer.tracks(listOf(mismatch), MusicPlatform.KW).isEmpty())
        val kgHashMismatch = Track("kg_abc", "abc", "歌", "甲", platform = MusicPlatform.KG, extra = mapOf("hash" to "def"))
        assertTrue(MetadataNormalizer.tracks(listOf(kgHashMismatch), MusicPlatform.KG).isEmpty())

        // 3. 封面缓存 & 异源映射缓存规范化校验
        val cache = InMemoryCacheStorage()
        val track = Track("wy_1", "1", "歌", "甲", platform = MusicPlatform.WY)
        cache.covers[track.metadataCacheKey()] = TrackMetadataCacheEntry("javascript:alert(1)", writtenAtEpochMs = 1_000L)
        val repo = buildRepo(cacheStorage = cache) { req ->
            if ("song/detail" in req.url) """{"songs":[{"al":{"picUrl":"//p1.music.126.net/ok.jpg"}}]}""" else "{}"
        }
        val coverRes = assertIs<AppResult.Success<String>>(repo.getCover(track)).data
        assertEquals("https://p1.music.126.net/ok.jpg", coverRes)

        val badSwitch = Track("tx_1", "1", "歌", "甲", durationMs = -1L, platform = MusicPlatform.TX)
        repo.rememberPreferredSwitchSource(track, badSwitch, isManual = true)
        assertEquals(0L, repo.getCachedSwitchSourceCandidates(track).single().track.durationMs)
        assertNull(MetadataNormalizer.cover("ftp://bad.invalid/a.jpg"))

        // 4. 合唱歌手含斜杠（AC/DC + 乙）在酷我原始 JSON 解析后编号不错位
        val kwJson = """{"TOTAL":"1","abslist":[{"MUSICRID":"MUSIC_7","SONGNAME":"歌","ARTIST":"AC/DC&乙","allartistid":"A&B"}]}"""
        val kwClient = RoutingHttpClient { HttpResponseData(statusCode = 200, headers = emptyMap(), body = kwJson) }
        val kwRepo = DefaultMusicSourceRepository(listOf(KwMetadataProvider(kwClient)), NoOpScriptEngine())
        val kwTrack = assertIs<AppResult.Success<SearchResult>>(kwRepo.search(MusicPlatform.KW, "歌", 1, 10)).data.tracks.single()
        assertEquals(listOf("AC/DC:A", "乙:B"), parseTrackArtistRefs(kwTrack).map { "${it.name}:${it.id}" })
    }
}
