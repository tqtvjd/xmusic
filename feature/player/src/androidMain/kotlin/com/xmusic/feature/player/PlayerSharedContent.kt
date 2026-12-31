package com.xmusic.feature.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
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
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.rememberDockTokens
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import kotlinx.coroutines.delay

private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

/** 固定字号排版一次，转场中只改变缩放和可视宽度，避免长歌名反复重排。 */
@Composable
internal fun SharedPlayerLabels(motion: AndroidPlayerTransition, track: Track) {
    val measure = rememberTextMeasurer()
    val colors = playerColors()
    val derivedPalette = miniPalette()
    val dockTokens = rememberDockTokens(derivedPalette?.accent)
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
    Canvas(Modifier.fillMaxSize().graphicsLayer()) {
        val fallback = motion.rect(PlayerSlot.MiniText)
            ?: motion.rect(PlayerSlot.MiniDisc)?.let { disc ->
                Rect(disc.right + 9.dp.toPx(), disc.top, disc.right + 160.dp.toPx(), disc.bottom)
            }
            ?: motion.rect(PlayerSlot.CoverText)
            ?: motion.rect(PlayerSlot.LyricText)
            ?: return@Canvas
        val panel = motion.dockPanelExpanded
        val folded = motion.compactDockSplit && motion.routeExpansion < .01f && !panel
        val mini = when {
            panel -> motion.rect(PlayerSlot.PanelText)
            folded -> motion.rect(if (motion.detail == PlayerPage.Lyrics) PlayerSlot.LyricText else PlayerSlot.CoverText)
            else -> motion.rect(PlayerSlot.MiniText)
        } ?: fallback
        val cover = motion.rect(PlayerSlot.CoverText) ?: fallback
        val lyrics = motion.rect(PlayerSlot.LyricText) ?: fallback
        val p = motion.frame.position
        val a = motion.frame.artist
        val open = 1f - p.mini
        val splitFade = when {
            panel -> motion.panelTransfer()
            else -> maxOf(smooth(.20f, .68f, motion.routeExpansion), smooth(.08f, .42f, open))
        }
        if (splitFade <= 0f) return@Canvas

        // 停靠态采用 V5 双行布局（有歌手时标题 14sp 居中偏上、歌手 12sp 居中偏下；无歌手时标题垂直居中），展开全屏时平滑插值至全屏字号与位置。
        val hasArtist = track.artist.isNotBlank()
        val titleMiniWidth = minOf(title.size.width * 14f / 22f, mini.width).coerceAtLeast(0f)
        val artistMiniWidth = minOf(artist.size.width * 12f / 15f, mini.width).coerceAtLeast(0f)
        val arc = p.cover * p.lyrics * ((motion.rect(PlayerSlot.Disc)?.width ?: 272.dp.toPx()) - 44.dp.toPx())
        val x = p.blend(mini.left, cover.left, lyrics.left) + arc
        val miniTitleOffsetPx = if (folded) -9.dp.toPx() else resolveMiniTitleCenterOffsetDp(track.artist).dp.toPx()
        val y = p.blend(mini.center.y + miniTitleOffsetPx, cover.center.y - 11.dp.toPx(), lyrics.center.y - 8.dp.toPx())
        fun artistY(v: PlayerWeights) =
            v.blend(mini.center.y + 9.dp.toPx(), cover.center.y + 13.dp.toPx(), lyrics.center.y + 10.dp.toPx())
        val stagger = smooth(0f, .24f, open) * p.mini
        val ay = artistY(p) + maxOf(14.dp.toPx() * stagger, minOf(10.dp.toPx(), artistY(a) - artistY(p)))
        val ax = a.blend(mini.left, cover.left, lyrics.left) + arc + 16.dp.toPx() * stagger
        val width = p.blend(titleMiniWidth, cover.width, lyrics.width)
        val toolsLimit = mix(minOf(width, lyrics.right - x), width, smooth(15f, 50f, (y - lyrics.bottom) / density))

        val titleColor = lerp(dockTokens.miniInk, colors.onSurface, open)
        val artistColor = lerp(dockTokens.miniSecondaryInk, colors.onSurfaceVariant, open)

        drawLabel(title, x, y, minOf(width, toolsLimit), p.blend(14f, 22f, 15f) / 22f, splitFade, titleColor)
        val ratio = a.blend(12f, 15f, 12f) / 15f
        val artistWidth = a.blend(artistMiniWidth, cover.width, lyrics.width)
        if (hasArtist) {
            drawLabel(artist, ax, ay, artistWidth, ratio, splitFade, artistColor)
        }
        val advance = if (hasArtist) artist.size.width * ratio else 0f
        drawLabel(album, ax + advance, ay, artistWidth - advance, ratio, smooth(.72f, .98f, a.cover) * splitFade, artistColor)
    }
}

private fun DrawScope.drawLabel(
    text: TextLayoutResult,
    x: Float,
    cy: Float,
    width: Float,
    ratio: Float,
    alpha: Float = 1f,
    color: Color = Color.Unspecified
) {
    if (width <= 0 || alpha <= 0) return
    val y = cy - text.size.height * ratio / 2
    clipRect(left = x, right = x + width) {
        scale(ratio, ratio, Offset(x, y)) {
            val origin = Offset(x, y)
            // 渐隐只影响当前文字。画笔使用缩放前的文字局部坐标，避免离屏合成整块屏幕。
            if (text.size.width * ratio > width + 1f) {
                val end = width / ratio
                val fade = minOf(width / 2, 18.dp.toPx()) / ratio
                val brush = Brush.horizontalGradient(listOf(color, color.copy(alpha = 0f)), end - fade, end)
                drawText(text, brush = brush, topLeft = origin, alpha = alpha)
            } else {
                drawText(text, color = color, topLeft = origin, alpha = alpha)
            }
        }
    }
}

private fun AndroidPlayerTransition.buttonCenter(small: PlayerSlot, large: PlayerSlot, density: Float = 1f): Offset {
    val b = rect(large)?.center
    val a = when {
        small == PlayerSlot.MiniPlay -> rect(small)?.center
        dockPanelExpanded -> rect(if (small == PlayerSlot.MiniNext) PlayerSlot.PanelNext else PlayerSlot.PanelQueue)?.center
        compactDockSplit && routeExpansion <= .01f -> b
        else -> rect(small)?.center
    }
    if (a == null) return b ?: Offset.Unspecified
    if (b == null) return a
    if (dockPanelExpanded && small != PlayerSlot.MiniPlay) {
        val t = 1f - frame.position.mini
        val arc = if (small == PlayerSlot.MiniNext) 80f * density * t * (1f - t) else 0f
        return Offset(mix(a.x, b.x, t) + arc, mix(a.y, b.y, panelButtonTravel(t)))
    }
    return b + (a - b) * frame.position.mini
}

@Composable
internal fun SharedPlayerButtons(motion: AndroidPlayerTransition, playback: PlaybackState) {
    val colors = playerColors()
    val skin = LocalFestivalSkin.current
    val derivedPalette = miniPalette()
    val dockTokens = rememberDockTokens(derivedPalette?.accent)
    val currentPlayback by rememberUpdatedState(playback)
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

    Canvas(Modifier.fillMaxSize()) {
        val latest = currentPlayback
        val progress = PlaybackLoadingSpinnerPolicy.resolveMiniRingProgress(
            positionMs = latest.positionMs,
            durationMs = latest.durationMs,
            showLoadingSpinner = showSpinner
        )
        val center = motion.buttonCenter(PlayerSlot.MiniPlay, PlayerSlot.Play)
        if (center == Offset.Unspecified) return@Canvas
        val open = 1 - motion.frame.position.mini
        val ring = 1 - smooth(.14f, .54f, open)
        val radius = 16.dp.toPx()
        val stroke = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(dockTokens.miniAccent, radius, center, alpha = .28f * ring, style = stroke)
        if (progress > 0f) {
            drawArc(
                dockTokens.miniAccent,
                -90f,
                progress * 360f,
                false,
                center - Offset(radius, radius),
                Size(radius * 2, radius * 2),
                alpha = ring,
                style = stroke
            )
        }
        val fill = smooth(.32f, .65f, open)
        val r = radius * (1 + open)
        val playBrush = skin?.brushOrNull("playButton")
        if (skin == null || playBrush == null) {
            drawCircle(colors.primary, r, center, alpha = fill)
        } else if (fill > 0f) {
            val rim = skin.colorOrNull("playButton.ringColor") ?: colors.primary
            val glow = skin.colorOrNull("playButton.glowColor") ?: colors.primary.copy(alpha = 0.35f)
            val spread = r * 1.58f
            drawCircle(Brush.radialGradient(listOf(glow, glow, Color.Transparent), center, spread), spread, center, fill * .65f)
            // 径向材质限定在按钮自身坐标系，避免将整屏中心作为渐变原点。
            inset(center.x - r, center.y - r, size.width - center.x - r, size.height - center.y - r) {
                drawCircle(playBrush, r, alpha = fill)
            }
            if (skin.isDoubleRingPlayButton) {
                drawCircle(rim, r + 1.dp.toPx(), center, fill, style = Stroke(2.dp.toPx()))
                drawCircle(Color(0xff48150e), r - 1.5.dp.toPx(), center, fill, style = Stroke(3.dp.toPx()))
                drawCircle(rim, r - 4.dp.toPx(), center, fill * .45f, style = Stroke(1.5.dp.toPx()))
            }
        }
    }

    fun icon(small: PlayerSlot, large: PlayerSlot, miniSize: Float, fullSize: Float, hideInCompactSplit: Boolean = false) =
        Modifier.size(fullSize.dp).graphicsLayer {
            val center = motion.buttonCenter(small, large, density)
            val splitAlpha = when {
                !hideInCompactSplit -> 1f
                motion.dockPanelExpanded -> motion.panelTransfer() *
                    motion.panelVisibility(center, density, small == PlayerSlot.MiniQueue)
                else -> maxOf(
                    smooth(.68f, .94f, motion.routeExpansion),
                    smooth(.10f, .45f, 1f - motion.frame.position.mini)
                )
            }
            alpha = if (center == Offset.Unspecified) 0f else splitAlpha
            if (alpha > 0f) {
                translationX = center.x - size.width / 2
                translationY = center.y - size.height / 2
                scaleX = mix(1f, miniSize / fullSize, motion.frame.position.mini)
                scaleY = scaleX
            }
        }.clearAndSetSemantics {}

    Box(icon(PlayerSlot.MiniPlay, PlayerSlot.Play, 16f, if (skin == null) 32f else 37f), contentAlignment = Alignment.Center) {
        // 仅在绘制阶段通过双层 alpha 交叉淡变，避免转场/拖拽每帧触发 Composition 重组。
        if (showSpinner) {
            CircularProgressIndicator(
                Modifier.fillMaxSize().graphicsLayer {
                    alpha = 1f - smooth(.32f, .65f, 1 - motion.frame.position.mini)
                },
                color = dockTokens.miniInk,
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
                dockTokens.miniInk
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
    Box(icon(PlayerSlot.MiniNext, PlayerSlot.Next, 24f, 30f, hideInCompactSplit = true)) {
        Icon(
            XMusicIcons.SkipNext,
            null,
            Modifier.fillMaxSize().graphicsLayer {
                alpha = 1f - smooth(.32f, .65f, 1 - motion.frame.position.mini)
            },
            dockTokens.miniInk
        )
        Icon(
            XMusicIcons.SkipNext,
            null,
            Modifier.fillMaxSize().graphicsLayer {
                alpha = smooth(.32f, .65f, 1 - motion.frame.position.mini)
            },
            colors.onSurface
        )
    }
    Box(icon(PlayerSlot.MiniQueue, PlayerSlot.Queue, 24f, 22f, hideInCompactSplit = true)) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                alpha = 1f - smooth(.32f, .65f, 1 - motion.frame.position.mini)
            }
        ) {
            XMusicQueueIcon(size = 22.dp, tint = dockTokens.miniInk)
        }
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                alpha = smooth(.32f, .65f, 1 - motion.frame.position.mini)
            }
        ) {
            XMusicQueueIcon(size = 22.dp, tint = colors.onSurface)
        }
    }
}
