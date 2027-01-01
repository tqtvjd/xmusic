package com.xmusic.core.model

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class DesktopLyricPreferencesTest {
    @Test
    fun 旧配置默认保留手选颜色() {
        val prefs = Json.decodeFromString<DesktopLyricPreferences>("{}")
        assertFalse(prefs.followCover)
        assertEquals(prefs.highlightColorArgb, prefs.effectiveHighlight(0xff112233L))
    }

    @Test
    fun 跟随时优先使用封面且不覆盖预设色() {
        val manual = DesktopLyricPreferences.COLOR_MINT_ARGB
        val prefs = DesktopLyricPreferences(highlightColorArgb = manual, followCover = true)
        val accent = 0xffabcdefL
        assertEquals(accent, prefs.effectiveHighlight(accent))
        assertEquals(manual, prefs.effectiveHighlight(null))
        assertEquals(manual, prefs.copy(followCover = false).effectiveHighlight(accent))
    }
}
