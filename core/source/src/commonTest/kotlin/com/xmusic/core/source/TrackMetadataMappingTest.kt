package com.xmusic.core.source

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.source.kg.KgDiscoverParser
import com.xmusic.core.source.kg.KgResponseParser
import com.xmusic.core.source.kw.KwDiscoverParser
import com.xmusic.core.source.kw.KwResponseParser
import com.xmusic.core.source.mg.MgDiscoverParser
import com.xmusic.core.source.mg.MgResponseParser
import com.xmusic.core.source.tx.TxDiscoverParser
import com.xmusic.core.source.tx.TxResponseParser
import com.xmusic.core.source.wy.WyDiscoverParser
import com.xmusic.core.source.wy.WyResponseParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class TrackMetadataMappingTest {
    private fun <T> AppResult<T>.success(): T = assertIs<AppResult.Success<T>>(this).data

    @Test
    fun `小蜗榜单读完整格式标记且歌单和搜索优先专辑图`() {
        val song = """{"id":"1","name":"甲","artist":"甲&乙","artistid":2,"albumid":"3",
            "formats":"MP3128|MP3H|ALFLAC","albumpic":"https://example.invalid/a","hts_MVPIC":"mv"}"""
        val body = """{"musiclist":[$song]}"""
        val rank = KwDiscoverParser.parseLeaderboardTracks(body, 1, 10).success().tracks.single()
        assertEquals(listOf(AudioQuality.STANDARD_128K, AudioQuality.HIGH_320K, AudioQuality.FLAC), rank.availableQualities)
        assertEquals(mapOf("artistIds" to "2", "albumId" to "3"), rank.extra)
        val list = KwDiscoverParser.parseSongListDetail(body, "1", 1, 10).success().tracks.single()
        assertEquals("https://example.invalid/a", list.coverUrl)
        val search = """{"abslist":[{"MUSICRID":"MUSIC_1","SONGNAME":"甲","ARTIST":"甲&乙",
            "ARTISTID":"2","allartistid":"2&4","web_albumpic_short":"120/a","hts_MVPIC":"mv"}]}"""
        val track = KwResponseParser.parseSearchResponse(search, 1, 10).success().tracks.single()
        assertEquals("2,4", track.extra["artistIds"])
        assertEquals("https://img2.kuwo.cn/star/albumcover/120/a", track.coverUrl)
    }

    @Test
    fun `小枸三个入口保留哈希与资源标识且歌手编号不移位`() {
        val body = """{"errcode":0,"data":{"info":[{"hash":"H","filename":"甲、乙 - 歌",
            "album_id":"3","audio_id":4,"authors":[{"author_name":"甲"},{"author_name":"乙","author_id":2}]}]}}"""
        val rank = KgDiscoverParser.parseLeaderboardTracks(body, 1, 10).success().tracks.single()
        val list = KgDiscoverParser.parseSongListDetail(body, "1").success().tracks.single()
        assertEquals(rank, list)
        assertEquals(mapOf("hash" to "H", "artistIds" to ",2", "albumId" to "3", "audioId" to "4"), rank.extra)
        val search = """{"data":{"lists":[{"FileHash":"","HQFileHash":"H","SongName":"歌","Audioid":4}]}}"""
        val track = KgResponseParser.parseSearchResponse(search, 1, 10).success().tracks.single()
        assertEquals("H", track.extra["hash"])
        assertEquals("4", track.extra["audioId"])
    }

    @Test
    fun `小企保留现场版标题和数字评论编号并兼容旧搜索`() {
        val song = """{"name":"甲","title":"甲 (Live)","mid":"M","id":123}"""
        val rank = """{"detail":{"data":{"songInfoList":[$song]}}}"""
        val list = """{"req_0":{"data":{"songlist":[$song]}}}"""
        val search = """{"req_0":{"data":{"body":{"item_song":[$song]}}}}"""
        val track = TxDiscoverParser.parseLeaderboardTracks(rank, 1, 10).success().tracks.single()
        assertEquals("甲 (Live)", track.name)
        assertEquals("123", track.extra["songId"])
        assertEquals("M", track.songMid)
        assertEquals(track, TxDiscoverParser.parseSongListDetail(list, "1").success().tracks.single())
        assertEquals(track, TxResponseParser.parseSearchResponse(search, 1, 10).success().tracks.single())
        val legacy = """{"data":{"song":{"list":[{"songname":"甲 (Live)","songmid":"M","songid":123}]}}}"""
        assertEquals(track, TxResponseParser.parseLegacySearchResponse(legacy, 1, 10).success().tracks.single())
    }

    @Test
    fun `小咪按入口读取歌手时长和音质并区分歌曲与版权编号`() {
        val artists = """[{"id":"2","name":"乙"}]"""
        val song = """"copyrightId":"C","songId":"1","songName":"歌","album":"专辑","albumId":3"""
        val list = """{"data":{"songList":[{$song,"singerList":$artists,"duration":242,"img3":"/large",
            "audioFormats":[{"formatType":"PQ"},{"formatType":"HQ"}],"lrcUrl":"歌词"}]}}"""
        val track = MgDiscoverParser.parseSongListDetail(list, "1").success().tracks.single()
        assertEquals("C", track.songMid)
        assertEquals("乙", track.artist)
        assertEquals("专辑", track.album)
        assertEquals(242000L, track.durationMs)
        assertEquals("https://d.musicapp.migu.cn/large", track.coverUrl)
        assertEquals(listOf(AudioQuality.STANDARD_128K, AudioQuality.HIGH_320K), track.availableQualities)
        assertEquals(mapOf("artistIds" to "2", "albumId" to "3", "songId" to "1", "lyricUrl" to "歌词"), track.extra)
        val rank = """{"code":"000000","columnInfo":{"contents":[{"objectInfo":{$song,
            "artists":$artists,"length":"00:04:02","albumImgs":[{"img":"small"},{"imgSizeType":"03","img":"/large"}]}}]}}"""
        val board = MgDiscoverParser.parseLeaderboardTracks(rank, 1, 10).success().tracks.single()
        assertEquals(track.coverUrl, board.coverUrl)
        assertEquals(track.durationMs, board.durationMs)
        assertEquals(track.extra - "lyricUrl", board.extra)
        val search = """{"songResultData":{"resultList":[{"copyrightId":"C","id":"1","name":"歌",
            "singers":$artists,"albums":[{"name":"专辑","id":3}]}]}}"""
        val result = MgResponseParser.parseSearchResponse(search, 1, 10).success().tracks.single()
        assertEquals(board.extra, result.extra)
        assertEquals(0L, result.durationMs)
        assertNull(result.coverUrl)
    }

    @Test
    fun `小云三个入口均保留毫秒时长和歌手专辑标识`() {
        val song = """{"id":1,"name":"歌","ar":[{"name":"甲","id":2}],"al":{"id":3,"name":"专辑"},"dt":201234}"""
        val body = """{"code":200,"playlist":{"tracks":[$song]}}"""
        val track = WyDiscoverParser.parseLeaderboard(body).success().tracks.single()
        assertEquals(201234L, track.durationMs)
        assertEquals(mapOf("artistIds" to "2", "albumId" to "3"), track.extra)
        assertEquals(track, WyDiscoverParser.parsePlaylistDetail(body, "1").success().tracks.single())
        val search = """{"result":{"songs":[$song]}}"""
        assertEquals(track, WyResponseParser.parseSearchResponse(search, 1, 10).success().tracks.single())
    }
}
