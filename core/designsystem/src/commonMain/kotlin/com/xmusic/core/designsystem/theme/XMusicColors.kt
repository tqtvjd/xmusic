package com.xmusic.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import com.xmusic.core.model.ThemePreset

/**
 * 6 套主流主题色的预览代表色（用于设置页色块展示）。
 */
fun ThemePreset.swatchColor(): Color = when (this) {
    ThemePreset.CORAL -> Color(0xFFFA2D48)
    ThemePreset.BLUE -> Color(0xFF007AFF)
    ThemePreset.EMERALD -> Color(0xFF10B981)
    ThemePreset.VIOLET -> Color(0xFF7C3AED)
    ThemePreset.AMBER -> Color(0xFFF97316)
    ThemePreset.MONOCHROME -> Color(0xFF18181B)
}

private data class AccentPalette(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color
)

private fun accentPalette(preset: ThemePreset, darkTheme: Boolean): AccentPalette {
    return if (!darkTheme) {
        when (preset) {
            ThemePreset.CORAL -> AccentPalette(
                primary = Color(0xFFFA2D48),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFFFE4E8),
                onPrimaryContainer = Color(0xFF8C0D22)
            )
            ThemePreset.BLUE -> AccentPalette(
                primary = Color(0xFF007AFF),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFE1F0FF),
                onPrimaryContainer = Color(0xFF003A75)
            )
            ThemePreset.EMERALD -> AccentPalette(
                primary = Color(0xFF10B981),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFD1FAE5),
                onPrimaryContainer = Color(0xFF065F46)
            )
            ThemePreset.VIOLET -> AccentPalette(
                primary = Color(0xFF7C3AED),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFEDE9FE),
                onPrimaryContainer = Color(0xFF4C1D95)
            )
            ThemePreset.AMBER -> AccentPalette(
                primary = Color(0xFFF97316),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFFFEDD5),
                onPrimaryContainer = Color(0xFF7C2D12)
            )
            ThemePreset.MONOCHROME -> AccentPalette(
                primary = Color(0xFF18181B),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFE4E4E7),
                onPrimaryContainer = Color(0xFF18181B)
            )
        }
    } else {
        when (preset) {
            ThemePreset.CORAL -> AccentPalette(
                primary = Color(0xFFFF4D67),
                onPrimary = Color(0xFF1A0408),
                primaryContainer = Color(0xFF4A1420),
                onPrimaryContainer = Color(0xFFFFD9DF)
            )
            ThemePreset.BLUE -> AccentPalette(
                primary = Color(0xFF4DA3FF),
                onPrimary = Color(0xFF001D3D),
                primaryContainer = Color(0xFF0A315C),
                onPrimaryContainer = Color(0xFFD1E7FF)
            )
            ThemePreset.EMERALD -> AccentPalette(
                primary = Color(0xFF34D399),
                onPrimary = Color(0xFF022C22),
                primaryContainer = Color(0xFF064E3B),
                onPrimaryContainer = Color(0xFFA7F3D0)
            )
            ThemePreset.VIOLET -> AccentPalette(
                primary = Color(0xFFA78BFA),
                onPrimary = Color(0xFF1E0B4B),
                primaryContainer = Color(0xFF3B1A78),
                onPrimaryContainer = Color(0xFFDDD6FE)
            )
            ThemePreset.AMBER -> AccentPalette(
                primary = Color(0xFFFB923C),
                onPrimary = Color(0xFF2E1004),
                primaryContainer = Color(0xFF5C2109),
                onPrimaryContainer = Color(0xFFFED7AA)
            )
            ThemePreset.MONOCHROME -> AccentPalette(
                primary = Color(0xFFF4F4F5),
                onPrimary = Color(0xFF111215),
                primaryContainer = Color(0xFF2E3038),
                onPrimaryContainer = Color(0xFFF4F4F5)
            )
        }
    }
}

/**
 * 构建 XMusic 精调流媒体品牌 ColorScheme（与 UI_DESIGN_SPEC.md 1.1 & 1.2 100% 一致）。
 */
fun xMusicPresetColorScheme(
    preset: ThemePreset,
    darkTheme: Boolean
): ColorScheme {
    val accent = accentPalette(preset, darkTheme)
    return if (!darkTheme) {
        lightColorScheme(
            primary = accent.primary,
            onPrimary = accent.onPrimary,
            primaryContainer = accent.primaryContainer,
            onPrimaryContainer = accent.onPrimaryContainer,
            secondary = accent.primary,
            onSecondary = accent.onPrimary,
            secondaryContainer = Color(0xFFDFE2EB),
            onSecondaryContainer = Color(0xFF121316),
            background = Color(0xFFF1F2F6),
            onBackground = Color(0xFF121316),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF121316),
            surfaceVariant = Color(0xFFE7E9F0),
            onSurfaceVariant = Color(0xFF646773),
            surfaceContainerLowest = Color(0xFFFFFFFF),
            surfaceContainerLow = Color(0xFFE7E9F0),
            surfaceContainer = Color(0xFFE7E9F0),
            surfaceContainerHigh = Color(0xFFDFE2EB),
            surfaceContainerHighest = Color(0xFFD6DAE6),
            outline = Color(0x28121316),
            outlineVariant = Color(0x14121316),
            error = Color(0xFFD93025),
            onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFDECEA),
            onErrorContainer = Color(0xFF8C1D18)
        )
    } else {
        darkColorScheme(
            primary = accent.primary,
            onPrimary = accent.onPrimary,
            primaryContainer = accent.primaryContainer,
            onPrimaryContainer = accent.onPrimaryContainer,
            secondary = accent.primary,
            onSecondary = accent.onPrimary,
            secondaryContainer = Color(0xFF2C2F38),
            onSecondaryContainer = Color(0xFFF4F5F8),
            background = Color(0xFF111215),
            onBackground = Color(0xFFF4F5F8),
            surface = Color(0xFF1A1B20),
            onSurface = Color(0xFFF4F5F8),
            surfaceVariant = Color(0xFF22242B),
            onSurfaceVariant = Color(0xFF9EA2B0),
            surfaceContainerLowest = Color(0xFF111215),
            surfaceContainerLow = Color(0xFF22242B),
            surfaceContainer = Color(0xFF22242B),
            surfaceContainerHigh = Color(0xFF2C2F38),
            surfaceContainerHighest = Color(0xFF353844),
            outline = Color(0x33FFFFFF),
            outlineVariant = Color(0x17FFFFFF),
            error = Color(0xFFFF6B6B),
            onError = Color(0xFF2B0707),
            errorContainer = Color(0xFF471A1C),
            onErrorContainer = Color(0xFFFFDAD6)
        )
    }
}
