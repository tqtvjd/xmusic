package com.xmusic.feature.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.xmusic.core.designsystem.component.XMusicCoverImage
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.rememberDockTokens
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import kotlin.math.roundToInt

internal data class RecordGeometry(
    val center: Offset,
    val diameter: Float,
    val sleeve: Float,
    val halo: Rect
)

/** 轨迹与原型一致，按实际测得的唱盘大小适配小屏。图芯和黑胶使用同一个圆心。 */
internal fun AndroidPlayerTransition.record(density: Float): RecordGeometry? {
    val p = frame.position
    val fallback = rect(PlayerSlot.MiniDisc) ?: rect(PlayerSlot.Disc) ?: rect(PlayerSlot.LyricDisc) ?: return null
    val mini = rect(PlayerSlot.MiniDisc) ?: fallback
    val halo = rect(PlayerSlot.Disc) ?: fallback
    val lyrics = rect(PlayerSlot.LyricDisc) ?: fallback
    val unit = halo.width / 272f
    val sleeve = p.blend(mini.width * 2 / 3, unit * 172, lyrics.width)
    val diameter = sleeve + mini.width / 3 * p.mini + unit * 82 * p.cover
    val a = mini.center
    val b = halo.center
    val c = lyrics.center
    val x = p.blend(a.x, b.x, c.x) - p.cover * (p.mini * (b.x - a.x) * .76f + p.lyrics * (b.x - c.x))
    val y = p.blend(a.y, b.y, c.y) - p.cover * (p.mini * 212f + p.lyrics * 118f) * density
    return RecordGeometry(Offset(maxOf(diameter / 2 + 5 * density, x), y), diameter, sleeve, halo)
}

@Composable
internal fun PlayerArtwork(motion: AndroidPlayerTransition, playback: PlaybackState) {
    val track = playback.currentTrack ?: return
    val colors = playerColors()
    val skin = LocalFestivalSkin.current
    val dockTokens = rememberDockTokens(miniPalette()?.accent)
    val decor = if (skin?.scenes?.player?.backdropMode == "independent") null else skin?.image("playerDecor")
    val texture = skin?.image("vinylTexture")
    val frame = skin?.image("vinylFrame")
    val mini = skin?.image("miniVinyl")
    val arm = skin?.image("tonearm")
    // 旧版 110×99 合成图自带唱针和背景。仅取花芯，盘面复用下层圆形黑胶。
    val splitMini = mini?.width == 110 && mini.height == 99 && texture != null && arm != null
    val ratio = if (skin != null && texture != null) skin.coverRatio else 1f
    val playing = playback.status == PlaybackStatus.PLAYING
    val contactState = animateFloatAsState(
        targetValue = if (playing) 1f else 0f,
        animationSpec = tween(210, easing = LinearEasing),
        label = "唱针落下"
    )
    val armSkin = LocalTonearmSkin.current
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val record = motion.record(density) ?: return@Canvas
            val p = motion.frame.position
            val center = record.center
            val radius = record.diameter / 2
            if (radius <= 0f) return@Canvas
            val halo = smooth(.15f, .96f, p.cover)
            if (halo > 0f && skin != null) {
                val outer = radius * 272 / 254
                drawFestivalHalo(center, outer, halo, decor, motion)
            } else if (halo > 0f) {
                val outer = radius + 9.dp.toPx() * p.cover
                drawCircle(
                    Brush.radialGradient(HALO_SHADOW_COLORS, center, outer * 1.32f),
                    outer * 1.32f,
                    center,
                    halo
                )
                drawCircle(colors.onSurface.copy(alpha = .065f * halo), outer, center)
            }
            val opacity = 1f - smooth(.86f, 1f, p.lyrics)
            if (opacity > 0f && texture != null) {
                drawRoundArtwork(texture, center, radius, opacity)
                val grooves = smooth(.05f, .9f, p.cover)
                if (grooves > 0f) {
                    drawCircle(Brush.sweepGradient(GROOVE_COLORS, center), radius, center, grooves * .72f)
                    for (fraction in GROOVE_RADII) {
                        drawCircle(Color.Black, radius * fraction, center, .5f * grooves, style = Stroke(1.dp.toPx()))
                    }
                    drawCircle(Color(0xffd1b18b), radius, center, grooves, style = Stroke(2.dp.toPx()))
                }
            } else if (opacity > 0f) {
                drawCircle(
                    Brush.radialGradient(VINYL_GRADIENT_COLORS, center, radius),
                    radius,
                    center,
                    opacity
                )
                val grooves = smooth(.05f, .9f, p.cover)
                if (grooves > 0f) {
                    val stroke = Stroke(1.dp.toPx())
                    for (i in 1..8) {
                        drawCircle(Color.White.copy(alpha = .055f * grooves), radius * (1 - i * .037f), center, style = stroke)
                    }
                }
            }
        }
        // 始终使用全尺寸图片请求，拖动只更新图层矩阵，不重新创建 Coil 请求。
        XMusicCoverImage(
            coverUrl = track.coverUrl,
            contentDescription = null,
            shape = CircleShape,
            placeholderIconSize = 66.dp,
            enableCrossfade = motion.scale > 0f,
            crossfadeMillis = 310,
            borderWidth = 2.dp,
            modifier = Modifier.size(172.dp).graphicsLayer {
                val record = motion.record(density)
                alpha = if (record == null) 0f else if (mini != null) 1f - motion.frame.position.mini else 1f
                if (record != null) {
                    translationX = record.center.x - size.width / 2
                    translationY = record.center.y - size.height / 2
                    scaleX = record.sleeve * (1 - motion.frame.position.cover * (1 - ratio)) / size.width
                    scaleY = scaleX
                    rotationZ = motion.angle
                }
            }
        )
        Canvas(Modifier.fillMaxSize()) {
            val record = motion.record(density) ?: return@Canvas
            val p = motion.frame.position
            val cover = p.cover
            if (motion.compactDockSplit && motion.dockPanelExpanded && p.mini > 0.5f && record.diameter > 0f) {
                // 精简控制面板展开时，停靠唱片外圈显示主题色高亮环（对应 H5 `.shared-record::before`）。
                val ringAlpha = 0.8f * smooth(0.5f, 0.95f, p.mini)
                drawCircle(
                    color = dockTokens.miniAccent,
                    radius = record.diameter / 2f + 1.5.dp.toPx(),
                    center = record.center,
                    alpha = ringAlpha,
                    style = Stroke(2.5.dp.toPx())
                )
            }
            // 唱针位于高亮环上方，避免金环盖住针轴。
            if (mini != null && p.mini > 0f && record.diameter > 0f) {
                if (splitMini && arm != null) {
                    val opacity = smooth(.65f, .96f, p.mini)
                    if (opacity > 0f) {
                        drawMiniLabel(mini, record, motion.angle, opacity)
                        // 唱针不参与盘面旋转和圆形裁切，保留原图比例。
                        val width = record.diameter * .40f
                        drawAsset(
                            arm, record.center.x + record.diameter * .15f,
                            record.center.y - record.diameter * .41f,
                            width, width * arm.height / arm.width, opacity
                        )
                    }
                } else {
                    rotate(motion.angle, record.center) {
                        drawRoundArtwork(mini, record.center, record.diameter / 2, p.mini)
                    }
                }
            }
            if (frame != null && cover > 0f && record.sleeve > 0f) {
                val radius = record.sleeve * (1 - cover * (1 - ratio)) / 2
                drawRoundArtwork(frame, record.center, radius, cover)
                drawCircle(Color(0xff7b2019), radius, record.center, cover, style = Stroke(3.dp.toPx()))
            }
            val halo = motion.rect(PlayerSlot.Disc) ?: return@Canvas
            val opacity = smooth(.62f, .9f, cover)
            if (opacity <= 0f) return@Canvas
            if (arm != null && halo.width > 0f) {
                val unit = halo.width / 272
                val pivot = halo.center + Offset(134 * unit, -92 * unit)
                val lift = 1f - smooth(0f, 1f, contactState.value * smooth(.73f, 1f, cover))
                rotate(-29.5f * lift, pivot) {
                    val sx = unit * 1.1f / 1.15f
                    val sy = unit * 1.19f / 1.15f
                    drawAsset(arm, pivot.x - 96 * sx, pivot.y - 45 * sy, 124 * sx, 207 * sy, opacity)
                }
            } else {
                drawTonearm(
                    halo, armSkin, colors, opacity,
                    tonearmAngle(size.width / density, contactState.value, cover)
                )
            }
        }
        SharedPlayerLabels(motion, track)
        SharedPlayerButtons(motion, playback)
    }
}

private val HALO_SHADOW_COLORS = listOf(Color.Black.copy(alpha = .2f), Color.Transparent)
private val VINYL_GRADIENT_COLORS = listOf(Color(0xff28292f), Color(0xff141518), Color(0xff262830), Color(0xff101114))


private val GROOVE_COLORS = listOf(Color(0xff151515), Color(0xff343333), Color(0xff111111), Color(0xff262525), Color(0xff151515))
private val GROOVE_RADII = floatArrayOf(.51f, .70f, .83f)

private fun DrawScope.drawAsset(
    image: ImageBitmap, x: Float, y: Float, width: Float, height: Float, opacity: Float
) {
    if (width < 1f || height < 1f) return
    drawImage(
        image, dstOffset = IntOffset(x.roundToInt(), y.roundToInt()),
        dstSize = IntSize(width.roundToInt(), height.roundToInt()), alpha = opacity
    )
}

/** 原图花芯中心 (54, 50)，只取直径 30 像素的圆，避开右侧金色唱针。 */
private fun DrawScope.drawMiniLabel(image: ImageBitmap, record: RecordGeometry, angle: Float, opacity: Float) {
    val side = (record.diameter * .33f).roundToInt()
    if (side < 1) return
    val center = record.center
    clipPath(Path().apply { addOval(Rect(center, side / 2f)) }) {
        rotate(angle, center) {
            drawImage(
                image, srcOffset = IntOffset(39, 35), srcSize = IntSize(30, 30),
                dstOffset = IntOffset((center.x - side / 2f).roundToInt(), (center.y - side / 2f).roundToInt()),
                dstSize = IntSize(side, side), alpha = opacity
            )
        }
    }
}

private fun DrawScope.drawRoundArtwork(image: ImageBitmap, origin: Offset, radius: Float, opacity: Float) {
    clipPath(Path().apply { addOval(Rect(origin, radius)) }) {
        drawAsset(image, origin.x - radius, origin.y - radius, 2 * radius, 2 * radius, opacity)
    }
}

/** 以工具栏下沿和标题上沿为界，窄屏隐藏会落在盘面上的烟花。 */
private fun DrawScope.drawFestivalHalo(
    origin: Offset, radius: Float, opacity: Float, decor: ImageBitmap?, motion: AndroidPlayerTransition
) {
    val diameter = radius * 2
    val spread = radius * 1.35f
    val glow = Brush.radialGradient(
        0f to Color.Transparent, .65f to Color(0x88ffac53), 1f to Color.Transparent,
        center = origin, radius = spread
    )
    drawCircle(glow, spread, origin, opacity)
    drawCircle(Color(0xff813526), radius, origin, opacity)
    drawCircle(Color(0xffffdf99), radius, origin, opacity * .45f, style = Stroke(2.dp.toPx()))
    for (sign in listOf(-1f, 1f)) {
        val light = origin + Offset(.71f, .71f) * (sign * radius)
        val reach = .21f * radius
        val flare = Brush.radialGradient(listOf(Color(0xffffedaa), Color(0xa8ffb25e), Color.Transparent), light, reach)
        drawCircle(flare, reach, light, opacity * .55f)
    }
    if (decor == null) return
    val top = maxOf(motion.rect(PlayerSlot.ToolbarEdge)?.bottom ?: 0f, origin.y - diameter * .78f)
    val limit = (motion.rect(PlayerSlot.CoverText)?.top ?: size.height) - 12.dp.toPx()
    val height = minOf(diameter * 1.34f, (limit - top) / .88f)
    if (height <= 0f) return
    val left = origin.x - diameter * .66f
    val width = diameter * 1.32f
    val mask = Path()
    if (origin.y - radius - top < diameter * .17f) {
        mask.addRect(Rect(left + .19f * width, top, left + .81f * width, top + height * .25f))
    }
    clipPath(mask, ClipOp.Difference) {
        drawAsset(decor, left, top, width, height, opacity)
    }
}
