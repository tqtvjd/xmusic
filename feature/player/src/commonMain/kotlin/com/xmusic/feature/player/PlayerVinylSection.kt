package com.xmusic.feature.player

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.component.XMusicCoverImage
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.Track

/**
 * 全屏播放页黑胶唱盘视图：极简落针唱针 + 272.dp 光环 + 254.dp 黑胶旋转盘 + 172.dp 共享正圆封面 + 双行歌词预览。
 */
@Composable
fun PlayerVinylSection(
    track: Track,
    isPlaying: Boolean,
    isFavorite: Boolean,
    vinylRotationDegrees: Float,
    lyricLines: List<LyricLine>,
    activeLyricIndex: Int,
    coverModifier: Modifier = Modifier,
    onToggleFavorite: () -> Unit,
    onLongClickFavorite: () -> Unit = {},
    onSwitchToLyrics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val armRotation by animateFloatAsState(
        targetValue = if (isPlaying) 0f else -24f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "tonearmRotation"
    )

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        // 黑胶唱盘与顶部唱针
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onSwitchToLyrics
                ),
            contentAlignment = Alignment.TopCenter
        ) {
            // 先为曲目信息和歌词留出空间，唱盘在剩余区域内按原比例绘制。
            val haloSize = minOf(272.dp, maxWidth, (maxHeight - 30.dp).coerceAtLeast(0.dp))
            val vinylScale = haloSize / 272.dp
            Box(
                modifier = Modifier
                    .padding(top = 30.dp)
                    .size(haloSize)
                    .shadow(
                        elevation = 20.dp,
                        shape = CircleShape,
                        ambientColor = Color.Black.copy(alpha = 0.25f),
                        spotColor = Color.Black.copy(alpha = 0.25f)
                    )
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier.size(254.dp * vinylScale),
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
                                        Color(0xFF28292F),
                                        Color(0xFF141518),
                                        Color(0xFF262830),
                                        Color(0xFF101114)
                                    )
                                )
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape)
                    )
                    Box(
                        modifier = Modifier
                            .size(172.dp * vinylScale)
                            .then(coverModifier)
                    ) {
                        XMusicCoverImage(
                            coverUrl = track.coverUrl,
                            contentDescription = track.name,
                            shape = CircleShape,
                            placeholderIconSize = 54.dp,
                            borderWidth = 2.dp,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { rotationZ = vinylRotationDegrees }
                                .border(2.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        )
                    }
                }
            }

            // 顶部极简唱针（以支点为中心旋转落针/抬针）
            val armColor = MaterialTheme.colorScheme.surface
            val pivotDotColor = MaterialTheme.colorScheme.onSurfaceVariant
            Canvas(
                modifier = Modifier
                    .size(width = 112.dp * vinylScale, height = 82.dp * vinylScale)
                    .graphicsLayer {
                        translationX = (36.dp * vinylScale).toPx()
                        rotationZ = armRotation
                        transformOrigin = TransformOrigin(0.11f, 0.15f)
                    }
            ) {
                val pivot = Offset(size.width * 0.11f, size.height * 0.15f)
                drawCircle(
                    color = armColor.copy(alpha = 0.94f),
                    radius = 9.dp.toPx(),
                    center = pivot
                )
                drawCircle(
                    color = pivotDotColor,
                    radius = 4.dp.toPx(),
                    center = pivot
                )
                val armPath = Path().apply {
                    moveTo(pivot.x + 2.dp.toPx(), pivot.y + 3.dp.toPx())
                    lineTo(size.width * 0.44f, size.height * 0.68f)
                    lineTo(size.width * 0.78f, size.height * 0.80f)
                }
                drawPath(
                    path = armPath,
                    color = armColor.copy(alpha = 0.95f),
                    style = Stroke(
                        width = 4.5.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
                drawLine(
                    color = armColor,
                    start = Offset(size.width * 0.76f, size.height * 0.79f),
                    end = Offset(size.width * 0.88f, size.height * 0.84f),
                    strokeWidth = 8.5.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        // 歌曲标题 / 歌手 + 收藏爱心按钮
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.name,
                    fontSize = 22.sp,
                    lineHeight = 28.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                val artistLine = if (!track.album.isNullOrBlank()) {
                    "${track.artist} · ${track.album}"
                } else {
                    track.artist
                }
                Text(
                    text = artistLine,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            @OptIn(ExperimentalFoundationApi::class)
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .combinedClickable(
                        onClick = onToggleFavorite,
                        onLongClick = onLongClickFavorite
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isFavorite) XMusicIcons.Favorite else XMusicIcons.FavoriteBorder,
                    contentDescription = if (isFavorite) "取消收藏（长按选择分组）" else "收藏（长按选择分组）",
                    tint = if (isFavorite) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }

        // 双行歌词预览（点击切入歌词视图）
        val currentText = lyricLines.getOrNull(activeLyricIndex)?.text
            ?: lyricLines.firstOrNull()?.text
            ?: "暂无歌词，点击查看"
        val nextText = if (activeLyricIndex >= 0) {
            lyricLines.getOrNull(activeLyricIndex + 1)?.text.orEmpty()
        } else {
            lyricLines.getOrNull(1)?.text.orEmpty()
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onSwitchToLyrics)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = currentText,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            if (nextText.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = nextText,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
