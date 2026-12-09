package com.xmusic.core.designsystem.theme

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.xmusic.core.model.ThemePreset

/**
 * Android 12 (API 31) 及以上在开启动态取色时使用系统壁纸取色，否则使用精调流媒体预设色板。
 */
@Composable
actual fun platformColorScheme(
    darkTheme: Boolean,
    dynamicColor: Boolean,
    themePreset: ThemePreset
): ColorScheme {
    return if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        xMusicPresetColorScheme(preset = themePreset, darkTheme = darkTheme)
    }
}
