package com.xmusic.feature.player

import kotlin.test.Test
import kotlin.test.assertEquals

class MiniNoteFrameTest {
    @Test
    fun 音符四个关键帧连续且最终完全消失() {
        fun alpha(t: Float) = noteFrame(t, 0f, .7f, .55f, 0f)
        assertEquals(0f, alpha(0f))
        assertEquals(.7f, alpha(1f))
        assertEquals(.625f, alpha(1.5f), .0001f)
        assertEquals(.55f, alpha(2f))
        assertEquals(0f, alpha(3f))
    }
}
