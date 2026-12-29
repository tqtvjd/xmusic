package com.xmusic.feature.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.xmusic.core.designsystem.theme.SkinFrameRate
import com.xmusic.core.designsystem.theme.drawGlowStamp
import com.xmusic.core.designsystem.theme.rememberSkinAnimationClock
import com.xmusic.core.designsystem.theme.rememberSoftGlowStamp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val GOLDEN_PULSE_SAMPLES = 144

/**
 * 上下极点避让工具栏与曲名区，横向保留完整起伏（对齐 H5 `festival-effects.js`）。
 */
internal fun computePulseRoomFactor(unitY: Float): Float =
    (1f - 0.9f * unitY.pow(8)).coerceIn(0.05f, 1f)

/**
 * 144 角度采样查找表（零逐帧三角函数计算）。
 */
internal object GoldenPulseSamples {
    val unitX = FloatArray(GOLDEN_PULSE_SAMPLES) { i ->
        cos((PI * i / 72.0)).toFloat()
    }
    val unitY = FloatArray(GOLDEN_PULSE_SAMPLES) { i ->
        sin((PI * i / 72.0)).toFloat()
    }
    val room = FloatArray(GOLDEN_PULSE_SAMPLES) { i ->
        computePulseRoomFactor(unitY[i])
    }
    val angle = FloatArray(GOLDEN_PULSE_SAMPLES) { i ->
        (PI * i / 72.0).toFloat()
    }
}

/**
 * 全屏播放器独立背景纹理层（Offscreen 硬件缓存，切歌词保持原位，仅外层透明渐变）。
 */
@Composable
internal fun PlayerIndependentBackdropDecor(
    decor: ImageBitmap,
    transition: PlayerTransition,
    modifier: Modifier = Modifier
) {
    androidx.compose.foundation.layout.Spacer(
        modifier.clipToBounds()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val disc = transition.rect(PlayerSlot.Disc)
                val toolbar = transition.rect(PlayerSlot.ToolbarEdge)?.bottom ?: 0f
                val limit = (transition.rect(PlayerSlot.CoverText)?.top ?: size.height) - 12 * density
                if (disc == null || disc.width <= 0f) return@drawWithCache onDrawBehind {}
                val unit = disc.width / 272f
                val y = maxOf(toolbar, disc.center.y - disc.width * .78f)
                val h = minOf(disc.width * 1.34f, (limit - y) / .88f)
                if (h <= 1f) return@drawWithCache onDrawBehind {}
                val w = disc.width * 1.32f
                val x = disc.center.x - w / 2
                val room = ((disc.top - toolbar) / unit).coerceIn(0f, 62f)
                val spark = (25f + room * .44f).coerceIn(29f, 46f) * unit
                val spread = (120f - room * .72f).coerceIn(78f, 106f) * unit
                val bright = ColorFilter.colorMatrix(ColorMatrix().apply { setToScale(1.42f, 1.42f, 1.42f, 1f) })
                val fade = Brush.verticalGradient(listOf(Color.Black, Color.Transparent), y + h * .21f, y + h * .28f)
                val edge = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), x + w * .20f, x + w * .22f)
                val crop = (decor.width / 7).coerceIn(1, decor.height)
                val side = spark.roundToInt().coerceAtLeast(1)
                onDrawBehind {
                    drawImage(decor, dstOffset = IntOffset(x.roundToInt(), y.roundToInt()),
                        dstSize = IntSize(w.roundToInt(), h.roundToInt()), alpha = .82f)
                    // 两段渐隐取并集，保留左侧灯笼和下方祥云。
                    drawRect(fade, Offset(x + w * .22f, y), Size(w * .78f, h), blendMode = BlendMode.DstOut)
                    drawRect(edge, Offset(x + w * .20f, y), Size(w * .02f, h * .21f), blendMode = BlendMode.DstOut)
                    for (i in 0..1) {
                        val left = i == 0
                        val cx = disc.center.x + if (left) -spread else spread
                        val top = disc.top + (if (left) 1f - room else -10f - room * .62f) * unit
                        drawImage(decor,
                            srcOffset = IntOffset(
                                ((decor.width - crop) * if (left) .25f else .724f).roundToInt(),
                                ((decor.height - crop) * if (left) .03f else .086f).roundToInt()
                            ),
                            srcSize = IntSize(crop, crop),
                            dstOffset = IntOffset((cx - spark / 2).roundToInt(), maxOf(top, toolbar).roundToInt()),
                            dstSize = IntSize(side, side), alpha = .95f, colorFilter = bright)
                    }
                }
            }
    )
}

/**
 * 暖光光晕与 36 颗缓慢上升的金色光尘（30fps 节流 + 预烘焙软光晕贴图，暂停平滑消隐后停帧）。
 */
@Composable
internal fun PlayerWarmGlowAmbient(
    active: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val gain = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = 260),
        label = "暖光幅度"
    )
    val running = active || gain.value > 0.005f
    val clock = rememberSkinAnimationClock(active = running, frameRate = SkinFrameRate.AMBIENT_30)
    val glowStamp = rememberSoftGlowStamp()
    val warmRedFilter = remember { ColorFilter.tint(Color(0xFFFF4068)) }
    val warmOrangeFilter = remember { ColorFilter.tint(Color(0xFFFFA535)) }
    val dustFilter = remember(accentColor) { ColorFilter.tint(accentColor) }

    Canvas(modifier = modifier.clipToBounds()) {
        val g = gain.value
        if (g <= 0.005f || size.width <= 1f || size.height <= 1f) return@Canvas
        val t = clock.elapsedSeconds
        val w = size.width
        val h = size.height

        for (i in 0 until 3) {
            val cx = w * (0.5f + 0.51f * sin(t * 0.28f + i * 2.1f))
            val cy = h * (0.32f + 0.19f * cos(t * 0.35f + i * 3.7f))
            val r = w * (0.61f + 0.08f * sin(t * 0.73f + i))
            val alpha = g * (0.21f + 0.055f * sin(t * 1.4f + i))
            drawGlowStamp(
                stamp = glowStamp,
                center = Offset(cx, cy),
                radius = r,
                colorFilter = if (i == 1) warmRedFilter else warmOrangeFilter,
                alpha = alpha,
                blendMode = BlendMode.Plus
            )
        }

        for (i in 0 until 36) {
            val u = (i * 0.618f + t * (0.024f + (i % 3) * 0.012f)) % 1f
            val x = w * ((i * 0.387f) % 1f) + 12.dp.toPx() * sin(t * 0.6f + i)
            val y = h * (0.64f - u * 0.58f)
            val isSoft = i % 7 == 0
            val rDp = if (isSoft) 3.8f else 0.7f + (i % 3) * 0.45f
            val alpha = (g * sin(PI.toFloat() * u) * if (isSoft) 0.22f else 0.78f).coerceIn(0f, 1f)
            if (alpha <= 0.01f) continue
            if (isSoft) {
                drawGlowStamp(
                    stamp = glowStamp,
                    center = Offset(x, y),
                    radius = rDp.dp.toPx() * 2.2f,
                    colorFilter = dustFilter,
                    alpha = alpha,
                    blendMode = BlendMode.Plus
                )
            } else {
                drawCircle(
                    color = accentColor,
                    radius = rDp.dp.toPx(),
                    center = Offset(x, y),
                    alpha = alpha
                )
            }
        }
    }
}

/**
 * 唱片外圈 144 柱金色律动频谱与 15 颗绕环光点（60fps，零逐帧分配）。
 */
@Composable
internal fun PlayerGoldenPulseRing(
    active: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val gain = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = 250),
        label = "金色律动幅度"
    )
    val running = active || gain.value > 0.005f
    val clock = rememberSkinAnimationClock(active = running, frameRate = SkinFrameRate.SMOOTH_60)
    val sparkColor = remember { Color(0xFFFFF2AD) }

    Canvas(
        modifier = modifier.graphicsLayer {
            scaleX = 326f / 272f
            scaleY = scaleX
        }
    ) {
        val g = gain.value
        if (g <= 0.005f || size.width <= 1f) return@Canvas
        val t = clock.elapsedSeconds
        val scale = size.width / 326f
        val cx = size.width / 2f
        val cy = size.height / 2f
        val beat = (0.5f + 0.5f * cos(t * 8f)).pow(4)

        drawCircle(
            color = accentColor,
            radius = 140f * scale,
            center = Offset(cx, cy),
            alpha = 0.58f * g,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = (0.8f * scale).coerceAtLeast(1f))
        )

        val lineWidth = (1.45f * scale).coerceAtLeast(1.2f)
        for (i in 0 until GOLDEN_PULSE_SAMPLES) {
            val a = GoldenPulseSamples.angle[i]
            val ux = GoldenPulseSamples.unitX[i]
            val uy = GoldenPulseSamples.unitY[i]
            val env = (0.5f + 0.5f * cos(5f * a - 2f * t)).pow(2)
            val energy = 0.55f + 0.25f * sin(i * 2.7f + 7f * t) + 0.2f * sin(17f * a - t * 4f)
            val r = (144f + (8f + 7f * beat) * env * energy * GoldenPulseSamples.room[i]) * scale
            val innerR = 142f * scale
            drawLine(
                color = accentColor,
                start = Offset(cx + ux * innerR, cy + uy * innerR),
                end = Offset(cx + ux * r, cy + uy * r),
                strokeWidth = lineWidth,
                cap = StrokeCap.Round,
                alpha = (g * (0.33f + 0.6f * energy)).coerceIn(0f, 1f)
            )
        }

        for (i in 0 until 15) {
            val a = i * 2.4f + t * (0.14f + 0.04f * (i % 4))
            val u = (i * 0.618f + t * 0.28f) % 1f
            val alpha = (g * sin(u * PI.toFloat())).coerceIn(0f, 1f)
            if (alpha <= 0.01f) continue
            val sinA = sin(a)
            val radius = (142f + 18f * u * (1f - 0.9f * sinA.pow(8))) * scale
            val dotR = (if (i % 3 != 0) 1f else 1.65f) * scale
            drawCircle(
                color = sparkColor,
                radius = dotR,
                center = Offset(cx + cos(a) * radius, cy + sinA * radius),
                alpha = alpha
            )
        }
    }
}
