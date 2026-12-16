package com.xmusic.core.designsystem.component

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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val trackPaddingPx = with(LocalDensity.current) { 3.dp.toPx() }

    val indicatorOffset = remember { Animatable(0f) }
    val indicatorWidth = remember { Animatable(0f) }
    var hasInitialized by remember { mutableStateOf(false) }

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
        if (!hasInitialized) {
            indicatorOffset.snapTo(target.first)
            indicatorWidth.snapTo(target.second.toFloat())
            hasInitialized = true
        } else {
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

    val primaryColor = MaterialTheme.colorScheme.primary

    Box(
        modifier = modifier
            .onSizeChanged { viewportWidthPx = it.width }
            .then(fadeModifier)
            .horizontalScroll(scrollState)
    ) {
        Box(
            modifier = Modifier
                .height(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(3.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.drawBehind {
                    val bounds = selectedBounds ?: return@drawBehind
                    val currentWidthPx = if (hasInitialized && indicatorWidth.value > 0f) {
                        indicatorWidth.value
                    } else {
                        bounds.second.toFloat()
                    }
                    val currentOffsetPx = if (hasInitialized) {
                        indicatorOffset.value
                    } else {
                        bounds.first
                    }
                    if (currentWidthPx <= 0f) return@drawBehind

                    val radius = size.height / 2f
                    val cornerRadius = CornerRadius(radius, radius)
                    drawRoundRect(
                        color = primaryColor,
                        topLeft = Offset(currentOffsetPx, 0f),
                        size = Size(currentWidthPx, size.height),
                        cornerRadius = cornerRadius
                    )

                    val shimmerProgress = shimmerState?.value ?: -1f
                    if (isLoading && shimmerProgress >= -0.6f) {
                        pillPath.rewind()
                        pillPath.addRoundRect(
                            RoundRect(
                                left = currentOffsetPx,
                                top = 0f,
                                right = currentOffsetPx + currentWidthPx,
                                bottom = size.height,
                                cornerRadius = cornerRadius
                            )
                        )
                        clipPath(pillPath) {
                            val bandWidth = (currentWidthPx * 0.65f).coerceAtLeast(24f)
                            val startX = currentOffsetPx + (currentWidthPx + bandWidth) * shimmerProgress - bandWidth
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = shimmerColors,
                                    start = Offset(startX, 0f),
                                    end = Offset(startX + bandWidth, size.height)
                                ),
                                topLeft = Offset(currentOffsetPx, 0f),
                                size = Size(currentWidthPx, size.height)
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
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        animationSpec = tween(durationMillis = 80),
                        label = "tabTextColor"
                    )
                    Box(
                        modifier = Modifier
                            .height(30.dp)
                            .onGloballyPositioned { coords ->
                                val nextBounds = coords.positionInParent().x to coords.size.width
                                if (tabBounds[item.id] != nextBounds) {
                                    tabBounds[item.id] = nextBounds
                                }
                            }
                            .clip(CircleShape)
                            .background(
                                color = if (selected && selectedBounds == null) primaryColor else Color.Transparent,
                                shape = CircleShape
                            )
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
                            .padding(horizontal = 14.dp),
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
