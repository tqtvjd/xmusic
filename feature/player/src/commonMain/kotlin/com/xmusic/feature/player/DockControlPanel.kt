package com.xmusic.feature.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.XMusicQueueIcon
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicFloatingLevel
import com.xmusic.core.designsystem.theme.rememberDockTokens
import com.xmusic.core.designsystem.theme.xmusicFloatingShadow
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.player.actions
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 精简模式（compactNav）下从右下角唱片胶囊上方原位展开的悬浮控制面板。
 * 支持点击歌名进全屏、收藏/上一首/下一首/队列、紧凑进度拖动与下拉跟手收起。
 */
@Composable
fun DockControlPanel(
    playback: PlaybackState,
    isFavorite: Boolean,
    transition: PlayerTransition,
    surfaceAnchorActive: Boolean = true,
    onOpenFullPlayer: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSkipToPrevious: () -> Unit,
    onSkipToNext: () -> Unit,
    onOpenQueue: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playback.currentTrack ?: return
    val palette = miniPalette()
    val dockTokens = rememberDockTokens(palette?.accent)
    val actions = playback.actions()
    val panelShape = RoundedCornerShape(24.dp)
    val panelBackground = playerBackground(mini = true)

    val scope = rememberCoroutineScope()
    val pullOffsetPx = remember { Animatable(0f) }
    var dragPullPx by remember { mutableFloatStateOf(0f) }
    var isDraggingPull by remember { mutableStateOf(false) }
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    Surface(
        shape = panelShape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, dockTokens.miniBorder),
        modifier = modifier
            .fillMaxWidth()
            .then(if (surfaceAnchorActive) transition.surfaceAnchor(24.dp) else Modifier)
            .graphicsLayer {
                val maxPullPx = 68.dp.toPx().coerceAtLeast(1f)
                val currentPull = if (isDraggingPull) dragPullPx else pullOffsetPx.value
                val pull = (currentPull / maxPullPx).coerceIn(0f, 1f)
                translationY = 38.dp.toPx() * pull
                val s = 1f - 0.055f * pull
                scaleX = s
                scaleY = s
                alpha = 1f - 0.35f * pull
            }
            .xmusicFloatingShadow(panelShape, XMusicFloatingLevel.MiniBar)
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var startedDownPull = false
                    var dragPx = 0f
                    tracker.resetTracking()
                    val slop = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
                        if (over > 0f && abs(over) >= abs(change.positionChange().x)) {
                            startedDownPull = true
                            change.consume()
                        }
                    }
                    if (slop != null && startedDownPull) {
                        isDraggingPull = true
                        dragPx = (slop.position.y - down.position.y).coerceAtLeast(0f)
                        dragPullPx = dragPx
                        tracker.addPosition(slop.uptimeMillis, slop.position)
                        val completed = verticalDrag(slop.id) { change ->
                            dragPx = (dragPx + change.positionChange().y).coerceAtLeast(0f)
                            dragPullPx = dragPx
                            tracker.addPosition(change.uptimeMillis, change.position)
                            change.consume()
                        }
                        val velocityY = tracker.calculateVelocity().y
                        val dismiss = completed && (
                            dragPx >= 34.dp.toPx() ||
                                (dragPx >= 16.dp.toPx() && velocityY >= 550.dp.toPx())
                            )
                        isDraggingPull = false
                        if (dismiss) {
                            dragPullPx = 0f
                            scope.launch { pullOffsetPx.snapTo(0f) }
                            currentOnDismiss()
                        } else {
                            val releasePx = dragPx
                            dragPullPx = 0f
                            scope.launch {
                                pullOffsetPx.snapTo(releasePx)
                                pullOffsetPx.animateTo(0f, tween(180))
                            }
                        }
                    }
                }
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(panelBackground)
                .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val hasArtist = track.artist.isNotBlank()
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .then(transition.panelSource(PlayerSlot.PanelText))
                        .then(transition.drag)
                        .clickable(onClick = onOpenFullPlayer)
                        .padding(vertical = 2.dp)
                        .semantics {
                            contentDescription = if (hasArtist) {
                                "打开全屏播放，${track.name}，${track.artist}"
                            } else {
                                "打开全屏播放，${track.name}"
                            }
                        }
                ) {
                    Text(
                        text = track.name,
                        fontSize = 15.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = dockTokens.miniInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (hasArtist) {
                        Text(
                            text = track.artist,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = dockTokens.miniSecondaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                PanelIconButton(
                    modifier = transition.panelSource(PlayerSlot.PanelFavorite),
                    description = if (isFavorite) "取消收藏" else "收藏",
                    onClick = onToggleFavorite
                ) {
                    Icon(
                        imageVector = if (isFavorite) XMusicIcons.Favorite else XMusicIcons.FavoriteBorder,
                        contentDescription = null,
                        tint = if (isFavorite) dockTokens.miniAccent else dockTokens.miniInk,
                        modifier = Modifier.size(21.dp)
                    )
                }
                PanelIconButton(
                    modifier = transition.panelSource(PlayerSlot.PanelPrevious),
                    description = "上一首",
                    enabled = actions.previous,
                    onClick = onSkipToPrevious
                ) {
                    Icon(
                        imageVector = XMusicIcons.SkipPrevious,
                        contentDescription = null,
                        tint = if (actions.previous) dockTokens.miniInk else dockTokens.miniInk.copy(alpha = 0.38f),
                        modifier = Modifier.size(24.dp)
                    )
                }
                PanelIconButton(
                    modifier = transition.panelSource(PlayerSlot.PanelNext),
                    description = "下一首",
                    enabled = actions.next,
                    onClick = onSkipToNext
                ) {
                    Icon(
                        imageVector = XMusicIcons.SkipNext,
                        contentDescription = null,
                        tint = if (actions.next) dockTokens.miniInk else dockTokens.miniInk.copy(alpha = 0.38f),
                        modifier = Modifier.size(24.dp)
                    )
                }
                PanelIconButton(
                    modifier = transition.panelSource(PlayerSlot.PanelQueue),
                    description = "播放队列",
                    onClick = onOpenQueue
                ) {
                    XMusicQueueIcon(size = 22.dp, tint = dockTokens.miniInk)
                }
            }

            DockTimelineRow(
                transition = transition,
                positionMs = playback.positionMs,
                durationMs = playback.durationMs,
                enabled = playback.durationMs > 0L,
                accentColor = dockTokens.miniAccent,
                trackColor = dockTokens.miniBorder,
                timeColor = dockTokens.miniSecondaryInk,
                shadowColor = dockTokens.shadow,
                onSeekTo = onSeekTo,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 6.dp)

            )
        }
    }
}

@Composable
private fun PanelIconButton(
    description: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = description,
                onClick = onClick
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun DockTimelineRow(
    transition: PlayerTransition,
    positionMs: Long,
    durationMs: Long,
    enabled: Boolean,
    accentColor: Color,
    trackColor: Color,
    timeColor: Color,
    shadowColor: Color,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var draggingFraction by remember { mutableStateOf<Float?>(null) }
    val safeDuration = durationMs.coerceAtLeast(0L)
    val playedFraction = draggingFraction ?: if (safeDuration > 0L) {
        (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val shownMs = if (draggingFraction != null && safeDuration > 0L) {
        (draggingFraction!! * safeDuration).toLong()
    } else {
        positionMs.coerceAtLeast(0L)
    }
    val timeStyle = TextStyle(
        fontSize = 11.sp,
        color = timeColor,
        fontFeatureSettings = "tnum"
    )

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = formatTimeMs(shownMs), style = timeStyle, modifier = transition.panelSource(PlayerSlot.PanelElapsed))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .padding(horizontal = 10.dp)
                .then(transition.panelSource(PlayerSlot.PanelTimeline))
                .pointerInput(enabled, safeDuration) {
                    if (!enabled || safeDuration <= 0L) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        var current = (down.position.x / width).coerceIn(0f, 1f)
                        val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                            change.consume()
                        }
                        if (slop != null) {
                            current = (slop.position.x / width).coerceIn(0f, 1f)
                            draggingFraction = current
                            val completed = horizontalDrag(slop.id) { change ->
                                change.consume()
                                current = (change.position.x / width).coerceIn(0f, 1f)
                                draggingFraction = current
                            }
                            draggingFraction = null
                            if (completed) {
                                onSeekTo((current * safeDuration).toLong())
                            }
                        } else {
                            // 区分轻点跳转与垂直下拉被拦截/取消
                            val up = currentEvent.changes.firstOrNull { it.id == down.id }
                            if (up != null && !up.pressed && !up.isConsumed) {
                                onSeekTo((current * safeDuration).toLong())
                            }
                            draggingFraction = null
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(18.dp)
            ) {
                val trackHeight = 4.dp.toPx()
                val cy = size.height / 2f
                val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(0f, cy - trackHeight / 2f),
                    size = Size(size.width, trackHeight),
                    cornerRadius = corner
                )
                val activeWidth = size.width * playedFraction
                if (activeWidth > 0f) {
                    drawRoundRect(
                        color = accentColor,
                        topLeft = Offset(0f, cy - trackHeight / 2f),
                        size = Size(activeWidth, trackHeight),
                        cornerRadius = corner
                    )
                }
                val thumbScale = if (draggingFraction != null) 1.35f else 1f
                val thumbRadius = 5.5.dp.toPx() * thumbScale
                val thumbX = activeWidth.coerceIn(thumbRadius, (size.width - thumbRadius).coerceAtLeast(thumbRadius))
                drawCircle(
                    color = shadowColor,
                    radius = thumbRadius + 1.dp.toPx(),
                    center = Offset(thumbX, cy + 0.5.dp.toPx())
                )
                drawCircle(
                    color = accentColor,
                    radius = thumbRadius,
                    center = Offset(thumbX, cy)
                )
            }
        }
        Text(text = formatTimeMs(safeDuration), style = timeStyle, modifier = transition.panelSource(PlayerSlot.PanelDuration))
    }
}
