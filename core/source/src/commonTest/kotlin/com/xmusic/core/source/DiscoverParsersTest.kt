package com.xmusic.core.source

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListPage
import com.xmusic.core.source.kw.KwDiscoverParser
import com.xmusic.core.source.wy.WyDiscoverParser
import kotlin.test.Test
import kotlin.test.assertEquals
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

        val boardRes = WyDiscoverParser.parseLeaderboardTracks(detailJson, bangId = "3778678", page = 1, limit = 50)
        assertIs<AppResult.Success<SearchResult>>(boardRes)
        val track = boardRes.data.tracks.first()
        assertEquals("wy_186016", track.id)
        assertTrue(track.availableQualities.contains(AudioQuality.FLAC_24BIT))
    }
}
