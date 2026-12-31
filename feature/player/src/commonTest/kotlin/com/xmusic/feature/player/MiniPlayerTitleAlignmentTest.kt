package com.xmusic.feature.player

import kotlin.test.Test
import kotlin.test.assertEquals

class MiniPlayerTitleAlignmentTest {
    @Test
    fun 有歌手名时迷你播放器歌名居中偏上显示() {
        assertEquals(-9f, resolveMiniTitleCenterOffsetDp("周杰伦"))
    }

    @Test
    fun 歌手名为空或纯空白时迷你播放器歌名垂直居中显示() {
        assertEquals(0f, resolveMiniTitleCenterOffsetDp(""))
        assertEquals(0f, resolveMiniTitleCenterOffsetDp("   "))
    }
}
