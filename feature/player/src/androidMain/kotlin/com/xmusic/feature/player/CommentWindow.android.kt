package com.xmusic.feature.player

import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsetsController
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.xmusic.core.designsystem.theme.LocalFestivalSkin

private const val CompactFraction = 0.76f

@Composable
internal actual fun CommentWindow(
    onDismiss: () -> Unit,
    content: @Composable (headerDrag: Modifier, sizeButton: @Composable () -> Unit, close: () -> Unit) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val progress by animateFloatAsState(
        targetValue = drag ?: if (expanded) 1f else 0f,
        animationSpec = if (drag != null) snap() else tween(280, easing = FastOutSlowInEasing),
        label = "评论窗口展开"
    )
    val visibility = remember { MutableTransitionState(false).apply { targetState = true } }
    val close = remember { { visibility.targetState = false } }
    LaunchedEffect(visibility.isIdle, visibility.targetState) {
        if (visibility.isIdle && !visibility.targetState) onDismiss()
    }
    Dialog(
        onDismissRequest = { if (expanded) expanded = false else close() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val view = LocalView.current
        val colors = MaterialTheme.colorScheme
        val darkIcons = colors.surface.luminance() > 0.5f
        val fullHeader = expanded && progress > 0.9f
        LaunchedEffect(view, fullHeader, darkIcons) {
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
            window.setWindowAnimations(0)
            window.setCommentBarIcons(fullHeader && darkIcons, darkIcons)
        }
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            val range = (constraints.maxHeight * (1f - CompactFraction)).coerceAtLeast(1f)
            val dragState = rememberDraggableState { delta ->
                drag = ((drag ?: progress) - delta / range).coerceIn(0f, 1f)
            }
            val headerDrag = Modifier.draggable(
                state = dragState,
                orientation = Orientation.Vertical,
                onDragStopped = {
                    expanded = (drag ?: progress) >= 0.5f
                    drag = null
                }
            )
            if (!expanded) {
                Spacer(Modifier.fillMaxSize().clickable(
                    interactionSource = null, indication = null, onClickLabel = "关闭评论", onClick = close
                ))
            }
            val radius = 28.dp * (1f - progress)
            val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            AnimatedVisibility(
                visibleState = visibility,
                enter = slideInVertically(tween(320)) { it },
                exit = slideOutVertically(tween(240)) { it }
            ) {
                Surface(
                    color = colors.surface,
                    shape = RoundedCornerShape(topStart = radius, topEnd = radius),
                    modifier = Modifier.fillMaxWidth()
                        .height(maxHeight * (CompactFraction + (1f - CompactFraction) * progress))
                ) {
                    Column(Modifier.navigationBarsPadding()) {
                        val handleColor = LocalFestivalSkin.current?.colorOrNull("player.accent")
                            ?: colors.onSurfaceVariant.copy(alpha = 0.4f)
                        Box(
                            modifier = headerDrag.fillMaxWidth()
                                .height(30.dp * (1f - progress) + statusTop * progress),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                modifier = Modifier.size(38.dp, 4.dp).alpha(1f - progress),
                                shape = CircleShape, color = handleColor
                            ) {}
                        }
                        content(
                            headerDrag,
                            { CommentSizeButton(expanded) { expanded = !expanded } },
                            close
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentSizeButton(expanded: Boolean, onClick: () -> Unit) {
    val label = if (expanded) "退出全屏评论" else "全屏查看评论"
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = label }) {
        Canvas(Modifier.size(20.dp)) {
            val unit = size.width / 24f
            fun segment(x: Int, y: Int, dx: Int, dy: Int) {
                drawLine(tint, Offset(x * unit, y * unit), Offset((x + dx) * unit, (y + dy) * unit),
                    strokeWidth = 2 * unit, cap = StrokeCap.Round)
            }
            val tip = if (expanded) 14 else 20
            val direction = if (expanded) 1 else -1
            for (sign in listOf(-1, 1)) {
                val x = 12 + sign * (tip - 12)
                val y = 24 - x
                val step = sign * direction
                segment(x, y, 6 * step, 0)
                segment(x, y, 0, -6 * step)
                segment(x, y, 7 * step, -7 * step)
            }
        }
    }
}

@Suppress("DEPRECATION")
private fun Window.setCommentBarIcons(darkStatus: Boolean, darkNavigation: Boolean) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val status = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
        val navigation = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        val appearance = (if (darkStatus) status else 0) or (if (darkNavigation) navigation else 0)
        insetsController?.setSystemBarsAppearance(appearance, status or navigation)
    } else {
        val status = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        val navigation = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val preserved = decorView.systemUiVisibility and (status or navigation).inv()
        decorView.systemUiVisibility = preserved or
            (if (darkStatus) status else 0) or (if (darkNavigation) navigation else 0)
    }
}
