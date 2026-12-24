package com.xmusic.core.source

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.HttpResponseData
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.source.kg.KgMetadataProvider
import com.xmusic.core.source.wy.WyMetadataProvider
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LeaderboardProviderTest {
    @Test
    fun `酷狗网络红歌榜按期望页码与每页数量请求`() = runTest {
        val provider = KgMetadataProvider(fakeClient { request ->
            assertEquals(
                "http://mobilecdnbj.kugou.com/api/v3/rank/song?version=9108&ranktype=1&plat=0" +
                    "&pagesize=100&area_code=1&page=2&rankid=23784&with_res_tag=0&show_portrait_mv=1",
                request.url
            )
            "kg-rank.json"
        })
        assertEquals("网络红歌榜", provider.getLeaderboards().first { it.bangId == "23784" }.name)

        val result = assertIs<AppResult.Success<SearchResult>>(provider.getLeaderboardTracks("23784", 2, 100)).data
        val track = result.tracks.single()
        assertEquals(570, result.total)
        assertEquals(100, result.pageSize)
        assertTrue(result.hasMore)
        assertEquals("TEST_KG_HASH", track.songMid)
        assertEquals("榜单测试曲", track.name)
        assertEquals("歌手甲 / 歌手乙", track.artist)
        assertEquals("https://example.invalid/cover/400.jpg", track.coverUrl)
        assertTrue(AudioQuality.FLAC_24BIT in track.availableQualities)
    }

    @Test
    fun `网易云补齐预览榜单详情并保持原始排名`() = runTest {
        val requests = mutableListOf<String>()
        val provider = WyMetadataProvider(fakeClient { request ->
            requests += request.url
            if (request.url.contains("playlist/detail")) "wy-rank-preview.json" else "wy-rank-track-details.json"
        })

        val result = assertIs<AppResult.Success<SearchResult>>(provider.getLeaderboardTracks("5059644681", 1, 100)).data
        assertEquals(2, requests.size)
        val ids = UrlEncoder.encodeUrlComponent("""[{"id":102},{"id":103}]""")
        assertEquals("https://music.163.com/api/v3/song/detail?c=$ids", requests[1])
        assertEquals(listOf("102", "101", "103"), result.tracks.map { it.songMid })
        assertEquals(3, result.total)
        assertFalse(result.hasMore)
    }

    @Test
    fun `酷狗歌单详情主接口走 HTTP 并解析曲目`() = runTest {
        val provider = KgMetadataProvider(object : NetworkHttpClient {
            override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
                assertEquals(
                    "http://mobilecdnbj.kugou.com/api/v3/special/song?specialid=636158&page=1&pagesize=100&plat=0&version=9108",
                    request.url
                )
                val body = """
                    {"status":1,"errcode":0,"data":{"total":1,"info":[
                      {"hash":"HASH_A","filename":"歌手甲 - 歌名甲","duration":200,"remark":"专辑甲","320filesize":1}
                    ]}}
                """.trimIndent()
                return AppResult.Success(HttpResponseData(200, emptyMap(), body))
            }
        })

        val result = assertIs<AppResult.Success<SongListDetail>>(
            provider.getSongListDetail("636158", 1, 100)
        ).data
        val track = result.tracks.single()
        assertEquals("kg_HASH_A", track.id)
        assertEquals("歌手甲", track.artist)
        assertEquals("歌名甲", track.name)
        assertEquals("专辑甲", track.album)
    }

    @Test
    fun `酷狗歌单详情主接口失败时手动跟随备用接口重定向`() = runTest {
        val requests = mutableListOf<String>()
        val client = object : NetworkHttpClient {
            override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
                requests += request.url
                return when (request.url) {
                    "http://mobilecdnbj.kugou.com/api/v3/special/song?specialid=636158&page=1&pagesize=100&plat=0&version=9108" ->
                        AppResult.Success(HttpResponseData(502, emptyMap(), ""))
                    "https://m.kugou.com/plist/list/636158?json=true&page=1" ->
                        AppResult.Success(
                            HttpResponseData(
                                301,
                                mapOf("Location" to "http://m.kugou.com/plist/list/636158/?json=true&page=1"),
                                "<html>"
                            )
                        )
                    "http://m.kugou.com/plist/list/636158/?json=true&page=1" ->
                        AppResult.Success(
                            HttpResponseData(
                                301,
                                mapOf("Location" to "https://m.kugou.com/plist/list/dmv2e9/?json=true&page=1"),
                                "<html>"
                            )
                        )
                    "https://m.kugou.com/plist/list/dmv2e9/?json=true&page=1" ->
                        AppResult.Success(
                            HttpResponseData(
                                200,
                                emptyMap(),
                                """
                                    {"list":{"list":{"total":1,"info":[
                                      {"hash":"HASH_B","filename":"歌手乙 - 歌名乙","duration":180}
                                    ]}}}
                                """.trimIndent()
                            )
                        )
                    else -> error("未预期的请求: ${request.url}")
                }
            }
        }
        val provider = KgMetadataProvider(client)

        val result = assertIs<AppResult.Success<SongListDetail>>(
            provider.getSongListDetail("636158", 1, 100)
        ).data
        assertEquals("kg_HASH_B", result.tracks.single().id)
        assertEquals(4, requests.size)
    }

    private fun fakeClient(fixtureFor: (HttpRequestSpec) -> String): NetworkHttpClient = object : NetworkHttpClient {
        override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
            val fixture = fixtureFor(request)
            val stream = checkNotNull(javaClass.getResourceAsStream("/fixtures/$fixture"))
            val body = stream.bufferedReader().use { it.readText() }
            return AppResult.Success(HttpResponseData(200, emptyMap(), body))
        }
    }
}
