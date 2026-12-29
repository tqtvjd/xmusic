package com.xmusic.core.designsystem.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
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
fun RowScope.XMusicSearchTitle(title: String, onSearch: ((Offset) -> Unit)?, art: String? = null) {
    val skin = LocalFestivalSkin.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val shadow = LocalHomeTitleShadow.current?.let {
        androidx.compose.ui.graphics.Shadow(it, Offset(0f, 2f * density.density), 6f * density.density)
    }
    Text(title, style = MaterialTheme.typography.headlineMedium.copy(shadow = shadow), color = skin?.color("header.foreground") ?: MaterialTheme.colorScheme.onSurface)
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
                    .festivalGlass(CircleShape)
                    .then(if (skin == null || pressed) Modifier.background(
                        if (pressed) MaterialTheme.colorScheme.onSurface.copy(alpha = .15f) else searchCircleColor(), CircleShape
                    ) else Modifier),
                contentAlignment = Alignment.Center
            ) {
                Icon(XMusicIcons.Search, "搜索音乐", Modifier.size(20.dp), tint = skin?.color("header.foreground") ?: MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    // 装饰只占标题与操作按钮间的余量，窄屏、放大字体时随可用空间缩小；全宽场景启用时隐藏旧行内小贴图。
    val decoration = if (LocalHomeSceneActive.current) {
        null
    } else {
        art?.let { skin?.image(it) ?: if (it != "headerHome") skin?.image("headerLite") else null }
    }
    Box(Modifier.weight(1f), contentAlignment = Alignment.TopCenter) {
        if (decoration != null && art == "headerHome") {
            // 图案底边对齐标题，向上延伸至状态栏。窄屏按两侧按钮间的实际空隙等比收缩。
            Spacer(Modifier.fillMaxWidth().height(44.dp).drawBehind {
                val width = minOf(size.width, 138.dp.toPx()).roundToInt()
                val height = (width * decoration.height.toFloat() / decoration.width).roundToInt()
                if (width > 0 && height > 0) {
                    drawImage(
                        decoration,
                        dstOffset = IntOffset(((size.width - width) / 2).roundToInt(), size.height.roundToInt() - height),
                        dstSize = IntSize(width, height)
                    )
                }
            })
        } else if (decoration != null) {
            Image(decoration, null, Modifier.widthIn(max = 116.dp).height(44.dp))
        }
    }
}
