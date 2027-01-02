package com.xmusic.feature.player

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 锁定全屏播放页「剩余时长」口径：剩余按秒向上取整、已播向下取整，两者相加恒等于总时长。
 */
class RemainingTimeFormatTest {

    @Test
    fun `整秒时长按显示总时长相减`() {
        assertEquals("-02:41", formatRemainingTimeMs(durationMs = 269_000L, positionMs = 108_000L))
    }

    @Test
    fun `亚秒位置不会退化为剩余零秒`() {
        // 已播显示 04:28，剩余必须是 00:01，而不是 00:00。
        assertEquals("04:28", formatTimeMs(268_500L))
        assertEquals("-00:01", formatRemainingTimeMs(durationMs = 269_000L, positionMs = 268_500L))
    }

    @Test
    fun `播放到末尾显示负零`() {
        assertEquals("-00:00", formatRemainingTimeMs(durationMs = 269_000L, positionMs = 269_000L))
        assertEquals("-00:00", formatRemainingTimeMs(durationMs = 269_000L, positionMs = 300_000L))
    }

    @Test
    fun `超过一小时的时长按分钟累加`() {
        assertEquals("-100:00", formatRemainingTimeMs(durationMs = 6_000_000L, positionMs = 0L))
    }

    @Test
    fun `已播加剩余恒等于显示总时长`() {
        val cases = listOf(
            269_000L to 108_000L,
            269_000L to 268_500L,
            269_400L to 0L,
            3_723_400L to 3_722_600L,
            6_000_000L to 5_999_999L
        )
        for ((durationMs, positionMs) in cases) {
            val totalSec = (durationMs / 1_000L).coerceAtLeast(0L)
            val elapsedSec = (positionMs / 1_000L).coerceIn(0L, totalSec)
            val remainingSec = remainingTimeMs(durationMs, positionMs) / 1_000L
            assertEquals(totalSec, elapsedSec + remainingSec, "duration=$durationMs position=$positionMs")
        }
    }
}
