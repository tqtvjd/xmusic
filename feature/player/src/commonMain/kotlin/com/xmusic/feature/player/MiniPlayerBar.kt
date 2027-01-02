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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.xmusic.core.designsystem.theme.DerivedPlayerPalette
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.XMusicFloatingLevel
import com.xmusic.core.designsystem.theme.floatingSurface
import com.xmusic.core.designsystem.theme.rememberDockTokens
import com.xmusic.core.designsystem.theme.xmusicFloatingShadow
import com.xmusic.core.model.MiniPlayerTexture
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.player.actions

/** 布局提供实际位置和交互语义，播放器宿主统一绘制封面、文字与三个播控键。 */
enum class PlayerSlot {
    MiniSurface, MiniDisc, MiniText, MiniPlay, MiniNext, MiniQueue,
    PanelText, PanelNext, PanelQueue, PanelPrevious, PanelFavorite, PanelTimeline, PanelElapsed, PanelDuration,
    FullPrevious, FullFavorite, LyricFavorite, FullTimeline, FullElapsed, FullDuration,
    ToolbarEdge, Disc, CoverText, LyricDisc, LyricText, Play, Next, Queue
}

enum class PlayerFade { SurfaceDepth, Wave, Toolbar, Preview, Favorite, Progress, Lyrics, LyricTools, DockNav, DockShell }

@Composable
internal expect fun miniPalette(): DerivedPlayerPalette?

@Composable
internal expect fun fullPalette(): DerivedPlayerPalette?

@Composable
internal expect fun playerBackground(mini: Boolean): Modifier

interface PlayerTransition {
    /** 相对播放器根容器的最终布局，不随共享转场的逐帧缩放移动。 */
    fun rect(slot: PlayerSlot): androidx.compose.ui.geometry.Rect? = null
    fun anchor(slot: PlayerSlot, description: String? = null): Modifier
    fun surfaceAnchor(cornerRadius: Dp): Modifier = anchor(PlayerSlot.MiniSurface)
    fun panelSource(slot: PlayerSlot): Modifier
    fun panelTarget(source: PlayerSlot, target: PlayerSlot, fallback: PlayerFade): Modifier
    fun fade(part: PlayerFade): Modifier
    fun stage(lyrics: Boolean): Modifier
    val surfaceWindow: Modifier
    val drag: Modifier

    /**
     * 精简面板与全屏之间的转场是否正在进行，由面板展开态与拖动/动画标志派生的粗粒度布尔。
     * 仅用于稳定可见文案，不参与无障碍语义，也不逐帧读取动画进度。
     */
    val panelTransferring: Boolean get() = false
}

@Composable
expect fun PlayerTransitionHost(
    playback: PlaybackState,
    expanded: Boolean,
    lyrics: Boolean,
    miniVisible: Boolean,
    compactDockSplit: Boolean = false,
    compactFold: (() -> Float)? = null,
    dockPanelExpanded: Boolean = false,
    onExpandedChange: (Boolean) -> Unit,
    home: @Composable (PlayerTransition) -> Unit,
    detail: @Composable (PlayerTransition) -> Unit
)

/** 迷你播放胶囊：支持普通 54dp 全宽模式与精简模式下随 [compactFoldProvider] 从 98dp×56dp 连续展开。 */
@Composable
fun MiniPlayerBar(
    playback: PlaybackState,
    transition: PlayerTransition,
    onOpenFullPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipToNext: () -> Unit,
    onOpenQueue: () -> Unit,
    compactFoldProvider: (() -> Float)? = null,
    panelExpanded: Boolean = false,
    onTogglePanel: () -> Unit = {},
    horizontalPadding: Dp = 16.dp,
    texture: MiniPlayerTexture = MiniPlayerTexture.PLAIN,
    floatingNotesEnabled: Boolean = false,
    modifier: Modifier = Modifier
) {
    val track = playback.currentTrack ?: return
    val playLabel = when (playback.status) {
        PlaybackStatus.PLAYING -> "暂停"
        PlaybackStatus.BUFFERING, PlaybackStatus.LOADING -> "加载中"
        else -> "播放"
    }
    val derivedPalette = miniPalette()
    val dockTokens = rememberDockTokens(derivedPalette?.accent)
    val miniBackground = playerBackground(mini = true)
    val isFoldedNow by remember(compactFoldProvider) {
        androidx.compose.runtime.derivedStateOf { (compactFoldProvider?.invoke() ?: 0f) > .5f }
    }
    val extrasEnabled by remember(compactFoldProvider) {
        androidx.compose.runtime.derivedStateOf { (compactFoldProvider?.invoke() ?: 0f) <= .06f }
    }
    val capsuleModifier = if (compactFoldProvider != null) {
        Modifier.layout { measurable, constraints ->
            val fold = compactFoldProvider().coerceIn(0f, 1f)
            val minW = 98.dp.roundToPx()
            val maxW = constraints.maxWidth.coerceAtLeast(minW)
            val targetW = lerp(maxW.toFloat(), minW.toFloat(), fold).toInt()
            val targetH = lerp(54.dp.toPx(), 56.dp.toPx(), fold).toInt()
            val placeable = measurable.measure(
                constraints.copy(
                    minWidth = targetW,
                    maxWidth = targetW,
                    minHeight = targetH,
                    maxHeight = targetH
                )
            )
            layout(targetW, targetH) {
                placeable.placeRelative(0, 0)
            }
        }
    } else {
        Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .height(54.dp)
    }

    Box(modifier = modifier) {
        Surface(
            border = BorderStroke(1.dp, dockTokens.miniBorder),
            onClick = {
                if (compactFoldProvider != null && compactFoldProvider() > 0.5f) {
                    onTogglePanel()
                } else {
                    onOpenFullPlayer()
                }
            },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.floatingSurface,
            modifier = Modifier
                .then(capsuleModifier)
                .then(if (panelExpanded) Modifier else transition.surfaceAnchor(if (isFoldedNow) 28.dp else 27.dp))
                .then(transition.drag)
                .xmusicFloatingShadow(CircleShape, XMusicFloatingLevel.MiniBar)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(miniBackground)
            ) {
                MiniPlayerTextureOverlay(
                    texture = texture,
                    playing = playback.status == PlaybackStatus.PLAYING,
                    tintColor = dockTokens.miniInk,
                    foldProvider = compactFoldProvider,
                    modifier = Modifier.matchParentSize()
                )
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
            val discModifier = if (compactFoldProvider != null) {
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable {
                        if (compactFoldProvider() > 0.5f) onTogglePanel() else onOpenFullPlayer()
                    }
                    .then(
                        transition.anchor(
                            PlayerSlot.MiniDisc,
                            if (isFoldedNow) {
                                if (panelExpanded) "收起迷你播放器" else "展开迷你播放器"
                            } else null
                        )
                    )
            } else {
                Modifier.size(42.dp).then(transition.anchor(PlayerSlot.MiniDisc))
            }
            Box(discModifier)
            Spacer(
                Modifier.layout { measurable, constraints ->
                    val fold = compactFoldProvider?.invoke()?.coerceIn(0f, 1f) ?: 0f
                    val w = (9.dp.toPx() * (1f - fold)).toInt()
                    val p = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                    layout(w, p.height) { p.placeRelative(0, 0) }
                }
            )
            val miniTextDescription = if (track.artist.isBlank()) {
                track.name
            } else {
                "${track.name} - ${track.artist}"
            }
            Spacer(
                Modifier
                    .weight(1f)
                    .height(38.dp)
                    .then(transition.anchor(PlayerSlot.MiniText, miniTextDescription))
            )
            Spacer(
                Modifier.layout { measurable, constraints ->
                    val fold = compactFoldProvider?.invoke()?.coerceIn(0f, 1f) ?: 0f
                    val w = (4.dp.toPx() * (1f - fold)).toInt()
                    val p = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
                    layout(w, p.height) { p.placeRelative(0, 0) }
                }
            )
            val button = Modifier.size(44.dp).clip(CircleShape)
            Box(
                button
                    .clickable(enabled = playback.actions().toggle, onClick = onTogglePlayPause)
                    .then(transition.anchor(PlayerSlot.MiniPlay, playLabel))
            )
            val collapsingExtraModifier = Modifier.layout { measurable, constraints ->
                val fold = compactFoldProvider?.invoke()?.coerceIn(0f, 1f) ?: 0f
                val w = (44.dp.toPx() * (1f - fold) * (1f - fold)).toInt()
                if (w <= 1) {
                    layout(0, 0) {}
                } else {
                    val p = measurable.measure(constraints.copy(minWidth = w, maxWidth = w, minHeight = 44.dp.roundToPx(), maxHeight = 44.dp.roundToPx()))
                    layout(w, p.height) { p.placeRelative(0, 0) }
                }
            }
            Box(
                collapsingExtraModifier
                    .clip(CircleShape)
                    .clickable(
                        enabled = playback.actions().next && extrasEnabled,
                        onClick = onSkipToNext
                    )
                    .then(transition.anchor(PlayerSlot.MiniNext, "下一首"))
            )
            Box(
                collapsingExtraModifier
                    .clip(CircleShape)
                    .clickable(enabled = extrasEnabled, onClick = onOpenQueue)
                    .then(transition.anchor(PlayerSlot.MiniQueue, "播放队列"))
            )
        }
        }
        }
        if (floatingNotesEnabled && !isFoldedNow && !panelExpanded) {
            MiniFloatingNotesOverlay(
                enabled = true,
                playing = playback.status == PlaybackStatus.PLAYING,
                tintColor = dockTokens.miniAccent,
                modifier = Modifier.padding(horizontal = horizontalPadding)
            )
        }
    }
}

/** 计算迷你播放器停靠态歌名的垂直偏移量：无歌手时居中（0dp），有歌手时上移 9dp。 */
internal fun resolveMiniTitleCenterOffsetDp(artist: String): Float =
    if (artist.isBlank()) 0f else -9f

/** 深色播放曲面独立配色，不改变导航及弹窗。 */
@Composable
internal fun playerColors(): ColorScheme {
    val base = MaterialTheme.colorScheme
    val skin = LocalFestivalSkin.current
    val palette = fullPalette()
    return remember(base, skin, palette) {
        val foreground = skin?.colorOrNull("player.foreground") ?: Color.White
        val accent = skin?.colorOrNull("player.accent") ?: palette?.accent ?: base.primary
        base.copy(
            onSurface = foreground,
            onSurfaceVariant = skin?.colorOrNull("player.secondary") ?: foreground.copy(alpha = .78f),
            primary = accent,
            onPrimary = if (palette != null && skin?.brushOrNull("playButton") == null) palette.bottom else foreground,
            surfaceContainerHigh = Color.White.copy(alpha = .22f)
        )
    }
}
