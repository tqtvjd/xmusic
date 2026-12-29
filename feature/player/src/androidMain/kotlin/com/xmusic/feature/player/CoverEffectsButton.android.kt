package com.xmusic.feature.player

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.icon.XMusicIcons
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.model.CoverEffects

@Composable
internal actual fun CoverEffectsButton(
    effects: CoverEffects,
    onChange: (CoverEffects) -> Unit,
    modifier: Modifier
) {
    val visible = remember { MutableTransitionState(false) }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val colors = playerColors()
    val enabled = effects.ring || effects.ambient
    Box(modifier.size(44.dp).onGloballyPositioned { bounds = it.boundsInWindow() }) {
        IconButton(
            onClick = { visible.targetState = true },
            modifier = Modifier.fillMaxSize().semantics { contentDescription = "封面动效" }
        ) {
            Box(
                Modifier.size(38.dp).background(
                    if (visible.targetState) colors.primaryContainer else Color.Transparent, CircleShape
                ),
                contentAlignment = Alignment.Center
            ) {
                val skin = LocalFestivalSkin.current
                val tint = when {
                    skin == null -> if (enabled) colors.primary else colors.onSurfaceVariant
                    visible.targetState -> colors.onPrimaryContainer
                    enabled -> skin.colorOrNull("player.foreground") ?: colors.primary
                    else -> skin.colorOrNull("player.accent") ?: colors.onSurfaceVariant
                }
                EffectGlyph(Glyph.Sparkle, tint)
            }
        }
        if (visible.targetState || visible.currentState) {
            val dismiss = { visible.targetState = false }
            AnchoredPopover(
                anchorBounds = bounds,
                windowWidthPx = LocalView.current.rootView.width,
                visibleState = visible,
                anchorBias = 176.dp,
                preferAbove = true,
                cardWidth = 232.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.16f),
                onDismiss = dismiss
            ) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("封面动效", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Text("可多选", fontSize = 11.sp, color = colors.onSurfaceVariant)
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = dismiss, modifier = Modifier.size(32.dp)) {
                            Icon(XMusicIcons.Close, "关闭动效选择", Modifier.size(18.dp))
                        }
                    }
                    EffectOption("双线交织", Glyph.Ring, effects.ring) {
                        onChange(effects.copy(ring = it))
                    }
                    val ambientLabel = if (LocalFestivalSkin.current?.scenes?.player?.ambientPreset == "warm_glow") {
                        "暖光与金色律动"
                    } else {
                        "氛围背景音波"
                    }
                    EffectOption(ambientLabel, Glyph.Wave, effects.ambient) {
                        onChange(effects.copy(ambient = it))
                    }
                    HorizontalDivider(color = colors.outlineVariant)
                    EffectOption("双线彩色渐变", Glyph.Palette, effects.colorful, effects.ring) {
                        onChange(effects.copy(colorful = it))
                    }
                }
            }
        }
    }
}

@Composable
private fun EffectOption(
    label: String,
    glyph: Glyph,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp)
            .alpha(if (enabled) 1f else .45f)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = onChange
            )
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        EffectGlyph(glyph, MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(label, Modifier.weight(1f), fontSize = if (glyph == Glyph.Palette) 12.sp else 13.sp)
        Checkbox(checked, onCheckedChange = null, enabled = enabled)
    }
}

private enum class Glyph { Sparkle, Ring, Wave, Palette }

@Composable
private fun EffectGlyph(glyph: Glyph, tint: Color) {
    val path = remember(glyph) {
        Path().apply {
            when (glyph) {
                Glyph.Sparkle -> {
                    moveTo(10f, 5f)
                    cubicTo(11.2f, 10.7f, 12.3f, 11.8f, 18f, 13f)
                    cubicTo(12.3f, 14.2f, 11.2f, 15.3f, 10f, 21f)
                    cubicTo(8.8f, 15.3f, 7.7f, 14.2f, 2f, 13f)
                    cubicTo(7.7f, 11.8f, 8.8f, 10.7f, 10f, 5f)
                    close()
                    moveTo(18.5f, 2f)
                    lineTo(18.5f, 8f)
                    moveTo(15.5f, 5f)
                    lineTo(21.5f, 5f)
                    moveTo(19.5f, 17f)
                    lineTo(19.5f, 21f)
                    moveTo(17.5f, 19f)
                    lineTo(21.5f, 19f)
                }
                Glyph.Ring -> {
                    addOval(Rect(5f, 5f, 19f, 19f))
                    moveTo(12f, 2f)
                    for (i in 1..16) {
                        val a = i * kotlin.math.PI / 8
                        val r = if (i % 2 == 0) 10f else 8f
                        lineTo(12f + r * kotlin.math.sin(a).toFloat(), 12f - r * kotlin.math.cos(a).toFloat())
                    }
                    close()
                }
                Glyph.Wave -> for (y in listOf(10f, 16f)) {
                    moveTo(2f, y)
                    cubicTo(10f, y - 13f, 14f, y + 13f, 22f, y)
                }
                Glyph.Palette -> Unit
            }
        }
    }
    Canvas(Modifier.size(if (glyph == Glyph.Sparkle) 22.dp else 19.dp)) {
        if (glyph == Glyph.Palette) {
            drawCircle(Brush.sweepGradient(listOf(
                Color(0xff496cff), Color(0xffb04cff), Color(0xffff488a),
                Color(0xffff923e), Color(0xff0cb9a3), Color(0xff496cff)
            )))
        } else {
            scale(size.width / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                drawPath(path, tint, style = Stroke(1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}
