package com.xmusic.core.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals

class XMusicSegmentedTabBarTest {

    @Test
    fun `居中滚动偏移正确钳制在首尾边界内`() {
        // 视口宽度为 300，最大滚动 700
        // 首个标签（offset=0, width=80）居中计算为负，应钳制到 0
        assertEquals(0, calculateCenteredTabScrollOffset(0f, 80, 300, 700))

        // 中间标签（offset=400, width=100）中心 450，居中偏移应为 450 - 150 = 300
        assertEquals(300, calculateCenteredTabScrollOffset(400f, 100, 300, 700))

        // 末尾标签（offset=920, width=80）居中计算为 810，应钳制到 maxScroll=700
        assertEquals(700, calculateCenteredTabScrollOffset(920f, 80, 300, 700))

        // 不可滚动（maxScroll=0）始终返回 0
        assertEquals(0, calculateCenteredTabScrollOffset(200f, 80, 300, 0))
    }
}
