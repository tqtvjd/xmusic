package com.xmusic.core.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 皮肤场景动效帧率分级（省电与高刷屏功耗控制）。
 */
enum class SkinFrameRate(val minIntervalNanos: Long) {
    /** 30fps 档（~33.3ms）：适用于飘雪、烟花、流光、光尘、迷你条材质。 */
    AMBIENT_30(33_333_333L),

    /** 60fps 档（~16.6ms）：适用于全屏 144 柱律动频谱、收藏烟花与音符粒子。 */
    SMOOTH_60(16_666_666L)
}

/**
 * 全局场景动效可见性与遮挡门控（防止后台/全屏遮挡/转场期间双画布抢占 GPU）。
 */
@Immutable
data class SceneMotionGate(
    val animationsAllowed: Boolean = true,
    val homeVisible: Boolean = true,
    val isTransitioning: Boolean = false,
    val playing: Boolean = false
)

val LocalSceneMotionGate = staticCompositionLocalOf { SceneMotionGate() }

/**
 * 仅在绘制阶段读取相位的节流时钟状态（零 Composable 重组）。
 */
@Stable
class SkinClockState {
    private val _elapsed = mutableFloatStateOf(0f)
    // 与动画相位一起采样，不单独订阅手势变化。
    internal var interacting = false
        private set
    private var deferred = false
    private var remainderNanos = 0L
    private var lastEmitNanos: Long = Long.MIN_VALUE

    /** 累计经过秒数（应在 DrawScope 中读取）。 */
    val elapsedSeconds: Float
        get() = _elapsed.floatValue

    /**
     * 处理一帧时间戳；间隔不足 [minIntervalNanos] 时跳过并返回 `false`。
     */
    internal fun onFrame(
        frameNanos: Long,
        minIntervalNanos: Long,
        speedScale: Float = 1f,
        yieldToInput: Boolean = false,
        scrolling: Boolean = false
    ): Boolean {
        if (lastEmitNanos == Long.MIN_VALUE || frameNanos < lastEmitNanos) {
            deferred = false
            remainderNanos = 0L
            lastEmitNanos = frameNanos
            return false
        }
        val deltaNanos = frameNanos - lastEmitNanos
        if (deltaNanos + remainderNanos < minIntervalNanos) {
            return false
        }
        // 滚动帧已迟到时最多顺延一次，不消耗相位、不连续饿死动画。
        if (yieldToInput && !deferred) {
            deferred = true
            return false
        }
        deferred = false
        // 保留屏幕刷新与目标帧间隔的余差，防止 60 Hz 因纳秒舍入退化至 20 fps。
        remainderNanos = (deltaNanos + remainderNanos - minIntervalNanos)
            .coerceIn(0L, minIntervalNanos / 2)
        lastEmitNanos = frameNanos
        val dt = (deltaNanos / 1_000_000_000f).coerceAtMost(0.05f) * speedScale.coerceIn(0.1f, 4f)
        interacting = scrolling
        _elapsed.floatValue += dt
        return true
    }

    /** 暂停或从后台恢复时重置帧锚点，避免将暂停时长计入首帧步长。 */
    fun resetFrameAnchor() {
        lastEmitNanos = Long.MIN_VALUE
    }

    /** 完全清零计时器。 */
    fun reset() {
        lastEmitNanos = Long.MIN_VALUE
        _elapsed.floatValue = 0f
    }
}

/**
 * 检测系统是否开启了“移除动画 / 减弱动效”或处于省电模式。
 */
@Composable
expect fun isReducedMotionOrPowerSave(): Boolean

/** 由平台决定何时恢复静止列表缓存，返回值仅在图层更新时读取。 */
@Composable
internal expect fun rememberSceneCacheReady(scrolling: () -> Boolean): () -> Boolean

/**
 * 创建并驱动遵循生命周期、省电模式与帧率节流的皮肤动效时钟。
 */
@Composable
expect fun rememberSkinAnimationClock(
    active: Boolean,
    frameRate: SkinFrameRate = SkinFrameRate.AMBIENT_30,
    interacting: (() -> Boolean)? = null
): SkinClockState
