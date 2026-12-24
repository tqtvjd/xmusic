package com.xmusic.feature.mine

import com.xmusic.core.model.FavoriteSortBy
import com.xmusic.core.model.FavoriteSortOrder
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals

class FavoriteTrackSortTest {

    private fun track(
        id: String,
        name: String,
        artist: String = "歌手",
        album: String = "专辑"
    ) = Track(
        id = id,
        songMid = id,
        name = name,
        artist = artist,
        album = album,
        durationMs = 200_000L,
        platform = MusicPlatform.WY
    )

    @Test
    fun `手动排序严格保留原始顺序`() {
        val raw = listOf(
            track("1", "周杰伦的歌"),
            track("2", "Alpha"),
            track("3", "安河桥")
        )
        assertEquals(
            listOf("1", "2", "3"),
            sortFavoriteTracks(raw, FavoriteSortBy.MANUAL, FavoriteSortOrder.ASC).map { it.id }
        )
        assertEquals(
            listOf("1", "2", "3"),
            sortFavoriteTracks(raw, FavoriteSortBy.MANUAL, FavoriteSortOrder.DESC).map { it.id }
        )
    }

    @Test
    fun `按歌曲名称支持拼音大小写忽略与自然数排序`() {
        val raw = listOf(
            track("1", "Track 10"),
            track("2", "track 2"),
            track("3", "晴天"),
            track("4", "安河桥"),
            track("5", "Track 1")
        )
        val asc = sortFavoriteTracks(raw, FavoriteSortBy.TITLE, FavoriteSortOrder.ASC)
        assertEquals(listOf("5", "2", "1", "4", "3"), asc.map { it.id })

        val desc = sortFavoriteTracks(raw, FavoriteSortBy.TITLE, FavoriteSortOrder.DESC)
        assertEquals(listOf("3", "4", "1", "2", "5"), desc.map { it.id })
    }

    @Test
    fun `按专辑名称排序时空字段无论升降序始终沉底`() {
        val raw = listOf(
            track("empty1", "无专辑A", album = ""),
            track("b", "歌B", album = "八度空间"),
            track("blank", "空白专辑", album = "   "),
            track("a", "歌A", album = "爱在西元前"),
            track("z", "歌Z", album = "最伟大的作品")
        )
        val ascIds = sortFavoriteTracks(raw, FavoriteSortBy.ALBUM, FavoriteSortOrder.ASC).map { it.id }
        // 两个空专辑均沉底，组内按歌名升序：空白专辑 (K) < 无专辑A (W)
        assertEquals(listOf("a", "b", "z", "blank", "empty1"), ascIds)

        val descIds = sortFavoriteTracks(raw, FavoriteSortBy.ALBUM, FavoriteSortOrder.DESC).map { it.id }
        // 两个空专辑均沉底，组内按歌名降序：无专辑A (W) > 空白专辑 (K)
        assertEquals(listOf("z", "b", "a", "empty1", "blank"), descIds)
    }

    @Test
    fun `同歌手按歌名次排序且同名保持原索引稳定`() {
        val raw = listOf(
            track("1", "晴天", artist = "周杰伦"),
            track("2", "暗号", artist = "周杰伦"),
            track("3", "晴天", artist = "周杰伦"),
            track("4", "红豆", artist = "王菲")
        )
        val asc = sortFavoriteTracks(raw, FavoriteSortBy.ARTIST, FavoriteSortOrder.ASC)
        // 王菲 (W) < 周杰伦 (Z)；周杰伦内部 暗号 < 晴天(1) < 晴天(3)
        assertEquals(listOf("4", "2", "1", "3"), asc.map { it.id })

        val desc = sortFavoriteTracks(raw, FavoriteSortBy.ARTIST, FavoriteSortOrder.DESC)
        // 降序：周杰伦内部 晴天(1) < 晴天(3) 保持原顺序稳定，再 暗号，最后 王菲
        assertEquals(listOf("1", "3", "2", "4"), desc.map { it.id })
    }

    @Test
    fun `预计算排序索引复用可正确翻转升降序`() {
        val raw = listOf(
            track("1", "晴天"),
            track("2", "安河桥"),
            track("3", "七里香")
        )
        val index = buildFavoriteTrackSortIndex(raw, FavoriteSortBy.TITLE)
        assertEquals(listOf("2", "3", "1"), index.sort(FavoriteSortOrder.ASC).map { it.id })
        assertEquals(listOf("1", "3", "2"), index.sort(FavoriteSortOrder.DESC).map { it.id })
    }
}
