package com.xmusic.feature.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.XMusicQueueIcon
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

/** 固定字号排版一次，转场中只改变缩放和可视宽度，避免长歌名反复重排。 */
@Composable
internal fun SharedPlayerLabels(motion: AndroidPlayerTransition, track: Track) {
    val measure = rememberTextMeasurer()
    val colors = MaterialTheme.colorScheme
    val titleStyle = TextStyle(color = colors.onSurface, fontWeight = FontWeight.Bold, fontSize = 22.sp)
    val artistStyle = TextStyle(color = colors.onSurfaceVariant, fontSize = 15.sp)
    val title = remember(measure, track.name, titleStyle) {
        measure.measure(track.name, titleStyle, softWrap = false, maxLines = 1)
    }
    val artist = remember(measure, track.artist, artistStyle) {
        measure.measure(track.artist, artistStyle, softWrap = false, maxLines = 1)
    }
    val album = remember(measure, track.album, artistStyle) {
        measure.measure(track.album.takeUnless { it.isBlank() }?.let { " · $it" }.orEmpty(), artistStyle, softWrap = false)
    }
    val dash = remember(measure, artistStyle) { measure.measure(" - ", artistStyle) }
    Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val fallback = motion.rect(PlayerSlot.MiniText) ?: motion.rect(PlayerSlot.CoverText)
            ?: motion.rect(PlayerSlot.LyricText) ?: return@Canvas
        val mini = motion.rect(PlayerSlot.MiniText) ?: fallback
        val cover = motion.rect(PlayerSlot.CoverText) ?: fallback
        val lyrics = motion.rect(PlayerSlot.LyricText) ?: fallback
        val p = motion.frame.position
        val a = motion.frame.artist
        val open = 1 - p.mini
        val separator = if (track.artist.isBlank()) 0f else dash.size.width * 13 / 15f
        val artistMini = minOf(mini.width * .42f, artist.size.width * 13 / 15f)
        val titleMini = minOf(title.size.width * 14 / 22f, mini.width - separator - artistMini).coerceAtLeast(0f)
        val miniArtistX = mini.left + titleMini + separator
        val arc = p.cover * p.lyrics * ((motion.rect(PlayerSlot.Disc)?.width ?: 272.dp.toPx()) - 44.dp.toPx())
        val x = p.blend(mini.left, cover.left, lyrics.left) + arc
        val y = p.blend(mini.center.y, cover.center.y - 11.dp.toPx(), lyrics.center.y - 8.dp.toPx())
        fun artistY(v: PlayerWeights) =
            v.blend(mini.center.y, cover.center.y + 13.dp.toPx(), lyrics.center.y + 10.dp.toPx())
        val stagger = smooth(0f, .24f, open) * p.mini
        val ay = artistY(p) + maxOf(20.dp.toPx() * stagger, minOf(10.dp.toPx(), artistY(a) - artistY(p)))
        val axPath = a.blend(miniArtistX, cover.left, lyrics.left) + arc + 24.dp.toPx() * stagger
        val sameRow = (1 - smooth(22f, 34f, (ay - y) / density)) * (1 - smooth(.21f, .33f, open))
        val ax = mix(axPath, maxOf(axPath, x + titleMini + minOf(separator, 7.dp.toPx())), sameRow)
        val width = p.blend(titleMini, cover.width, lyrics.width)
        val titleLimit = mix(width, minOf(width, ax - x - 5.dp.toPx()), sameRow)
        val toolsLimit = mix(minOf(width, lyrics.right - x), width, smooth(15f, 50f, (y - lyrics.bottom) / density))
        drawLabel(title, x, y, minOf(titleLimit, toolsLimit), p.blend(14f, 22f, 15f) / 22)
        if (separator > 0f && open < .025f) {
            drawLabel(dash, mini.left + titleMini, mini.center.y, separator, 13 / 15f, 1 - smooth(0f, .025f, open))
        }
        val ratio = a.blend(13f, 15f, 12f) / 15
        val artistWidth = a.blend(artistMini, cover.width, lyrics.width)
        drawLabel(artist, ax, ay, artistWidth, ratio)
        val advance = artist.size.width * ratio
        drawLabel(album, ax + advance, ay, artistWidth - advance, ratio, smooth(.72f, .98f, a.cover))
    }
}

private fun DrawScope.drawLabel(
    text: TextLayoutResult, x: Float, cy: Float, width: Float, ratio: Float, alpha: Float = 1f
) {
    if (width <= 0 || alpha <= 0) return
    val y = cy - text.size.height * ratio / 2
    clipRect(left = x, right = x + width) {
        scale(ratio, ratio, Offset(x, y)) { drawText(text, topLeft = Offset(x, y), alpha = alpha) }
        if (text.size.width * ratio > width + 1f) {
            val fade = minOf(width / 2, 18.dp.toPx())
            val left = x + width - fade
            drawRect(
                Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), left, left + fade),
                Offset(left, y), Size(fade, text.size.height * ratio), blendMode = BlendMode.DstOut
            )
        }
    }
}

private fun AndroidPlayerTransition.buttonCenter(small: PlayerSlot, large: PlayerSlot): Offset {
    val a = rect(small)?.center
    val b = rect(large)?.center
    if (a == null) return b ?: Offset.Unspecified
    if (b == null) return a
    return b + (a - b) * frame.position.mini
}

@Composable
internal fun SharedPlayerButtons(motion: AndroidPlayerTransition, playback: PlaybackState) {
    val colors = MaterialTheme.colorScheme
    val hasTrack = playback.currentTrack != null
    val isLoading = PlaybackLoadingSpinnerPolicy.isLoadingStatus(playback.status) && hasTrack

    var showSpinner by remember { mutableStateOf(false) }
    var spinnerShownAtMs by remember { mutableLongStateOf(0L) }
    var lastStablePlaying by remember { mutableStateOf(playback.status == PlaybackStatus.PLAYING) }

    LaunchedEffect(playback.status, hasTrack) {
        if (!isLoading) {
            lastStablePlaying = playback.status == PlaybackStatus.PLAYING
        }
        when {
            PlaybackLoadingSpinnerPolicy.shouldClearImmediately(playback.status, hasTrack) -> {
                showSpinner = false
                spinnerShownAtMs = 0L
            }
            isLoading -> {
                if (!showSpinner) {
                    delay(PlaybackLoadingSpinnerPolicy.SHOW_DELAY_MS)
                    showSpinner = true
                    spinnerShownAtMs = android.os.SystemClock.elapsedRealtime()
                }
            }
            showSpinner -> {
                val remain = PlaybackLoadingSpinnerPolicy.remainingMinVisibleMs(
                    shownAtMs = spinnerShownAtMs,
                    nowMs = android.os.SystemClock.elapsedRealtime()
                )
                if (remain > 0L) {
                    delay(remain)
                }
                showSpinner = false
                spinnerShownAtMs = 0L
            }
        }
    }

    val progress = PlaybackLoadingSpinnerPolicy.resolveMiniRingProgress(
        positionMs = playback.positionMs,
        durationMs = playback.durationMs,
        showLoadingSpinner = showSpinner
    )
    Canvas(Modifier.fillMaxSize()) {
        val center = motion.buttonCenter(PlayerSlot.MiniPlay, PlayerSlot.Play)
        if (center == Offset.Unspecified) return@Canvas
        val open = 1 - motion.frame.position.mini
        val ring = 1 - smooth(.14f, .54f, open)
        val radius = 16.dp.toPx()
        val stroke = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(colors.onSurface, radius, center, alpha = .14f * ring, style = stroke)
        if (progress > 0f) {
            drawArc(
                colors.onSurface,
                -90f,
                progress * 360f,
                false,
                center - Offset(radius, radius),
                Size(radius * 2, radius * 2),
                alpha = ring,
                style = stroke
            )
        }
        drawCircle(colors.primary, radius * (1 + open), center, alpha = smooth(.32f, .65f, open))
    }

    fun icon(small: PlayerSlot, large: PlayerSlot, miniSize: Float, fullSize: Float) =
        Modifier.size(fullSize.dp).graphicsLayer {
            val center = motion.buttonCenter(small, large)
            alpha = if (center == Offset.Unspecified) 0f else 1f
            if (alpha > 0f) {
                translationX = center.x - size.width / 2
                translationY = center.y - size.height / 2
                scaleX = mix(1f, miniSize / fullSize, motion.frame.position.mini)
                scaleY = scaleX
            }
        }.clearAndSetSemantics {}

    Box(icon(PlayerSlot.MiniPlay, PlayerSlot.Play, 16f, 32f), contentAlignment = Alignment.Center) {
        // 仅在绘制阶段通过双层 alpha 交叉淡变，避免转场/拖拽每帧触发 Composition 重组。
        if (showSpinner) {
            CircularProgressIndicator(
                Modifier.fillMaxSize().graphicsLayer {
                    alpha = 1f - smooth(.32f, .65f, 1 - motion.frame.position.mini)
                },
                color = colors.onSurface,
                strokeWidth = 2.dp
            )
            CircularProgressIndicator(
                Modifier.fillMaxSize().graphicsLayer {
                    alpha = smooth(.32f, .65f, 1 - motion.frame.position.mini)
                },
                color = colors.onPrimary,
                strokeWidth = 2.dp
            )
        } else {
            val showPause = if (isLoading) lastStablePlaying else playback.status == PlaybackStatus.PLAYING
            val playIcon = if (showPause) XMusicIcons.Pause else XMusicIcons.PlayArrow
            Icon(
                playIcon,
                null,
                Modifier.fillMaxSize().graphicsLayer {
                    alpha = 1f - smooth(.32f, .65f, 1 - motion.frame.position.mini)
                },
                colors.onSurface
            )
            Icon(
                playIcon,
                null,
                Modifier.fillMaxSize().graphicsLayer {
                    alpha = smooth(.32f, .65f, 1 - motion.frame.position.mini)
                },
                colors.onPrimary
            )
        }
    }
    Icon(XMusicIcons.SkipNext, null, icon(PlayerSlot.MiniNext, PlayerSlot.Next, 24f, 30f), colors.onSurface)
    Box(icon(PlayerSlot.MiniQueue, PlayerSlot.Queue, 24f, 22f)) {
        XMusicQueueIcon(size = 22.dp, tint = colors.onSurface)
    }
}
