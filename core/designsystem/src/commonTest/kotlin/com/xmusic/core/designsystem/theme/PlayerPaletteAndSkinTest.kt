package com.xmusic.core.designsystem.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.xmusic.core.model.PlayerPalettePolicy
import com.xmusic.core.model.PlayerPaletteWeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlayerPaletteAndSkinTest {
    @Test
    fun 所有封面高亮色量化后与白色未唱字保持对比() {
        for (hue in 0 until 360 step 10) {
            for (saturation in listOf(0.0, .1, .19, .2, .5, .9, 1.0)) {
                for (lightness in listOf(.02, .3, .5, .8, .98)) {
                    val main = HslColor(hue.toDouble(), saturation, lightness)
                    val color = Color(desktopLyricAccent(CoverSample(main, main)).toArgb())
                    assertTrue(1.05 / (color.luminance() + .05) >= 3.0, main.toString())
                    if (saturation == 0.0) assertTrue(color.blue > color.red)
                }
            }
        }
    }

    @Test
    fun 鲜艳封面保留紫色和橙色色相() {
        val purple = HslColor(273.0, .47, .28)
        val orange = HslColor(31.0, .51, .34)
        val cool = desktopLyricAccent(CoverSample(purple, purple))
        val warm = desktopLyricAccent(CoverSample(orange, orange))
        assertTrue(cool.blue > cool.red && cool.red > cool.green)
        assertTrue(warm.red > warm.green && warm.green > warm.blue)
    }

    @Test
    fun 默认主题随封面变化且各背景均受亮度限制() {
        val skin: FestivalSkin? = null
        assertTrue(skin.usesCoverPalette("miniPlayer") && skin.usesCoverPalette("player"))
        val red = derivePlayerPalette(sampleCoverRgba(byteArrayOf(-1, 0, 0, -1)))
        val blue = derivePlayerPalette(sampleCoverRgba(byteArrayOf(0, 0, -1, -1)))
        assertTrue(red.mini != blue.mini && red.top != blue.top)
        for (i in 0..360 step 5) {
            val color = HslColor(i.toDouble(), .95, .62)
            val palette = derivePlayerPalette(CoverSample(color, color))
            assertTrue(palette.mini.luminance() <= .07f && palette.miniEnd.luminance() <= .038f)
            assertTrue(palette.top.luminance() <= .082f && palette.bottom.luminance() <= .02f)
            assertTrue(palette.accent.luminance() >= .68f)
        }
    }

    @Test
    fun 旧材质逐端保留且显式策略优先() {
        val legacy = FestivalSkin("old", "旧皮肤", "", materials = mapOf("player" to SolidColor(Color.Black)))
        assertTrue(!legacy.usesCoverPalette("player") && legacy.usesCoverPalette("miniPlayer"))
        val mini = FestivalSkin("mini", "旧迷你条", "", materials = mapOf("miniPlayer" to SolidColor(Color.Black)))
        assertTrue(mini.usesCoverPalette("player") && !mini.usesCoverPalette("miniPlayer"))
        val fixed = PlayerPalettePolicy(mode = "fixed", baseColor = "#315692")
        val skin = FestivalSkin(
            "fixed", "固定色", "", materials = mapOf("player" to SolidColor(Color.Black)),
            hasPlayerPalette = true, playerPalette = fixed
        )
        assertTrue(skin.usesCoverPalette("player"))
        assertEquals(derivePlayerPalette(null, fixed), derivePlayerPalette(sampleCoverRgba(byteArrayOf(-1, 0, 0, -1)), fixed))
    }


    @Test
    fun 空图与透明像素采样返回空且自适应取色安全兜底() {
        assertNull(sampleCoverRgba(ByteArray(0)))
        val transparent = ByteArray(16) { 0 }
        assertNull(sampleCoverRgba(transparent))

        val palette = derivePlayerPalette(null, PlayerPalettePolicy())
        assertTrue(palette.top.red in 0f..1f)
        assertTrue(palette.accent.red >= 0f)
    }

    @Test
    fun 融合模式保留主题主色调并保证强调色亮度() {
        // 构造纯蓝色采样像素
        val bluePixels = ByteArray(32 * 32 * 4)
        for (i in 0 until 32 * 32) {
            bluePixels[i * 4] = 0x10
            bluePixels[i * 4 + 1] = 0x40
            bluePixels[i * 4 + 2] = 0xC0.toByte()
            bluePixels[i * 4 + 3] = 0xFF.toByte()
        }
        val sample = sampleCoverRgba(bluePixels)
        assertNotNull(sample)

        val blended = derivePlayerPalette(
            sample = sample,
            policy = PlayerPalettePolicy(
                mode = "blended",
                baseColor = "#850F1C",
                accentColor = "#FFD889",
                themeWeight = PlayerPaletteWeight(mini = 0.8, fullscreen = 0.6)
            )
        )
        // 红通道应高于蓝通道（保留春节主色基调）
        assertTrue(blended.top.red > blended.top.blue)
        assertTrue(blended.mini.red > blended.mini.blue)
    }

    @Test
    fun 纯配色皮肤缺省材质与组件色时不崩溃并自动计算onPrimary() {
        val pureSkin = FestivalSkin(
            id = "pure",
            name = "纯色",
            description = "测试",
            palettes = mapOf(
                "light" to mapOf("primary" to Color(0xFFFFEB3B)), // 高亮黄，onPrimary 应自动选深色
                "dark" to mapOf("primary" to Color(0xFF850F1C))   // 暗红，onPrimary 应自动选白色
            )
        )

        val light = pureSkin.scheme(lightColorScheme(), dark = false, black = false)
        assertEquals(Color(0xFF1F1214), light.onPrimary)
        assertNull(pureSkin.brushOrNull("header"))
        assertNull(pureSkin.colorOrNull("player.accent"))

        val dark = pureSkin.scheme(darkColorScheme(), dark = true, black = false)
        assertEquals(Color.White, dark.onPrimary)
    }

    @Test
    fun 负数色相与黄金像素采样结果在合理范围且稳定() {
        val negativeSample = CoverSample(
            main = HslColor(-400.0, 0.65, 0.42),
            secondary = HslColor(-30.0, 0.7, 0.5)
        )
        val derived = derivePlayerPalette(negativeSample, PlayerPalettePolicy(mode = "adaptive"))
        assertTrue(derived.top.red in 0f..1f)
        assertTrue(derived.top.green in 0f..1f)
        assertTrue(derived.top.blue in 0f..1f)
        assertTrue(derived.accent.red in 0f..1f)
    }

    @Test
    fun 底部Dock配色令牌支持浅色深色纯黑及缺省字段安全回退() {
        val lightDock = Color(0xFFFAF2EB)
        val darkDock = Color(0xF22E171C)
        val amoledDock = Color(0xFA100B0C)
        val lightInk = Color(0xFF501823)
        val darkInk = Color(0xFFFFF3E3)
        val lightAccent = Color(0xFFAC1021)
        val darkAccent = Color(0xFFFFD992)

        val skin = FestivalSkin(
            id = "spring",
            name = "新春版",
            description = "测试",
            palettes = mapOf(
                "light" to mapOf(
                    "dockSurface" to lightDock,
                    "dockInk" to lightInk,
                    "dockAccent" to lightAccent
                ),
                "dark" to mapOf(
                    "dockSurface" to darkDock,
                    "dockInk" to darkInk,
                    "dockAccent" to darkAccent
                ),
                "amoled" to mapOf(
                    "dockSurface" to amoledDock
                )
            ),
            components = mapOf(
                "miniPlayer.foreground" to Color(0xFFFFF9F1),
                "miniPlayer.progressColor" to Color(0xFFFFDA88)
            )
        )

        val lightTokens = resolveDockTokens(skin, lightColorScheme(background = Color.White))
        assertEquals(lightDock, lightTokens.surface)
        assertEquals(lightInk, lightTokens.ink)
        assertEquals(lightAccent, lightTokens.accent)
        assertEquals(Color(0xFFFFF9F1), lightTokens.miniInk)
        assertEquals(Color(0xFFFFDA88), lightTokens.miniAccent)

        val darkTokens = resolveDockTokens(skin, darkColorScheme(background = Color(0xFF160D10)))
        assertEquals(darkDock, darkTokens.surface)
        assertEquals(darkInk, darkTokens.ink)
        assertEquals(darkAccent, darkTokens.accent)

        // 纯黑模式应优先使用 amoled.dockSurface，未覆写字段回退到 dark
        val amoledTokens = resolveDockTokens(skin, darkColorScheme(background = Color.Black))
        assertEquals(amoledDock, amoledTokens.surface)
        assertEquals(darkInk, amoledTokens.ink)
        assertEquals(darkAccent, amoledTokens.accent)

        // 默认导航沿用应用颜色，播放条始终搭配深色取色背景
        val fallbackScheme = lightColorScheme()
        val fallbackTokens = resolveDockTokens(null, fallbackScheme)
        assertEquals(fallbackScheme.primary, fallbackTokens.accent)
        assertEquals(fallbackScheme.onSurface, fallbackTokens.ink)
        assertEquals(Color.White, fallbackTokens.miniInk)
        assertEquals(fallbackScheme.primary, fallbackTokens.miniAccent)

        // 启用动态取色（hasPlayerPalette）但缺省 miniPlayer.* 时，浅色模式下也应强制使用白色前景与动态强调色
        val paletteOnlySkin = FestivalSkin(
            id = "palette-only",
            name = "纯取色",
            description = "测试",
            hasPlayerPalette = true,
            palettes = mapOf("light" to mapOf("dockInk" to Color(0xFF221111)))
        )
        val derivedAccent = Color(0xFFFFD889)
        val paletteTokens = resolveDockTokens(paletteOnlySkin, fallbackScheme, derivedAccent)
        assertEquals(Color.White, paletteTokens.miniInk)
        assertEquals(derivedAccent, paletteTokens.miniAccent)
    }
}
