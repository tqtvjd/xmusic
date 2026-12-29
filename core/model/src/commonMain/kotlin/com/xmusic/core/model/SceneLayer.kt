package com.xmusic.core.model

import kotlinx.serialization.Serializable

/** 坐标相对容器，锚点相对图像。尺寸限制与挂线偏移使用 dp。 */
@Serializable
data class SceneLayer(
    val type: String,
    val asset: String? = null,
    val left: Float = 0f,
    val top: Float = 0f,
    val offsetYWidth: Float = 0f,
    val inset: Float = 0f,
    val anchorX: Float = 0f,
    val widthRatio: Float = 1f,
    val maxWidthDp: Float = 2048f,
    val aspectRatio: Float? = null,
    val narrowScale: Float = 1f,
    val opacity: Float = 1f,
    val tile: Boolean = false,
    val ropes: List<Float> = emptyList(),
    val colors: List<String> = emptyList(),
    val gradient: String = "vertical",
    val points: List<ScenePoint> = emptyList(),
    val motion: LayerMotion? = null,
    val effect: EffectSpec? = null
)

@Serializable
data class ScenePoint(
    val xRatio: Float,
    val yRatio: Float,
    val scale: Float = 1f,
    val phaseSec: Float = 0f,
    val periodSec: Float? = null
)

@Serializable
data class LayerMotion(
    val type: String,
    val periodSec: Float,
    val phaseSec: Float = 0f,
    val pivotX: Float = .5f,
    val pivotY: Float = .5f,
    val minDeg: Float = -3f,
    val maxDeg: Float = 3f,
    val minAlpha: Float = 1f,
    val minScale: Float = 1f,
    val onlyWhenPlaying: Boolean = false,
    val clip: List<Float> = emptyList()
)

@Serializable
data class EffectSpec(
    val type: String,
    val shape: String = "snow",
    val count: Int = 24,
    val sizeDp: Float = 2f,
    val wind: Float = 12f,
    val fadeStart: Float = .78f,
    val fadeEnd: Float = 1f,
    val periodSec: Float = 4f,
    val jitterSec: Float = 0f,
    val regions: List<Float> = emptyList(),
    val curve: List<Float> = emptyList()
)

private val tabs = setOf("discover", "chart", "mine")
private fun String.isColor() = SkinSchemaConstants.HEX_COLOR_REGEX.matches(this)

internal fun SkinScenesPolicy.validateLayers() {
    require(home.controlSurface?.isColor() != false && home.titleShadow?.isColor() != false)
    require(home.bottomPaddingDp.all { (tab, dp) -> tab in tabs && dp in 0..96 })
    layers.forEach { (target, stack) ->
        require(target in tabs || target == "playerBackdrop")
        require(stack.size in 1..20)
        stack.forEach { it.validate() }
    }
}

private fun SceneLayer.validate() {
    require(offsetYWidth in -2f..2f)
    require(left in -2f..2f && top in -2f..2f && inset in 0f..1f && anchorX in 0f..1f)
    require(widthRatio in .01f..3f && maxWidthDp in 1f..2048f && narrowScale in .1f..1f)
    require(aspectRatio == null || aspectRatio in .1f..20f)
    require(opacity in 0f..1f && colors.size <= 8 && colors.all { it.isColor() })
    require(ropes.size <= 8 && ropes.all { it in -512f..512f })
    require(gradient in setOf("vertical", "horizontal", "radial"))
    require((type == "effect") == (effect != null))
    require((type == "repeater") == points.isNotEmpty())
    when (type) {
        "image", "repeater" -> require(asset != null && SkinSchemaConstants.acceptsAsset(asset))
        "effect", "gradient" -> require(asset == null && motion == null && colors.size >= 2)
        else -> error("未知图层类型")
    }
    require(!tile || type == "image")
    require(points.size <= 16)
    points.forEach {
        require(it.xRatio in -1f..2f && it.yRatio in -1f..2f && it.scale in .1f..4f)
        require(it.phaseSec in -120f..120f && (it.periodSec == null || it.periodSec in .2f..120f))
    }
    motion?.let {
        require(it.type in setOf("sway", "breathe", "burstCycle", "spin", "drift"))
        require(it.periodSec in .2f..120f && it.phaseSec in -120f..120f)
        require(it.pivotX in 0f..1f && it.pivotY in 0f..1f && it.minAlpha in 0f..1f)
        require(it.minScale in .1f..1f && it.minDeg in -360f..360f && it.maxDeg in -360f..360f)
        require(it.clip.size == 0 || it.clip.size in 6..32 && it.clip.size % 2 == 0 && it.clip.all { v -> v in 0f..1f })
    }
    effect?.validate()
}

private fun EffectSpec.validate() {
    require(type in setOf("fallingParticles", "fireworks", "bezierGlow", "ambientGlow", "pulseRing"))
    require(shape in setOf("snow", "petals", "leaves", "rain", "stardust", "confetti"))
    require(count in 1..144 && sizeDp in .1f..64f && wind in -128f..128f)
    require(fadeStart in 0f..1f && fadeEnd in 0f..1f && fadeEnd > fadeStart)
    require(periodSec in .2f..120f && jitterSec in 0f..30f)
    require(regions.size <= 16 && regions.size % 4 == 0 && regions.all { it in 0f..1f })
    require(curve.size <= 8 && curve.all { it in -2f..2f })
    require(type != "bezierGlow" || curve.size == 8)
}
