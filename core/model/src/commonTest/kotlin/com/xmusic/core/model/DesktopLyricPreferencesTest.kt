package com.xmusic.core.model

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopLyricPreferencesTest {
    @Test
    fun 旧版外观配置升级后保留手选色和字号且关闭动画可持久化() {
        val color = DesktopLyricPreferences.COLOR_VIOLET_ARGB
        val old = """{"desktopLyric":{"highlightColorArgb":$color,"fontSizeSp":22,"doubleLine":false}}"""
        val display = Json.decodeFromString<DisplayPreferences>(old)
        val lyric = display.desktopLyric
        assertEquals(color, lyric.effectiveHighlight(DesktopLyricPreferences.COLOR_MINT_ARGB))
        assertEquals(22, lyric.fontSizeSp)
        assertFalse(lyric.doubleLine)
        assertFalse(lyric.followCover)
        assertTrue(lyric.switchAnimation)

        val updated = display.copy(desktopLyric = lyric.copy(switchAnimation = false, followCover = true))
        val saved = Json.encodeToString(DisplayPreferences.serializer(), updated)
        val restored = Json.decodeFromString<DisplayPreferences>(saved)
        assertEquals(updated, restored)
        assertEquals(color, restored.desktopLyric.effectiveHighlight(null))
    }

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
