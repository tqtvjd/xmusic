package com.xmusic.core.player

import androidx.media3.common.Player
import com.xmusic.core.model.PlaybackStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MediaItemTransitionTest {
    @Test
    fun `缓冲保留同曲进度但真实循环与主动定位允许归零`() {
        val previous = PlayerEngineState(mediaId = "a", positionMs = 116_000L)
        val buffering = PlaybackStatus.BUFFERING
        assertEquals(116_000L, previous.resolvePosition(buffering, "a", 0L, false))
        assertEquals(0L, previous.resolvePosition(buffering, "a", 0L, true))
        assertEquals(0L, previous.resolvePosition(buffering, "b", 0L, false))
        assertEquals(135L, previous.resolvePosition(buffering, "a", 135L, true))
    }

    @Test
    fun `单曲循环以窗口索引区分同曲通知和实际推进`() {
        for (reason in listOf(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO, Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)) {
            assertFalse(isPreloadedTransition(reason, 0, "a", "a", "a"))
            assertTrue(isPreloadedTransition(reason, 1, "a", "a", "a"))
        }
    }

    @Test
    fun `同曲定位和列表更新不能冒充手动切歌`() {
        val seek = Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
        assertFalse(isPreloadedTransition(seek, 0, "a", "a", "a"))
        assertFalse(isPreloadedTransition(seek, 1, "b", "b", "a"))
        assertFalse(isPreloadedTransition(seek, 1, "b", "a", "a"))
        assertFalse(isPreloadedTransition(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED, 1, "b", "b", "b"))
        assertTrue(isPreloadedTransition(seek, 1, "b", "b", "b"))
        assertTrue(isPreloadedTransition(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO, 1, "b", "b", "a"))
    }
}
