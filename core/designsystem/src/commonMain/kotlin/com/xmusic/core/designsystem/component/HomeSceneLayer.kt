package com.xmusic.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.xmusic.core.designsystem.theme.FestivalSkin
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.LocalSceneMotionGate
import com.xmusic.core.designsystem.theme.SkinFrameRate
import com.xmusic.core.designsystem.theme.rememberSkinAnimationClock
import com.xmusic.core.designsystem.theme.rememberSkinSlotBitmap
import com.xmusic.core.designsystem.theme.rememberSoftGlowStamp
import com.xmusic.core.designsystem.theme.drawGlowStamp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 首页三大 Tab 对应的全宽沉浸场景标识。
 */
enum class HomeSceneTab {
    DISCOVER,
    CHART,
    MINE
}

internal fun isHomeSceneReady(
    preset: String,
    hasHeaderBrush: Boolean,
    hasAllHeaderImages: Boolean
): Boolean = preset != "none" && hasHeaderBrush && hasAllHeaderImages

/**
 * 判断皮肤是否完整具备首页全宽沉浸场景所需的协议声明与核心贴图（否则安全降级至经典页头）。
 */
fun FestivalSkin?.hasActiveHomeScene(tab: HomeSceneTab? = null): Boolean {
    if (this == null || brushOrNull("header") == null) return false
    if (scenes.layers.any { (target, stack) ->
            target != "playerBackdrop" && (tab == null || target == tab.name.lowercase()) &&
                stack.isNotEmpty() && stack.all { layer ->
                    layer.asset?.let { image(it) != null || imageUri(it) != null } ?: true
                }
        }) return true
    return isHomeSceneReady(
        preset = scenes.home.preset,
        hasHeaderBrush = brushOrNull("header") != null,
        hasAllHeaderImages = image("headerHome") != null &&
            image("headerChart") != null &&
            image("headerLibrary") != null
    )
}

/**
 * 首页三页全宽沉浸场景层：按 [tab] 渲染天际光晕、五线谱流光、错相烟花、圆窗暗纹及悬挂部件轻摆。
 * 所有动画相位仅在 DrawScope 阶段读取，零 Composable 重组、零逐帧对象分配。
 */
@Composable
fun HomeSceneLayer(
    tab: HomeSceneTab,
    modifier: Modifier = Modifier,
    interacting: (() -> Boolean)? = null
) {
    val skin = LocalFestivalSkin.current
    if (!skin.hasActiveHomeScene(tab)) return
    val currentSkin = skin!!
    val gate = LocalSceneMotionGate.current
    val motionActive = gate.animationsAllowed && gate.homeVisible && !gate.isTransitioning
    val target = tab.name.lowercase()
    val stack = currentSkin.scenes.layers[target]
    if (stack != null && stack.all { layer ->
        layer.asset?.let { currentSkin.image(it) != null || currentSkin.imageUri(it) != null } ?: true
    }) {
        SkinSceneRenderer(stack, motionActive, modifier, interacting)
        return
    }
    if (currentSkin.scenes.home.preset == "none") return
    // v1 旧包保留原预设绘制。
    val clock = rememberSkinAnimationClock(
        active = motionActive,
        frameRate = SkinFrameRate.AMBIENT_30,
        interacting = interacting
    )
    val glowStamp = rememberSoftGlowStamp()
    val leftRays = remember { FireworkRays() }
    val rightRays = remember { FireworkRays() }

    val hangingBitmap = when (tab) {
        HomeSceneTab.CHART -> rememberSkinSlotBitmap(currentSkin, "sceneChartHanging", maxWidthPx = 864, maxHeightPx = 384)
        HomeSceneTab.MINE -> rememberSkinSlotBitmap(currentSkin, "sceneMineHanging", maxWidthPx = 864, maxHeightPx = 384)
        HomeSceneTab.DISCOVER -> null
    }
    val discoverMainBitmap = remember(currentSkin) { currentSkin.image("headerHome") }

    val homePolicy = currentSkin.scenes.home
    val accentColor = remember(homePolicy.accentColor) {
        parseHexColorOrDefault(homePolicy.accentColor, Color(0xFFFFEFAE))
    }
    val accentFilter = remember(accentColor) { ColorFilter.tint(accentColor) }
    val skyColors = remember(tab, homePolicy) {
        val raw = when (tab) {
            HomeSceneTab.DISCOVER -> homePolicy.discoverSky
            HomeSceneTab.CHART -> homePolicy.chartSky
            HomeSceneTab.MINE -> homePolicy.mineSky
        }
        raw.map { parseHexColorOrDefault(it, Color.Transparent) }.filter { it.alpha > 0f }
    }
    val staffPath = remember { Path() }
    val staffStroke = remember { Stroke(width = 1.6f) }

    Canvas(modifier = modifier.clipToBounds()) {
        if (size.width <= 1f || size.height <= 1f) return@Canvas
        val t = clock.elapsedSeconds

        // 天际径向暖光 + 顶部/两侧暗角
        val primarySky = skyColors.firstOrNull() ?: Color(0xFFE03422)
        val secondarySky = skyColors.lastOrNull() ?: Color(0xA65B0925)
        drawRect(
            brush = Brush.radialGradient(
                0f to primarySky.copy(alpha = 0.72f),
                0.7f to secondarySky.copy(alpha = 0.36f),
                1f to Color.Transparent,
                center = Offset(size.width * 0.54f, size.height * 0.48f),
                radius = size.width * 0.65f
            )
        )
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color(0x664E081E),
                0.35f to Color.Transparent,
                1f to Color(0x55490721)
            )
        )

        when (tab) {
            HomeSceneTab.DISCOVER -> {
                drawDiscoverStaffAndGlow(t, staffPath, staffStroke, glowStamp, accentColor, accentFilter)
                // 两侧错相周期烟花
                val leftAge = ((t + 0.8f) % 4.6f) / 2.25f
                val rightAge = ((t + 3.1f) % 4.6f) / 2.25f
                if (leftAge in 0f..1f) {
                    drawFireworkBurst(Offset(size.width * 0.16f, size.height * 0.34f), 32.dp.toPx(), leftAge, 1.3f, leftRays)
                }
                if (rightAge in 0f..1f) {
                    drawFireworkBurst(Offset(size.width * 0.84f, size.height * 0.28f), 36.dp.toPx(), rightAge, 4.1f, rightRays)
                }
                // 居中主图
                discoverMainBitmap?.let { bmp ->
                    val drawW = minOf(size.width * 0.42f, 169.dp.toPx()).roundToInt()
                    val drawH = (drawW * bmp.height.toFloat() / bmp.width.coerceAtLeast(1)).roundToInt()
                    if (drawW > 0 && drawH > 0) {
                        val left = ((size.width - drawW) * 0.51f).roundToInt()
                        val top = (size.height - drawH).roundToInt().coerceAtLeast(0)
                        drawImage(bmp, dstOffset = IntOffset(left, top), dstSize = IntSize(drawW, drawH))
                    }
                }
            }
            HomeSceneTab.CHART -> {
                val leftAge = ((t + 1.0f) % 5.6f) / 2.4f
                val rightAge = ((t + 3.8f) % 5.6f) / 2.4f
                if (leftAge in 0f..1f) {
                    drawFireworkBurst(Offset(size.width * 0.12f, size.height * 0.32f), 42.dp.toPx(), leftAge, 2.1f, leftRays)
                }
                if (rightAge in 0f..1f) {
                    drawFireworkBurst(Offset(size.width * 0.88f, size.height * 0.38f), 36.dp.toPx(), rightAge, 5.4f, rightRays)
                }
                hangingBitmap?.let { bmp ->
                    val drawW = minOf(size.width * 0.48f, 189.dp.toPx()).roundToInt()
                    val drawH = (drawW * bmp.height.toFloat() / bmp.width.coerceAtLeast(1)).roundToInt()
                    if (drawW > 0 && drawH > 0) {
                        val left = ((size.width - drawW) * 0.54f).roundToInt()
                        val top = (size.height * 0.20f).roundToInt()
                        drawImage(bmp, dstOffset = IntOffset(left, top), dstSize = IntSize(drawW, drawH))
                    }
                }
            }
            HomeSceneTab.MINE -> {
                // 圆窗几何暗纹
                val windowCenter = Offset(size.width * 0.52f, size.height * 0.52f)
                val windowR = minOf(size.width * 0.22f, 88.dp.toPx())
                drawCircle(
                    color = accentColor,
                    radius = windowR,
                    center = windowCenter,
                    alpha = 0.14f,
                    style = staffStroke
                )
                drawCircle(
                    color = accentColor,
                    radius = windowR * 0.86f,
                    center = windowCenter,
                    alpha = 0.09f,
                    style = staffStroke
                )
                // 轻呼吸暖光点
                val glowAlpha = 0.25f + 0.25f * sin(t * 1.65f)
                drawGlowStamp(
                    stamp = glowStamp,
                    center = Offset(size.width * 0.22f, size.height * 0.42f),
                    radius = 28.dp.toPx(),
                    colorFilter = accentFilter,
                    alpha = glowAlpha
                )
                // 福字梅枝悬挂轻摆（±3° 4.8s 周期）
                hangingBitmap?.let { bmp ->
                    val drawW = minOf(size.width * 0.50f, 198.dp.toPx()).roundToInt()
                    val drawH = (drawW * bmp.height.toFloat() / bmp.width.coerceAtLeast(1)).roundToInt()
                    if (drawW > 0 && drawH > 0) {
                        val left = ((size.width - drawW) * 0.5f).roundToInt()
                        val top = (size.height * 0.18f).roundToInt()
                        val swayAngle = 3f * sin(t * (2f * PI.toFloat() / 4.8f))
                        rotate(
                            degrees = swayAngle,
                            pivot = Offset(left + drawW * 0.48f, top.toFloat())
                        ) {
                            drawImage(bmp, dstOffset = IntOffset(left, top), dstSize = IntSize(drawW, drawH))
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawDiscoverStaffAndGlow(
    t: Float,
    path: Path,
    stroke: Stroke,
    glowStamp: androidx.compose.ui.graphics.ImageBitmap,
    accentColor: Color,
    accentFilter: ColorFilter
) {
    val w = size.width
    val h = size.height
    for (line in 0 until 3) {
        val yOffset = (line - 1) * 5.dp.toPx()
        path.rewind()
        path.moveTo(-w * 0.03f, h * 0.34f + yOffset)
        path.cubicTo(
            w * 0.24f, h * 0.88f + yOffset,
            w * 0.56f, h * 0.12f + yOffset,
            w * 1.05f, h * 0.42f + yOffset
        )
        drawPath(path, accentColor, alpha = 0.20f, style = stroke)
    }

    for (i in 0 until 3) {
        val u = ((t / 8f) + i / 3f) % 1f
        val inv = 1f - u
        val yOffset = (i - 1) * 5.dp.toPx()
        val gx = inv * inv * inv * (-w * 0.03f) +
            3f * inv * inv * u * (w * 0.24f) +
            3f * inv * u * u * (w * 0.56f) +
            u * u * u * (w * 1.05f)
        val gy = inv * inv * inv * (h * 0.34f + yOffset) +
            3f * inv * inv * u * (h * 0.88f + yOffset) +
            3f * inv * u * u * (h * 0.12f + yOffset) +
            u * u * u * (h * 0.42f + yOffset)
        drawGlowStamp(
            stamp = glowStamp,
            center = Offset(gx, gy),
            radius = 9.dp.toPx(),
            colorFilter = accentFilter,
            alpha = 0.78f
        )
    }
}
