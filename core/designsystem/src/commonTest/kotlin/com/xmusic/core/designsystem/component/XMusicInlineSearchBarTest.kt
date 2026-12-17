package com.xmusic.core.designsystem.component

import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals

class XMusicInlineSearchBarTest {

    private val tracks = listOf(
        Track(id = "1", songMid = "1", platform = MusicPlatform.WY, name = "晴天", artist = "周杰伦", album = "叶惠美"),
        Track(id = "2", songMid = "2", platform = MusicPlatform.TX, name = "Lemon", artist = "米津玄师", album = "STRAY SHEEP"),
        Track(id = "3", songMid = "3", platform = MusicPlatform.KW, name = "夜曲", artist = "周杰伦", album = "十一月的萧邦")
    )

    @Test
    fun `空白关键词返回全量列表`() {
        assertEquals(3, filterTracksLocally(tracks, "").size)
        assertEquals(3, filterTracksLocally(tracks, "   ").size)
    }

    @Test
    fun `支持按歌名歌手专辑不区分大小写过滤`() {
        assertEquals(listOf("1"), filterTracksLocally(tracks, "晴天").map { it.id })
        assertEquals(listOf("1", "3"), filterTracksLocally(tracks, "周杰伦").map { it.id })
        assertEquals(listOf("2"), filterTracksLocally(tracks, "stray").map { it.id })
        assertEquals(listOf("2"), filterTracksLocally(tracks, "LEMON").map { it.id })
        assertEquals(emptyList(), filterTracksLocally(tracks, "不存在的关键词"))
    }
}
