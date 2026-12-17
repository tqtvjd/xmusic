package com.xmusic.feature.player

import com.xmusic.core.model.PlaybackStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlaybackLoadingSpinnerPolicyTest {

    @Test
    fun `转圈显示期间圆形歌曲进度条应强制为0`() {
        assertEquals(
            0f,
            PlaybackLoadingSpinnerPolicy.resolveMiniRingProgress(
                positionMs = 60_000L,
                durationMs = 200_000L,
                showLoadingSpinner = true
            )
        )
        assertEquals(
            0.3f,
            PlaybackLoadingSpinnerPolicy.resolveMiniRingProgress(
                positionMs = 60_000L,
                durationMs = 200_000L,
                showLoadingSpinner = false
            )
        )
    }

    @Test
    fun `最小驻留剩余时间与错误空闲立即清除应符合策略`() {
        assertEquals(350L, PlaybackLoadingSpinnerPolicy.remainingMinVisibleMs(shownAtMs = 1_000L, nowMs = 1_100L))
        assertEquals(0L, PlaybackLoadingSpinnerPolicy.remainingMinVisibleMs(shownAtMs = 1_000L, nowMs = 1_500L))
        assertTrue(PlaybackLoadingSpinnerPolicy.shouldClearImmediately(PlaybackStatus.ERROR, hasTrack = true))
        assertTrue(PlaybackLoadingSpinnerPolicy.shouldClearImmediately(PlaybackStatus.IDLE, hasTrack = true))
        assertTrue(PlaybackLoadingSpinnerPolicy.shouldClearImmediately(PlaybackStatus.LOADING, hasTrack = false))
        assertFalse(PlaybackLoadingSpinnerPolicy.shouldClearImmediately(PlaybackStatus.PLAYING, hasTrack = true))
    }
}
