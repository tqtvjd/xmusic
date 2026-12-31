package com.xmusic.core.designsystem.component

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** 与 H5 SpringFireworks 共用的发射时序。位置基于 412 宽的设计稿。 */
internal class SpringLaunch(
    val start: Float, val x: Float, val y: Float, val radius: Float, val duration: Float
) {
    fun age(seconds: Float) = ((seconds % 14f + .22f - start + 14f) % 14f) / duration
}

internal val springLaunches = arrayOf(
    SpringLaunch(0f, 290f, 43f, 42f, 2.7f), SpringLaunch(1.3f, 101f, 42f, 34f, 2.1f),
    SpringLaunch(3.6f, 361f, 44f, 33f, 2.2f), SpringLaunch(4.05f, 293f, 54f, 25f, 1.82f),
    SpringLaunch(6.35f, 123f, 40f, 39f, 2.6f), SpringLaunch(8.2f, 324f, 45f, 39f, 2.38f),
    SpringLaunch(10.6f, 105f, 43f, 40f, 2.4f), SpringLaunch(11.38f, 315f, 48f, 39f, 2.55f)
)

private const val GOLD = 0
private const val IVORY = 1
private const val PEACH = 2
private const val ROSE = 3
private const val JADE = 4
private const val BLUE = 5
private val palette = intArrayOf(0xFFD174, 0xFFF6CB, 0xFF977B, 0xFF82B3, 0x72F3DE, 0x84CFFF)

private class Star(
    val vx: Float, val vy: Float, val gravity: Float, val color: Int, val bead: Boolean,
    val trail: Float, val delay: Float, val life: Float, val phase: Float
)

private fun makeShell(index: Int): Array<Star> {
    var seed = 107 + 7919 * index
    fun random(): Float {
        seed = seed * 1664525 + 1013904223
        return (seed ushr 8) / 16777216f
    }
    val stars = ArrayList<Star>(68)
    val rotation = random() * (2 * PI).toFloat()
    fun ring(count: Int, speed: Float, colors: IntArray, gravity: Float, trail: Float,
             delay: Float = 0f, bead: Boolean = false) {
        for (i in 0 until count) {
            val jitter = (random() - .5f) * if (bead) .07f else .36f
            val angle = rotation + delay * 7 + (i + jitter) * (2 * PI).toFloat() / count
            val v = speed * (1 - random() * if (bead) .025f else .16f)
            stars.add(Star(
                cos(angle) * v, sin(angle) * v, gravity * (.88f + random() * .24f),
                colors[i % colors.size], bead, trail * (.84f + random() * .32f),
                delay + random() * .023f, .72f + random() * .25f - delay, random() * 6.2831855f
            ))
        }
    }
    when (index % 4) {
        0 -> { // 金柳
            ring(27, 1f, intArrayOf(GOLD, IVORY, PEACH), 1.12f, .52f)
            ring(14, .64f, intArrayOf(ROSE, GOLD), .82f, .37f, .04f)
        }
        1 -> { // 珠环
            ring(30, 1f, intArrayOf(PEACH, GOLD), .09f, .05f, bead = true)
            ring(24, .79f, intArrayOf(IVORY), .09f, .05f, .035f, true)
            ring(14, .56f, intArrayOf(JADE, IVORY), .14f, .38f, .09f)
        }
        2 -> { // 牡丹
            ring(31, 1f, intArrayOf(ROSE, PEACH, IVORY), .38f, .27f)
            ring(21, .68f, intArrayOf(BLUE, JADE), .28f, .25f, .06f)
            ring(10, .36f, intArrayOf(GOLD), .22f, .19f, .11f)
        }
        else -> { // 菊花
            ring(19, 1f, intArrayOf(IVORY, GOLD), .21f, .49f)
            ring(19, .75f, intArrayOf(GOLD, PEACH), .26f, .26f, .024f)
            ring(12, .42f, intArrayOf(IVORY), .24f, .1f, .09f, true)
        }
    }
    return stars.toTypedArray()
}

private val shells = Array(12, ::makeShell)
// 阻力位移按归一化时间查表，避免每帧为每段尾迹重复求指数。
private val distance = FloatArray(2049) { 1f - exp(-4.6f * it / 2048f) }

internal class SparkBatch(val rgb: Int, val part: Int, val intensity: Float) {
    // 单个花型中同色同段最多 24 颗，预留至 32 颗。
    val coords = FloatArray(32 * 4)
    var used = 0
    fun point(x: Float, y: Float) {
        coords[used++] = x
        coords[used++] = y
    }
}

/** 每个绘制节点只持有一份缓冲。五段尾迹、星头、珠点和余烬按颜色及亮度合批。 */
internal class SpringParticles {
    val batches = Array(8 * 6 * 3) { i ->
        SparkBatch(palette[i / 3 % 6], i / 18, (i % 3 + 1) / 3f)
    }
    val active = arrayOfNulls<SparkBatch>(batches.size)
    var count = 0
        private set
    private fun batch(part: Int, color: Int, level: Int): SparkBatch {
        val b = batches[part * 18 + color * 3 + level]
        if (b.used == 0) active[count++] = b
        return b
    }

    fun prepare(
        cx: Float, cy: Float, radius: Float, u: Float, index: Int,
        interacting: Boolean = false, statusBottom: Float = 0f
    ) {
        // 滑动时保留完整的轨迹和时间轴，仅减少尾迹细分，省去微小余烬。
        val steps = if (interacting) 3 else 5
        for (i in 0 until count) active[i]!!.used = 0
        count = 0
        for (star in shells[index % shells.size]) {
            val t = u - star.delay
            if (t <= 0 || t >= star.life) continue
            val f = t / star.life
            val fade = minOf(1f, (1 - f) * 2.55f) * minOf(1f, t * 20)
            val light = fade * (1 - .24f * f * (1 + cos(star.phase + 39 * t)))
            if (light < .08f) continue
            val dx = radius * star.vx
            val dy = radius * star.vy
            val g = radius * star.gravity
            val d = distance[(t * 2048).toInt()]
            var x = cx + dx * d
            var y = cy + dy * d + g * t * t
            // 沿状态栏下缘柔和衰减，保留通知图标的对比度。
            val mask = if (statusBottom > 0f) ((y - statusBottom) / radius * 3 + .55f).coerceIn(0f, 1f) else 1f
            if (light * mask < .08f) continue
            val level = (light * mask * 3).toInt().coerceAtMost(2)
            batch(if (star.bead) 6 else 5, star.color, level).point(x, y)
            if (star.bead) continue
            if (!interacting && star.gravity > .7f && f > .33f) {
                batch(7, star.color, level).point(x + sin(star.phase) * radius * .032f, y + radius * .068f * f)
            }
            val span = minOf(t, star.trail * (.65f + .35f * f))
            for (j in 0 until steps) {
                val q = (t - span * (j + 1) / steps).coerceAtLeast(0f)
                val travel = distance[(q * 2048).toInt()]
                val b = batch(if (interacting) j * 2 else j, star.color, level)
                b.point(x, y)
                x = cx + dx * travel
                y = cy + dy * travel + g * q * q
                b.point(x, y)
            }
        }
    }
}
