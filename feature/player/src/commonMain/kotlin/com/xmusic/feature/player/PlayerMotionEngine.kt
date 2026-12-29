package com.xmusic.feature.player

import kotlin.math.abs
import kotlin.math.sqrt

/** 三处布局共享一个连续坐标。位置权重之和为 1，速度权重之和为 0。 */
internal data class PlayerWeights(val mini: Float, val cover: Float, val lyrics: Float) {
    operator fun plus(other: PlayerWeights) =
        PlayerWeights(mini + other.mini, cover + other.cover, lyrics + other.lyrics)
    operator fun minus(other: PlayerWeights) =
        PlayerWeights(mini - other.mini, cover - other.cover, lyrics - other.lyrics)
    operator fun times(factor: Float) = PlayerWeights(mini * factor, cover * factor, lyrics * factor)
    fun blend(a: Float, b: Float, c: Float) = mini * a + cover * b + lyrics * c
    fun extent() = maxOf(abs(mini), abs(cover), abs(lyrics))
}

internal enum class PlayerPage(val pose: PlayerWeights) {
    Mini(PlayerWeights(1f, 0f, 0f)),
    Cover(PlayerWeights(0f, 1f, 0f)),
    Lyrics(PlayerWeights(0f, 0f, 1f));

    fun durationTo(other: PlayerPage, origin: MiniOrigin): Float = when {
        this == Mini && other == Lyrics -> 360f
        this == Lyrics && other == Mini -> 320f
        other == Mini -> origin.closeMs
        this == Mini -> origin.openMs
        other == Lyrics -> 380f
        else -> 420f
    }
}

internal enum class MiniOrigin(val openMs: Float, val closeMs: Float) {
    Bar(400f, 340f), Capsule(420f, 360f), Panel(380f, 340f)
}

/** 让进度条先行，播控随后跟进，反向和拖动复用同一条轨迹。 */
internal fun panelButtonTravel(t: Float) = .25f * t + .75f * smooth(.2f, .63f, t)

internal fun panelClearance(line: Float, time: Float, play: Float, disc: Float): Float =
    smooth(9f, 24f, line) * smooth(12f, 25f, time) * smooth(7f, 18f, play) * smooth(6f, 20f, disc)


internal data class PlayerFrame(val position: PlayerWeights, val artist: PlayerWeights = position)

private val stopped = PlayerWeights(0f, 0f, 0f)

/** 三次 Hermite 曲线。保留改向瞬间的速度，同时约束控制点，防止尺寸过冲。 */
private class Segment(
    private val start: PlayerWeights,
    private val end: PlayerWeights,
    speed: PlayerWeights,
    private val duration: Float
) {
    private fun limit(value: Float, rate: Float) = when {
        rate > 0f -> 3f * (1f - value) / (rate * duration)
        rate < 0f -> -3f * value / (rate * duration)
        else -> 1f
    }

    private val initial = speed * minOf(
        limit(start.mini, speed.mini), limit(start.cover, speed.cover), limit(start.lyrics, speed.lyrics)
    ).coerceIn(0f, 1f)
    var speed = initial
        private set

    fun sample(elapsed: Float): PlayerWeights {
        val t = (elapsed / duration).coerceIn(0f, 1f)
        val u = 1f - t
        speed = (end - start) * (6f * t * u / duration) + initial * (u * (1f - 3f * t))
        return start + (end - start) * (t * t * (3f - 2f * t)) + initial * (duration * t * u * u)
    }
}

/** 仅保存当前轨迹。新目标直接接管已有帧，无回调队列，也不依赖某个元素的完成事件。 */
internal class PlayerMotionEngine(initial: PlayerPage) {
    var origin = MiniOrigin.Bar
    var target = initial
        private set
    var frame = PlayerFrame(initial.pose)
        private set
    private var path: Segment? = null
    private var byline: Segment? = null
    private var duration = 0f
    private var lag = 0f
    private var elapsed = 0f
    private var dragStart: PlayerFrame? = null
    private var dragDetail = PlayerPage.Cover
    private var displacement = 0f
    val animating get() = path != null
    val dragging get() = dragStart != null

    fun moveTo(page: PlayerPage, instant: Boolean = false, release: PlayerWeights? = null) {
        if (!instant && !dragging && release == null && target == page) return
        val distance = maxOf((frame.position - page.pose).extent(), (frame.artist - page.pose).extent())
        duration = target.durationTo(page, origin) * sqrt(distance.coerceIn(.09f, 1f))
        target = page
        dragStart = null
        if (instant || distance < .0001f) {
            finish()
            return
        }
        val artistSpeed = release ?: byline?.speed ?: stopped
        lag = if (artistSpeed.extent() < .00001f) minOf(28f, duration * .12f) else 0f
        path = Segment(frame.position, page.pose, release ?: path?.speed ?: stopped, duration)
        byline = Segment(frame.artist, page.pose, artistSpeed, duration - lag)
        elapsed = 0f
    }

    fun advance(deltaMs: Float) {
        val current = path ?: return
        elapsed += deltaMs.coerceAtLeast(0f)
        if (elapsed >= duration) finish()
        else frame = PlayerFrame(current.sample(elapsed), checkNotNull(byline).sample(elapsed - lag))
    }

    fun finish() {
        path = null
        byline = null
        dragStart = null
        frame = PlayerFrame(target.pose)
    }

    fun startDrag(detail: PlayerPage) {
        dragStart = frame
        dragDetail = detail
        path = null
        byline = null
        displacement = 0f
    }

    fun dragBy(delta: Float) {
        val start = dragStart ?: return
        displacement += delta
        val initial = start.position.mini
        val mini = (initial + displacement).coerceIn(0f, 1f)
        val down = mini > initial
        val endpoint = if (down) PlayerPage.Mini.pose else dragDetail.pose
        val t = when {
            mini == initial -> 0f
            down -> (mini - initial) / (1f - initial)
            else -> (initial - mini) / initial
        }
        fun scrub(base: PlayerWeights) = base + (endpoint - base) * t
        frame = PlayerFrame(scrub(start.position), scrub(start.artist))
    }

    /** 速度单位为 dp/ms，正值表示向下收起。取消手势时返回接手前的目标。 */
    fun release(speed: Float, distanceDp: Float, cancelled: Boolean): PlayerPage {
        if (!dragging) return target
        val rate = (speed / distanceDp).coerceIn(-.005f, .005f)
        val collapse = if (abs(speed) >= .5f && abs(displacement) * distanceDp >= 24f) {
            speed > 0f
        } else frame.position.mini + rate * 135f >= .5f
        val next = if (cancelled) target else if (collapse) PlayerPage.Mini else dragDetail
        moveTo(next, release = if (cancelled) stopped else (PlayerPage.Mini.pose - dragDetail.pose) * rate)
        return next
    }
}

internal fun advanceVinyl(angle: Float, elapsedMs: Float): Float =
    (angle + elapsedMs.coerceIn(0f, 100f) * .015f) % 360f

/** 唱片接近到位才落针，窄屏减少外旋，避免唱头贴边。 */
internal fun tonearmAngle(widthDp: Float, contact: Float, cover: Float): Float {
    val rest = if (widthDp <= 340f) -17f else -20f
    val down = contact * smooth(.73f, 1f, cover)
    return rest * (1f - smooth(0f, 1f, down))
}

internal fun smooth(start: Float, end: Float, value: Float): Float {
    val t = ((value - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
