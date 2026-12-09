package com.xmusic.core.source

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.source.kg.KgDiscoverParser
import com.xmusic.core.source.kg.KgResponseParser
import com.xmusic.core.source.mg.MgDiscoverParser
import com.xmusic.core.source.mg.MgResponseParser
import com.xmusic.core.source.qs.QsResponseParser
import com.xmusic.core.source.tx.TxResponseParser
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MultiPlatformParserTest {

    @Test
    fun `QQ音乐搜索与歌词解析正确`() {
        val rawSearch = """
            {
              "req_0": {
                "data": {
                  "meta": {"sum": 42},
                  "body": {
                    "song": {
                      "list": [
                        {
                          "mid": "0039MnYb0qxYhV",
                          "name": "晴天",
                          "singer": [{"name": "周杰伦"}],
                          "album": {"name": "叶惠美", "mid": "000MkMni19ClKG"},
                          "interval": 269,
                          "file": {
                            "size_128mp3": 4300000,
                            "size_320mp3": 10700000,
                            "size_flac": 32000000
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val result = TxResponseParser.parseSearchResponse(rawSearch, page = 1, limit = 20)
        assertTrue(result is AppResult.Success)
        val track = result.data.tracks.single()
        assertEquals("tx_0039MnYb0qxYhV", track.id)
        assertEquals(MusicPlatform.TX, track.platform)
        assertEquals("周杰伦", track.artist)
        assertEquals("叶惠美", track.album)
        assertEquals(269_000L, track.durationMs)
        assertTrue(AudioQuality.FLAC in track.availableQualities)

        val rawLyric = """{"lyric": "[00:01.00]故事的小黄花", "trans": "[00:01.00]翻译"}"""
        val lyricResult = TxResponseParser.parseLyricResponse(rawLyric)
        assertTrue(lyricResult is AppResult.Success)
        assertEquals(1, lyricResult.data.lines.size)
        assertEquals("故事的小黄花", lyricResult.data.lines.first().text)
    }

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun `酷狗搜索与 Base64 歌词解析正确`() {
        val rawSearch = """
            {
              "data": {
                "total": 1,
                "lists": [
                  {
                    "FileHash": "ABCD1234",
                    "SongName": "<em>七里香</em>",
                    "SingerName": "周杰伦",
                    "AlbumName": "七里香",
                    "Duration": 299,
                    "FileSize": 4000000,
                    "SQFileSize": 31000000,
                    "Image": "https://img.kugou.com/{size}/cover.jpg"
                  }
                ]
              }
            }
        """.trimIndent()

        val result = KgResponseParser.parseSearchResponse(rawSearch, page = 1, limit = 20)
        assertTrue(result is AppResult.Success)
        val track = result.data.tracks.single()
        assertEquals("kg_ABCD1234", track.id)
        assertEquals("七里香", track.name)
        assertEquals("https://img.kugou.com/400/cover.jpg", track.coverUrl)
        assertTrue(AudioQuality.FLAC in track.availableQualities)

        val encodedLrc = Base64.encode("[00:02.00]窗外的麻雀\n".encodeToByteArray())
        val lyricRes = KgResponseParser.parseLyricDownloadResponse("""{"content": "$encodedLrc"}""")
        assertTrue(lyricRes is AppResult.Success)
        assertEquals("窗外的麻雀", lyricRes.data.lines.first().text)
    }

    @Test
    fun `咪咕搜索与歌词解析正确`() {
        val rawSearch = """
            {
              "pgt": 1,
              "musics": [
                {
                  "copyrightId": "60054701999",
                  "songName": "稻香",
                  "singerName": "周杰伦",
                  "albumName": "魔杰座",
                  "cover": "https://d.musicapp.migu.cn/cover.jpg",
                  "hasSQqq": "1"
                }
              ]
            }
        """.trimIndent()

        val result = MgResponseParser.parseSearchResponse(rawSearch, page = 1, limit = 20)
        assertTrue(result is AppResult.Success)
        val track = result.data.tracks.single()
        assertEquals("mg_60054701999", track.id)
        assertEquals(MusicPlatform.MG, track.platform)
        assertTrue(AudioQuality.FLAC in track.availableQualities)

        val lyricRes = MgResponseParser.parseLyricResponse("""{"lyric": "[00:05.00]对这个世界如果你有太多的抱怨"}""")
        assertTrue(lyricRes is AppResult.Success)
        assertEquals("对这个世界如果你有太多的抱怨", lyricRes.data.lines.first().text)
    }

    @Test
    fun `汽水音乐搜索与歌词解析正确`() {
        val rawSearch = """
            {
              "has_more": false,
              "result_groups": [
                {
                  "data": [
                    {
                      "entity": {
                        "track": {
                          "id": "7123456789",
                          "name": "夜曲",
                          "artists": [{"name": "周杰伦"}],
                          "album": {"name": "十一月的萧邦", "cover_url": "https://p1.music.douyin.com/cover.jpg"},
                          "duration": 226000
                        }
                      }
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val result = QsResponseParser.parseSearchResponse(rawSearch, page = 1, limit = 20)
        assertTrue(result is AppResult.Success)
        val track = result.data.tracks.single()
        assertEquals("qs_7123456789", track.id)
        assertEquals(MusicPlatform.QS, track.platform)
        assertEquals("夜曲", track.name)
        assertEquals("周杰伦", track.artist)

        val lyricRes = QsResponseParser.parseLyricResponse("""{"lyric": {"content": "[00:03.00]一群嗜血的蚂蚁"}}""")
        assertTrue(lyricRes is AppResult.Success)
        assertEquals("一群嗜血的蚂蚁", lyricRes.data.lines.first().text)
    }

    @Test
    fun `酷狗 special_db 与咪咕新版推荐歌单解析正确`() {
        val kgRaw = """
            {
              "special_db": [
                {
                  "specialid": 3339907,
                  "specialname": "乡村之旅",
                  "nickname": "蔓若",
                  "total_play_count": "1723.9万",
                  "img": "http://c1.kgimg.com/cover.jpg",
                  "intro": "简介"
                }
              ]
            }
        """.trimIndent()
        val kgRes = KgDiscoverParser.parseSongLists(kgRaw, page = 1, limit = 30)
        assertTrue(kgRes is AppResult.Success)
        assertEquals("3339907", kgRes.data.items.single().id)
        assertEquals(17_239_000L, kgRes.data.items.single().playCount)

        val mgRaw = """
            {
              "code": "000000",
              "data": {
                "contents": [
                  {
                    "columnId": "49937024",
                    "contents": [
                      {
                        "resId": "233422450",
                        "resType": "2021",
                        "txt": "心动循环！KPOP宝藏仙曲",
                        "txt2": "歌单简介",
                        "img": "https://d.musicapp.migu.cn/cover.jpeg",
                        "view": "ZJ-SongList-Item"
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()
        val mgRes = MgDiscoverParser.parseSongLists(mgRaw, page = 1, limit = 30)
        assertTrue(mgRes is AppResult.Success)
        assertEquals("233422450", mgRes.data.items.single().id)
        assertEquals("心动循环！KPOP宝藏仙曲", mgRes.data.items.single().name)
    }
}
