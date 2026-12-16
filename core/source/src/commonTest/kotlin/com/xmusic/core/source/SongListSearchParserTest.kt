package com.xmusic.core.source

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListItem
import com.xmusic.core.source.kg.KgDiscoverParser
import com.xmusic.core.source.kw.KwDiscoverParser
import com.xmusic.core.source.mg.MgDiscoverParser
import com.xmusic.core.source.tx.TxDiscoverParser
import com.xmusic.core.source.wy.WyDiscoverParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SongListSearchParserTest {

    @Test
    fun `网易云歌单搜索响应解析正确`() {
        val raw = """
            {
              "code": 200,
              "result": {
                "playlistCount": 42,
                "hasMore": true,
                "playlists": [
                  {
                    "id": 9001,
                    "name": "周杰伦经典全集",
                    "coverImgUrl": "https://p1.music.126.net/a.jpg",
                    "creator": { "nickname": "云音乐精选" },
                    "trackCount": 68,
                    "playCount": 1285000,
                    "description": "华语经典"
                  }
                ]
              }
            }
        """.trimIndent()

        val result = WyDiscoverParser.parseSearchSongLists(raw, page = 1, limit = 20)
        val page = assertIs<AppResult.Success<*>>(result).data as com.xmusic.core.model.SongListPage
        assertEquals(1, page.items.size)
        assertTrue(page.hasMore)
        assertEquals(42, page.total)
        val item = page.items.single()
        assertEquals("9001", item.id)
        assertEquals("周杰伦经典全集", item.name)
        assertEquals("云音乐精选", item.author)
        assertEquals(68, item.trackCount)
        assertEquals(1285000L, item.playCount)
        assertEquals(MusicPlatform.WY, item.platform)
    }

    @Test
    fun `QQ音乐歌单搜索响应解析并清理高亮HTML标签`() {
        val raw = """
            {
              "req_0": {
                "data": {
                  "meta": { "sum": 1, "nextpage": -1 },
                  "body": {
                    "songlist": {
                      "list": [
                        {
                          "dissid": "778899",
                          "dissname": "<em>周杰伦</em>精选歌单",
                          "imgurl": "https://qpic.y.qq.com/cover.jpg",
                          "creator": { "name": "企鹅电台" },
                          "song_count": 35,
                          "listennum": 560000,
                          "introduction": "青春回忆"
                        }
                      ]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val result = TxDiscoverParser.parseSearchSongLists(raw, page = 1, limit = 20)
        val page = assertIs<AppResult.Success<*>>(result).data as com.xmusic.core.model.SongListPage
        assertEquals(1, page.items.size)
        assertFalse(page.hasMore)
        val item = page.items.single()
        assertEquals("778899", item.id)
        assertEquals("周杰伦精选歌单", item.name)
        assertEquals("企鹅电台", item.author)
        assertEquals(35, item.trackCount)
        assertEquals(560000L, item.playCount)
        assertEquals(MusicPlatform.TX, item.platform)
    }

    @Test
    fun `酷我与酷狗及咪咕歌单搜索响应解析正确`() {
        val kwRaw = """
            {
              "TOTAL": "25",
              "abslist": [
                {
                  "playlistid": "kw_100",
                  "name": "摇滚&amp;民谣",
                  "pic": "https://img.kuwo.cn/p.jpg",
                  "nickname": "酷我达人",
                  "songnum": "28",
                  "playcnt": "88000",
                  "info": "精选"
                }
              ]
            }
        """.trimIndent()
        val kwPage = assertIs<AppResult.Success<*>>(
            KwDiscoverParser.parseSearchSongLists(kwRaw, page = 1, limit = 20)
        ).data as com.xmusic.core.model.SongListPage
        assertEquals("摇滚&民谣", kwPage.items.single().name)
        assertTrue(kwPage.hasMore)

        val kgRaw = """
            {
              "data": {
                "total": 10,
                "info": [
                  {
                    "specialid": 3344,
                    "specialname": "深夜民谣",
                    "imgurl": "https://imge.kugou.com/{size}/a.jpg",
                    "nickname": "酷狗乐迷",
                    "songcount": 40,
                    "playcount": 120000,
                    "intro": "晚安"
                  }
                ]
              }
            }
        """.trimIndent()
        val kgPage = assertIs<AppResult.Success<*>>(
            KgDiscoverParser.parseSearchSongLists(kgRaw, page = 1, limit = 20)
        ).data as com.xmusic.core.model.SongListPage
        assertEquals("https://imge.kugou.com/400/a.jpg", kgPage.items.single().coverUrl)
        assertFalse(kgPage.hasMore)

        val mgRaw = """
            {
              "pgt": 2,
              "songLists": [
                {
                  "id": "mg_55",
                  "name": "纯音乐学习",
                  "img": "//cdn.migu.cn/p.jpg",
                  "userName": "咪咕编辑",
                  "musicNum": 50,
                  "playNum": "9.5万",
                  "intro": "专注"
                }
              ]
            }
        """.trimIndent()
        val mgPage = assertIs<AppResult.Success<*>>(
            MgDiscoverParser.parseSearchSongLists(mgRaw, page = 1, limit = 20)
        ).data as com.xmusic.core.model.SongListPage
        assertEquals("https://cdn.migu.cn/p.jpg", mgPage.items.single().coverUrl)
        assertEquals(95_000L, mgPage.items.single().playCount)
        assertTrue(mgPage.hasMore)
    }

    @Test
    fun `聚合歌单搜索按匹配度排序并跨平台去重`() {
        val wyList = listOf(
            SongListItem(id = "1", name = "华语精选集", author = "官方", platform = MusicPlatform.WY),
            SongListItem(id = "2", name = "周杰伦", author = "晴天", platform = MusicPlatform.WY)
        )
        val txList = listOf(
            SongListItem(id = "3", name = "周杰伦经典全集", author = "企鹅", platform = MusicPlatform.TX)
        )
        val merged = AggregateSearchSorter.mergeAndSortSongLists(
            keyword = "周杰伦",
            platformResults = listOf(MusicPlatform.WY to wyList, MusicPlatform.TX to txList)
        )
        assertEquals(3, merged.size)
        // 精确命中排第一，前缀命中排第二，未命中排最后
        assertEquals("2", merged[0].id)
        assertEquals("3", merged[1].id)
        assertEquals("1", merged[2].id)
    }
}
