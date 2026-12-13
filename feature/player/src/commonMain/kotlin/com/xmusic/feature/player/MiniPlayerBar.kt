package com.xmusic.feature.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.xmusic.core.designsystem.theme.XMusicFloatingLevel
import com.xmusic.core.designsystem.theme.xmusicFloatingShadow
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus

/** 布局提供实际位置和交互语义，播放器宿主统一绘制封面、文字与三个播控键。 */
enum class PlayerSlot {
    MiniDisc, MiniText, MiniPlay, MiniNext, MiniQueue,
    Disc, CoverText, LyricDisc, LyricText, Play, Next, Queue
}

enum class PlayerFade { Toolbar, Preview, Favorite, Progress, Lyrics, LyricTools }

interface PlayerTransition {
    fun anchor(slot: PlayerSlot, description: String? = null): Modifier
    fun fade(part: PlayerFade): Modifier
    fun stage(lyrics: Boolean): Modifier
    val drag: Modifier
}

@Composable
expect fun PlayerTransitionHost(
    playback: PlaybackState,
    expanded: Boolean,
    lyrics: Boolean,
    miniVisible: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    home: @Composable (PlayerTransition) -> Unit,
    detail: @Composable (PlayerTransition) -> Unit
)

/** 迷你条只负责尺寸、点击和读屏；上滑与详情页下拉共用同一条轨迹。 */
@Composable
fun MiniPlayerBar(
    playback: PlaybackState,
    transition: PlayerTransition,
    onOpenFullPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipToNext: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playback.currentTrack ?: return
    val playLabel = when (playback.status) {
        PlaybackStatus.PLAYING -> "暂停"
        PlaybackStatus.BUFFERING, PlaybackStatus.LOADING -> "加载中"
        else -> "播放"
    }
    Surface(
        onClick = onOpenFullPlayer,
        shape = CircleShape,
        // 动态取色下页面背景与 surface 同色，改用高一档的色调层 + 发丝描边才能看出浮起
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().padding(horizontal = 14.dp).height(48.dp)
            .then(transition.drag)
            .xmusicFloatingShadow(CircleShape, XMusicFloatingLevel.MiniBar)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(Modifier.size(48.dp).then(transition.anchor(PlayerSlot.MiniDisc)))
            Spacer(Modifier.width(10.dp))
            Spacer(Modifier.weight(1f).height(24.dp)
                .then(transition.anchor(PlayerSlot.MiniText, "${track.name} - ${track.artist}")))
            Spacer(Modifier.width(4.dp))
            val button = Modifier.size(40.dp).clip(CircleShape)
            Box(button.clickable(onClick = onTogglePlayPause).then(transition.anchor(PlayerSlot.MiniPlay, playLabel)))
            Box(button.clickable(onClick = onSkipToNext).then(transition.anchor(PlayerSlot.MiniNext, "下一首")))
            Box(button.clickable(onClick = onOpenQueue).then(transition.anchor(PlayerSlot.MiniQueue, "播放队列")))
        }
    }
}
