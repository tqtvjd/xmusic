package com.xmusic.feature.search

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SearchMorphBarTest {
    @Test
    fun `不同标题和屏宽都从按钮中心展开并完整收回`() {
        for (center in listOf(Offset(58f, 23f), Offset(86f, 22f))) {
            for (width in listOf(262f, 354f)) {
                val size = Size(width, 46f)
                val frames = (0..20).map { searchMorphBounds(center, 34f, size, it / 20f) }
                assertEquals(center, frames.first().center)
                assertEquals(Size(34f, 34f), frames.first().size)
                assertEquals(Offset.Zero, frames.last().topLeft)
                assertEquals(size, frames.last().size)
                assertTrue(frames.zipWithNext().all { (small, large) ->
                    small.left >= large.left && small.right <= large.right &&
                        small.top >= large.top && small.bottom <= large.bottom
                })
            }
        }
    }
}
