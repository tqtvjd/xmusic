package com.xmusic.feature.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.xmusic.core.designsystem.component.XMusicCoverImage
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus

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
    val colors = MaterialTheme.colorScheme
    val playing = playback.status == PlaybackStatus.PLAYING
    val contactState = animateFloatAsState(
        targetValue = if (playing) 1f else 0f,
        animationSpec = tween(210),
        label = "唱针落下"
    )
    val armPath = remember { Path() }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val record = motion.record(density) ?: return@Canvas
            val p = motion.frame.position
            val center = record.center
            val radius = record.diameter / 2
            if (radius <= 0f) return@Canvas
            val halo = smooth(.15f, .96f, p.cover)
            if (halo > 0f) {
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
            if (opacity > 0f) {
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
            borderWidth = 2.dp,
            modifier = Modifier.size(172.dp).graphicsLayer {
                val record = motion.record(density)
                alpha = if (record == null) 0f else 1f
                if (record != null) {
                    translationX = record.center.x - size.width / 2
                    translationY = record.center.y - size.height / 2
                    scaleX = record.sleeve / size.width
                    scaleY = scaleX
                    rotationZ = motion.angle
                }
            }
        )
        Canvas(Modifier.fillMaxSize()) {
            val halo = motion.rect(PlayerSlot.Disc) ?: return@Canvas
            val cover = motion.frame.position.cover
            val opacity = smooth(.62f, .9f, cover)
            if (opacity <= 0f) return@Canvas
            val metal = if (colors.background.red < .5f) colors.onSurface else colors.surface
            val unit = halo.width / 272f
            translate(halo.center.x + 2 * unit, halo.top - 18 * unit) {
                rotate(-24f * (1 - contactState.value * smooth(.73f, 1f, cover)), Offset.Zero) {
                    drawArm(armPath, unit, metal.copy(alpha = opacity), colors.onSurfaceVariant.copy(alpha = opacity))
                }
            }
        }
        SharedPlayerLabels(motion, track)
        SharedPlayerButtons(motion, playback)
    }
}

private val HALO_SHADOW_COLORS = listOf(Color.Black.copy(alpha = .2f), Color.Transparent)
private val VINYL_GRADIENT_COLORS = listOf(Color(0xff28292f), Color(0xff141518), Color(0xff262830), Color(0xff101114))

private fun DrawScope.drawArm(path: Path, unit: Float, metal: Color, pivot: Color) {
    drawCircle(metal, 9 * unit, Offset.Zero)
    drawCircle(pivot, 4 * unit, Offset.Zero)
    path.rewind()
    path.moveTo(3 * unit, 4 * unit)
    path.lineTo(38 * unit, 45 * unit)
    path.lineTo(76 * unit, 55 * unit)
    drawPath(path, metal, style = Stroke(4.5f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawLine(metal, Offset(74 * unit, 55 * unit), Offset(86 * unit, 58 * unit), 9 * unit, StrokeCap.Round)
}
