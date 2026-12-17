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
        val scheme = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        // 系统取色的背景和表面通常同色，给无描边卡片留出一档明度差；
        // 同时将系统实色 outline/outlineVariant 对齐预设主题的柔和半透明色阶，避免动态取色下分隔线过深。
        scheme.copy(
            surface = if (darkTheme) scheme.surfaceContainerLow else scheme.surfaceContainerLowest,
            background = if (darkTheme) scheme.background else scheme.surfaceContainerLow,
            outline = scheme.onSurface.copy(alpha = if (darkTheme) 0.20f else 0.16f),
            outlineVariant = scheme.onSurface.copy(alpha = if (darkTheme) 0.09f else 0.08f)
        )
    } else {
        xMusicPresetColorScheme(preset = themePreset, darkTheme = darkTheme)
    }
}
