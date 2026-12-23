package com.xmusic.core.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AudioEffectsCurveTest {

    @Test
    fun 精确命中5段中心频率时返回原值() {
        val curve = listOf(4.5f, 2.0f, -1.0f, 2.5f, 4.0f)
        assertEquals(4.5f, AndroidAudioEffectsController.interpolateFiveBandDb(curve, 60), 0.001f)
        assertEquals(2.0f, AndroidAudioEffectsController.interpolateFiveBandDb(curve, 230), 0.001f)
        assertEquals(-1.0f, AndroidAudioEffectsController.interpolateFiveBandDb(curve, 910), 0.001f)
        assertEquals(2.5f, AndroidAudioEffectsController.interpolateFiveBandDb(curve, 3600), 0.001f)
        assertEquals(4.0f, AndroidAudioEffectsController.interpolateFiveBandDb(curve, 14000), 0.001f)
    }

    @Test
    fun 超出最低与最高中心频率时保持端点值() {
        val curve = listOf(6.0f, 3.0f, 0.0f, -2.0f, 1.5f)
        assertEquals(6.0f, AndroidAudioEffectsController.interpolateFiveBandDb(curve, 30), 0.001f)
        assertEquals(1.5f, AndroidAudioEffectsController.interpolateFiveBandDb(curve, 18000), 0.001f)
    }

    @Test
    fun 处于两段中心频率之间时按对数频率轴单调插值() {
        val curve = listOf(0.0f, 4.0f, 0.0f, 0.0f, 0.0f)
        val mid = AndroidAudioEffectsController.interpolateFiveBandDb(curve, 120)
        assertTrue(mid in 1.8f..2.4f, "120Hz 位于 60Hz 与 230Hz 对数中点附近，期望约 2.0dB，实际 $mid")
    }
}
