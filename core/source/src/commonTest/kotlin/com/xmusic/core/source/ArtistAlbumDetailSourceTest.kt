package com.xmusic.core.source

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.Track
import com.xmusic.core.model.TrackMetadataKeys
import com.xmusic.core.script.LxScriptEngine
import com.xmusic.core.script.LxScriptHealthReport
import com.xmusic.core.source.tx.TxResponseParser
import com.xmusic.core.source.wy.WyResponseParser
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ArtistAlbumDetailSourceTest {

    @Test
    fun `WyResponseParser 解析歌手与专辑详情并安全忽略 JsonNull`() {
        val artistJson = """
            {
              "code": 200,
              "artist": {
                "id": 6452,
                "name": "周杰伦",
                "alias": ["Jay Chou"],
                "picUrl": "https://img/jay.jpg",
                "musicSize": 180,
                "albumSize": 15,
                "briefDesc": "华语流行乐男歌手"
              },
              "hotSongs": [
                {
                  "id": 186016,
                  "name": "晴天",
                  "dt": 269000,
                  "ar": [{"id": 6452, "name": "周杰伦"}],
                  "al": {"id": 18905, "name": "叶惠美", "picUrl": "https://img/yehui.jpg"}
                }
              ]
            }
        """.trimIndent()

        val artistRes = WyResponseParser.parseArtistDetailResponse(artistJson, "6452", "周杰伦")
        assertTrue(artistRes is AppResult.Success)
        assertEquals("周杰伦", artistRes.data.name)
        assertEquals("Jay Chou", artistRes.data.alias)
        assertEquals(1, artistRes.data.hotTracks.size)
        assertEquals("6452", artistRes.data.hotTracks[0].extra[TrackMetadataKeys.ARTIST_IDS])
        assertEquals("18905", artistRes.data.hotTracks[0].extra[TrackMetadataKeys.ALBUM_ID])

        val albumJsonWithNull = """
            {
              "code": 200,
              "album": {
                "id": 18905,
                "name": "叶惠美",
                "artists": null,
                "artist": {"id": 6452, "name": "周杰伦"},
                "publishTime": 1059580800000,
                "company": null,
                "description": "经典专辑"
              },
              "songs": [
                {
                  "id": 186016,
                  "name": "晴天",
                  "dt": 269000,
                  "ar": [{"id": 6452, "name": "周杰伦"}],
                  "al": {"id": 18905, "name": "叶惠美", "picUrl": "https://img/yehui.jpg"}
                }
              ]
            }
        """.trimIndent()
        val albumRes = WyResponseParser.parseAlbumDetailResponse(albumJsonWithNull, "18905", "叶惠美", "周杰伦")
        assertTrue(albumRes is AppResult.Success)
        assertEquals("叶惠美", albumRes.data.name)
        assertEquals("周杰伦", albumRes.data.artist)
        assertEquals(1, albumRes.data.tracks.size)
        assertFalse(albumRes.data.releaseDate.isEmpty())

        val utc8MidnightJson = """
            {
              "code": 200,
              "album": {
                "id": 18906,
                "name": "依然范特西",
                "publishTime": 1157385600000
              },
              "songs": [
                {
                  "id": 186017,
                  "name": "千里之外",
                  "dt": 256000,
                  "ar": [{"name": "神秘嘉宾"}, {"id": 6452, "name": "周杰伦"}],
                  "al": {"id": 18906, "name": "依然范特西"}
                }
              ]
            }
        """.trimIndent()
        val utc8Res = WyResponseParser.parseAlbumDetailResponse(utc8MidnightJson, "18906", "依然范特西", "周杰伦")
        assertTrue(utc8Res is AppResult.Success)
        assertEquals("2006-09-05", utc8Res.data.releaseDate)
        assertEquals(",6452", utc8Res.data.tracks[0].extra[TrackMetadataKeys.ARTIST_IDS])
    }

    @Test
    fun `TxResponseParser 提取 singer mid 与 albumMid 并解析详情`() {
        val artistJson = """
            {
              "code": 0,
              "singer": {
                "data": {
                  "singer_info": {"mid": "0025NhlN2yWrP4", "name": "周杰伦", "desc": "音乐人"},
                  "total_song": 200,
                  "total_album": 20,
                  "songlist": [
                    {
                      "mid": "0039MnYb0qxYhV",
                      "name": "晴天",
                      "interval": 269,
                      "singer": [{"mid": "0025NhlN2yWrP4", "name": "周杰伦"}],
                      "album": {"mid": "000MkMni19ClKG", "name": "叶惠美"}
                    }
                  ]
                }
              },
              "album": {
                "data": {
                  "albumList": [
                    {"albumMid": "000MkMni19ClKG", "albumName": "叶惠美", "publishDate": "2003-07-31", "totalNum": 11}
                  ]
                }
              }
            }
        """.trimIndent()
        val res = TxResponseParser.parseArtistDetailResponse(artistJson, "0025NhlN2yWrP4", "周杰伦")
        assertTrue(res is AppResult.Success)
        assertEquals(1, res.data.hotTracks.size)
        assertEquals("0025NhlN2yWrP4", res.data.hotTracks[0].extra[TrackMetadataKeys.ARTIST_IDS])
        assertEquals("000MkMni19ClKG", res.data.hotTracks[0].extra[TrackMetadataKeys.ALBUM_ID])
        assertEquals(1, res.data.albums.size)
    }

    @Test
    fun `DefaultMusicSourceRepository 缺失ID或平台不支持时自动降级为按名称检索`() = runTest {
        val sampleTracks = listOf(
            Track(
                id = "kw_1",
                songMid = "1",
                name = "富士山下",
                artist = "陈奕迅",
                album = "What's Going On...?",
                platform = MusicPlatform.KW
            ),
            Track(
                id = "kw_2",
                songMid = "2",
                name = "无关歌曲",
                artist = "其他歌手",
                album = "其他专辑",
                platform = MusicPlatform.KW
            )
        )
        val kwProvider = object : MusicMetadataProvider {
            override val platform: MusicPlatform = MusicPlatform.KW
            override suspend fun search(keyword: String, page: Int, limit: Int): AppResult<SearchResult> =
                AppResult.Success(SearchResult(sampleTracks, sampleTracks.size, page, limit, false))

            override suspend fun getLyric(track: Track): AppResult<LyricData> =
                AppResult.Success(LyricData("", emptyList()))
        }
        val repo = DefaultMusicSourceRepository(
            providers = listOf(kwProvider),
            scriptEngine = NoOpScriptEngine
        )

        val artistRes = repo.getArtistDetail(MusicPlatform.KW, artistId = null, artistName = "陈奕迅")
        assertTrue(artistRes is AppResult.Success)
        assertTrue(artistRes.data.isFallbackSearch)
        assertEquals(1, artistRes.data.hotTracks.size)
        assertEquals(1, artistRes.data.albums.size)
        assertEquals("What's Going On...?", artistRes.data.albums[0].name)

        val albumRes = repo.getAlbumDetail(
            platform = MusicPlatform.KW,
            albumId = null,
            albumName = "What's Going On...?",
            artistName = "陈奕迅"
        )
        assertTrue(albumRes is AppResult.Success)
        assertTrue(albumRes.data.isFallbackSearch)
        assertEquals(1, albumRes.data.tracks.size)
    }

    private object NoOpScriptEngine : LxScriptEngine {
        override val currentInitResult: ScriptInitResult? = null
        override suspend fun loadScript(
            rawScript: String,
            scriptId: String,
            initTimeoutMs: Long
        ): AppResult<ScriptInitResult> = throw UnsupportedOperationException()

        override suspend fun resolveMusicUrl(
            track: Track,
            quality: AudioQuality,
            timeoutMs: Long
        ): AppResult<ResolvedMusicUrl> = throw UnsupportedOperationException()

        override suspend fun healthCheck(
            rawScript: String,
            scriptId: String,
            sampleTracks: List<Track>,
            initTimeoutMs: Long,
            requestTimeoutMs: Long
        ): AppResult<LxScriptHealthReport> = throw UnsupportedOperationException()

        override fun close() {}
    }
}
