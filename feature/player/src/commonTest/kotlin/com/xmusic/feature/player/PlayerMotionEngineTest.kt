package com.xmusic.feature.player

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlayerMotionEngineTest {
    @Test
    fun `面板转场避让唱片播放键时间和进度线且反向不跳位`() {
        assertEquals(0f, panelButtonTravel(0f))
        assertEquals(1f, panelButtonTravel(1f))
        assertEquals(1f, panelClearance(30f, 30f, 30f, 30f))
        assertEquals(0f, panelClearance(0f, 30f, 30f, 30f))
        assertEquals(0f, panelClearance(30f, 0f, 30f, 30f))
        assertEquals(0f, panelClearance(30f, 30f, 0f, 30f))
        assertEquals(0f, panelClearance(30f, 30f, 30f, 0f))
        val path = (0..100).map { panelButtonTravel(it / 100f) }
        assertTrue(path.zipWithNext().all { (a, b) -> b >= a && b - a < .04f })
        assertEquals(path.reversed(), (100 downTo 0).map { panelButtonTravel(it / 100f) })
    }

    @Test
    fun `三种停靠入口按各自时长往返并支持中途反向`() {
        for ((origin, enter, exit) in listOf(
            Triple(MiniOrigin.Bar, 400f, 340f),
            Triple(MiniOrigin.Capsule, 420f, 360f),
            Triple(MiniOrigin.Panel, 380f, 340f)
        )) {
            val engine = PlayerMotionEngine(PlayerPage.Mini)
            engine.origin = origin
            for ((target, ms) in listOf(PlayerPage.Cover to enter, PlayerPage.Mini to exit)) {
                engine.moveTo(target)
                engine.advance(ms - 1f)
                assertTrue(engine.animating)
                engine.advance(1f)
                assertEquals(PlayerFrame(target.pose), engine.frame)
            }
            engine.moveTo(PlayerPage.Cover)
            engine.advance(104f)
            val before = engine.frame
            engine.moveTo(PlayerPage.Mini)
            assertEquals(before, engine.frame)
            engine.advance(exit)
            assertEquals(PlayerFrame(PlayerPage.Mini.pose), engine.frame)
        }
    }

    @Test
    fun `唱臂在窄屏收小外旋角度且只在唱片到位后完全落针`() {
        assertEquals(-17f, tonearmAngle(340f, 0f, 1f))
        assertEquals(-20f, tonearmAngle(341f, 0f, 1f))
        assertEquals(-20f, tonearmAngle(390f, 1f, .73f))
        assertEquals(-10f, tonearmAngle(390f, .5f, 1f))
        assertEquals(0f, tonearmAngle(320f, 1f, 1f), .001f)
        assertTrue(tonearmAngle(390f, 1f, .9f) in -19f..-1f)
    }

    @Test
    fun `六段转场按原型时长完成且歌手延后启动`() {
        val engine = PlayerMotionEngine(PlayerPage.Mini)
        val route = listOf(
            PlayerPage.Cover to 400, PlayerPage.Lyrics to 380, PlayerPage.Mini to 320,
            PlayerPage.Lyrics to 360, PlayerPage.Cover to 420, PlayerPage.Mini to 340
        )
        for ((page, ms) in route) {
            val before = engine.frame
            engine.moveTo(page)
            engine.advance(24f)
            assertEquals(before.artist, engine.frame.artist)
            assertTrue(before.position != engine.frame.position)
            engine.advance(ms - 25f)
            assertTrue(engine.animating)
            engine.advance(1f)
            assertEquals(PlayerFrame(page.pose), engine.frame)
            assertFalse(engine.animating)
        }
    }

    @Test
    fun `反复抢占和第三页改向不重置位置也不滞留中间帧`() {
        val engine = PlayerMotionEngine(PlayerPage.Mini)
        repeat(600) { i ->
            val page = PlayerPage.entries[(i + 1) % 3]
            val before = engine.frame
            engine.moveTo(page)
            assertEquals(before, engine.frame)
            assertEquals(page, engine.target)
            engine.advance((i * 37 % 193 + 1).toFloat())
            for (p in listOf(engine.frame.position, engine.frame.artist)) {
                assertEquals(1f, p.mini + p.cover + p.lyrics, .00001f)
                assertTrue(listOf(p.mini, p.cover, p.lyrics).all { it in -.00001f..1.00001f })
            }
        }
        engine.advance(500f)
        assertEquals(PlayerFrame(engine.target.pose), engine.frame)
        assertFalse(engine.animating)
    }

    @Test
    fun `改向时保留切向速度`() {
        val engine = PlayerMotionEngine(PlayerPage.Mini)
        engine.moveTo(PlayerPage.Cover)
        engine.advance(180f)
        val before = engine.frame.position.cover
        engine.advance(1f)
        val mid = engine.frame.position.cover
        engine.moveTo(PlayerPage.Lyrics)
        engine.advance(1f)
        val after = engine.frame.position.cover
        assertTrue(after > mid && mid > before)
        assertTrue(abs((after - mid) - (mid - before)) < .0001f)
    }

    @Test
    fun `拖动可往返并依距离速度或取消选择目标`() {
        val engine = PlayerMotionEngine(PlayerPage.Mini)
        fun swipe(delta: Float, speed: Float, cancel: Boolean = false): PlayerPage {
            engine.startDrag(PlayerPage.Lyrics)
            engine.dragBy(delta)
            val result = engine.release(speed, 400f, cancel)
            engine.advance(500f)
            assertEquals(PlayerFrame(result.pose), engine.frame)
            assertFalse(engine.dragging || engine.animating)
            return result
        }
        engine.startDrag(PlayerPage.Lyrics)
        engine.dragBy(-.7f)
        assertEquals(.7f, engine.frame.position.lyrics)
        engine.dragBy(.7f)
        assertEquals(PlayerFrame(PlayerPage.Mini.pose), engine.frame)
        engine.release(0f, 400f, true)
        assertEquals(PlayerPage.Mini, swipe(-.2f, 0f))
        assertEquals(PlayerPage.Lyrics, swipe(-.2f, -.8f))
        assertEquals(PlayerPage.Lyrics, swipe(.75f, 1f, true))
        assertEquals(PlayerPage.Mini, swipe(.7f, 0f))
        assertEquals(PlayerPage.Lyrics, swipe(-.7f, 0f))
        assertEquals(PlayerPage.Mini, swipe(.1f, 1f))
    }

    @Test
    fun `转场中拖拽接管和即时收起不会残留动画`() {
        val engine = PlayerMotionEngine(PlayerPage.Cover)
        engine.moveTo(PlayerPage.Lyrics)
        engine.advance(122f)
        val before = engine.frame
        engine.startDrag(PlayerPage.Lyrics)
        engine.dragBy(.33f)
        engine.dragBy(-.33f)
        assertEquals(before, engine.frame)
        engine.moveTo(PlayerPage.Mini, instant = true)
        engine.advance(500f)
        assertEquals(PlayerFrame(PlayerPage.Mini.pose), engine.frame)
        assertFalse(engine.dragging || engine.animating)
    }

    @Test
    fun `唱片以每秒十五度旋转且跨周和长帧不跳角`() {
        var angle = 354f
        repeat(50) { angle = advanceVinyl(angle, 20f) }
        assertEquals(9f, angle, .001f)
        assertEquals(angle, advanceVinyl(angle, 0f))
        assertEquals(angle + 1.5f, advanceVinyl(angle, 9000f), .001f)
    }
}
