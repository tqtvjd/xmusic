package com.xmusic.core.designsystem.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp as floatLerp
import com.xmusic.core.designsystem.theme.FestivalSkin
import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import com.xmusic.core.designsystem.theme.LocalSceneMotionGate
import com.xmusic.core.designsystem.theme.XMusicSpacing
import com.xmusic.core.designsystem.theme.isReducedMotionOrPowerSave
import com.xmusic.core.designsystem.theme.rememberSceneCacheReady

/** 补齐容器两侧既有留白，不改变返回按钮、搜索锚点和列表的位置。 */
@Composable
fun Modifier.festivalHeader(
    gutter: Dp = 0.dp,
    bottom: Dp = 0.dp
): Modifier {
    val skin = LocalFestivalSkin.current ?: return this
    val fill = skin.brushOrNull("header")
    val fallbackBg = MaterialTheme.colorScheme.surface
    return drawBehind {
        inset(-gutter.toPx(), 0f, -gutter.toPx(), -bottom.toPx()) {
            if (fill != null) {
                drawRect(fill)
            } else {
                drawRect(fallbackBg)
            }
        }
    }
}

internal expect fun Modifier.springHeaderArt(): Modifier

internal enum class SecondaryHeaderArt { Legacy, None, Spring }

internal fun FestivalSkin?.secondaryHeaderArt(): SecondaryHeaderArt = when (this?.scenes?.secondaryHeader?.preset) {
    "none" -> SecondaryHeaderArt.None
    "spring" -> if (brushOrNull("header") != null) SecondaryHeaderArt.Spring else SecondaryHeaderArt.Legacy
    else -> SecondaryHeaderArt.Legacy
}

/** 新春红色页头下保留正文间距，其他皮肤沿用页面原有值。 */
@Composable
fun secondaryContentTop(default: Dp = 4.dp): Dp =
    if (LocalFestivalSkin.current.secondaryHeaderArt() == SecondaryHeaderArt.Spring) 12.dp else default

/** 页头底色延伸到状态栏，双灯仅绘制在导航栏空白区。 */
@Composable
fun Modifier.secondaryHeader(art: String? = null, showSpringArt: Boolean = true): Modifier {
    val skin = LocalFestivalSkin.current
    val background = festivalHeader()
    val header = when (skin.secondaryHeaderArt()) {
        SecondaryHeaderArt.Spring -> return background.statusBarsPadding().let {
            if (showSpringArt) it.springHeaderArt() else it
        }
        SecondaryHeaderArt.None -> return background.statusBarsPadding()
        SecondaryHeaderArt.Legacy -> background.statusBarsPadding()
    }
    val decor = art?.let { skin?.image(it) } ?: return header
    if (decor.width <= 0 || decor.height <= 0) return header
    return header.drawBehind {
        val width = minOf(size.width * .32f, 115.dp.toPx()).toInt()
        clipRect {
            drawImage(
                decor,
                dstOffset = IntOffset(((size.width - width) * .8f).toInt(), 0),
                dstSize = IntSize(width, width * decor.height / decor.width)
            )
        }
    }
}

val LocalHomeControlSurface = staticCompositionLocalOf<Color?> { null }
internal val LocalHomeSceneActive = staticCompositionLocalOf { false }
internal val LocalHomeTitleShadow = staticCompositionLocalOf<Color?> { null }

@Composable
internal fun Modifier.festivalGlass(shape: Shape): Modifier {
    val skin = LocalFestivalSkin.current ?: return this
    val glass = LocalHomeControlSurface.current ?: skin.colorOrNull("header.glass") ?: return this
    val outline = skin.colorOrNull("header.outline") ?: MaterialTheme.colorScheme.outlineVariant
    return background(glass, shape).border(1.dp, outline, shape)
}

/** 用于金色选中项，默认皮肤仍由各控件绘制。 */
@Composable
fun Modifier.festivalSelection(selected: Boolean, shape: Shape): Modifier {
    val skin = LocalFestivalSkin.current ?: return this
    if (!selected) return this
    val selectedBrush = skin.brushOrNull("selected") ?: return this
    val textInk = skin.colorOrNull("categorySelector.selectedText") ?: MaterialTheme.colorScheme.onPrimaryContainer
    return background(selectedBrush, shape)
        .border(1.dp, textInk.copy(alpha = .22f), shape)
}

/**
 * 首页三大 Tab 统一固定页头容器：从状态栏顶边连续绘制底色（默认主题为 sceneMist 渐变，皮肤主题为 header 材质），
 * 底部叠合弧面圆角衔接内容区，实现状态栏与固定标题栏完全统一底色（对应 H5 `scene.css`）。
 */
@Composable
fun XMusicHomeHeaderContainer(
    modifier: Modifier = Modifier,
    sceneTab: HomeSceneTab? = null,
    scroll: ScrollableState? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val skin = LocalFestivalSkin.current
    val colors = MaterialTheme.colorScheme
    val headerBrush = skin?.brushOrNull("header")
    val activeSceneTab = sceneTab?.takeIf { skin.hasActiveHomeScene(it) }
    val background = colors.background
    val surface = colors.surface
    val defaultBrush = remember(background, surface) {
        val sceneMist = lerp(background, surface, 0.64f)
        Brush.verticalGradient(listOf(sceneMist, sceneMist, background))
    }
    val archHeight = if (headerBrush != null) 14.dp else 10.dp
    val cacheHeader = activeSceneTab != null && activeSceneTab != HomeSceneTab.MINE &&
        skin?.scenes?.home?.preset == "spring"

    Box(
        modifier = modifier
            .fillMaxWidth()
            // 以烟花帧率更新整个固定页头，高刷列表的中间帧只合成一张纹理。
            .then(if (!cacheHeader) Modifier else Modifier.graphicsLayer {
                compositingStrategy = sceneLayerStrategy(size.width, size.height)
            })
            .drawBehind {
                drawRect(headerBrush ?: defaultBrush)
            }
    ) {
        if (activeSceneTab != null) {
            HomeSceneLayer(
                tab = activeSceneTab,
                interacting = remember(scroll) { { scroll?.isScrollInProgress == true } },
                modifier = Modifier.matchParentSize()
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .drawBehind {
                    val archPx = archHeight.toPx()
                    val top = size.height - archPx
                    clipRect(0f, top, size.width, size.height) {
                        drawRoundRect(
                            color = background,
                            topLeft = Offset(0f, top),
                            size = Size(size.width, archPx * 2f),
                            cornerRadius = CornerRadius(24.dp.toPx(), 17.dp.toPx())
                        )
                    }
                }
        )
        val policy = skin?.scenes?.home?.takeIf { activeSceneTab != null }
        val padding = policy?.bottomPaddingDp?.get(activeSceneTab?.name?.lowercase())
        CompositionLocalProvider(
            LocalHomeSceneActive provides (activeSceneTab != null),
            LocalHomeControlSurface provides policy?.controlSurface?.let { parseHexColorOrDefault(it, Color.Transparent) },
            LocalHomeTitleShadow provides policy?.titleShadow?.let { parseHexColorOrDefault(it, Color.Transparent) }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (activeSceneTab == null || cacheHeader) Modifier else Modifier.graphicsLayer {
                        compositingStrategy = sceneLayerStrategy(size.width, size.height)
                    })
                    .statusBarsPadding()
                    .padding(
                        start = XMusicSpacing.lg,
                        end = XMusicSpacing.lg,
                        top = if (padding != null) 24.dp else 6.dp,
                        bottom = padding?.dp ?: if (headerBrush != null) archHeight + 6.dp else 12.dp
                    ),
                content = content
            )
        }
    }
}

private val HOME_TAB_ENTER_EASING = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/**
 * 首页 Tab 切换时仅内容区执行轻微上移淡入（对应 H5 `.tab-content-anim`），
 * 顶部标题栏保持完全静止不抖动；在绘制阶段读取进度，零重组与零布局重测。
 */
fun Modifier.homeTabContentEnter(scroll: ScrollableState, tab: HomeSceneTab): Modifier = composed {
    val gate = LocalSceneMotionGate.current
    val skin = LocalFestivalSkin.current
    val animated = remember(skin, tab, gate.playing) {
        skin.hasActiveHomeScene(tab) && skin?.scenes?.layers?.get(tab.name.lowercase())?.any {
            it.effect != null || it.motion?.let { motion -> gate.playing || !motion.onlyWhenPlaying } == true
        } == true
    }
    val cacheIdle = animated && gate.animationsAllowed && gate.homeVisible && !gate.isTransitioning &&
        !isReducedMotionOrPowerSave()
    val idle = if (cacheIdle && skin?.scenes?.home?.preset == "spring" && tab != HomeSceneTab.MINE) {
        rememberSceneCacheReady(remember(scroll) { { scroll.isScrollInProgress } })
    } else null
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 220, easing = HOME_TAB_ENTER_EASING)
        )
    }
    graphicsLayer {
        val p = progress.value
        // 仅在动画页头下缓存静止列表。触摸、惯性滚动和超大窗口走直接绘制。
        compositingStrategy = if (cacheIdle && p == 1f && idle?.invoke() != false && !scroll.isScrollInProgress &&
            size.width * size.height <= 2_100_000f
        ) CompositingStrategy.Offscreen else CompositingStrategy.Auto
        alpha = floatLerp(0.45f, 1f, p)
        translationY = (1f - p) * 6.dp.toPx()
    }
}
