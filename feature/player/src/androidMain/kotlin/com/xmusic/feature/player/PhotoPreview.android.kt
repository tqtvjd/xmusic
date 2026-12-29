package com.xmusic.feature.player

import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.xmusic.core.designsystem.icon.XMusicIcons
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val PhotoPreviewBackdrop = Color(0xFF08070A)
private val PhotoPreviewHorizontalMargin = 14.dp
private val PhotoPreviewVerticalMargin = 56.dp
private const val PHOTO_PREVIEW_OPEN_MS = 260
private const val PHOTO_PREVIEW_CLOSE_MS = 220
private const val PHOTO_PREVIEW_DOUBLE_TAP_SCALE = 2.5f
private const val PHOTO_PREVIEW_MAX_SCALE = 4f
private val PhotoPreviewCloseEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

private enum class PhotoLoadState {
    LOADING,
    SUCCESS,
    ERROR
}

private class ScreenOriginHolder(var origin: Offset = Offset.Zero)

@Composable
actual fun rememberPhotoBoundsResolver(): PhotoBoundsResolver {
    val hostView = LocalView.current
    val locationBuffer = remember { IntArray(2) }
    return remember(hostView) {
        object : PhotoBoundsResolver {
            override fun resolveScreenBounds(coordinates: LayoutCoordinates?): Rect? {
                val coords = coordinates ?: return null
                if (!coords.isAttached) return null
                val size = coords.size
                if (size.width <= 0 || size.height <= 0) return null
                hostView.getLocationOnScreen(locationBuffer)
                val rootPos = coords.positionInRoot()
                val left = locationBuffer[0] + rootPos.x
                val top = locationBuffer[1] + rootPos.y
                return Rect(left, top, left + size.width, top + size.height)
            }
        }
    }
}

@Composable
actual fun CommentPhotoPreviewDialog(
    target: PhotoPreviewTarget?,
    onDismiss: () -> Unit
) {
    if (target == null) return
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }

    val progress = remember(target) { Animatable(if (reduceMotion) 1f else 0f) }
    val scope = rememberCoroutineScope()
    var closing by remember(target) { mutableStateOf(false) }
    var imageIntrinsicSize by remember(target) { mutableStateOf(target.sourceIntrinsicSize) }
    var loadState by remember(target) { mutableStateOf(PhotoLoadState.LOADING) }
    var retryNonce by remember(target) { mutableIntStateOf(0) }

    val originHolder = remember(target) { ScreenOriginHolder() }
    val locationBuffer = remember { IntArray(2) }
    val clipPath = remember { Path() }

    // 缩放、平移与下拉关闭态（仅在图形/绘制阶段读取，避免动画期间触发整树重组）
    var userScale by remember(target) { mutableFloatStateOf(1f) }
    var userOffset by remember(target) { mutableStateOf(Offset.Zero) }
    var isDraggingToDismiss by remember(target) { mutableStateOf(false) }
    var dragDismissAlpha by remember(target) { mutableFloatStateOf(1f) }
    var springBackJob by remember(target) { mutableStateOf<Job?>(null) }

    var closeFromScale by remember(target) { mutableFloatStateOf(1f) }
    var closeFromOffset by remember(target) { mutableStateOf(Offset.Zero) }
    var closeFromBackdropAlpha by remember(target) { mutableFloatStateOf(1f) }

    LaunchedEffect(target, reduceMotion) {
        if (!reduceMotion) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = PHOTO_PREVIEW_OPEN_MS,
                    easing = FastOutSlowInEasing
                )
            )
        }
    }

    val requestClose: () -> Unit = remember(target, reduceMotion, onDismiss) {
        {
            if (!closing) {
                closing = true
                springBackJob?.cancel()
                if (reduceMotion) {
                    onDismiss()
                } else {
                    closeFromScale = userScale
                    closeFromOffset = userOffset
                    closeFromBackdropAlpha = dragDismissAlpha
                    scope.launch {
                        progress.animateTo(
                            targetValue = 0f,
                            animationSpec = tween(
                                durationMillis = PHOTO_PREVIEW_CLOSE_MS,
                                easing = PhotoPreviewCloseEasing
                            )
                        )
                        onDismiss()
                    }
                }
            }
        }
    }

    val request = remember(context, target.imageUrl, target.placeholderMemoryCacheKey, retryNonce) {
        ImageRequest.Builder(context)
            .data(target.imageUrl)
            .size(2048)
            .apply {
                target.placeholderMemoryCacheKey?.takeIf { it.isNotBlank() }?.let {
                    placeholderMemoryCacheKey(it)
                }
            }
            .build()
    }

    Dialog(
        onDismissRequest = requestClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val dialogView = LocalView.current
        SideEffect {
            val window = (dialogView.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window.setDimAmount(0f)
            window.setWindowAnimations(0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val attrs = window.attributes
                if (attrs.layoutInDisplayCutoutMode != WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES) {
                    attrs.layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    window.attributes = attrs
                }
            }
        }

        val density = LocalDensity.current
        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val closeTop = maxOf(statusBarTop + 8.dp, 44.dp)
        val dismissThresholdPx = with(density) { 110.dp.toPx() }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    dialogView.getLocationOnScreen(locationBuffer)
                    val rootPos = coords.positionInRoot()
                    originHolder.origin = Offset(locationBuffer[0] + rootPos.x, locationBuffer[1] + rootPos.y)
                }
                .drawBehind {
                    val t = progress.value.coerceIn(0f, 1f)
                    val alpha = if (closing) closeFromBackdropAlpha * t else dragDismissAlpha * t
                    drawRect(PhotoPreviewBackdrop.copy(alpha = alpha))
                }
        ) {
            val containerWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val containerHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
            val maxImageWidthPx = (containerWidthPx - with(density) { PhotoPreviewHorizontalMargin.toPx() * 2f })
                .coerceAtLeast(1f)
            val maxImageHeightPx = (containerHeightPx - with(density) { PhotoPreviewVerticalMargin.toPx() * 2f })
                .coerceAtLeast(1f)

            val naturalSize = imageIntrinsicSize?.takeIf { it.width > 1f && it.height > 1f }
            val rawSource = target.sourceBoundsOnScreen?.takeIf { it.width > 1f && it.height > 1f }

            val targetSize = if (naturalSize != null) {
                val fitScale = min(maxImageWidthPx / naturalSize.width, maxImageHeightPx / naturalSize.height)
                Size(naturalSize.width * fitScale, naturalSize.height * fitScale)
            } else if (rawSource != null) {
                val aspect = rawSource.width / rawSource.height
                val fitW = min(maxImageWidthPx, maxImageHeightPx * aspect)
                Size(fitW, fitW / aspect)
            } else {
                Size(maxImageWidthPx, maxImageHeightPx)
            }

            val latestTargetSize by rememberUpdatedState(targetSize)
            val latestClosing by rememberUpdatedState(closing)

            fun clampOffset(offset: Offset, scale: Float, size: Size): Offset {
                val maxX = ((size.width * scale - containerWidthPx) / 2f).coerceAtLeast(0f)
                val maxY = ((size.height * scale - containerHeightPx) / 2f).coerceAtLeast(0f)
                return Offset(
                    x = offset.x.coerceIn(-maxX, maxX),
                    y = offset.y.coerceIn(-maxY, maxY)
                )
            }

            val latestRequestClose by rememberUpdatedState(requestClose)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(target, containerWidthPx, containerHeightPx) {
                        detectTapGestures(
                            onTap = { if (!latestClosing) latestRequestClose() },
                            onDoubleTap = { tapOffset ->
                                if (latestClosing) return@detectTapGestures
                                springBackJob?.cancel()
                                val curSize = latestTargetSize
                                if (userScale > 1.05f) {
                                    userScale = 1f
                                    userOffset = Offset.Zero
                                } else {
                                    val fitFillScale = max(
                                        containerWidthPx / curSize.width.coerceAtLeast(1f),
                                        containerHeightPx / curSize.height.coerceAtLeast(1f)
                                    )
                                    val newScale = max(
                                        PHOTO_PREVIEW_DOUBLE_TAP_SCALE,
                                        min(PHOTO_PREVIEW_MAX_SCALE, fitFillScale)
                                    )
                                    val center = Offset(containerWidthPx / 2f, containerHeightPx / 2f)
                                    val rawOffset = (center - tapOffset) * (newScale - 1f)
                                    userScale = newScale
                                    userOffset = clampOffset(rawOffset, newScale, curSize)
                                }
                            }
                        )
                    }
                    .pointerInput(target, containerWidthPx, containerHeightPx) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            springBackJob?.cancel()
                            var dragOffset = Offset.Zero
                            var pullDismissActive = false
                            var wasMultiTouch = false

                            do {
                                val event = awaitPointerEvent()
                                if (latestClosing) break
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2) {
                                    wasMultiTouch = true
                                    if (pullDismissActive) {
                                        pullDismissActive = false
                                        isDraggingToDismiss = false
                                        dragDismissAlpha = 1f
                                        userScale = userScale.coerceAtLeast(1f)
                                    }
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    val centroid = event.calculateCentroid(useCurrent = false)
                                    val safeCurrentScale = userScale.coerceAtLeast(0.01f)
                                    val newScale = (safeCurrentScale * zoom).coerceIn(1f, PHOTO_PREVIEW_MAX_SCALE)
                                    val center = Offset(containerWidthPx / 2f, containerHeightPx / 2f)
                                    val scaleChange = newScale / safeCurrentScale
                                    val nextOffset = (userOffset + pan) * scaleChange +
                                        (center - centroid) * (scaleChange - 1f)
                                    userScale = newScale
                                    userOffset = if (newScale <= 1.01f) {
                                        Offset.Zero
                                    } else {
                                        clampOffset(nextOffset, newScale, latestTargetSize)
                                    }
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                } else if (pressedCount == 1) {
                                    val pan = event.calculatePan()
                                    if (pan != Offset.Zero) {
                                        if (userScale > 1.02f && !pullDismissActive) {
                                            userOffset = clampOffset(userOffset + pan, userScale, latestTargetSize)
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        } else if (!wasMultiTouch) {
                                            dragOffset += pan
                                            if (!pullDismissActive && dragOffset.y > 12f && abs(dragOffset.y) > abs(dragOffset.x)) {
                                                pullDismissActive = true
                                                isDraggingToDismiss = true
                                            }
                                            if (pullDismissActive) {
                                                val dy = dragOffset.y.coerceAtLeast(0f)
                                                userScale = (1f - (dy / containerHeightPx).coerceIn(0f, 0.55f))
                                                    .coerceAtLeast(0.45f)
                                                userOffset = dragOffset
                                                dragDismissAlpha = 1f - (dy / (containerHeightPx * 0.45f)).coerceIn(0f, 0.85f)
                                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                            }
                                        }
                                    }
                                }
                            } while (event.changes.any { it.pressed })

                            if (pullDismissActive && !latestClosing) {
                                isDraggingToDismiss = false
                                if (dragOffset.y > dismissThresholdPx) {
                                    requestClose()
                                } else {
                                    val startScale = userScale
                                    val startOffset = userOffset
                                    val startAlpha = dragDismissAlpha
                                    springBackJob = scope.launch {
                                        val springBack = Animatable(0f)
                                        springBack.animateTo(1f, tween(180, easing = FastOutSlowInEasing)) {
                                            val f = value
                                            userScale = lerp(startScale, 1f, f)
                                            userOffset = Offset(
                                                x = lerp(startOffset.x, 0f, f),
                                                y = lerp(startOffset.y, 0f, f)
                                            )
                                            dragDismissAlpha = lerp(startAlpha, 1f, f)
                                        }
                                    }
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val sourceCornerPxBase = with(density) { target.sourceCornerRadius.toPx() }
                val imageModifier = Modifier
                    .size(
                        width = with(density) { targetSize.width.toDp() },
                        height = with(density) { targetSize.height.toDp() }
                    )
                    .graphicsLayer {
                        val t = progress.value.coerceIn(0f, 1f)
                        val endScale = if (closing) closeFromScale else userScale
                        val endOffset = if (closing) closeFromOffset else userOffset
                        val localSource = rawSource?.translate(-originHolder.origin.x, -originHolder.origin.y)

                        if (localSource != null) {
                            val startScale = max(
                                localSource.width / size.width.coerceAtLeast(1f),
                                localSource.height / size.height.coerceAtLeast(1f)
                            ).coerceAtLeast(0.01f)
                            val startTx = localSource.center.x - containerWidthPx / 2f
                            val startTy = localSource.center.y - containerHeightPx / 2f
                            val curScale = lerp(startScale, endScale, t)
                            translationX = lerp(startTx, endOffset.x, t)
                            translationY = lerp(startTy, endOffset.y, t)
                            scaleX = curScale
                            scaleY = curScale
                        } else {
                            val curScale = lerp(0.92f, endScale, t)
                            translationX = endOffset.x * t
                            translationY = endOffset.y * t
                            scaleX = curScale
                            scaleY = curScale
                            alpha = t
                        }
                    }
                    .drawWithContent {
                        val t = progress.value.coerceIn(0f, 1f)
                        val invT = 1f - t
                        val localSource = rawSource?.translate(-originHolder.origin.x, -originHolder.origin.y)
                        if (localSource != null && invT > 0.001f) {
                            val startScale = max(
                                localSource.width / size.width.coerceAtLeast(1f),
                                localSource.height / size.height.coerceAtLeast(1f)
                            ).coerceAtLeast(0.01f)
                            val cropHalfW = ((size.width * startScale - localSource.width) / 2f / startScale)
                                .coerceAtLeast(0f)
                            val cropHalfH = ((size.height * startScale - localSource.height) / 2f / startScale)
                                .coerceAtLeast(0f)
                            val insetX = cropHalfW * invT
                            val insetY = cropHalfH * invT
                            val corner = (sourceCornerPxBase / startScale) * invT
                            clipPath.rewind()
                            clipPath.addRoundRect(
                                RoundRect(
                                    Rect(
                                        left = insetX,
                                        top = insetY,
                                        right = size.width - insetX,
                                        bottom = size.height - insetY
                                    ),
                                    CornerRadius(corner, corner)
                                )
                            )
                            clipPath(clipPath) {
                                this@drawWithContent.drawContent()
                            }
                        } else {
                            drawContent()
                        }
                    }

                AsyncImage(
                    model = request,
                    contentDescription = target.contentDescription,
                    contentScale = ContentScale.FillBounds,
                    modifier = imageModifier,
                    onLoading = { loadState = PhotoLoadState.LOADING },
                    onError = { loadState = PhotoLoadState.ERROR },
                    onSuccess = { state ->
                        loadState = PhotoLoadState.SUCCESS
                        val size = state.painter.intrinsicSize
                        if (size.width > 1f && size.height > 1f) {
                            imageIntrinsicSize = size
                        }
                    }
                )

                when (loadState) {
                    PhotoLoadState.LOADING -> {
                        CircularProgressIndicator(
                            color = Color.White.copy(alpha = 0.85f),
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    PhotoLoadState.ERROR -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "图片加载失败",
                                color = Color.White.copy(alpha = 0.85f),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Button(
                                onClick = {
                                    loadState = PhotoLoadState.LOADING
                                    retryNonce++
                                }
                            ) {
                                Text("点击重试")
                            }
                        }
                    }
                    PhotoLoadState.SUCCESS -> Unit
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = closeTop, start = 8.dp)
                    .size(44.dp)
                    .graphicsLayer {
                        val t = progress.value.coerceIn(0f, 1f)
                        alpha = if (isDraggingToDismiss) 0f else (if (closing) closeFromBackdropAlpha * t else dragDismissAlpha * t)
                    }
                    .clip(CircleShape)
                    .drawBehind {
                        drawCircle(Color.White.copy(alpha = 0.14f))
                    }
                    .clickable(
                        role = Role.Button,
                        onClick = requestClose
                    )
                    .semantics { contentDescription = "关闭大图预览" },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = XMusicIcons.Close,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
