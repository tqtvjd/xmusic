package com.xmusic.core.designsystem.theme

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.xmusic.core.model.PlayerPalettePolicy
import com.xmusic.core.model.SkinLayoutPresets
import com.xmusic.core.model.SkinScenesPolicy
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

val LocalAvailableFestivalSkin = staticCompositionLocalOf<FestivalSkin?> { null }
val LocalFestivalSkin = staticCompositionLocalOf<FestivalSkin?> { null }

/**
 * 根据主色相对亮度自动计算高对比度前景色（解决浅色主色皮肤写死深色字的问题）。
 */
fun computeOnPrimary(primary: Color): Color {
    return if (primary.luminance() > 0.36f) Color(0xFF1F1214) else Color.White
}

/**
 * 全可空安全回退的主题皮肤消费模型（支持纯配色包与部分字段缺省）。
 */
class FestivalSkin(
    val id: String,
    val name: String,
    val description: String,
    val version: Int = 1,
    private val palettes: Map<String, Map<String, Color>> = emptyMap(),
    private val components: Map<String, Color> = emptyMap(),
    private val materials: Map<String, Brush> = emptyMap(),
    private val images: Map<String, ImageBitmap> = emptyMap(),
    val coverRatio: Float = 1f,
    private val imageUris: Map<String, String> = emptyMap(),
    val layout: SkinLayoutPresets = SkinLayoutPresets(),
    val scenes: SkinScenesPolicy = SkinScenesPolicy(),
    val playerPalette: PlayerPalettePolicy = PlayerPalettePolicy(),
    val hasPlayerPalette: Boolean = false,
    val isGlassCategorySelector: Boolean = false,
    val isDoubleRingPlayButton: Boolean = false,
    private val headerLightFallback: Boolean = false
) {
    fun image(slot: String): ImageBitmap? = images[slot]
    fun imageUri(slot: String): String? = imageUris[slot]
    fun colorOrNull(key: String): Color? = components[key]
    fun brushOrNull(key: String): Brush? = materials[key]
    fun paletteColorOrNull(mode: String, role: String): Color? = palettes[mode]?.get(role)

    /** 兼容旧调用方，已改为可空返回，确保缺失键时正常触发 `?: fallback`。 */
    fun color(key: String): Color? = components[key]

    /** 兼容旧调用方，已改为可空返回，确保缺失键时正常触发 `?: fallback`。 */
    fun brush(key: String): Brush? = materials[key]

    /**
     * 按页头前景色或背景亮度推断状态栏是否需要浅色图标（白色图标）。
     */
    fun prefersLightStatusBarIcons(fallbackDark: Boolean): Boolean {
        val headerInk = colorOrNull("header.foreground")
        if (headerInk != null) return headerInk.luminance() > 0.45f
        return if (materials.containsKey("header")) !headerLightFallback else fallbackDark
    }

    internal fun scheme(base: ColorScheme, dark: Boolean, black: Boolean): ColorScheme {
        val darkMap = palettes["dark"].orEmpty()
        val palette = when {
            black -> darkMap + palettes["amoled"].orEmpty()
            dark -> darkMap
            else -> palettes["light"].orEmpty()
        }
        val primary = palette["primary"] ?: base.primary
        val onPrimary = palette["onPrimary"] ?: computeOnPrimary(primary)
        val surface = palette["surface"] ?: base.surface
        val container = palette["container"] ?: base.surfaceContainer
        val high = palette["high"] ?: base.surfaceContainerHigh
        val ink = palette["onSurface"] ?: base.onSurface
        val variant = palette["onSurfaceVariant"] ?: base.onSurfaceVariant
        val selected = palette["selectedContainer"] ?: base.primaryContainer
        val onSelected = palette["onSelected"] ?: base.onPrimaryContainer
        val background = palette["background"] ?: base.background
        val accent = colorOrNull("player.accent") ?: primary

        return base.copy(
            primary = primary,
            onPrimary = onPrimary,
            secondary = primary,
            surfaceTint = primary,
            primaryContainer = selected,
            onPrimaryContainer = onSelected,
            secondaryContainer = selected,
            onSecondaryContainer = onSelected,
            background = if (black) background else cardPageBackground(background, surface, dark),
            onBackground = ink,
            surface = surface,
            onSurface = ink,
            surfaceVariant = container,
            onSurfaceVariant = variant,
            surfaceContainerLowest = surface,
            surfaceContainerLow = lerp(surface, container, 0.4f),
            surfaceContainer = container,
            surfaceContainerHigh = high,
            surfaceContainerHighest = high,
            outline = ink.copy(alpha = 0.2f),
            outlineVariant = accent.copy(alpha = 0.43f)
        )
    }
}

// CSS 零度指向正上方，渐变长度为矩形两边在轴上的投影之和。
class SkinGradient(private val stops: List<Color>, angle: Double) : ShaderBrush() {
    private val axis = Offset(sin(angle * PI / 180).toFloat(), -cos(angle * PI / 180).toFloat())
    override fun createShader(size: Size): Shader {
        val span = axis * ((abs(axis.x) * size.width + abs(axis.y) * size.height) / 2f)
        val center = Offset(size.width / 2f, size.height / 2f)
        return LinearGradientShader(center - span, center + span, stops)
    }
}

// 径向渐变按容器对角线半长动态计算半径，避免 Float.POSITIVE_INFINITY 在部分 GPU 渲染异常。
class RadialSkinGradient(private val stops: List<Color>) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = max(1f, hypot(size.width, size.height) / 2f)
        return RadialGradientShader(center, radius, stops)
    }
}

@Composable
fun Modifier.skinStatusBarsPadding(): Modifier {
    val skin = LocalFestivalSkin.current ?: return statusBarsPadding()
    val bars = WindowInsets.statusBars
    val headerBrush = skin.brushOrNull("header")
    val fallbackSurface = MaterialTheme.colorScheme.surface
    return drawBehind {
        val barHeight = bars.getTop(this).toFloat()
        if (headerBrush != null) {
            drawRect(headerBrush, size = Size(size.width, barHeight))
        } else {
            drawRect(fallbackSurface, size = Size(size.width, barHeight))
        }
    }.statusBarsPadding()
}
