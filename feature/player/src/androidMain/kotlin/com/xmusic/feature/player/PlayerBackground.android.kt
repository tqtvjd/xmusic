package com.xmusic.feature.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.xmusic.core.designsystem.theme.DerivedPlayerPalette
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.SkinGradient
import com.xmusic.core.designsystem.theme.derivePlayerPalette
import com.xmusic.core.designsystem.theme.rememberSampledCover
import com.xmusic.core.designsystem.theme.usesCoverPalette
import com.xmusic.core.model.PlayerPalettePolicy

/** 宿主持有取色与动画。切歌期间切换入口时，所有曲面都从同一帧接续。 */
internal class PlayerPaletteFrame(
    initialTarget: DerivedPlayerPalette,
    val start: State<Color>,
    val end: State<Color>,
    val top: State<Color>,
    val bottom: State<Color>,
    val glow: State<Color>
) {
    var target by mutableStateOf(initialTarget)
}

internal val LocalPlayerPalette = compositionLocalOf<PlayerPaletteFrame?> { null }

@Composable
internal fun rememberPlayerPalette(coverUrl: String?): PlayerPaletteFrame? {
    val skin = LocalFestivalSkin.current
    if (!skin.usesCoverPalette("miniPlayer") && !skin.usesCoverPalette("player")) return null
    val policy = skin?.playerPalette
    val sample = if (policy?.mode == "fixed") null else rememberSampledCover(coverUrl)
    val target = remember(policy, sample) { derivePlayerPalette(sample, policy ?: PlayerPalettePolicy()) }
    val start = animateColorAsState(target.mini, tween(680), label = "迷你主色")
    val end = animateColorAsState(target.miniEnd, tween(680), label = "迷你尾色")
    val top = animateColorAsState(target.top, tween(680), label = "全屏主色")
    val bottom = animateColorAsState(target.bottom, tween(680), label = "全屏尾色")
    val glow = animateColorAsState(target.glow, tween(680), label = "封面光晕")
    val frame = remember { PlayerPaletteFrame(target, start, end, top, bottom, glow) }
    SideEffect { frame.target = target }
    return frame
}

@Composable
internal actual fun miniPalette(): DerivedPlayerPalette? =
    if (LocalFestivalSkin.current.usesCoverPalette("miniPlayer")) LocalPlayerPalette.current?.target else null

@Composable
internal actual fun fullPalette(): DerivedPlayerPalette? =
    if (LocalFestivalSkin.current.usesCoverPalette("player")) LocalPlayerPalette.current?.target else null

@Composable
internal actual fun playerBackground(mini: Boolean): Modifier {
    val skin = LocalFestivalSkin.current
    val slot = if (mini) "miniPlayer" else "player"
    if (!skin.usesCoverPalette(slot)) {
        val brush = skin?.brushOrNull(slot)
        return if (brush != null) Modifier.background(brush) else Modifier.background(Color(0xFF242632))
    }
    val palette = LocalPlayerPalette.current ?: return Modifier.background(Color(0xFF242632))
    return remember(palette, mini) {
        Modifier.drawWithCache {
            if (mini) {
                val brush = SkinGradient(listOf(palette.start.value, palette.end.value), 115.0)
                onDrawBehind { drawRect(brush) }
            } else {
                val brush = Brush.verticalGradient(listOf(palette.top.value, palette.bottom.value))
                val glow = Brush.radialGradient(
                    listOf(palette.glow.value.copy(alpha = .36f), Color.Transparent),
                    Offset(size.width * .5f, size.height * .34f),
                    (size.maxDimension * .65f).coerceAtLeast(1f)
                )
                onDrawBehind {
                    drawRect(brush)
                    drawRect(glow)
                }
            }
        }
    }
}
