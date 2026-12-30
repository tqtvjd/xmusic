package com.xmusic.core.designsystem.component

import com.xmusic.core.designsystem.theme.LocalFestivalSkin
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xmusic.core.designsystem.theme.XMusicCategoryDefaults
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * 统一分类 Tab 数据项。
 */
data class XMusicTabItem<T>(
    val id: T,
    val label: String
)

/**
 * 计算将选中 Tab 水平居中所需的横向滚动偏移（px），并钳制在 `[0, maxScrollPx]` 范围内。
 */
internal fun calculateCenteredTabScrollOffset(
    itemLeftInContentPx: Float,
    itemWidthPx: Int,
    viewportWidthPx: Int,
    maxScrollPx: Int
): Int {
    if (viewportWidthPx <= 0 || maxScrollPx <= 0) return 0
    val itemCenterPx = itemLeftInContentPx + itemWidthPx / 2f
    return (itemCenterPx - viewportWidthPx / 2f)
        .roundToInt()
        .coerceIn(0, maxScrollPx)
}

/**
 * 统一分类 Tab 胶囊条：圆角浅灰底槽 + 主题色弹性滑行指示器 + 加载态柔和横向扫光。
 *
 * 指示器采用 `drawBehind` 直接绘制，避免每帧修改布局宽度触发重测量，确保点击跟手；
 * 在首帧尚未完成位置测量时由选中项自身背景兜底渲染，避免出现白字无底。
 * [edgeFade] 为 true 时在滚动视口存在溢出的左右两侧独立绘制 18dp 渐隐遮罩；
 * [centerSelected] 为 true 时在点击或选中项变化后自动将该分类平滑滑动至视口水平居中位置。
 */
@Composable
fun <T> XMusicSegmentedTabBar(
    items: List<XMusicTabItem<T>>,
    selectedId: T,
    isLoading: Boolean = false,
    edgeFade: Boolean = false,
    centerSelected: Boolean = false,
    recenterKey: Int = 0,
    itemPadding: androidx.compose.ui.unit.Dp = 14.dp,
    onHeader: Boolean = true,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    if (items.isEmpty()) return

    val scrollState = rememberScrollState()
    val tabBounds = remember { mutableStateMapOf<T, Pair<Float, Int>>() }
    val selectedBounds = tabBounds[selectedId]
    var viewportWidthPx by remember { mutableIntStateOf(0) }
    var recenterTrigger by remember { mutableIntStateOf(0) }
    var hasCenteredOnce by remember { mutableStateOf(false) }
    val trackPaddingPx = with(LocalDensity.current) { XMusicCategoryDefaults.horizontalInset.toPx() }

    val indicatorOffset = remember { Animatable(0f) }
    val indicatorWidth = remember { Animatable(0f) }
    var hasInitialized by remember { mutableStateOf(false) }
    var indicatorId by remember { mutableStateOf(selectedId) }

    // 左右两侧独立判定：只要该侧范围外还有未展示的分类即绘制 18dp 渐隐遮罩
    val fadeLeft = edgeFade && scrollState.canScrollBackward
    val fadeRight = edgeFade && scrollState.canScrollForward
    val fadeModifier = if (fadeLeft || fadeRight) {
        Modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val fadeWidth = 18.dp.toPx().coerceAtMost(size.width / 2f)
                if (fadeLeft && fadeWidth > 0f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Black, Color.Transparent),
                            startX = 0f,
                            endX = fadeWidth
                        ),
                        topLeft = Offset.Zero,
                        size = Size(fadeWidth, size.height),
                        blendMode = BlendMode.DstOut
                    )
                }
                if (fadeRight && fadeWidth > 0f) {
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, Color.Black),
                            startX = size.width - fadeWidth,
                            endX = size.width
                        ),
                        topLeft = Offset(size.width - fadeWidth, 0f),
                        size = Size(fadeWidth, size.height),
                        blendMode = BlendMode.DstOut
                    )
                }
            }
    } else {
        Modifier
    }

    LaunchedEffect(selectedId, selectedBounds) {
        val target = selectedBounds ?: return@LaunchedEffect
        // 筛选按钮收放时，排序间距本身已在逐帧变化，同一项无需再叠加弹簧动画。
        if (!hasInitialized || indicatorId == selectedId) {
            indicatorOffset.snapTo(target.first)
            indicatorWidth.snapTo(target.second.toFloat())
            hasInitialized = true
        } else {
            indicatorId = selectedId
            val animSpec = spring<Float>(dampingRatio = 0.85f, stiffness = 1400f)
            launch { indicatorOffset.animateTo(target.first, animSpec) }
            launch { indicatorWidth.animateTo(target.second.toFloat(), animSpec) }
        }
    }

    LaunchedEffect(
        centerSelected,
        selectedId,
        selectedBounds,
        viewportWidthPx,
        scrollState.maxValue,
        recenterTrigger,
        recenterKey
    ) {
        if (!centerSelected) return@LaunchedEffect
        val target = selectedBounds ?: return@LaunchedEffect
        if (viewportWidthPx <= 0) return@LaunchedEffect
        val targetScroll = calculateCenteredTabScrollOffset(
            itemLeftInContentPx = trackPaddingPx + target.first,
            itemWidthPx = target.second,
            viewportWidthPx = viewportWidthPx,
            maxScrollPx = scrollState.maxValue
        )
        if (!hasCenteredOnce) {
            scrollState.scrollTo(targetScroll)
            hasCenteredOnce = true
        } else if (scrollState.value != targetScroll) {
            scrollState.animateScrollTo(
                value = targetScroll,
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
            )
        }
    }

    val shimmerState = if (isLoading) {
        val transition = rememberInfiniteTransition(label = "tabShimmer")
        transition.animateFloat(
            initialValue = -0.6f,
            targetValue = 1.6f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "tabShimmerProgress"
        )
    } else {
        null
    }
    val pillPath = remember { Path() }
    val shimmerColors = remember {
        listOf(
            Color.Transparent,
            Color.White.copy(alpha = 0.36f),
            Color.Transparent
        )
    }

    val skin = LocalFestivalSkin.current
    val selection = skin?.brush("selected") ?: SolidColor(MaterialTheme.colorScheme.primary)
    val trackColor = if (onHeader) {
        LocalHomeControlSurface.current ?: skin?.color("header.glass") ?: MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val outline = if (onHeader) skin?.color("header.outline") else null

    Box(
        modifier = modifier
            .onSizeChanged { viewportWidthPx = it.width }
            .then(fadeModifier)
            .horizontalScroll(scrollState)
    ) {
        Box(
            modifier = Modifier
                .height(XMusicCategoryDefaults.touchHeight)
                .clip(CircleShape)
                .drawBehind {
                    val height = XMusicCategoryDefaults.height.toPx()
                    drawRoundRect(
                        color = trackColor,
                        topLeft = Offset(0f, (size.height - height) / 2f),
                        size = Size(size.width, height),
                        cornerRadius = CornerRadius(height / 2f)
                    )
                    if (outline != null) {
                        val edge = 1.dp.toPx()
                        drawRoundRect(
                            outline, Offset(edge / 2, (size.height - height + edge) / 2),
                            Size(size.width - edge, height - edge), CornerRadius(height / 2), style = Stroke(edge)
                        )
                    }
                }
                .padding(horizontal = XMusicCategoryDefaults.horizontalInset)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.drawBehind {
                    // 同项变宽时在绘制阶段读取本帧布局，避免等到下次重组才移动底色。
                    val bounds = tabBounds[selectedId] ?: return@drawBehind
                    val switching = hasInitialized && (indicatorId != selectedId ||
                        indicatorOffset.isRunning || indicatorWidth.isRunning)
                    val currentWidthPx = if (switching && indicatorWidth.value > 0f) {
                        indicatorWidth.value
                    } else {
                        bounds.second.toFloat()
                    }
                    val currentOffsetPx = if (switching) {
                        indicatorOffset.value
                    } else {
                        bounds.first
                    }
                    if (currentWidthPx <= 0f) return@drawBehind

                    val height = XMusicCategoryDefaults.indicatorHeight.toPx()
                    val pillTop = (size.height - height) / 2f
                    val cornerRadius = CornerRadius(height / 2f)
                    inset(currentOffsetPx, pillTop, size.width - currentOffsetPx - currentWidthPx, pillTop) {
                        drawRoundRect(brush = selection, cornerRadius = cornerRadius)
                    }

                    val shimmerProgress = shimmerState?.value ?: -1f
                    if (isLoading && shimmerProgress >= -0.6f) {
                        pillPath.rewind()
                        pillPath.addRoundRect(
                            RoundRect(
                                left = currentOffsetPx,
                                top = pillTop,
                                right = currentOffsetPx + currentWidthPx,
                                bottom = pillTop + height,
                                cornerRadius = cornerRadius
                            )
                        )
                        clipPath(pillPath) {
                            val bandWidth = (currentWidthPx * 0.65f).coerceAtLeast(24f)
                            val startX = currentOffsetPx + (currentWidthPx + bandWidth) * shimmerProgress - bandWidth
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = shimmerColors,
                                    start = Offset(startX, pillTop),
                                    end = Offset(startX + bandWidth, pillTop + height)
                                ),
                                topLeft = Offset(currentOffsetPx, pillTop),
                                size = Size(currentWidthPx, height)
                            )
                        }
                    }
                }
            ) {
                items.forEach { item ->
                    androidx.compose.runtime.key(item.id) {
                    val selected = item.id == selectedId
                    val textColor by animateColorAsState(
                        targetValue = if (selected) {
                            skin?.color("categorySelector.selectedText") ?: MaterialTheme.colorScheme.onPrimary
                        } else if (onHeader) {
                            skin?.color("header.foreground") ?: MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = tween(durationMillis = 80),
                        label = "tabTextColor"
                    )
                    Box(
                        modifier = Modifier
                            .height(XMusicCategoryDefaults.touchHeight)
                            .onPlaced { coords ->
                                val nextBounds = coords.positionInParent().x to coords.size.width
                                if (tabBounds[item.id] != nextBounds) {
                                    tabBounds[item.id] = nextBounds
                                }
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    if (centerSelected && selected) {
                                        recenterTrigger++
                                    }
                                    onSelect(item.id)
                                }
                            )
                            .wrapContentHeight()
                            .height(XMusicCategoryDefaults.indicatorHeight)
                            .then(if (selected && selectedBounds == null) Modifier.background(selection, CircleShape) else Modifier)
                            .padding(horizontal = itemPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = item.label,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = textColor,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    }
                }
            }
        }
    }
}
