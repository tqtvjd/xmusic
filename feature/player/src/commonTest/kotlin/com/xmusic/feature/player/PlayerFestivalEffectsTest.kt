package com.xmusic.feature.player

import com.xmusic.core.model.DisplayPreferences
import com.xmusic.core.model.MiniPlayerTexture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlayerFestivalEffectsTest {

    @Test
    fun 金色律动空间避让权重在水平最大而在上下极点收缩() {
        assertEquals(1.0f, computePulseRoomFactor(0f), 1e-5f)
        assertEquals(0.1f, computePulseRoomFactor(1f), 1e-5f)
        assertEquals(0.1f, computePulseRoomFactor(-1f), 1e-5f)
        assertTrue(computePulseRoomFactor(0.5f) > 0.9f)
    }

    @Test
    fun 金色律动144采样查找表长度与数值范围正确() {
        assertEquals(GOLDEN_PULSE_SAMPLES, GoldenPulseSamples.unitX.size)
        assertEquals(GOLDEN_PULSE_SAMPLES, GoldenPulseSamples.unitY.size)
        assertEquals(GOLDEN_PULSE_SAMPLES, GoldenPulseSamples.room.size)
        assertEquals(GOLDEN_PULSE_SAMPLES, GoldenPulseSamples.angle.size)
        assertTrue(GoldenPulseSamples.unitX.all { it in -1f..1f })
        assertTrue(GoldenPulseSamples.unitY.all { it in -1f..1f })
        assertTrue(GoldenPulseSamples.room.all { it in 0.05f..1f })
    }

    @Test
    fun 迷你播放器材质折叠衰减与偏好默认值正确() {
        assertEquals(1f, computeMiniTextureFoldAlpha(0f), 1e-5f)
        assertEquals(0.52f, computeMiniTextureFoldAlpha(0.16f), 1e-4f)
        assertEquals(0f, computeMiniTextureFoldAlpha(0.34f), 1e-5f)
        assertEquals(0f, computeMiniTextureFoldAlpha(1f), 1e-5f)

        val defaults = DisplayPreferences()
        assertEquals(MiniPlayerTexture.PLAIN, defaults.miniPlayerTexture)
        assertFalse(defaults.miniFloatingNotes)
    }
}
