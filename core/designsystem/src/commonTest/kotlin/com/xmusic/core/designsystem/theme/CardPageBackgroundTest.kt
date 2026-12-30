package com.xmusic.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import com.xmusic.core.model.ThemePreset
import kotlin.test.Test
import kotlin.test.assertEquals

class CardPageBackgroundTest {
    @Test
    fun 同色背景按明暗模式拉开差距() {
        assertEquals(Color(0xFFEBEBEB), cardPageBackground(Color.White, Color.White, false))
        val dark = Color(0xFF222222)
        assertEquals(Color(0xFF111111), cardPageBackground(dark, dark, true))
    }

    @Test
    fun 预设色板已有足够明度差() {
        for (preset in ThemePreset.entries) {
            for (dark in listOf(false, true)) {
                val scheme = xMusicPresetColorScheme(preset = preset, darkTheme = dark)
                assertEquals(scheme.background, cardPageBackground(scheme.background, scheme.surface, dark))
            }
        }
    }

    @Test
    fun 保留纯黑与反向配色() {
        assertEquals(Color.Black, cardPageBackground(Color.Black, Color.Black, true))
        assertEquals(Color.White, cardPageBackground(Color.White, Color.LightGray, false))
    }
}
