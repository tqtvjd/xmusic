package com.xmusic.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * 首页主视觉场景色板（对应 H5 `scene.css`）。
 */
@Immutable
data class XMusicSceneTokens(
    val start: Color,
    val end: Color,
    val heroBrush: Brush,
    val onHero: Color,
    val highlight: Color,
    val stroke: Color
)

/**
 * 记忆化计算当前主题场景色板，优先使用皮肤包 `components.scene`，缺省从 Material 主题派生。
 */
@Composable
fun rememberSceneTokens(): XMusicSceneTokens {
    val skin = LocalFestivalSkin.current
    val colors = MaterialTheme.colorScheme
    return remember(skin, colors.surface, colors.primary, colors.onSurface) {
        val start = skin?.colorOrNull("scene.start") ?: lerp(colors.surface, colors.primary, 0.04f)
        val end = skin?.colorOrNull("scene.end") ?: lerp(colors.surface, colors.primary, 0.15f)
        val onHero = skin?.colorOrNull("scene.foreground") ?: colors.onSurface
        val highlight = skin?.colorOrNull("scene.highlight") ?: lerp(colors.onSurface, colors.primary, 0.58f)
        val stroke = colors.onSurface.copy(alpha = 0.09f)
        XMusicSceneTokens(
            start = start,
            end = end,
            heroBrush = SkinGradient(listOf(start, end), 117.0),
            onHero = onHero,
            highlight = highlight,
            stroke = stroke
        )
    }
}
