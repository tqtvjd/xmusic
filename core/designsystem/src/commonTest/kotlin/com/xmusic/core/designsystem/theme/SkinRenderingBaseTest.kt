package com.xmusic.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import com.xmusic.core.designsystem.component.computeVerticalEdgeFade
import com.xmusic.core.designsystem.component.hasActiveHomeScene
import com.xmusic.core.designsystem.component.isHomeSceneReady
import com.xmusic.core.designsystem.component.parseHexColorOrDefault
import com.xmusic.core.designsystem.component.cachedBackdropSize
import com.xmusic.core.designsystem.component.snowDrift
import com.xmusic.core.model.LayerMotion
import com.xmusic.core.model.EffectSpec
import com.xmusic.core.model.SceneLayer
import com.xmusic.core.designsystem.component.HomeSceneTab
import com.xmusic.core.model.SkinHomeScenePolicy
import com.xmusic.core.model.SkinScenesPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SkinRenderingBaseTest {
    @Test
    fun 背景缓存只能覆盖连续静态底层且不得吞掉暂停中的唱片() {
        val still = SceneLayer("image", asset = "sceneMoon")
        val disc = still.copy(motion = LayerMotion("spin", 9f, onlyWhenPlaying = true))
        val glow = SceneLayer("effect", effect = EffectSpec("ambientGlow"))
        assertEquals(0, cachedBackdropSize(emptyList()))
        assertEquals(0, cachedBackdropSize(listOf(still, still)))
        assertEquals(0, cachedBackdropSize(listOf(still, glow)))
        assertEquals(0, cachedBackdropSize(listOf(disc, still, still)))
        assertEquals(2, cachedBackdropSize(listOf(still, still, disc, still)))
        assertEquals(2, cachedBackdropSize(listOf(still, still, glow)))
    }

    @Test
    fun 雪幕漂移保留原型关键帧且循环首尾连续() {
        assertEquals(0f, snowDrift(0f))
        assertEquals(10f, snowDrift(.28f))
        assertEquals(-8f, snowDrift(.75f))
        assertEquals(0f, snowDrift(1f))
        for (step in 0..100) assertTrue(snowDrift(step / 100f) in -8f..10f)
    }

    @Test
    fun 独立图层无需春节预设且缺图只回退当前页() {
        val skin = FestivalSkin(
            id = "moon", name = "月夜", description = "",
            materials = mapOf("header" to SolidColor(Color.Red)),
            scenes = SkinScenesPolicy(layers = mapOf(
                "discover" to listOf(SceneLayer("gradient", colors = listOf("#123456", "#778899"))),
                "mine" to listOf(SceneLayer("image", "sceneMoon"))
            ))
        )
        assertTrue(skin.hasActiveHomeScene(HomeSceneTab.DISCOVER))
        assertFalse(skin.hasActiveHomeScene(HomeSceneTab.MINE))
        assertFalse(skin.hasActiveHomeScene(HomeSceneTab.CHART))
    }

    @Test
    fun 非整数刷新间隔不会使背景时钟持续丢帧() {
        val clock = SkinClockState()
        val frames = (0L..120L).count { clock.onFrame(it * 16_666_666L, 33_333_333L) }
        assertTrue(frames in 59..60)
    }


    @Test
    fun 动效时钟支持30fps节流与单步钳制和锚点重置() {
        val clock = SkinClockState()
        assertEquals(0f, clock.elapsedSeconds)

        // 首帧建立锚点不推进
        assertFalse(clock.onFrame(1_000_000_000L, SkinFrameRate.AMBIENT_30.minIntervalNanos))
        assertEquals(0f, clock.elapsedSeconds)

        // 间隔不足 33.3ms 跳过
        assertFalse(clock.onFrame(1_016_000_000L, SkinFrameRate.AMBIENT_30.minIntervalNanos))
        assertEquals(0f, clock.elapsedSeconds)

        // 超过 33.3ms 推进
        assertTrue(clock.onFrame(1_034_000_000L, SkinFrameRate.AMBIENT_30.minIntervalNanos))
        assertTrue(clock.elapsedSeconds in 0.033f..0.035f)

        // 超大时间间隔被钳制为 0.05s
        assertTrue(clock.onFrame(5_000_000_000L, SkinFrameRate.AMBIENT_30.minIntervalNanos))
        assertTrue(clock.elapsedSeconds <= 0.086f)

        // 倒退时间戳安全重置
        assertFalse(clock.onFrame(2_000_000_000L, SkinFrameRate.AMBIENT_30.minIntervalNanos))

        // 重置锚点后首帧不推进，保留已累计相位
        val before = clock.elapsedSeconds
        clock.resetFrameAnchor()
        assertFalse(clock.onFrame(3_000_000_000L, SkinFrameRate.AMBIENT_30.minIntervalNanos))
        assertEquals(before, clock.elapsedSeconds)

        clock.reset()
        assertEquals(0f, clock.elapsedSeconds)
    }

    @Test
    fun 降采样率计算按2的幂次收敛且兜底非正入参() {
        assertEquals(1, computeSampleSize(0, 100, 100, 100))
        assertEquals(1, computeSampleSize(500, 500, 0, 100))
        assertEquals(1, computeSampleSize(500, 500, 600, 600))
        assertEquals(4, computeSampleSize(2000, 2000, 500, 500))
        assertEquals(8, computeSampleSize(2048, 2048, 256, 256))
    }

    @Test
    fun 垂直边缘淡入淡出曲线在上下边界正确衰减() {
        assertEquals(0f, computeVerticalEdgeFade(-0.2f))
        assertEquals(0f, computeVerticalEdgeFade(0f))
        assertTrue(computeVerticalEdgeFade(0.07f) in 0.49f..0.51f)
        assertEquals(1f, computeVerticalEdgeFade(0.14f))
        assertEquals(1f, computeVerticalEdgeFade(0.5f))
        assertEquals(1f, computeVerticalEdgeFade(0.78f))
        assertTrue(computeVerticalEdgeFade(0.89f) in 0.49f..0.51f)
        assertEquals(0f, computeVerticalEdgeFade(1f))
        assertEquals(0f, computeVerticalEdgeFade(1.3f))
    }

    @Test
    fun 首页全宽场景启用条件与十六进制颜色解析安全兜底() {
        assertTrue(isHomeSceneReady(preset = "spring", hasHeaderBrush = true, hasAllHeaderImages = true))
        assertFalse(isHomeSceneReady(preset = "none", hasHeaderBrush = true, hasAllHeaderImages = true))
        assertFalse(isHomeSceneReady(preset = "spring", hasHeaderBrush = false, hasAllHeaderImages = true))
        assertFalse(isHomeSceneReady(preset = "spring", hasHeaderBrush = true, hasAllHeaderImages = false))
        assertFalse((null as FestivalSkin?).hasActiveHomeScene())
        assertFalse(
            FestivalSkin(
                id = "legacy",
                name = "旧版",
                description = "",
                materials = mapOf("header" to SolidColor(Color.Red)),
                scenes = SkinScenesPolicy(home = SkinHomeScenePolicy(preset = "spring"))
            ).hasActiveHomeScene()
        )

        assertEquals(Color(0xFFF4431E), parseHexColorOrDefault("#F4431E", Color.Black))
        assertEquals(Color(0xA65B0925), parseHexColorOrDefault("#5B0925A6", Color.Black))
        assertEquals(Color.Black, parseHexColorOrDefault("url(bad)", Color.Black))
    }
}
