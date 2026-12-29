package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.SongListSort
import com.xmusic.core.network.HttpRequestSpec
import com.xmusic.core.network.HttpResponseData
import com.xmusic.core.network.NetworkHttpClient
import com.xmusic.core.source.kw.KwDiscoverParser
import com.xmusic.core.source.tx.TxDiscoverParser
import com.xmusic.core.source.tx.TxMetadataProvider
import com.xmusic.core.source.wy.WyDiscoverParser
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DiscoverParsersTest {

    @Test
    fun `解析酷我歌单列表与详情与榜单`() {
        val listJson = """
            {
              "data": {
                "total": 60,
                "data": [
                  {
                    "id": "1001",
                    "name": "车载劲爆DJ &amp; 精选",
                    "img": "https://img.example.com/1.jpg",
                    "uname": "音乐达人",
                    "listencnt": "125000",
                    "total": "30"
                  }
                ]
              }
            }
        """.trimIndent()

        val listRes = KwDiscoverParser.parseSongLists(listJson, page = 1, limit = 30)
        assertIs<AppResult.Success<SongListPage>>(listRes)
        assertEquals(1, listRes.data.items.size)
        assertEquals("车载劲爆DJ & 精选", listRes.data.items.first().name)
        assertEquals(125_000L, listRes.data.items.first().playCount)
        assertTrue(listRes.data.hasMore)

        val detailJson = """
            {
              "id": "1001",
              "title": "车载劲爆DJ",
              "pic": "https://img.example.com/1.jpg",
              "uname": "音乐达人",
              "playnum": "125000",
              "total": "1",
              "info": "好听的歌单",
              "musiclist": [
                {
                  "id": "228908",
                  "name": "晴天",
                  "artist": "周杰伦",
                  "album": "叶惠美",
                  "duration": "269",
                  "N_MINFO": "bitrate:320,format:mp3;format:flac,bitrate:2000"
                }
              ]
            }
        """.trimIndent()

        val detailRes = KwDiscoverParser.parseSongListDetail(detailJson, "1001", page = 1, limit = 50)
        assertIs<AppResult.Success<SongListDetail>>(detailRes)
        assertEquals(1, detailRes.data.tracks.size)
        assertEquals("kw_228908", detailRes.data.tracks.first().id)
        assertTrue(detailRes.data.tracks.first().availableQualities.contains(AudioQuality.FLAC))

        val boardRes = KwDiscoverParser.parseLeaderboardTracks(detailJson, page = 1, limit = 50)
        assertIs<AppResult.Success<SearchResult>>(boardRes)
        assertEquals("晴天", boardRes.data.tracks.first().name)
    }

    @Test
    fun `解析网易云歌单列表与详情与榜单`() {
        val listJson = """
            {
              "total": 50,
              "more": true,
              "playlists": [
                {
                  "id": 998877,
                  "name": "华语流行精选",
                  "coverImgUrl": "https://p1.music.126.net/a.jpg",
                  "playCount": 880000,
                  "trackCount": 40,
                  "description": "经典好歌",
                  "creator": { "nickname": "网易编辑" }
                }
              ]
            }
        """.trimIndent()

        val listRes = WyDiscoverParser.parseSongLists(listJson, page = 1, limit = 30)
        assertIs<AppResult.Success<SongListPage>>(listRes)
        assertEquals("998877", listRes.data.items.first().id)
        assertEquals(MusicPlatform.WY, listRes.data.items.first().platform)
        assertTrue(listRes.data.hasMore)

        val detailJson = """
            {
              "code": 200,
              "playlist": {
                "id": 998877,
                "name": "热歌榜",
                "coverImgUrl": "https://p1.music.126.net/a.jpg",
                "playCount": 880000,
                "trackCount": 1,
                "creator": { "nickname": "网易云音乐" },
                "tracks": [
                  {
                    "id": 186016,
                    "name": "晴天",
                    "dt": 269000,
                    "ar": [{ "name": "周杰伦" }],
                    "al": { "name": "叶惠美", "picUrl": "https://p1.music.126.net/b.jpg" },
                    "l": { "br": 128000 },
                    "h": { "br": 320000 },
                    "sq": { "br": 999000 },
                    "hr": { "br": 1999000 }
                  }
                ]
              }
            }
        """.trimIndent()

        val boardRes = WyDiscoverParser.parseLeaderboard(detailJson)
        assertIs<AppResult.Success<WyDiscoverParser.LeaderboardTracks>>(boardRes)
        val track = boardRes.data.tracks.first()
        assertEquals("wy_186016", track.id)
        assertTrue(track.availableQualities.contains(AudioQuality.FLAC_24BIT))
    }

    @Test
    fun `解析QQ音乐推荐信息流歌单响应`() {
        val rawJson = """
            {
              "code": 0,
              "playlist": {
                "code": 0,
                "data": {
                  "FeedRsp": {
                    "HasMore": true,
                    "FromLimit": 400,
                    "List": [
                      {
                        "Playlist": {
                          "basic": {
                            "tid": 8042312711,
                            "title": "抖音热歌 &amp; 精选",
                            "desc": "第一行<br>第二行<br/>第三行",
                            "play_cnt": 925592,
                            "song_cnt": 125,
                            "creator": { "nick": "选曲师" },
                            "cover": {
                              "medium_url": "https://img.example.com/medium.jpg",
                              "default_url": "https://img.example.com/default.jpg"
                            }
                          }
                        }
                      }
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val result = TxDiscoverParser.parseSongLists(rawJson, page = 1, limit = 30)
        val success = assertIs<AppResult.Success<SongListPage>>(result)
        assertEquals(1, success.data.items.size)
        assertEquals(400, success.data.total)
        assertTrue(success.data.hasMore)

        val item = success.data.items.first()
        assertEquals("8042312711", item.id)
        assertEquals("抖音热歌 & 精选", item.name)
        assertEquals("https://img.example.com/medium.jpg", item.coverUrl)
        assertEquals("选曲师", item.author)
        assertEquals(925_592L, item.playCount)
        assertEquals(125, item.trackCount)
        assertEquals("第一行\n第二行\n第三行", item.description)
        assertEquals(MusicPlatform.TX, item.platform)
    }

    @Test
    fun `解析QQ音乐分类歌单广场响应`() {
        val rawJson = """
            {
              "code": 0,
              "playlist": {
                "code": 0,
                "data": {
                  "content": {
                    "total_cnt": 30,
                    "v_item": [
                      {
                        "basic": {
                          "tid": 8427764649,
                          "title": "欧美爆火神曲",
                          "desc": "欧美精选",
                          "play_cnt": 132436619,
                          "song_cnt": 632,
                          "creator": { "nick": "欧美报刊亭" },
                          "cover": {
                            "default_url": "https://img.example.com/default.jpg"
                          }
                        }
                      }
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val result = TxDiscoverParser.parseSongLists(rawJson, page = 1, limit = 30)
        val success = assertIs<AppResult.Success<SongListPage>>(result)
        assertEquals(1, success.data.items.size)
        assertEquals(30, success.data.total)
        assertFalse(success.data.hasMore)

        val item = success.data.items.first()
        assertEquals("8427764649", item.id)
        assertEquals("欧美爆火神曲", item.name)
        assertEquals("https://img.example.com/default.jpg", item.coverUrl)
        assertEquals(632, item.trackCount)
    }

    @Test
    fun `QQ音乐歌单广场请求参数路由与标签ID对齐洛雪`() = runTest {
        val capturedBodies = mutableListOf<String>()
        val client = object : NetworkHttpClient {
            override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
                request.body?.let(capturedBodies::add)
                return AppResult.Success(
                    HttpResponseData(200, emptyMap(), """{"code":0,"playlist":{"data":{"FeedRsp":{"List":[]}}}}""")
                )
            }
        }
        val provider = TxMetadataProvider(client)

        val popularTag = provider.getSongListTags().hotTags.firstOrNull { it.name == "流行" }
        assertEquals("3152", popularTag?.id)

        provider.getSongLists(SongListSort.HOT, page = 2, limit = 30, sortId = "recommend", tagId = null)
        provider.getSongLists(SongListSort.HOT, page = 1, limit = 30, sortId = "hot", tagId = null)
        provider.getSongLists(SongListSort.NEW, page = 1, limit = 30, sortId = "new", tagId = null)
        provider.getSongLists(SongListSort.HOT, page = 3, limit = 30, sortId = "recommend", tagId = "3152")

        assertEquals(4, capturedBodies.size)

        val recommendReq = Json.parseToJsonElement(capturedBodies[0]).jsonObject["playlist"]!!.jsonObject
        assertEquals("music.playlist.PlaylistSquare", recommendReq["module"]!!.jsonPrimitive.content)
        assertEquals("GetRecommendWhole", recommendReq["method"]!!.jsonPrimitive.content)
        val feedReq = recommendReq["param"]!!.jsonObject["FeedReq"]!!.jsonObject
        assertEquals(30, feedReq["From"]!!.jsonPrimitive.int)
        assertEquals(30, feedReq["Size"]!!.jsonPrimitive.int)

        val hotReq = Json.parseToJsonElement(capturedBodies[1]).jsonObject["playlist"]!!.jsonObject
        assertEquals("playlist.PlayListCategoryServer", hotReq["module"]!!.jsonPrimitive.content)
        assertEquals("get_category_content", hotReq["method"]!!.jsonPrimitive.content)
        assertEquals(3, hotReq["param"]!!.jsonObject["category_id"]!!.jsonPrimitive.int)
        assertEquals(0, hotReq["param"]!!.jsonObject["page"]!!.jsonPrimitive.int)

        val newReq = Json.parseToJsonElement(capturedBodies[2]).jsonObject["playlist"]!!.jsonObject
        assertEquals(2, newReq["param"]!!.jsonObject["category_id"]!!.jsonPrimitive.int)

        val tagReq = Json.parseToJsonElement(capturedBodies[3]).jsonObject["playlist"]!!.jsonObject
        assertEquals(3152, tagReq["param"]!!.jsonObject["category_id"]!!.jsonPrimitive.int)
        assertEquals(2, tagReq["param"]!!.jsonObject["page"]!!.jsonPrimitive.int)
    }

    @Test
    fun `QQ音乐歌单广场边界防护_空封面回退_null列表_错误码_尖括号与页码钳位`() = runTest {
        // 1. medium_url 为空字符串时回退 default_url，标题含尖括号不被误删
        val fallbackJson = """
            {
              "code": 0,
              "playlist": {
                "code": 0,
                "data": {
                  "FeedRsp": {
                    "List": [
                      {
                        "Playlist": {
                          "basic": {
                            "tid": 12345,
                            "title": "伤感 < 治愈 > 歌单",
                            "desc": "简介",
                            "play_cnt": 100,
                            "song_cnt": 10,
                            "creator": { "nick": "作者<A>" },
                            "cover": {
                              "medium_url": "",
                              "big_url": "   ",
                              "default_url": "https://img.example.com/fallback.jpg"
                            }
                          }
                        }
                      }
                    ]
                  }
                }
              }
            }
        """.trimIndent()
        val fallbackRes = assertIs<AppResult.Success<SongListPage>>(
            TxDiscoverParser.parseSongLists(fallbackJson, page = 1, limit = 30)
        )
        assertEquals("https://img.example.com/fallback.jpg", fallbackRes.data.items.first().coverUrl)
        assertEquals("伤感 < 治愈 > 歌单", fallbackRes.data.items.first().name)
        assertEquals("作者<A>", fallbackRes.data.items.first().author)

        // 2. List / v_item 为 JSON null 时不崩溃并返回空列表
        val nullFeedRes = assertIs<AppResult.Success<SongListPage>>(
            TxDiscoverParser.parseSongLists("""{"code":0,"playlist":{"code":0,"data":{"FeedRsp":{"List":null}}}}""", 1, 30)
        )
        assertTrue(nullFeedRes.data.items.isEmpty())
        val nullCatRes = assertIs<AppResult.Success<SongListPage>>(
            TxDiscoverParser.parseSongLists("""{"code":0,"playlist":{"code":0,"data":{"content":{"v_item":null}}}}""", 1, 30)
        )
        assertTrue(nullCatRes.data.items.isEmpty())

        // 3. 业务 code != 0 返回 Failure
        val errRes = assertIs<AppResult.Failure>(
            TxDiscoverParser.parseSongLists("""{"code":0,"playlist":{"code":-1,"data":{}}}""", 1, 30)
        )
        assertIs<AppError.Network>(errRes.error)

        // 4. 传入 page=0, limit=0 时请求与分页结果均按 safePage=1, safeLimit=1 处理
        val client = object : NetworkHttpClient {
            override suspend fun execute(request: HttpRequestSpec): AppResult<HttpResponseData> {
                return AppResult.Success(
                    HttpResponseData(200, emptyMap(), """{"code":0,"playlist":{"code":0,"data":{"FeedRsp":{"List":[],"FromLimit":0}}}}""")
                )
            }
        }
        val provider = TxMetadataProvider(client)
        val clamped = assertIs<AppResult.Success<SongListPage>>(
            provider.getSongLists(SongListSort.HOT, page = 0, limit = 0, sortId = "recommend", tagId = null)
        )
        assertEquals(1, clamped.data.page)
        assertEquals(1, clamped.data.pageSize)
    }
}
