package com.xmusic.core.network

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class WeakNetworkEstimatorTest {

    @Test
    fun `单次慢请求不误判，30秒内累计两次慢请求或超时进入弱网`() = runTest {
        var now = 1_000L
        val estimator = WeakNetworkEstimator(
            scope = backgroundScope,
            monotonicTimeMs = { now }
        )

        estimator.recordHttpSample(durationMs = 3_500L, timedOut = false)
        assertFalse(estimator.isWeakNetwork.value, "单次慢请求不应立即误判弱网")

        now += 5_000L
        estimator.recordHttpSample(durationMs = 5_000L, timedOut = true)
        assertTrue(estimator.isWeakNetwork.value, "窗口内两次慢/超时请求应判定弱网")
    }

    @Test
    fun `超过30秒滑动窗口的旧慢请求应被淘汰不误判`() = runTest {
        var now = 1_000L
        val estimator = WeakNetworkEstimator(
            scope = backgroundScope,
            monotonicTimeMs = { now }
        )

        estimator.recordHttpSample(durationMs = 4_000L, timedOut = false)
        now += 35_000L
        estimator.recordHttpSample(durationMs = 4_000L, timedOut = false)

        assertFalse(estimator.isWeakNetwork.value, "超出 30s 窗口的零星慢请求不应触发弱网")
    }

    @Test
    fun `在线流卡顿结合带宽阈值准确判定弱网，高带宽下偶发卡顿不误判`() = runTest {
        var now = 1_000L
        val estimator = WeakNetworkEstimator(
            scope = backgroundScope,
            monotonicTimeMs = { now }
        )

        // 高带宽（2Mbps）下连续两次缓冲（如 CDN 瞬时抖动）不判弱网
        estimator.recordPlaybackRebuffer(estimatedBitrateBps = 2_000_000L)
        now += 3_000L
        estimator.recordPlaybackRebuffer(estimatedBitrateBps = 2_000_000L)
        assertFalse(estimator.isWeakNetwork.value)

        // 低带宽（180kbps）下连续两次 Rebuffer -> 进入弱网
        estimator.reset()
        now += 1_000L
        estimator.recordPlaybackRebuffer(estimatedBitrateBps = 180_000L)
        assertFalse(estimator.isWeakNetwork.value)
        now += 4_000L
        estimator.recordPlaybackRebuffer(estimatedBitrateBps = 180_000L)
        assertTrue(estimator.isWeakNetwork.value)

        // 极低带宽（<128kbps）单次 Rebuffer 立即进入弱网
        estimator.reset()
        now += 1_000L
        estimator.recordPlaybackRebuffer(estimatedBitrateBps = 96_000L)
        assertTrue(estimator.isWeakNetwork.value)
    }

    @Test
    fun `退出弱网须满足最短保持期与连续健康信号，防止边界闪烁`() = runTest {
        var now = 1_000L
        val estimator = WeakNetworkEstimator(
            scope = backgroundScope,
            minWeakHoldMs = 10_000L,
            weakDecayMs = 30_000L,
            monotonicTimeMs = { now }
        )

        estimator.recordHttpSample(durationMs = 4_000L, timedOut = false)
        now += 1_000L
        estimator.recordHttpSample(durationMs = 4_000L, timedOut = false)
        assertTrue(estimator.isWeakNetwork.value)

        // 保持期（10s）内即使连续收到健康请求也不应立即退出
        now += 5_000L
        estimator.recordHttpSample(durationMs = 200L, timedOut = false)
        estimator.recordHttpSample(durationMs = 200L, timedOut = false)
        assertTrue(estimator.isWeakNetwork.value)

        // 满 10s 后收到 1 次健康信号仍保持，收到第 2 次后平稳退出
        now += 6_000L
        estimator.recordHttpSample(durationMs = 300L, timedOut = false)
        assertTrue(estimator.isWeakNetwork.value)
        estimator.recordPlaybackBandwidth(estimatedBitrateBps = 800_000L)
        assertFalse(estimator.isWeakNetwork.value)
    }

    @Test
    fun `无新弱网信号超过30秒自然老化自动退出，reset切网立即清零`() = runTest {
        var now = 1_000L
        val estimator = WeakNetworkEstimator(
            scope = backgroundScope,
            weakDecayMs = 30_000L,
            monotonicTimeMs = { now }
        )

        estimator.recordHttpSample(durationMs = 4_000L, timedOut = true)
        now += 1_000L
        estimator.recordHttpSample(durationMs = 4_000L, timedOut = true)
        assertTrue(estimator.isWeakNetwork.value)

        advanceTimeBy(29_000L)
        runCurrent()
        assertTrue(estimator.isWeakNetwork.value)

        advanceTimeBy(1_500L)
        runCurrent()
        assertFalse(estimator.isWeakNetwork.value, "超时自然老化后应自动退出弱网")

        // 再次进入弱网后模拟切网 reset 立即清零
        estimator.recordPlaybackRebuffer(estimatedBitrateBps = 64_000L)
        assertTrue(estimator.isWeakNetwork.value)
        estimator.reset()
        assertFalse(estimator.isWeakNetwork.value)
    }

    @Test
    fun `旧高带宽样本过期后不掩盖弱网卡顿，退出弱网后旧低带宽样本不误触单次卡顿`() = runTest {
        var now = 1_000L
        val estimator = WeakNetworkEstimator(
            scope = backgroundScope,
            minWeakHoldMs = 10_000L,
            weakDecayMs = 30_000L,
            monotonicTimeMs = { now }
        )

        // 先记录一次高速带宽（5Mbps），20 秒后样本过期
        estimator.recordPlaybackBandwidth(estimatedBitrateBps = 5_000_000L)
        now += 20_000L

        // 样本过期后未知带宽连续两次 Rebuffer -> 应正常进入弱网
        estimator.recordPlaybackRebuffer(estimatedBitrateBps = null)
        now += 2_000L
        estimator.recordPlaybackRebuffer(estimatedBitrateBps = null)
        assertTrue(estimator.isWeakNetwork.value, "过期的高带宽样本不应掩盖真实弱网卡顿")

        // 弱网下记入极低带宽（64kbps），随后自然老化退出弱网
        estimator.recordPlaybackRebuffer(estimatedBitrateBps = 64_000L)
        advanceTimeBy(31_000L)
        now += 31_000L
        runCurrent()
        assertFalse(estimator.isWeakNetwork.value)

        // 退出弱网后仅发生 1 次未知带宽偶发 Rebuffer -> 不应因残留旧 64kbps 误触发弱网
        estimator.recordPlaybackRebuffer(estimatedBitrateBps = null)
        assertFalse(estimator.isWeakNetwork.value, "退出弱网后旧低带宽样本应已清理，单次未知带宽卡顿不应误判")
    }

    @Test
    fun `已处于弱网态时单次新慢请求应续期30秒衰减定时器`() = runTest {
        var now = 1_000L
        val estimator = WeakNetworkEstimator(
            scope = backgroundScope,
            weakDecayMs = 30_000L,
            monotonicTimeMs = { now }
        )

        estimator.recordHttpSample(durationMs = 4_000L, timedOut = false)
        now += 1_000L
        estimator.recordHttpSample(durationMs = 4_000L, timedOut = false)
        assertTrue(estimator.isWeakNetwork.value)

        // 28 秒后新来 1 次慢请求：应续期 30 秒，不会在 2 秒后提前退出
        advanceTimeBy(28_000L)
        now += 28_000L
        runCurrent()
        estimator.recordHttpSample(durationMs = 4_000L, timedOut = false)

        advanceTimeBy(5_000L)
        now += 5_000L
        runCurrent()
        assertTrue(estimator.isWeakNetwork.value, "弱网态新来慢请求应续期衰减计时")

        advanceTimeBy(26_000L)
        now += 26_000L
        runCurrent()
        assertFalse(estimator.isWeakNetwork.value, "续期满 30 秒无新信号后应正常退出")
    }
}
