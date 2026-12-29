package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.Track
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.HttpResponseData
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.source.wy.WyMetadataProvider
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WyMetadataProviderTest {

    private class FakeHttpClient(
        private val responder: (HttpRequestSpec) -> AppResult<HttpResponseData>
    ) : NetworkHttpClient {
        var lastRequest: HttpRequestSpec? = null
        override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
            lastRequest = request
            return responder(request)
        }
    }

    @Test
    fun `解析网易云离线搜索响应与 POST 请求构造`() = runTest {
        val fixture = """
            {
              "code": 200,
              "result": {
                "songCount": 1,
                "songs": [
                  {
                    "id": 987654,
                    "name": "测试曲目",
                    "dt": 240500,
                    "ar": [
                      { "id": 1, "name": "歌手甲" },
                      { "id": 2, "name": "歌手乙" }
                    ],
                    "al": {
                      "id": 10,
                      "name": "夜曲专辑",
                      "picUrl": "https://p1.music.126.net/mock.jpg"
                    },
                    "l": { "br": 128000 },
                    "h": { "br": 320000 },
                    "sq": { "br": 999000 },
                    "hr": null
                  }
                ]
              }
            }
        """.trimIndent()

        val http = FakeHttpClient {
            AppResult.Success(HttpResponseData(200, emptyMap(), fixture))
        }
        val provider = WyMetadataProvider(http)

        val result = provider.search("夜曲", page = 2, limit = 10)

        assertIs<AppResult.Success<SearchResult>>(result)
        val req = http.lastRequest!!
        assertEquals("POST", req.method)
        assertEquals("https://music.163.com/", req.headers["Referer"])
        assertTrue(req.body.orEmpty().contains("offset=10"))
        assertTrue(req.body.orEmpty().contains("limit=10"))

        val data = result.data
        assertFalse(data.hasMore)
        assertEquals(1, data.tracks.size)
        val track = data.tracks.first()
        assertEquals("wy_987654", track.id)
        assertEquals("987654", track.songMid)
        assertEquals("歌手甲 / 歌手乙", track.artist)
        assertEquals("夜曲专辑", track.album)
        assertEquals(240_500L, track.durationMs)
        assertEquals("https://p1.music.126.net/mock.jpg", track.coverUrl)
        assertEquals(
            listOf(AudioQuality.STANDARD_128K, AudioQuality.HIGH_320K, AudioQuality.FLAC),
            track.availableQualities
        )
    }

    @Test
    fun `解析网易云原文与翻译歌词`() = runTest {
        val fixture = """
            {
              "code": 200,
              "lrc": { "lyric": "[00:02.00]Starry night\n[00:08.00]Dream on" },
              "tlyric": { "lyric": "[00:02.00]繁星之夜" }
            }
        """.trimIndent()

        val http = FakeHttpClient {
            AppResult.Success(HttpResponseData(200, emptyMap(), fixture))
        }
        val provider = WyMetadataProvider(http)
        val track = Track("wy_1", "1", "Starry", "Artist", platform = MusicPlatform.WY)

        val result = provider.getLyric(track)

        assertIs<AppResult.Success<*>>(result)
        val lyric = (result as AppResult.Success).data
        assertEquals(2, lyric.lines.size)
        assertEquals("繁星之夜", lyric.lines[0].translation)
    }

    @Test
    fun `歌单详情仅内嵌前10首时按trackIds分批补齐68首并保持顺序`() = runTest {
        val requests = mutableListOf<HttpRequestSpec>()
        val allIds = (1001..1068).map { it.toString() }.reversed()
        val embeddedIds = allIds.take(10)

        val http = FakeHttpClient { request ->
            requests += request
            when {
                request.url.contains("/api/v6/playlist/detail") -> {
                    val tracksJson = embeddedIds.joinToString(",") { id -> mockSongJson(id, "歌名_$id") }
                    val trackIdsJson = allIds.joinToString(",") { id -> """{"id":$id}""" }
                    val body = """
                        {
                          "code": 200,
                          "playlist": {
                            "id": 888001,
                            "name": "秋日逃离计划",
                            "coverImgUrl": "https://p1.music.126.net/cover.jpg",
                            "playCount": 12345,
                            "trackCount": 68,
                            "creator": { "nickname": "测试作者" },
                            "tracks": [$tracksJson],
                            "trackIds": [$trackIdsJson]
                          }
                        }
                    """.trimIndent()
                    AppResult.Success(HttpResponseData(200, emptyMap(), body))
                }
                request.url.contains("/api/v3/song/detail") -> {
                    val batchIds = Regex(""""id":(\d+)""").findAll(decodeCParam(request.url))
                        .map { it.groupValues[1] }
                        .toList()
                    val songsJson = batchIds.joinToString(",") { id -> mockSongJson(id, "歌名_$id") }
                    AppResult.Success(HttpResponseData(200, emptyMap(), """{"code":200,"songs":[$songsJson]}"""))
                }
                else -> error("未预期的请求: ${request.url}")
            }
        }
        val provider = WyMetadataProvider(http)

        val result = assertIs<AppResult.Success<SongListDetail>>(
            provider.getSongListDetail("888001", page = 1, limit = 100)
        ).data

        assertEquals(3, requests.size)
        assertTrue(requests[0].url.contains("/api/v6/playlist/detail"))
        val batch1Ids = Regex(""""id":(\d+)""").findAll(decodeCParam(requests[1].url)).map { it.groupValues[1] }.toList()
        val batch2Ids = Regex(""""id":(\d+)""").findAll(decodeCParam(requests[2].url)).map { it.groupValues[1] }.toList()
        assertEquals(50, batch1Ids.size)
        assertEquals(8, batch2Ids.size)
        assertTrue((batch1Ids + batch2Ids).none { it in embeddedIds })
        assertEquals(allIds, result.tracks.map { it.songMid })
        assertEquals(68, result.total)
        assertEquals(68, result.info.trackCount)
        assertFalse(result.hasMore)
    }

    @Test
    fun `歌单详情支持大歌单分页与越界页短路`() = runTest {
        val requests = mutableListOf<String>()
        val allIds = (1..120).map { it.toString() }
        val embeddedIds = allIds.take(10)

        val http = FakeHttpClient { request ->
            requests += request.url
            when {
                request.url.contains("/api/v6/playlist/detail") -> {
                    val tracksJson = embeddedIds.joinToString(",") { id -> mockSongJson(id, "曲目_$id") }
                    val trackIdsJson = allIds.joinToString(",") { id -> """{"id":$id}""" }
                    val body = """
                        {
                          "code": 200,
                          "playlist": {
                            "id": 888002,
                            "name": "长歌单",
                            "trackCount": 120,
                            "tracks": [$tracksJson],
                            "trackIds": [$trackIdsJson]
                          }
                        }
                    """.trimIndent()
                    AppResult.Success(HttpResponseData(200, emptyMap(), body))
                }
                request.url.contains("/api/v3/song/detail") -> {
                    val batchIds = Regex(""""id":(\d+)""").findAll(decodeCParam(request.url))
                        .map { it.groupValues[1] }
                        .toList()
                    val songsJson = batchIds.joinToString(",") { id -> mockSongJson(id, "曲目_$id") }
                    AppResult.Success(HttpResponseData(200, emptyMap(), """{"code":200,"songs":[$songsJson]}"""))
                }
                else -> error("未预期的请求: ${request.url}")
            }
        }
        val provider = WyMetadataProvider(http)

        val page1 = assertIs<AppResult.Success<SongListDetail>>(
            provider.getSongListDetail("888002", page = 1, limit = 100)
        ).data
        assertEquals(allIds.subList(0, 100), page1.tracks.map { it.songMid })
        assertEquals(120, page1.total)
        assertTrue(page1.hasMore)

        requests.clear()
        val page2 = assertIs<AppResult.Success<SongListDetail>>(
            provider.getSongListDetail("888002", page = 2, limit = 100)
        ).data
        assertEquals(allIds.subList(100, 120), page2.tracks.map { it.songMid })
        assertEquals(120, page2.total)
        assertFalse(page2.hasMore)
        assertEquals(2, requests.size)

        requests.clear()
        val page3 = assertIs<AppResult.Success<SongListDetail>>(
            provider.getSongListDetail("888002", page = 3, limit = 100)
        ).data
        assertTrue(page3.tracks.isEmpty())
        assertEquals(120, page3.total)
        assertFalse(page3.hasMore)
        assertEquals(1, requests.size)
    }

    @Test
    fun `歌单曲目已全部内嵌时不发song detail请求且兼容非数字trackIds与参数钳位`() = runTest {
        val requests = mutableListOf<String>()
        val http = FakeHttpClient { request ->
            requests += request.url
            val body = """
                {
                  "code": 200,
                  "playlist": {
                    "id": 888003,
                    "name": "十首精选",
                    "coverImgUrl": "  ",
                    "tracks": [${mockSongJson("201", "A")}, ${mockSongJson("202", "B")}],
                    "trackIds": [{"id": 201}, {"id": "bad_id"}, {"id": null}, {"id": 202}]
                  }
                }
            """.trimIndent()
            AppResult.Success(HttpResponseData(200, emptyMap(), body))
        }
        val provider = WyMetadataProvider(http)

        val detail = assertIs<AppResult.Success<SongListDetail>>(
            provider.getSongListDetail("888003", page = 0, limit = -5)
        ).data

        assertEquals(1, requests.size)
        assertEquals(1, detail.page)
        assertEquals(1, detail.pageSize)
        assertEquals(listOf("201"), detail.tracks.map { it.songMid })
        assertEquals(2, detail.total)
        assertTrue(detail.hasMore)
        assertEquals(null, detail.info.coverUrl)
    }

    @Test
    fun `trackIds为null时回退到内嵌tracks且补齐失败时透传错误`() = runTest {
        val fallbackHttp = FakeHttpClient {
            val body = """
                {
                  "code": 200,
                  "playlist": {
                    "id": 888004,
                    "name": "无trackIds",
                    "tracks": [${mockSongJson("301", "C")}],
                    "trackIds": null
                  }
                }
            """.trimIndent()
            AppResult.Success(HttpResponseData(200, emptyMap(), body))
        }
        val fallbackDetail = assertIs<AppResult.Success<SongListDetail>>(
            WyMetadataProvider(fallbackHttp).getSongListDetail("888004", page = 1, limit = 100)
        ).data
        assertEquals(listOf("301"), fallbackDetail.tracks.map { it.songMid })
        assertEquals(1, fallbackDetail.total)

        val failingHttp = FakeHttpClient { request ->
            if (request.url.contains("/api/v6/playlist/detail")) {
                val body = """
                    {
                      "code": 200,
                      "playlist": {
                        "id": 888005,
                        "name": "补齐失败",
                        "tracks": [${mockSongJson("401", "D")}],
                        "trackIds": [{"id": 401}, {"id": 402}]
                      }
                    }
                """.trimIndent()
                AppResult.Success(HttpResponseData(200, emptyMap(), body))
            } else {
                AppResult.Success(HttpResponseData(502, emptyMap(), ""))
            }
        }
        val failedResult = WyMetadataProvider(failingHttp).getSongListDetail("888005", page = 1, limit = 100)
        val failure = assertIs<AppResult.Failure>(failedResult)
        val netError = assertIs<AppError.Network>(failure.error)
        assertEquals(502, netError.statusCode)
    }

    @Test
    fun `过滤零负数带加号及重复trackIds且兼容ar为null与部分曲目下架`() = runTest {
        val requests = mutableListOf<String>()
        val http = FakeHttpClient { request ->
            requests += request.url
            if (request.url.contains("/api/v6/playlist/detail")) {
                val body = """
                    {
                      "code": 200,
                      "playlist": {
                        "id": 888006,
                        "name": "脏数据兼容",
                        "tracks": [
                          {
                            "id": 501,
                            "name": "歌手为空曲目",
                            "dt": 180000,
                            "ar": null,
                            "al": null
                          }
                        ],
                        "trackIds": [
                          {"id": 501},
                          {"id": 0},
                          {"id": -1},
                          {"id": "+502"},
                          {"id": 501},
                          {"id": 503},
                          {"id": 504}
                        ]
                      }
                    }
                """.trimIndent()
                AppResult.Success(HttpResponseData(200, emptyMap(), body))
            } else {
                // 模拟 503 已下架未返回，仅返回 504
                val cParam = decodeCParam(request.url)
                assertFalse(cParam.contains("+502"))
                assertFalse(cParam.contains("\"id\":0"))
                assertFalse(cParam.contains("-1"))
                AppResult.Success(HttpResponseData(200, emptyMap(), """{"code":200,"songs":[${mockSongJson("504", "有效曲目")}]}"""))
            }
        }
        val detail = assertIs<AppResult.Success<SongListDetail>>(
            WyMetadataProvider(http).getSongListDetail("888006", page = 1, limit = 100)
        ).data

        assertEquals(2, requests.size)
        assertEquals(listOf("501", "504"), detail.tracks.map { it.songMid })
        assertEquals("", detail.tracks.first().artist)
        assertEquals(3, detail.total)
        assertFalse(detail.hasMore)
    }

    @Test
    fun `song detail返回风控code非200且空songs时返回Failure`() = runTest {
        val http = FakeHttpClient { request ->
            if (request.url.contains("/api/v6/playlist/detail")) {
                val body = """
                    {
                      "code": 200,
                      "playlist": {
                        "id": 888007,
                        "name": "风控拦截",
                        "tracks": [${mockSongJson("601", "首曲")}],
                        "trackIds": [{"id": 601}, {"id": 602}]
                      }
                    }
                """.trimIndent()
                AppResult.Success(HttpResponseData(200, emptyMap(), body))
            } else {
                AppResult.Success(HttpResponseData(200, emptyMap(), """{"code":-460,"msg":"Cheating","songs":[]}"""))
            }
        }
        val result = WyMetadataProvider(http).getSongListDetail("888007", page = 1, limit = 100)
        val failure = assertIs<AppResult.Failure>(result)
        val parseError = assertIs<AppError.ParseError>(failure.error)
        assertTrue(parseError.message.contains("-460"))
    }

    private fun mockSongJson(id: String, name: String): String = """
        {
          "id": $id,
          "name": "$name",
          "dt": 180000,
          "ar": [{ "name": "歌手" }],
          "al": { "name": "专辑", "picUrl": "https://p1.music.126.net/$id.jpg" },
          "l": { "br": 128000 }
        }
    """.trimIndent()

    private fun decodeCParam(url: String): String {
        val raw = url.substringAfter("c=")
        return raw.replace("%5B", "[")
            .replace("%5D", "]")
            .replace("%7B", "{")
            .replace("%7D", "}")
            .replace("%22", "\"")
            .replace("%3A", ":")
            .replace("%2C", ",")
    }
}
