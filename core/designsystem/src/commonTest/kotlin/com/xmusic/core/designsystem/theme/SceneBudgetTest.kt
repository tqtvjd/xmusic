package com.xmusic.core.designsystem.theme

import androidx.compose.ui.graphics.CompositingStrategy
import com.xmusic.core.designsystem.component.fadedArgb
import com.xmusic.core.designsystem.component.hasSharedVignette
import com.xmusic.core.designsystem.component.sceneLayerStrategy
import com.xmusic.core.model.SceneLayer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SceneBudgetTest {
    @Test
    fun 换向只在下一次动画更新时改变烟花绘制精度() {
        val clock = SkinClockState()
        val interval = SkinFrameRate.AMBIENT_30.minIntervalNanos
        clock.onFrame(0L, interval)
        assertFalse(clock.onFrame(11_000_000L, interval, scrolling = true))
        assertFalse(clock.interacting)
        assertTrue(clock.onFrame(34_000_000L, interval, scrolling = true))
        assertTrue(clock.interacting)
        assertFalse(clock.onFrame(45_000_000L, interval))
        assertTrue(clock.interacting)
        assertTrue(clock.onFrame(67_000_000L, interval))
        assertFalse(clock.interacting)
    }

    @Test
    fun 仅裁掉完全透明边缘且保留一个采样像素() {
        val bounds = opaqueBounds(40, 36) { y, row ->
            row.fill(0x00ffffff)
            if (y == 3) row[0] = 0x01000000
            if (y == 28) row[23] = -1
        }
        assertEquals(SceneBounds(0, 2, 25, 28), bounds)
        assertEquals(SceneBounds(0, 0, 1, 1), opaqueBounds(40, 20) { _, row -> row.fill(0) })
        assertNull(opaqueBounds(20, 30) { _, row -> row.fill(-1) })
        assertNull(opaqueBounds(20, 30) { _, row -> row.fill(-1, 2) })
    }

    @Test
    fun 交互延迟只让出一个回调且普通帧继续按原时钟推进() {
        val clock = SkinClockState()
        val interval = SkinFrameRate.AMBIENT_30.minIntervalNanos
        assertFalse(clock.onFrame(0L, interval))
        assertFalse(clock.onFrame(12_000_000, interval, yieldToInput = true))
        assertFalse(clock.onFrame(34_000_000, interval, yieldToInput = true))
        assertTrue(clock.onFrame(45_000_000, interval, yieldToInput = true))
        assertEquals(.045f, clock.elapsedSeconds)
        assertTrue(clock.onFrame(67_000_000, interval))
        assertFalse(clock.onFrame(101_000_000, interval, yieldToInput = true))
        clock.resetFrameAnchor()
        assertFalse(clock.onFrame(300_000_000, interval))
        assertFalse(clock.onFrame(334_000_000, interval, yieldToInput = true))
        assertTrue(clock.onFrame(350_000_000, interval, yieldToInput = true))
    }

    @Test
    fun 每条烟花保留底色和源透明度() {
        assertEquals(0x40aabbcc, fadedArgb(0x80aabbcc.toInt(), .5f))
        assertEquals(0x00aabbcc, fadedArgb(0xffaabbcc.toInt(), 0f))
        assertEquals(0xffaabbcc.toInt(), fadedArgb(0xffaabbcc.toInt(), 1f))
    }

    @Test
    fun 仅复用完全相同且位于栈顶的双渐变() {
        val top = SceneLayer("gradient", colors = listOf("#4E081E80", "#4E081E00"), aspectRatio = 15f)
        val side = SceneLayer(
            "gradient", colors = listOf("#4907213B", "#49072100", "#49072100", "#49072142"), gradient = "horizontal"
        )
        assertTrue(hasSharedVignette(listOf(top, side)))
        assertFalse(hasSharedVignette(listOf(top.copy(opacity = .8f), side)))
        assertFalse(hasSharedVignette(listOf(side, top)))
        assertFalse(hasSharedVignette(listOf(top, side, top)))
        assertFalse(hasSharedVignette(emptyList()))
    }

    @Test
    fun 单层超过三兆字节时保留原尺寸直接绘制() {
        assertEquals(CompositingStrategy.Offscreen, sceneLayerStrategy(1024f, 768f))
        assertEquals(CompositingStrategy.Auto, sceneLayerStrategy(1024f, 769f))
        assertEquals(CompositingStrategy.Auto, sceneLayerStrategy(0f, 0f))
    }
}
