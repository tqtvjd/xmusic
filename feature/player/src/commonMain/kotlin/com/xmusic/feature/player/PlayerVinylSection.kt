package com.xmusic.feature.player

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.Track
import com.xmusic.core.model.CoverEffects
import com.xmusic.core.designsystem.component.WaveStyle
import com.xmusic.core.designsystem.component.XMusicPlaybackWave

@Composable
internal expect fun CoverEffectsButton(
    effects: CoverEffects,
    onChange: (CoverEffects) -> Unit,
    modifier: Modifier
)

/**
 * 全屏播放页黑胶唱盘视图：极简落针唱针 + 272.dp 光环 + 254.dp 黑胶旋转盘 + 172.dp 共享正圆封面 + 双行歌词预览。
 */
@Composable
fun PlayerVinylSection(
    selected: Boolean,
    playing: Boolean,
    effects: CoverEffects,
    onEffectsChange: (CoverEffects) -> Unit,
    track: Track,
    transition: PlayerTransition,
    isFavorite: Boolean,
    lyricLines: List<LyricLine>,
    activeLyricIndex: Int,
    onToggleFavorite: () -> Unit,
    onLongClickFavorite: () -> Unit = {},
    onSwitchToLyrics: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxSize().then(transition.stage(false)).then(transition.drag),
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        // 黑胶唱盘与右上方唱臂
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
            // 固定预留波峰空间，切换动效时唱盘和浮层锚点不跳动。
            val clearance = 30.dp
            val haloSize = minOf(272.dp, maxWidth, (maxHeight - 30.dp - clearance).coerceAtLeast(0.dp))
            Box(Modifier.padding(top = 30.dp, bottom = clearance).size(haloSize)) {
                Spacer(Modifier.matchParentSize().then(transition.anchor(PlayerSlot.Disc)))
                if (selected && effects.ring) {
                    XMusicPlaybackWave(
                        active = playing,
                        style = if (effects.colorful) WaveStyle.ColorRing else WaveStyle.Ring,
                        modifier = Modifier.matchParentSize().then(transition.fade(PlayerFade.Favorite))
                    )
                }
            }
        }

        // 歌曲标题 / 歌手 + 收藏爱心按钮
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(Modifier.weight(1f).height(50.dp).then(
                transition.anchor(PlayerSlot.CoverText, "${track.name} · ${track.artist} · ${track.album.orEmpty()}")
            ))
            if (selected) {
                CoverEffectsButton(effects, onEffectsChange, transition.fade(PlayerFade.Favorite))
            } else {
                Spacer(Modifier.size(44.dp))
            }
            @OptIn(ExperimentalFoundationApi::class)
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .then(transition.fade(PlayerFade.Favorite))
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
                .height(60.dp)
                .then(transition.fade(PlayerFade.Preview))
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onSwitchToLyrics)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = currentText,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = nextText,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
