package com.xmusic.core.designsystem.theme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.view.Choreographer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** 快速换向时避免在手势间隙重建整张列表纹理，首次进入仍可立即缓存。 */
@Composable
internal actual fun rememberSceneCacheReady(scrolling: () -> Boolean): () -> Boolean {
    val idle = remember(scrolling) { mutableStateOf(true) }
    LaunchedEffect(scrolling) {
        snapshotFlow(scrolling).collectLatest { moving ->
            if (!moving && !idle.value) delay(240L)
            idle.value = !moving
        }
    }
    return remember(idle) { { idle.value } }
}

@Composable
actual fun isReducedMotionOrPowerSave(): Boolean {
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    if (scale <= 0f) return true
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val saving = remember(power) { mutableStateOf(power?.isPowerSaveMode == true) }
    DisposableEffect(context, power) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                saving.value = power?.isPowerSaveMode == true
            }
        }
        context.registerReceiver(receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        saving.value = power?.isPowerSaveMode == true
        onDispose { context.unregisterReceiver(receiver) }
    }
    return saving.value
}

@Composable
actual fun rememberSkinAnimationClock(
    active: Boolean,
    frameRate: SkinFrameRate,
    interacting: (() -> Boolean)?
): SkinClockState {
    val scale = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    val reduced = isReducedMotionOrPowerSave()
    val lifecycleOwner = LocalLifecycleOwner.current
    val clock = remember { SkinClockState() }
    val running = active && !reduced && scale > 0f

    LaunchedEffect(running, frameRate, scale, lifecycleOwner, interacting) {
        clock.resetFrameAnchor()
        if (!running) return@LaunchedEffect
        val speedScale = (1f / scale).coerceIn(0.25f, 4f)
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            clock.resetFrameAnchor()
            // 跳过的屏幕帧无需唤醒 Compose 帧循环。只有节流时钟推进时才通知绘制节点。
            val choreographer = Choreographer.getInstance()
            val callback = object : Choreographer.FrameCallback {
                override fun doFrame(frameTimeNanos: Long) {
                    // 90 Hz 下主线程已用去约四分之一帧时优先提交列表，普通滚动仍维持原节奏。
                    val scrolling = interacting?.invoke() == true
                    val lateInput = scrolling && System.nanoTime() - frameTimeNanos >= 3_000_000L
                    clock.onFrame(frameTimeNanos, frameRate.minIntervalNanos, speedScale, lateInput, scrolling)
                    choreographer.postFrameCallback(this)
                }
            }
            choreographer.postFrameCallback(callback)
            try {
                awaitCancellation()
            } finally {
                choreographer.removeFrameCallback(callback)
            }
        }
    }
    return clock
}
