package com.xmusic.core.designsystem.component

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SpringParticlesTest {
    @Test
    fun 滑动精简尾迹时不改变星头位置且状态栏上方渐隐() {
        val particles = SpringParticles()
        fun heads(scrolling: Boolean, status: Float): List<Float> {
            particles.prepare(100f, 100f, 60f, .35f, 0, scrolling, status)
            return particles.batches.filter { it.part == 5 }.flatMap { it.coords.take(it.used) }
        }
        val normal = heads(false, 0f)
        val total = particles.batches.sumOf { it.used }
        assertEquals(normal, heads(true, 0f))
        assertTrue(particles.batches.sumOf { it.used } < total)
        assertTrue(heads(false, 90f).size in 1 until normal.size)
    }

    @Test
    fun 一轮十四秒且发现页同时最多两朵() {
        val simultaneous = (0 until 1400).map { i ->
            springLaunches.count { it.age(i / 100f) < 1f }
        }
        assertEquals(setOf(0, 1, 2), simultaneous.toSet())
        for (launch in springLaunches) assertEquals(launch.age(1f), launch.age(15f), .0001f)
    }

    @Test
    fun 所有花型全程复用缓冲且无坐标越界或残留() {
        val particles = SpringParticles()
        val heads = intArrayOf(41, 68, 62, 50)
        for (index in 0 until 12) {
            for (step in 0..100) {
                particles.prepare(280f, 140f, 126f, step / 100f, index)
                var n = 0
                for (i in 0 until particles.count) {
                    val b = particles.active[i]!!
                    assertTrue(b.used in 1..b.coords.size)
                    assertEquals(0, b.used % (if (b.part < 5) 4 else 2))
                    for (j in 0 until b.used) assertTrue(b.coords[j].isFinite())
                    if (b.part == 5 || b.part == 6) n += b.used / 2
                }
                if (step == 24) assertEquals(heads[index % 4], n)
                if (step == 0 || step == 100) assertEquals(0, particles.count)
            }
        }
    }
}
