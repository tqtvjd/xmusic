package com.xmusic.feature.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.component.WaveStyle
import com.xmusic.core.designsystem.component.XMusicPlaybackWave
import com.xmusic.core.designsystem.component.SpringFireworks
import com.xmusic.core.designsystem.component.FireworkRays
import com.xmusic.core.designsystem.component.drawFireworkBurst
import com.xmusic.core.designsystem.component.parseHexColorOrDefault
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.isReducedMotionOrPowerSave
import com.xmusic.core.model.CoverEffects
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.Track
import kotlinx.coroutines.launch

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
    onArtistClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val skin = LocalFestivalSkin.current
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
            val target = if (skin != null && skin.coverRatio < 1f) {
                minOf(312.8.dp, (maxWidth + 48.dp) * (.71f * 272 / 254))
            } else 272.dp
            val haloSize = minOf(target, maxWidth, (maxHeight - 30.dp - clearance).coerceAtLeast(0.dp))
            Box(Modifier.padding(top = 30.dp, bottom = clearance).size(haloSize)) {
                Spacer(Modifier.matchParentSize().then(transition.anchor(PlayerSlot.Disc)))
                if (selected && effects.ambient && skin?.scenes?.player?.ringPreset == "golden_pulse") {
                    PlayerGoldenPulseRing(
                        active = playing,
                        accentColor = parseHexColorOrDefault(skin.scenes.player.accentColor, Color(0xFFFFE2A2)),
                        modifier = Modifier.matchParentSize().then(transition.fade(PlayerFade.Favorite))
                    )
                }
                if (selected && effects.ring) {
                    XMusicPlaybackWave(
                        active = playing,
                        style = if (effects.colorful) WaveStyle.ColorRing else WaveStyle.Ring,
                        modifier = Modifier.matchParentSize().then(transition.fade(PlayerFade.Favorite))
                    )
                }
            }
        }

        // 歌曲标题 / 歌手 + 收藏爱心按钮（实心红心 + 弹性放大还原 + 向黑胶方向飘飞虚影）
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(
                Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clickable(
                        enabled = track.artist.isNotBlank(),
                        role = Role.Button,
                        onClickLabel = "查看歌手详情",
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onArtistClick
                    )
                    .then(
                        transition.anchor(PlayerSlot.CoverText, "${track.name} · ${track.artist} · ${track.album.orEmpty()}")
                    )
            )
            AnimatedFavoriteHeartButton(
                isFavorite = isFavorite,
                enableGhostFloat = true,
                onClick = onToggleFavorite,
                onLongClick = onLongClickFavorite,
                modifier = transition.panelTarget(
                    PlayerSlot.PanelFavorite, PlayerSlot.FullFavorite, PlayerFade.Favorite
                )
            )
        }

        // 仅在同一曲目内切行时触发，前奏与首句使用不同的预览内容。
        val preview = remember(track, selected, lyricLines.isEmpty()) { Animatable(1f) }
        val previousLyricIndex = remember(preview) { mutableIntStateOf(activeLyricIndex) }
        LaunchedEffect(preview, activeLyricIndex) {
            if (selected && previousLyricIndex.intValue != activeLyricIndex && lyricLines.isNotEmpty()) {
                previousLyricIndex.intValue = activeLyricIndex
                preview.snapTo(0f)
                preview.animateTo(1f, tween(220, easing = CubicBezierEasing(.2f, .8f, .2f, 1f)))
            }
        }
        val currentText = lyricLines.getOrNull(activeLyricIndex)?.text
            ?: lyricLines.firstOrNull()?.let { "♪ 前奏" }
            ?: "暂无歌词，点击查看"
        val nextText = if (activeLyricIndex >= 0) {
            lyricLines.getOrNull(activeLyricIndex + 1)?.text.orEmpty()
        } else {
            lyricLines.firstOrNull()?.text.orEmpty()
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .then(transition.fade(PlayerFade.Preview))
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onSwitchToLyrics)
                .graphicsLayer {
                    alpha = .24f + .76f * preview.value
                    translationY = 6.dp.toPx() * (1f - preview.value)
                }
                .padding(horizontal = 12.dp, vertical = if (skin != null) 4.dp else 8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = currentText,
                fontSize = if (skin != null) 18.sp else 15.sp,
                lineHeight = 22.sp,
                fontWeight = if (skin != null) FontWeight.Bold else FontWeight.SemiBold,
                color = skin?.color("lyrics.activeColor") ?: playerColors().onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(if (skin != null) 7.dp else 4.dp))
            Text(
                text = nextText,
                fontSize = if (skin != null) 15.sp else 13.sp,
                lineHeight = 18.sp,
                color = skin?.color("lyrics.inactiveColor") ?: playerColors().onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * 带弹性回弹与向左上唱片方向飘飞渐隐虚影的收藏爱心按钮（全部动画在 graphicsLayer 绘制阶段执行，零重组）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AnimatedFavoriteHeartButton(
    isFavorite: Boolean,
    enableGhostFloat: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var pulseToken by remember { mutableIntStateOf(0) }
    val heartScale = remember { Animatable(1f) }
    val ghostProgress = remember { Animatable(1f) }
    val density = LocalDensity.current
    val ghostTargetX = remember(density) { with(density) { -46.dp.toPx() } }
    val ghostTargetY = remember(density) { with(density) { -54.dp.toPx() } }

    LaunchedEffect(pulseToken) {
        if (pulseToken <= 0) return@LaunchedEffect
        launch {
            heartScale.snapTo(1f)
            heartScale.animateTo(
                targetValue = 1f,
                animationSpec = keyframes {
                    durationMillis = 380
                    1.34f at 144
                    0.90f at 258
                    1.06f at 334
                    1.00f at 380
                }
            )
        }
        if (enableGhostFloat) {
            launch {
                ghostProgress.snapTo(0f)
                ghostProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = 560,
                        easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
                    )
                )
            }
        }
    }

    val skin = LocalFestivalSkin.current
    val spring = skin?.scenes?.player?.preset == "spring"
    val burstColors = remember(skin) {
        skin?.scenes?.layers?.get("discover")?.firstOrNull { it.effect?.type == "fireworks" }
            ?.colors?.map { parseHexColorOrDefault(it, Color.White) }
    }
    val fireworkEnabled = skin?.scenes?.player?.favoriteBurst == "firework" && !isReducedMotionOrPowerSave()
    val sparkProgress = remember { Animatable(1f) }
    LaunchedEffect(isFavorite) {
        if (!isFavorite) sparkProgress.snapTo(1f)
    }
    LaunchedEffect(pulseToken, fireworkEnabled) {
        if (pulseToken > 0 && fireworkEnabled) {
            sparkProgress.snapTo(0f)
            sparkProgress.animateTo(1f, tween(durationMillis = 680, easing = { it }))
        }
    }
    Box(
        modifier = modifier.size(44.dp),
        contentAlignment = Alignment.Center
    ) {
        if (fireworkEnabled && isFavorite && pulseToken > 0) {
            val sparks = remember(spring) { if (spring) SpringFireworks() else null }
            val rays = remember(spring) { if (!spring) FireworkRays() else null }
            Canvas(Modifier.matchParentSize()) {
                val t = sparkProgress.value
                if (t < .995f && sparks != null) {
                    with(sparks) { shell(center, 39.dp.toPx(), .19f + .81f * t, 3) }
                } else if (t < .995f && rays != null) {
                    drawFireworkBurst(
                        center = center,
                        radius = 42.dp.toPx(),
                        age = 0.32f + 0.68f * t,
                        seed = 2f,
                        rays = rays,
                        palette = burstColors
                    )
                }
            }
        }
        if (enableGhostFloat && pulseToken > 0) {
            Icon(
                imageVector = XMusicIcons.Favorite,
                contentDescription = null,
                tint = playerColors().primary,
                modifier = Modifier
                    .size(23.dp)
                    .graphicsLayer {
                        val p = ghostProgress.value
                        if (p >= 0.999f) {
                            alpha = 0f
                        } else {
                            // 保持原大小不放大，沿轻盈弧线向左上唱片方向飘移约 71dp 并渐隐
                            val arcLift = kotlin.math.sin(p * kotlin.math.PI).toFloat() * (-8f)
                            translationX = ghostTargetX * p
                            translationY = ghostTargetY * p + arcLift
                            alpha = (1f - p) * 0.85f
                        }
                    }
            )
        }
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .combinedClickable(
                    role = Role.Button,
                    onClick = {
                        if (!isFavorite) {
                            pulseToken += 1
                        }
                        onClick()
                    },
                    onLongClickLabel = "收藏到分组",
                    onLongClick = onLongClick
                ),
            contentAlignment = Alignment.Center
        ) {
            val heart = Modifier.size(if (skin == null) 23.dp else 32.dp)
                .graphicsLayer {
                    scaleX = heartScale.value
                    scaleY = heartScale.value
                }
            Icon(
                imageVector = if (isFavorite) XMusicIcons.Favorite else XMusicIcons.FavoriteBorder,
                contentDescription = if (isFavorite) "取消收藏（长按选择分组）" else "收藏（长按选择分组）",
                tint = skin?.color("player.accent") ?: if (isFavorite) {
                    playerColors().primary
                } else {
                    playerColors().onSurfaceVariant
                },
                modifier = if (skin == null || !isFavorite) heart else heart
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(HEART_GRADIENT, blendMode = BlendMode.SrcIn)
                    }
            )
            if (skin != null && isFavorite) {
                Icon(
                    XMusicIcons.FavoriteBorder,
                    null,
                    heart,
                    tint = skin.colorOrNull("player.accent") ?: playerColors().primary
                )
            }
        }
    }
}

private val HEART_GRADIENT = Brush.verticalGradient(
    listOf(Color(0xffff8971), Color(0xfff65343), Color(0xffbb261f))
)
