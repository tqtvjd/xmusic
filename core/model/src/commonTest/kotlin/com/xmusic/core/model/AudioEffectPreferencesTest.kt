package com.xmusic.core.model

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AudioEffectPreferencesTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun 旧版PlaybackPreferences缺少audioEffects字段时平滑回退默认值() {
        val legacyJson = """{"autoPlayOnLaunch":true,"audioOffload":true}"""
        val decoded = json.decodeFromString(PlaybackPreferences.serializer(), legacyJson)
        assertTrue(decoded.autoPlayOnLaunch)
        assertTrue(decoded.audioOffload)
        assertFalse(decoded.audioEffects.isAnyEnabled)
        assertFalse(decoded.audioEffects.requiresSoftwareAudioPath)
        assertEquals(0, decoded.audioEffects.normalizedCrossfadeSeconds)
        assertEquals("均衡器、响度均衡与切歌渐入渐出", decoded.audioEffects.summaryText())
    }

    @Test
    fun 频段增益越界或缺失时安全钳制并补齐5段() {
        val prefs = AudioEffectPreferences(
            equalizerEnabled = true,
            preset = EqualizerPreset.CUSTOM,
            bandLevelsDb = listOf(-30f, Float.NaN, 18f)
        )
        assertEquals(listOf(-12f, 0f, 12f, 0f, 0f), prefs.normalizedBandLevelsDb())
        assertTrue(prefs.isAnyEnabled)
        assertTrue(prefs.requiresSoftwareAudioPath)
    }

    @Test
    fun 仅开启切歌渐入渐出时不阻断省电硬解且摘要准确() {
        val prefs = AudioEffectPreferences(
            equalizerEnabled = false,
            loudnessEnabled = false,
            crossfadeSeconds = 4
        )
        assertTrue(prefs.isAnyEnabled)
        assertFalse(prefs.requiresSoftwareAudioPath)
        assertEquals("渐入渐出 4s", prefs.summaryText())
    }

    @Test
    fun 多项音效同时开启时摘要按序拼接() {
        val prefs = AudioEffectPreferences(
            equalizerEnabled = true,
            preset = EqualizerPreset.BASS,
            loudnessEnabled = true,
            loudnessLevel = LoudnessLevel.STRONG,
            crossfadeSeconds = 6
        )
        assertTrue(prefs.requiresSoftwareAudioPath)
        assertEquals("均衡器 · 重低音 · 响度 +6 dB · 渐入渐出 6s", prefs.summaryText())
    }
}
