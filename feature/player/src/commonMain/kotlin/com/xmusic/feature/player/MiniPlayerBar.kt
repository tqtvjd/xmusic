package com.xmusic.feature.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.XMusicCoverImage
import com.xmusic.core.designsystem.component.XMusicQueueIcon
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus

/**
 * 悬浮黑胶胶囊迷你播放条：
 * 48.dp 全圆角胶囊，左侧 48.dp 黑胶外环 + 32.dp 共享旋转封面内芯，
 * 中间单行「歌名 - 歌手」，右侧 34.dp 环形进度播放键 + 24.dp 播放队列键。
 */
@Composable
fun MiniPlayerBar(
    playback: PlaybackState,
    vinylRotationDegrees: Float = 0f,
    coverModifier: Modifier = Modifier,
    onOpenFullPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playback.currentTrack ?: return
    val isLoading = playback.status == PlaybackStatus.LOADING ||
        playback.status == PlaybackStatus.BUFFERING
    val isPlaying = playback.status == PlaybackStatus.PLAYING
    val progress = if (playback.durationMs > 0L) {
        (playback.positionMs.toFloat() / playback.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Surface(
        onClick = onOpenFullPlayer,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .height(48.dp)
            .shadow(
                elevation = 16.dp,
                shape = CircleShape,
                ambientColor = Color.Black.copy(alpha = 0.28f),
                spotColor = Color.Black.copy(alpha = 0.32f)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 左侧 48.dp 黑胶唱片外环 + 32.dp 正圆封面内芯（同级叠加，保证 sharedElement 飞行期间同步旋转）
            Box(
                modifier = Modifier.size(48.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationZ = vinylRotationDegrees }
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFF26272B),
                                    Color(0xFF141518),
                                    Color(0xFF2B2D33),
                                    Color(0xFF101114)
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .then(coverModifier)
                ) {
                    XMusicCoverImage(
                        coverUrl = track.coverUrl,
                        contentDescription = track.name,
                        shape = CircleShape,
                        placeholderIconSize = 14.dp,
                        borderWidth = 1.dp,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationZ = vinylRotationDegrees }
                            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            // 中间单行：歌名 - 歌手（错误时提示错误）
            Box(modifier = Modifier.weight(1f)) {
                if (playback.error != null) {
                    Text(
                        text = formatFriendlyError(playback.error!!),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    val primaryColor = MaterialTheme.colorScheme.onSurface
                    val secondaryColor = MaterialTheme.colorScheme.onSurfaceVariant
                    Text(
                        text = buildAnnotatedString {
                            withStyle(
                                SpanStyle(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = primaryColor
                                )
                            ) {
                                append(track.name)
                            }
                            withStyle(
                                SpanStyle(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = secondaryColor
                                )
                            ) {
                                append(" - ${track.artist}")
                            }
                        },
                        maxLines = 1,
                        modifier = Modifier
                            .fillMaxWidth()
                            .basicMarquee(iterations = Int.MAX_VALUE)
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            // 右侧 1：34.dp 环形进度包裹播放/暂停键（居中 16.dp 图标）
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onTogglePlayPause),
                contentAlignment = Alignment.Center
            ) {
                val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
                val progressColor = MaterialTheme.colorScheme.onSurface
                Canvas(modifier = Modifier.size(34.dp)) {
                    val strokeWidth = 2.2.dp.toPx()
                    drawCircle(
                        color = trackColor,
                        style = Stroke(width = strokeWidth)
                    )
                    if (progress > 0f) {
                        drawArc(
                            color = progressColor,
                            startAngle = -90f,
                            sweepAngle = 360f * progress,
                            useCenter = false,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )
                    }
                }
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "暂停" else "播放",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // 右侧 2：24.dp 播放队列键
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onOpenQueue),
                contentAlignment = Alignment.Center
            ) {
                XMusicQueueIcon(
                    size = 24.dp,
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
