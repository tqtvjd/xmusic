package com.xmusic.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ArtistAlbumModelsTest {

    @Test
    fun `parseTrackArtistRefs 正确拆分单歌手与多歌手并对齐ID`() {
        val single = Track(
            id = "wy_1",
            songMid = "1",
            name = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            platform = MusicPlatform.WY,
            extra = mapOf(TrackMetadataKeys.ARTIST_IDS to "6452")
        )
        assertEquals(listOf(ArtistRef(id = "6452", name = "周杰伦")), parseTrackArtistRefs(single))

        val multi = Track(
            id = "wy_2",
            songMid = "2",
            name = "珊瑚海",
            artist = "周杰伦 / 梁心颐、周杰伦",
            album = "十一月的萧邦",
            platform = MusicPlatform.WY,
            extra = mapOf(TrackMetadataKeys.ARTIST_IDS to "6452,7219,6452")
        )
        assertEquals(
            listOf(
                ArtistRef(id = "6452", name = "周杰伦"),
                ArtistRef(id = "7219", name = "梁心颐")
            ),
            parseTrackArtistRefs(multi)
        )
    }

    @Test
    fun `parseTrackArtistRefs 在缺失ID或空白分隔符时安全容错`() {
        val missingIds = Track(
            id = "tx_1",
            songMid = "1",
            name = "因为爱情",
            artist = "陈奕迅 & 王菲 , ",
            platform = MusicPlatform.TX
        )
        val refs = parseTrackArtistRefs(missingIds)
        assertEquals(2, refs.size)
        assertEquals("陈奕迅", refs[0].name)
        assertNull(refs[0].id)
        assertEquals("王菲", refs[1].name)
        assertNull(refs[1].id)
    }
}
