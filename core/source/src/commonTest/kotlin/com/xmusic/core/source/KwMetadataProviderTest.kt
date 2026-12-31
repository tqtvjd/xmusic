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
import com.xmusic.core.source.kw.KwMetadataProvider
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class KwMetadataProviderTest {

    @Test
    fun `小蜗排行榜只认歌曲时长且普通歌单继续使用原字段`() = runTest {
        val body = """
            {"num":5,"total":5,"musiclist":[
              {"id":1,"name":"甲","duration":2,"song_duration":"273"},
              {"id":2,"name":"乙","duration":7,"song_duration":208},
              {"id":3,"name":"丙","duration":10},
              {"id":4,"name":"丁","duration":1,"song_duration":"未知"},
              {"id":5,"name":"戊","duration":1,"song_duration":-1}
            ]}
        """.trimIndent()
        val provider = KwMetadataProvider(FakeHttpClient {
            AppResult.Success(HttpResponseData(200, emptyMap(), body))
        })
        val board = assertIs<AppResult.Success<SearchResult>>(provider.getLeaderboardTracks("93", 1, 10))
        assertEquals(listOf(273_000L, 208_000L, 0L, 0L, 0L), board.data.tracks.map { it.durationMs })
        val detail = assertIs<AppResult.Success<SongListDetail>>(
            provider.getSongListDetail("123", 1, 10)
        )
        assertEquals(listOf(2_000L, 7_000L, 10_000L, 1_000L, 1_000L), detail.data.tracks.map { it.durationMs })
    }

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
    fun `解析酷我离线搜索响应与字段映射`() = runTest {
        val fixture = """
            {
              "TOTAL": "25",
              "abslist": [
                {
                  "MUSICRID": "MUSIC_123456",
                  "SONGNAME": "晴天 &amp; 彩虹",
                  "ARTIST": "歌手A&amp;歌手B",
                  "ALBUM": "测试专辑",
                  "DURATION": "269",
                  "web_albumpic_short": "120/10/20/abc.jpg",
                  "N_MINFO": "level:ff,bitrate:2000,format:flac,size:28Mb;level:p,bitrate:320,format:mp3;level:h,bitrate:128,format:mp3"
                }
              ]
            }
        """.trimIndent()

        val http = FakeHttpClient {
            AppResult.Success(HttpResponseData(200, emptyMap(), fixture))
        }
        val provider = KwMetadataProvider(http)

        val result = provider.search("周杰伦 晴天", page = 1, limit = 10)

        assertIs<AppResult.Success<SearchResult>>(result)
        val reqUrl = http.lastRequest?.url.orEmpty()
        assertTrue(reqUrl.contains("pn=0"))
        assertTrue(reqUrl.contains("rn=10"))
        assertTrue(reqUrl.contains("all=%E5%91%A8%E6%9D%B0%E4%BC%A6%20%E6%99%B4%E5%A4%A9"))

        val data = result.data
        assertEquals(25, data.total)
        assertTrue(data.hasMore)
        assertEquals(1, data.tracks.size)

        val track = data.tracks.first()
        assertEquals("kw_123456", track.id)
        assertEquals("123456", track.songMid)
        assertEquals("晴天 & 彩虹", track.name)
        assertEquals("歌手A / 歌手B", track.artist)
        assertEquals("测试专辑", track.album)
        assertEquals(269_000L, track.durationMs)
        assertEquals("https://img2.kuwo.cn/star/albumcover/120/10/20/abc.jpg", track.coverUrl)
        assertEquals(
            listOf(AudioQuality.STANDARD_128K, AudioQuality.HIGH_320K, AudioQuality.FLAC),
            track.availableQualities
        )
    }

    @Test
    fun `解析酷我离线歌词响应与异常 JSON 容错`() = runTest {
        val lrcFixture = """
            {
              "status": 200,
              "data": {
                "lrclist": [
                  { "lineLyric": "第一行", "time": "1.25" },
                  { "lineLyric": " ", "time": "2.00" },
                  { "lineLyric": "第二行 &amp; 副歌", "time": "12.5" }
                ]
              }
            }
        """.trimIndent()

        val http = FakeHttpClient {
            AppResult.Success(HttpResponseData(200, emptyMap(), lrcFixture))
        }
        val provider = KwMetadataProvider(http)
        val track = Track("kw_1", "1", "歌", "人", platform = MusicPlatform.KW)

        val ok = provider.getLyric(track)
        assertIs<AppResult.Success<*>>(ok)
        val lyric = (ok as AppResult.Success).data
        assertEquals(2, lyric.lines.size)
        assertEquals(1_250L, lyric.lines[0].timeMs)
        assertEquals("第二行 & 副歌", lyric.lines[1].text)

        val badHttp = FakeHttpClient {
            AppResult.Success(HttpResponseData(200, emptyMap(), "not-json"))
        }
        val badResult = KwMetadataProvider(badHttp).getLyric(track)
        assertIs<AppResult.Failure>(badResult)
        assertIs<AppError.ParseError>(badResult.error)
    }
}
