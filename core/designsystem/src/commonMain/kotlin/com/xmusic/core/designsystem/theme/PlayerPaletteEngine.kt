package com.xmusic.core.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.xmusic.core.model.PlayerPalettePolicy
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * HSL 色彩表示（色相 `0..360`，饱和度与明度 `0..1`）。
 */
data class HslColor(val h: Double, val s: Double, val l: Double)

/**
 * 封面采样结果（主色与辅助对比色）。
 */
data class CoverSample(val main: HslColor, val secondary: HslColor)

/**
 * V7 播放器派生渐变色板。
 */
data class DerivedPlayerPalette(
    val mini: Color,
    val miniEnd: Color,
    val top: Color,
    val bottom: Color,
    val glow: Color,
    val accent: Color
)

private fun positiveMod(x: Double, m: Double): Double = ((x % m) + m) % m

private fun clamp(x: Double, minVal: Double, maxVal: Double): Double = max(minVal, min(maxVal, x))

private fun arc(a: Double, b: Double): Double = positiveMod(b - a + 540.0, 360.0) - 180.0

private fun rgbToHsl(r: Double, g: Double, b: Double): HslColor {
    val maxVal = max(r, max(g, b))
    val minVal = min(r, min(g, b))
    val d = maxVal - minVal
    val l = (maxVal + minVal) / 510.0
    if (d == 0.0) return HslColor(0.0, 0.0, l)
    val sector = when (maxVal) {
        r -> (g - b) / d
        g -> (b - r) / d + 2.0
        else -> (r - g) / d + 4.0
    }
    return HslColor((sector * 60.0 + 360.0) % 360.0, d / (255.0 - abs(maxVal + minVal - 255.0)), l)
}

private fun parseOpaqueHex(hex: String?): HslColor? {
    if (hex == null || !Regex("^#[0-9a-fA-F]{6}$").matches(hex)) return null
    val r = hex.substring(1, 3).toInt(16).toDouble()
    val g = hex.substring(3, 5).toInt(16).toDouble()
    val b = hex.substring(5, 7).toInt(16).toDouble()
    return rgbToHsl(r, g, b)
}

private data class ColorBin(
    var weight: Double = 0.0,
    var r: Double = 0.0,
    var g: Double = 0.0,
    var b: Double = 0.0
)

private data class ScoredColor(
    val hsl: HslColor,
    val weight: Double,
    var score: Double = 0.0
)

/**
 * 逐行对齐 H5 `palette.js#sampleCover`：色相分桶并降低空白边框、暗角与半透明像素权重。
 */
fun sampleCoverRgba(rgba: ByteArray): CoverSample? {
    if (rgba.size < 4) return null
    val bins = LinkedHashMap<Int, ColorBin>()
    var i = 0
    while (i + 3 < rgba.size) {
        val r = (rgba[i].toInt() and 0xFF).toDouble()
        val g = (rgba[i + 1].toInt() and 0xFF).toDouble()
        val b = (rgba[i + 2].toInt() and 0xFF).toDouble()
        val alpha = (rgba[i + 3].toInt() and 0xFF) / 255.0
        i += 4
        if (alpha < 0.1) continue
        val chroma = (max(r, max(g, b)) - min(r, min(g, b))) / 255.0
        val hsl = rgbToHsl(r, g, b)
        val key = if (chroma < 0.055) -1 else (hsl.h / 30.0).roundToInt() % 12
        val weight = alpha * (0.08 + sqrt(chroma)) * (0.2 + 0.8 * clamp((0.8 - hsl.l) / 0.45, 0.0, 1.0))
        val bin = bins.getOrPut(key) { ColorBin() }
        bin.weight += weight
        bin.r += weight * r
        bin.g += weight * g
        bin.b += weight * b
    }
    if (bins.isEmpty()) return null
    val colors = bins.values.map { bin ->
        ScoredColor(rgbToHsl(bin.r / bin.weight, bin.g / bin.weight, bin.b / bin.weight), bin.weight)
    }
    for (c in colors) {
        var support = 0.0
        for (other in colors) {
            if (c !== other && abs(arc(c.hsl.h, other.hsl.h)) < 46.0) {
                support += other.weight * 0.55
            }
        }
        val darkness = clamp(1.0 - c.hsl.l, 0.18, 0.72)
        c.score = (c.weight + min(c.weight * 0.5, support)) * darkness * darkness
    }
    val sorted = colors.sortedByDescending { it.score }
    val main = sorted.first()
    val secondary = sorted.firstOrNull {
        it.weight > main.weight * 0.16 && it.hsl.s > 0.15 && abs(arc(main.hsl.h, it.hsl.h)) > 34.0
    } ?: main
    return CoverSample(main.hsl, secondary.hsl)
}

private fun tone(hsl: HslColor, l: Double, minLum: Double = 0.0, maxLum: Double = 1.0): Color {
    fun channel(n: Double): Double {
        val k = positiveMod(n + hsl.h / 30.0 + 12.0, 12.0)
        return l - hsl.s * min(l, 1.0 - l) * clamp(min(k - 3.0, 9.0 - k), -1.0, 1.0)
    }
    val rgb = doubleArrayOf(channel(0.0), channel(8.0), channel(4.0))
    val linear = DoubleArray(3) { idx ->
        val x = rgb[idx]
        if (x <= 0.04045) x / 12.92 else ((x + 0.055) / 1.055).pow(2.4)
    }
    val y = 0.2126 * linear[0] + 0.7152 * linear[1] + 0.0722 * linear[2]
    val target = clamp(y, minLum, maxLum)
    if (target != y && (if (y < minLum) 1.0 else 0.0) != y) {
        val end = if (y < minLum) 1.0 else 0.0
        val ratio = (target - y) / (end - y)
        for (idx in 0..2) {
            val x = linear[idx] + (end - linear[idx]) * ratio
            rgb[idx] = if (x <= 0.0031308) 12.92 * x else 1.055 * x.pow(1.0 / 2.4) - 0.055
        }
    }
    return Color(
        red = clamp(rgb[0], 0.0, 1.0).toFloat(),
        green = clamp(rgb[1], 0.0, 1.0).toFloat(),
        blue = clamp(rgb[2], 0.0, 1.0).toFloat(),
        alpha = 1f
    )
}

/** 所有封面的桌面歌词高亮色与白色未唱字至少保持 3:1 对比度，近灰色使用稳定的蓝色。 */
fun desktopLyricAccent(sample: CoverSample): Color {
    val (h, s, l) = sample.main
    val chroma = s * (1.0 - abs(2.0 * l - 1.0))
    val hue = if (chroma < .055) 210.0 else h
    return tone(HslColor(hue, .85, .56), .56, minLum = .22, maxLum = .29)
}

private fun adaptive(color: HslColor?): HslColor {
    if (color == null) return HslColor(226.0, 0.11, 0.5)
    val chroma = color.s * (1.0 - abs(2.0 * color.l - 1.0))
    if (chroma < 0.055) return HslColor(226.0, 0.07, color.l)
    return color.copy(s = clamp(0.18 + 0.66 * color.s, 0.31, 0.68))
}

/**
 * 逐行对齐 H5 `palette.js#derivePalette`：按策略计算迷你条与全屏播放器渐变色板。
 */
fun derivePlayerPalette(
    sample: CoverSample?,
    policy: PlayerPalettePolicy = PlayerPalettePolicy()
): DerivedPlayerPalette {
    val base = if (sample == null || policy.mode == "blended" || policy.mode == "fixed") {
        parseOpaqueHex(policy.baseColor)
    } else {
        null
    }

    fun blend(color: HslColor?, weight: Double): HslColor {
        val source = adaptive(color)
        if (base == null) return source
        if (color == null || policy.mode == "fixed") return base
        if (weight == 0.0) return source
        val share = 1.0 - clamp(weight, 0.0, 1.0)
        val hueOffset = if (source.s < 0.1) 0.0 else clamp(arc(base.h, source.h), -54.0, 54.0) * share
        return HslColor(
            h = (base.h + hueOffset + 360.0) % 360.0,
            s = base.s + (source.s - base.s) * share,
            l = base.l + (source.l - base.l) * share
        )
    }

    val miniWeight = policy.themeWeight?.mini ?: 0.8
    val fullWeight = policy.themeWeight?.fullscreen ?: 0.6
    val mini = blend(sample?.main, miniWeight)
    val full = blend(sample?.main, fullWeight)
    val glow = blend(sample?.secondary, fullWeight)
    val accent = parseOpaqueHex(policy.accentColor) ?: mini.copy(s = min(1.0, mini.s * 1.45), l = 0.8)

    return DerivedPlayerPalette(
        mini = tone(mini, 0.23 + mini.l * 0.105, 0.0, 0.068),
        miniEnd = tone(mini, 0.16 + mini.l * 0.08, 0.0, 0.036),
        top = tone(full, 0.26 + full.l * 0.11, 0.0, 0.08),
        bottom = tone(full.copy(s = full.s * 0.78), 0.07 + full.l * 0.046, 0.0, 0.018),
        glow = tone(glow, 0.47, 0.0, 0.28),
        accent = tone(accent, accent.l, minLum = 0.69)
    )
}

/**
 * 按封面 URL 异步采样 `32×32` 软件位图颜色并缓存。
 */
@Composable
expect fun rememberSampledCover(coverUrl: String?): CoverSample?


/** 缺省跟随封面；旧皮肤只在指定材质的那一端保留原背景。 */
fun FestivalSkin?.usesCoverPalette(slot: String): Boolean =
    this == null || hasPlayerPalette || brushOrNull(slot) == null
