package com.xmusic.core.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.xmusic.core.designsystem.icon.XMusicIcons

val SearchCircleSize = 34.dp

@Composable
fun searchCircleColor() = MaterialTheme.colorScheme.run {
    onSurface.copy(alpha = if (background.luminance() < 0.5f) 0.10f else 0.06f)
}

/** 三个一级页共用搜索锚点。转场期间保留占位，图标交给搜索层绘制。 */
@Composable
fun RowScope.XMusicSearchTitle(title: String, onSearch: ((Offset) -> Unit)?) {
    Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
    Spacer(Modifier.width(5.dp))
    var center by remember { mutableStateOf(Offset.Zero) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, tween(80), label = "搜索按压")
    Box(
        Modifier.size(44.dp).onGloballyPositioned {
            center = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f)
        }.clip(CircleShape).clickable(
            enabled = onSearch != null, interactionSource = interaction, indication = null,
            role = Role.Button, onClickLabel = "搜索音乐"
        ) { onSearch?.invoke(center) },
        contentAlignment = Alignment.Center
    ) {
        if (onSearch != null) {
            Box(
                Modifier.size(SearchCircleSize).graphicsLayer { scaleX = scale; scaleY = scale }
                    .background(if (pressed) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f) else searchCircleColor(), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(XMusicIcons.Search, "搜索音乐", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Spacer(Modifier.weight(1f))
}
