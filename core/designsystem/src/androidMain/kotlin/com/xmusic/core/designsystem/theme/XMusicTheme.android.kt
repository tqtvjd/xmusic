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
        // 保留系统取色的色相，按实际卡片颜色校正页面底色。
        // 同时将系统实色 outline/outlineVariant 对齐预设主题的柔和半透明色阶，避免动态取色下分隔线过深。
        val surface = if (darkTheme) scheme.surfaceContainerLow else scheme.surfaceContainerLowest
        val background = if (darkTheme) scheme.background else scheme.surfaceContainerLow
        scheme.copy(
            surface = surface,
            background = cardPageBackground(background, surface, darkTheme),
            outline = scheme.onSurface.copy(alpha = if (darkTheme) 0.20f else 0.16f),
            outlineVariant = scheme.onSurface.copy(alpha = if (darkTheme) 0.09f else 0.08f)
        )
    } else {
        xMusicPresetColorScheme(preset = themePreset, darkTheme = darkTheme)
    }
}
