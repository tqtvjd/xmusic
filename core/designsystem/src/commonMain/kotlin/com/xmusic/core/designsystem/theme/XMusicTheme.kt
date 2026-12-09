package com.xmusic.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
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
 * XMusic 全局主题，支持系统动态取色与 6 套主流主题色切换。
 */
@Composable
fun XMusicTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    themePreset: ThemePreset = ThemePreset.CORAL,
    content: @Composable () -> Unit
) {
    val colorScheme = platformColorScheme(
        darkTheme = darkTheme,
        dynamicColor = dynamicColor,
        themePreset = themePreset
    )

    MaterialTheme(
        colorScheme = colorScheme,
        typography = XMusicTypography,
        content = content
    )
}
