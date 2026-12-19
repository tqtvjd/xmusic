package com.xmusic.core.player

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PendingPlayIntentTest {
    private val both = PlaybackActions(previous = true, next = true, toggle = false)

    @Test
    fun `仅对已验证的系统和可切歌的已装载队列延后播放意图`() {
        assertFalse(pendingPlayWhenReady("PLW110", 37, true, both, false))
        assertFalse(pendingPlayWhenReady("PLW110", 37, true, both.copy(next = false), false))
        assertTrue(pendingPlayWhenReady("PLW110", 37, false, both, false))
        assertTrue(pendingPlayWhenReady("PLW110", 37, true, PlaybackActions(false, false, false), false))
        assertTrue(pendingPlayWhenReady("PLW110", 36, true, both, false))
        assertTrue(pendingPlayWhenReady("其他机型", 37, true, both, false))
    }

    @Test
    fun `失败投影不自动起播`() {
        assertFalse(pendingPlayWhenReady("PLW110", 37, false, both, true))
        assertFalse(pendingPlayWhenReady("其他机型", 37, true, both, true))
    }
}
