package com.xmusic.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.XMusicRadius
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track

/** 列表只订阅当前歌曲标识和状态，不随播放进度重组。 */
data class TrackRowPlayback(val platform: MusicPlatform, val id: String, val status: PlaybackStatus)

enum class WaveStyle { Index, Cover, Background, Ring, ColorRing }

@Composable
expect fun XMusicPlaybackWave(active: Boolean, style: WaveStyle, modifier: Modifier = Modifier)

/**
 * 标准歌曲列表行：支持序号模式（可开启 Top 3 主色高亮）或 46.dp 封面模式，
 * 正在播放时显示 primaryContainer 底色与主色播放指示，内含填充式音质徽标。
 */
@Composable
fun XMusicTrackRow(
    track: Track,
    playback: TrackRowPlayback?,
    onClick: () -> Unit,
    onAddToQueue: (() -> Unit)? = null,
    index: Int? = null,
    showCover: Boolean = false,
    showPlatformBadge: Boolean = false,
    highlightTop3: Boolean = false,
    trailingContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isCurrent = playback?.platform == track.platform && playback.id == track.id
    val active = playback?.status == PlaybackStatus.PLAYING
    val rowBg = if (isCurrent) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
    } else {
        Color.Transparent
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clip(RoundedCornerShape(XMusicRadius.sm))
            .background(rowBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showCover) {
            val coverShape = RoundedCornerShape(XMusicRadius.sm)
            Box {
                XMusicCoverImage(
                    coverUrl = track.coverUrl,
                    contentDescription = track.name,
                    shape = coverShape,
                    placeholderIconSize = 20.dp,
                    borderWidth = 0.dp,
                    modifier = Modifier
                        .size(46.dp)
                        .shadow(
                            elevation = 6.dp,
                            shape = coverShape,
                            ambientColor = Color.Black.copy(alpha = 0.22f),
                            spotColor = Color.Black.copy(alpha = 0.26f)
                        )
                )
                if (isCurrent) {
                    XMusicPlaybackWave(
                        active, WaveStyle.Cover,
                        Modifier.matchParentSize().clip(coverShape).background(Color.Black.copy(alpha = 0.4f))
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
        } else if (index != null) {
            Box(
                modifier = Modifier.width(28.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isCurrent) {
                    XMusicPlaybackWave(active, WaveStyle.Index, Modifier.size(20.dp))
                } else {
                    val isTop3 = highlightTop3 && index in 1..3
                    Text(
                        text = index.toString(),
                        fontSize = 14.sp,
                        fontWeight = if (isTop3) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (isTop3) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        textAlign = TextAlign.Center
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.name,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (isCurrent) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showPlatformBadge) {
                    XMusicPlatformTag(platform = track.platform)
                    Spacer(modifier = Modifier.width(6.dp))
                }
                XMusicTrackQualityBadge(qualities = track.availableQualities, isCurrent = isCurrent)
                if (track.availableQualities.any {
                        it == com.xmusic.core.model.AudioQuality.FLAC_24BIT ||
                            it == com.xmusic.core.model.AudioQuality.FLAC ||
                            it == com.xmusic.core.model.AudioQuality.HIGH_320K
                    }
                ) {
                    Spacer(modifier = Modifier.width(6.dp))
                }
                val subText = if (track.album.isNotBlank()) {
                    "${track.artist} · ${track.album}"
                } else {
                    track.artist
                }
                Text(
                    text = subText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (trailingContent != null) {
            trailingContent()
        } else if (onAddToQueue != null) {
            IconButton(
                onClick = onAddToQueue,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = XMusicIcons.Add,
                    contentDescription = "加入队列",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun XMusicPlatformTag(
    platform: MusicPlatform,
    modifier: Modifier = Modifier
) {
    val label = when (platform) {
        MusicPlatform.KW -> "酷我"
        MusicPlatform.WY -> "网易"
        MusicPlatform.TX -> "QQ"
        MusicPlatform.KG -> "酷狗"
        MusicPlatform.MG -> "咪咕"
        MusicPlatform.QS -> "汽水"
        MusicPlatform.LOCAL -> "本地"
    }
    Box(
        modifier = modifier
            .height(17.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            softWrap = false
        )
    }
}
