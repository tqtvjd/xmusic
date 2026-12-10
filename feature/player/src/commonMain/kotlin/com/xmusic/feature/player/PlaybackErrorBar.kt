package com.xmusic.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.xmusic.core.designsystem.icon.XMusicIcons

@Composable
fun PlaybackErrorBar(notice: PlaybackNotice?, modifier: Modifier = Modifier) {
    val rise = with(LocalDensity.current) { 8.dp.roundToPx() }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(notice) {
        shake.snapTo(0f)
        if (notice?.repeatError == true) {
            shake.animateTo(0f, keyframes {
                durationMillis = 300
                -3f at 50
                3f at 100
                0f at 150
                -2f at 200
                2f at 250
                0f at 300
            })
        }
    }

    val colors = MaterialTheme.colorScheme
    AnimatedVisibility(
        visible = notice != null,
        enter = fadeIn(tween(200)) + slideInVertically(tween(200, easing = FastOutSlowInEasing)) { rise },
        exit = ExitTransition.None,
        modifier = modifier.fillMaxWidth().layout { measurable, constraints ->
            // 提示条绘制在控制器上方，不占用控制器的布局高度。
            val bar = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
            layout(bar.width, 0) { bar.place(0, -bar.height - 8.dp.roundToPx()) }
        }
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().graphicsLayer { translationX = shake.value.dp.toPx() }
                .semantics { liveRegion = LiveRegionMode.Polite },
            shape = RoundedCornerShape(14.dp),
            color = lerp(colors.surface, colors.error, 0.09f),
            contentColor = colors.error,
            border = BorderStroke(1.dp, lerp(colors.surface, colors.error, 0.27f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(XMusicIcons.PlaybackWarning, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(notice?.message.orEmpty(), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
