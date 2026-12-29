package com.xmusic.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.xmusic.core.model.ThemeMode

/**
 * 底部导航 Dock、迷你播放胶囊与精简展开控制面板的配色令牌（对应 H5 `player-template.css`）。
 */
@Immutable
data class XMusicDockTokens(
    val surface: Color,
    val tint: Color,
    val ink: Color,
    val secondaryInk: Color,
    val accent: Color,
    val line: Color,
    val shadow: Color,
    val highlight: Color,
    val panelSurface: Color,
    val miniInk: Color,
    val miniSecondaryInk: Color,
    val miniAccent: Color,
    val miniBorder: Color
)

/**
 * 解析当前主题模式下（light / dark / amoled）的底部 Dock 配色令牌，支持任意字段缺省安全回退。
 */
fun resolveDockTokens(
    skin: FestivalSkin?,
    colors: ColorScheme,
    derivedAccent: Color? = null,
    isDark: Boolean = colors.background == Color.Black || colors.background.luminance() < 0.5f,
    isAmoled: Boolean = colors.background == Color.Black
): XMusicDockTokens {

    fun dockPaletteColor(role: String): Color? = when {
        isAmoled -> skin?.paletteColorOrNull("amoled", role)
            ?: skin?.paletteColorOrNull("dark", role)
        isDark -> skin?.paletteColorOrNull("dark", role)
        else -> skin?.paletteColorOrNull("light", role)
    }

    val accent = dockPaletteColor("dockAccent") ?: colors.primary
    val ink = dockPaletteColor("dockInk") ?: colors.onSurface
    val secondaryInk = dockPaletteColor("dockSecondaryInk") ?: ink.copy(alpha = 0.75f)
    val surface = dockPaletteColor("dockSurface") ?: colors.surface.copy(alpha = 0.89f)
    val tint = dockPaletteColor("dockTint") ?: accent.copy(alpha = 0.05f)
    val line = dockPaletteColor("dockLine") ?: ink.copy(alpha = 0.12f)
    val shadow = dockPaletteColor("dockShadow") ?: Color(0x20171427)
    val highlight = dockPaletteColor("dockHighlight") ?: Color(0x55FFFFFF)
    val panelSurface = dockPaletteColor("dockPanelSurface") ?: surface

    val hasPlayerPalette = skin.usesCoverPalette("miniPlayer")
    val miniInk = skin?.colorOrNull("miniPlayer.foreground")
        ?: if (hasPlayerPalette) Color.White else skin?.colorOrNull("player.foreground") ?: Color.White
    val miniSecondaryInk = skin?.colorOrNull("miniPlayer.secondary")
        ?: miniInk.copy(alpha = if (hasPlayerPalette) .81f else .82f)
    val miniAccent = skin?.colorOrNull("miniPlayer.progressColor")
        ?: derivedAccent
        ?: accent
    val miniBorder = skin?.colorOrNull("miniPlayer.borderColor")
        ?: if (hasPlayerPalette) Color.White.copy(alpha = 0.16f) else highlight

    return XMusicDockTokens(
        surface = surface,
        tint = tint,
        ink = ink,
        secondaryInk = secondaryInk,
        accent = accent,
        line = line,
        shadow = shadow,
        highlight = highlight,
        panelSurface = panelSurface,
        miniInk = miniInk,
        miniSecondaryInk = miniSecondaryInk,
        miniAccent = miniAccent,
        miniBorder = miniBorder
    )
}

/**
 * 记忆化读取当前皮肤与深浅色模式下的底部 Dock 配色令牌。
 */
@Composable
fun rememberDockTokens(derivedAccent: Color? = null): XMusicDockTokens {
    val skin = LocalFestivalSkin.current
    val colors = MaterialTheme.colorScheme
    val isDark = LocalXMusicEffectiveDark.current
    val isAmoled = LocalXMusicThemeMode.current == ThemeMode.AMOLED
    return remember(skin, colors, derivedAccent, isDark, isAmoled) {
        resolveDockTokens(skin, colors, derivedAccent, isDark = isDark, isAmoled = isAmoled)
    }
}
