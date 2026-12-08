package com.xmusic.app.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val FallbackLightColorScheme = lightColorScheme()
private val FallbackDarkColorScheme = darkColorScheme()

/**
 * 获取当前平台配色方案；不支持动态取色的平台回退到标准 Material 3 配色。
 */
@Composable
expect fun platformColorScheme(
    darkTheme: Boolean,
    dynamicColor: Boolean
): ColorScheme

/**
 * XMusic 全局主题，默认开启 Material 3 动态取色。
 */
@Composable
fun XMusicTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = platformColorScheme(
        darkTheme = darkTheme,
        dynamicColor = dynamicColor
    )

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}

internal fun fallbackColorScheme(darkTheme: Boolean): ColorScheme {
    return if (darkTheme) FallbackDarkColorScheme else FallbackLightColorScheme
}
