package com.xmusic.feature.mine

import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals

class FavoriteCategoryPickerNameTest {

    @Test
    fun `歌手默认分组名生成与空白兜底`() {
        val trackWithArtist = Track(
            id = "1",
            songMid = "1",
            platform = MusicPlatform.WY,
            name = "夜曲",
            artist = "周杰伦"
        )
        val trackWithoutArtist = trackWithArtist.copy(artist = "   ")

        assertEquals("周杰伦的歌", defaultArtistCategoryBaseName(trackWithArtist))
        assertEquals("新建分组", defaultArtistCategoryBaseName(trackWithoutArtist))
    }

    @Test
    fun `重名分组按中文括号数字依次自增`() {
        assertEquals(
            "周杰伦的歌",
            resolveUniqueFavoriteCategoryName("周杰伦的歌", listOf("默认收藏", "深夜循环"))
        )
        assertEquals(
            "周杰伦的歌（2）",
            resolveUniqueFavoriteCategoryName("周杰伦的歌", listOf("默认收藏", "周杰伦的歌"))
        )
        assertEquals(
            "周杰伦的歌（3）",
            resolveUniqueFavoriteCategoryName("周杰伦的歌", listOf("周杰伦的歌", "周杰伦的歌（2）"))
        )
    }
}
