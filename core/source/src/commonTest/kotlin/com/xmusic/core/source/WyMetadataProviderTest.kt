package com.xmusic.core.source

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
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
}
