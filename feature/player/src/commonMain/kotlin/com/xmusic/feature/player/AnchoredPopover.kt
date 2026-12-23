package com.xmusic.feature.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.xmusic.core.designsystem.component.XMusicPopupCaret
import com.xmusic.core.designsystem.component.popupDismissArea
import com.xmusic.core.designsystem.theme.XMusicFloatingLevel
import com.xmusic.core.designsystem.theme.XMusicShadows
import com.xmusic.core.designsystem.theme.floatingSurface
import com.xmusic.core.designsystem.theme.xmusicFloatingShadow
import kotlin.math.roundToInt

/** 浮层淡入淡出时长：与原型 `.14s ease` 一致。 */
private const val POPUP_FADE_ANIM_MS = 140

/** 浮层退场缩放时长：与原型 `.24s` 一致。 */
private const val POPUP_EXIT_ANIM_MS = 240

/** 浮层起始/结束缩放比例：与原型 `scale(0.72)` 一致。 */
private const val POPUP_SCALE = 0.72f

/** 浮层卡片顶部与入口热区底部之间的间距（入口热区 48dp、视觉 40dp，对应原型 `entry.bottom + 9px`）。 */
private val POPUP_GAP_FROM_HOT_ZONE = 5.dp

/** 卡片上沿之上留给箭头的空间：5dp 边长 + 旋转 45° 后多出的角，避免被弹窗窗口裁掉。 */
private val POPUP_ARROW_ROOM = 8.dp

/** 箭头方块边长：原型 10px。 */
private val POPUP_ARROW_SIZE = 10.dp

/** 卡片右沿相对入口中心的右移量：原型 `center - width + 24`。 */
private val POPUP_ANCHOR_BIAS = 24.dp

/** 浮层与屏幕边缘的最小留白：原型 14px。 */
private val POPUP_MIN_MARGIN = 14.dp

/**
 * 播放页贴边浮层通用外壳：锚定在入口正下方、顶部带指回入口的旋转小方块，点击外部或返回键关闭。
 *
 * 水平位置取「卡片右沿 = 入口中心 + [POPUP_ANCHOR_BIAS]」再夹到屏幕安全区内，等价于原型
 * `left = clamp(center - width + 24, 14, W - width - 14)`；缩放原点落在箭头所在的 x 上。
 * [windowWidthPx] 由调用方以容器左右留白对称反推，仅用于贴边保护。
 */
@Composable
internal fun AnchoredPopover(
    anchorBounds: Rect,
    windowWidthPx: Int,
    visibleState: MutableTransitionState<Boolean>,
    cardWidth: Dp,
    onDismiss: () -> Unit,
    anchorBias: Dp = POPUP_ANCHOR_BIAS,
    preferAbove: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val density = LocalDensity.current
    val cardWidthPx = with(density) { cardWidth.roundToPx() }
    val marginPx = with(density) { POPUP_MIN_MARGIN.roundToPx() }
    val anchorBiasPx = with(density) { anchorBias.roundToPx() }
    val arrowRoomPx = with(density) { POPUP_ARROW_ROOM.roundToPx() }
    val arrowHalfPx = with(density) { (POPUP_ARROW_SIZE / 2).roundToPx() }
    val gapPx = with(density) { POPUP_GAP_FROM_HOT_ZONE.roundToPx() }
    // Popup 窗口按内容裁切，内容里要留出阴影空间；锚点偏移回补同样的距离，卡片位置保持不变
    val shadowRoomPx = with(density) { XMusicShadows.room.roundToPx() }

    val maxLeftPx = (windowWidthPx - marginPx - cardWidthPx).coerceAtLeast(marginPx)
    val cardLeftPx = (anchorBounds.center.x + anchorBiasPx - cardWidthPx)
        .roundToInt()
        .coerceIn(marginPx, maxLeftPx)
    // 箭头中心始终对准入口中心；卡片被推回安全区时箭头跟着平移
    val arrowCenterPx = (anchorBounds.center.x - cardLeftPx).roundToInt()
    val transformOriginX = if (cardWidthPx <= 0) {
        1f
    } else {
        (arrowCenterPx.toFloat() / cardWidthPx).coerceIn(0f, 1f)
    }
    val transformOriginY = if (preferAbove) 1f else 0f

    val positionProvider = remember(anchorBounds, cardLeftPx, gapPx, arrowRoomPx, shadowRoomPx, preferAbove) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize
            ): IntOffset {
                val x = cardLeftPx - shadowRoomPx
                val y = if (preferAbove) {
                    (anchorBounds.top - popupContentSize.height - gapPx + arrowRoomPx + shadowRoomPx)
                        .coerceAtLeast(marginPx)
                } else {
                    anchorBounds.bottom + gapPx - arrowRoomPx - shadowRoomPx
                }
                return IntOffset(x, y)
            }
        }
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Box(modifier = Modifier.popupDismissArea(onDismiss = onDismiss)) {
            AnimatedVisibility(
                visibleState = visibleState,
                enter = fadeIn(tween(POPUP_FADE_ANIM_MS)) +
                    scaleIn(
                        initialScale = POPUP_SCALE,
                        transformOrigin = TransformOrigin(transformOriginX, transformOriginY),
                        animationSpec = spring(dampingRatio = 0.68f, stiffness = 520f)
                    ),
                exit = fadeOut(tween(POPUP_FADE_ANIM_MS)) +
                    scaleOut(
                        targetScale = POPUP_SCALE,
                        transformOrigin = TransformOrigin(transformOriginX, transformOriginY),
                        animationSpec = tween(POPUP_EXIT_ANIM_MS, easing = FastOutLinearInEasing)
                    )
            ) {
                Box(
                    modifier = if (preferAbove) {
                        Modifier.padding(bottom = POPUP_ARROW_ROOM)
                    } else {
                        Modifier.padding(top = POPUP_ARROW_ROOM)
                    }
                ) {
                    val cardShape = RoundedCornerShape(18.dp)
                    Surface(
                        shape = cardShape,
                        color = MaterialTheme.colorScheme.floatingSurface,
                        modifier = Modifier
                            .width(cardWidth)
                            .xmusicFloatingShadow(cardShape, XMusicFloatingLevel.Popup)
                    ) {
                        Box(content = content)
                    }
                    // 指回入口的箭头：10dp 实心小方块旋转 45°，与平台浮层保持同一形态
                    XMusicPopupCaret(
                        side = POPUP_ARROW_SIZE,
                        modifier = Modifier
                            .align(if (preferAbove) Alignment.BottomEnd else Alignment.TopEnd)
                            .offset {
                                // 从卡片右沿往左推，使方块中心落在入口中心（arrowCenterPx）上
                                IntOffset(
                                    x = arrowCenterPx + arrowHalfPx - cardWidthPx,
                                    y = if (preferAbove) arrowHalfPx else -arrowHalfPx
                                )
                            }
                    )
                }
            }
        }
    }
}
