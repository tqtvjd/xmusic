package com.xmusic.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.xmusic.core.model.ThemeMode
import com.xmusic.core.model.ThemePreset

/**
 * 获取当前平台配色方案；不支持动态取色或关闭动态取色时回退至指定主题色板。
 */
@Composable
expect fun platformColorScheme(
    darkTheme: Boolean,
    dynamicColor: Boolean,
    themePreset: ThemePreset
): ColorScheme

/**
 * XMusic 全局主题，支持外观模式（跟随系统 / 浅色 / 深色 / 纯黑 AMOLED）、系统动态取色与 6 套主流主题色切换。
 */
@Composable
fun XMusicTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    themePreset: ThemePreset = ThemePreset.CORAL,
    content: @Composable () -> Unit
) {
    val effectiveDark = when (themeMode) {
        ThemeMode.SYSTEM -> darkTheme
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
    }
    val baseScheme = platformColorScheme(
        darkTheme = effectiveDark,
        dynamicColor = dynamicColor,
        themePreset = themePreset
    )
    val colorScheme = if (themeMode == ThemeMode.AMOLED) {
        baseScheme.copy(
            background = Color(0xFF000000),
            surface = Color(0xFF0A0B0D),
            surfaceContainerLowest = Color(0xFF000000),
            surfaceContainerLow = Color(0xFF0A0B0D),
            surfaceContainer = Color(0xFF14161A),
            surfaceContainerHigh = Color(0xFF1E2128),
            surfaceContainerHighest = Color(0xFF282B34)
        )
    } else {
        baseScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = XMusicTypography,
        content = content
    )
}
