package com.xmusic.core.network

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

/**
 * 跨平台被动弱网评估器（零额外流量、零额外权限）：
 * 聚合真实 HTTP 请求耗时/超时与音频流 Rebuffer/实时码率样本，通过滞回防抖与自然老化衰减判定当前是否处于弱网。
 *
 * - 进入弱网（30s 滑动窗内满足任一）：
 *   1. 慢请求（RTT >= 3000ms）或超时累计 >= 2 次；
 *   2. 在线流 Rebuffer 卡顿累计 >= 2 次且最新估算带宽未知或 < 256 kbps；
 *   3. 在线流 Rebuffer 卡顿 >= 1 次且实测带宽 < 128 kbps。
 * - 退出弱网（满足任一）：
 *   1. 距最后一次弱网信号已满 [minWeakHoldMs]（默认 10s）且累计收到 >= 2 次健康信号（HTTP RTT <= 1200ms 或带宽 >= 512 kbps）；
 *   2. 距最后一次弱网信号已超过 [weakDecayMs]（默认 30s）自动自然衰减恢复；
 *   3. 发生断网、切网或联网恢复时外部调用 [reset] 立即清零。
 */
class WeakNetworkEstimator(
    private val scope: CoroutineScope,
    private val windowMs: Long = DEFAULT_WINDOW_MS,
    private val slowHttpRttMs: Long = DEFAULT_SLOW_HTTP_RTT_MS,
    private val healthyHttpRttMs: Long = DEFAULT_HEALTHY_HTTP_RTT_MS,
    private val weakBitrateThresholdBps: Long = DEFAULT_WEAK_BITRATE_BPS,
    private val severeBitrateThresholdBps: Long = DEFAULT_SEVERE_BITRATE_BPS,
    private val healthyBitrateThresholdBps: Long = DEFAULT_HEALTHY_BITRATE_BPS,
    private val minWeakHoldMs: Long = DEFAULT_MIN_WEAK_HOLD_MS,
    private val weakDecayMs: Long = DEFAULT_WEAK_DECAY_MS,
    monotonicTimeMs: (() -> Long)? = null
) {
    private val lock = PlatformLock()
    private val monotonicStart = TimeSource.Monotonic.markNow()
    private val nowMs: () -> Long = monotonicTimeMs ?: { monotonicStart.elapsedNow().inWholeMilliseconds }

    private val _isWeakNetwork = MutableStateFlow(false)
    val isWeakNetwork: StateFlow<Boolean> = _isWeakNetwork.asStateFlow()

    private val slowHttpTimestamps = ArrayDeque<Long>()
    private val rebufferTimestamps = ArrayDeque<Long>()
    private var lastWeakSignalMs: Long = Long.MIN_VALUE
    private var consecutiveHealthyCount: Int = 0
    private var latestBitrateBps: Long? = null
    private var latestBitrateAtMs: Long = Long.MIN_VALUE
    private var generation: Long = 0L
    private var decayJob: Job? = null

    /** 记录一次真实走网完成的 HTTP 请求样本（取消与响应超限不应传入）。 */
    fun recordHttpSample(durationMs: Long, timedOut: Boolean) {
        val now = nowMs()
        var scheduleDecayGen: Long? = null
        var jobToCancel: Job? = null

        lock.withLock {
            pruneLocked(now)
            if (timedOut || durationMs >= slowHttpRttMs) {
                slowHttpTimestamps.addLast(now)
                consecutiveHealthyCount = 0
                lastWeakSignalMs = now
                if (_isWeakNetwork.value || slowHttpTimestamps.size >= MIN_SLOW_HTTP_EVENTS_TO_ENTER) {
                    if (!_isWeakNetwork.value) {
                        _isWeakNetwork.value = true
                    }
                    scheduleDecayGen = ++generation
                    jobToCancel = decayJob
                    decayJob = null
                }
            } else if (durationMs in 0L..healthyHttpRttMs) {
                if (onHealthySignalLocked(now)) {
                    jobToCancel = decayJob
                    decayJob = null
                }
            }
        }

        jobToCancel?.cancel()
        scheduleDecayGen?.let(::launchDecayTimer)
    }

    /** 记录一次在线音频流真实卡顿（Rebuffer，排除本地缓存、首次起播与主动 seek）。 */
    fun recordPlaybackRebuffer(estimatedBitrateBps: Long?) {
        val now = nowMs()
        var scheduleDecayGen: Long? = null
        var jobToCancel: Job? = null

        lock.withLock {
            pruneLocked(now)
            if (estimatedBitrateBps != null && estimatedBitrateBps > 0L) {
                latestBitrateBps = estimatedBitrateBps
                latestBitrateAtMs = now
            }
            val effectiveBitrate = estimatedBitrateBps?.takeIf { it > 0L } ?: latestBitrateBps
            rebufferTimestamps.addLast(now)
            consecutiveHealthyCount = 0
            lastWeakSignalMs = now

            val lowOrUnknownBandwidth = effectiveBitrate == null || effectiveBitrate < weakBitrateThresholdBps
            val severeLowBandwidth = effectiveBitrate != null && effectiveBitrate < severeBitrateThresholdBps
            val repeatedRebufferWithLowOrUnknownBw = rebufferTimestamps.size >= MIN_REBUFFER_EVENTS_TO_ENTER &&
                lowOrUnknownBandwidth

            if (severeLowBandwidth || repeatedRebufferWithLowOrUnknownBw || (_isWeakNetwork.value && lowOrUnknownBandwidth)) {
                if (!_isWeakNetwork.value) {
                    _isWeakNetwork.value = true
                }
                scheduleDecayGen = ++generation
                jobToCancel = decayJob
                decayJob = null
            }
        }

        jobToCancel?.cancel()
        scheduleDecayGen?.let(::launchDecayTimer)
    }

    /** 记录一次播放流有效下载带宽估算样本（单位 bps）。 */
    fun recordPlaybackBandwidth(estimatedBitrateBps: Long) {
        if (estimatedBitrateBps <= 0L) return
        val now = nowMs()
        var jobToCancel: Job? = null

        lock.withLock {
            pruneLocked(now)
            latestBitrateBps = estimatedBitrateBps
            latestBitrateAtMs = now
            if (estimatedBitrateBps >= healthyBitrateThresholdBps) {
                if (onHealthySignalLocked(now)) {
                    jobToCancel = decayJob
                    decayJob = null
                }
            }
        }

        jobToCancel?.cancel()
    }

    /** 网络切换、断网或恢复在线时清空旧链路的弱网历史样本并立即复位。 */
    fun reset() {
        val jobToCancel = lock.withLock {
            generation++
            slowHttpTimestamps.clear()
            rebufferTimestamps.clear()
            lastWeakSignalMs = Long.MIN_VALUE
            consecutiveHealthyCount = 0
            latestBitrateBps = null
            latestBitrateAtMs = Long.MIN_VALUE
            _isWeakNetwork.value = false
            val old = decayJob
            decayJob = null
            old
        }
        jobToCancel?.cancel()
    }

    private fun pruneLocked(now: Long) {
        val cutoff = now - windowMs
        while (slowHttpTimestamps.isNotEmpty() && slowHttpTimestamps.first() < cutoff) {
            slowHttpTimestamps.removeFirst()
        }
        while (rebufferTimestamps.isNotEmpty() && rebufferTimestamps.first() < cutoff) {
            rebufferTimestamps.removeFirst()
        }
        if (latestBitrateBps != null &&
            (latestBitrateAtMs == Long.MIN_VALUE || (now - latestBitrateAtMs) > BITRATE_SAMPLE_TTL_MS)
        ) {
            latestBitrateBps = null
            latestBitrateAtMs = Long.MIN_VALUE
        }
    }

    /** 返回 true 表示已退出弱网态并需要取消在途衰减定时器。 */
    private fun onHealthySignalLocked(now: Long): Boolean {
        if (!_isWeakNetwork.value) {
            consecutiveHealthyCount = 0
            return false
        }
        val heldMs = if (lastWeakSignalMs == Long.MIN_VALUE) minWeakHoldMs else (now - lastWeakSignalMs)
        if (heldMs < minWeakHoldMs) {
            return false
        }
        consecutiveHealthyCount++
        if (consecutiveHealthyCount >= HEALTHY_SIGNALS_TO_EXIT) {
            generation++
            slowHttpTimestamps.clear()
            rebufferTimestamps.clear()
            consecutiveHealthyCount = 0
            lastWeakSignalMs = Long.MIN_VALUE
            latestBitrateBps = null
            latestBitrateAtMs = Long.MIN_VALUE
            _isWeakNetwork.value = false
            return true
        }
        return false
    }

    private fun launchDecayTimer(expectedGen: Long) {
        if (weakDecayMs <= 0L) return
        val launched = scope.launch {
            delay(weakDecayMs)
            lock.withLock {
                if (generation != expectedGen) return@withLock
                decayJob = null
                slowHttpTimestamps.clear()
                rebufferTimestamps.clear()
                consecutiveHealthyCount = 0
                lastWeakSignalMs = Long.MIN_VALUE
                latestBitrateBps = null
                latestBitrateAtMs = Long.MIN_VALUE
                _isWeakNetwork.value = false
            }
        }
        val cancelLaunched = lock.withLock {
            if (generation == expectedGen && _isWeakNetwork.value) {
                decayJob = launched
                false
            } else {
                true
            }
        }
        if (cancelLaunched) launched.cancel()
    }

    companion object {
        const val DEFAULT_WINDOW_MS: Long = 30_000L
        const val DEFAULT_SLOW_HTTP_RTT_MS: Long = 3_000L
        const val DEFAULT_HEALTHY_HTTP_RTT_MS: Long = 1_200L
        const val DEFAULT_WEAK_BITRATE_BPS: Long = 256_000L
        const val DEFAULT_SEVERE_BITRATE_BPS: Long = 128_000L
        const val DEFAULT_HEALTHY_BITRATE_BPS: Long = 512_000L
        const val DEFAULT_MIN_WEAK_HOLD_MS: Long = 10_000L
        const val DEFAULT_WEAK_DECAY_MS: Long = 30_000L
        private const val MIN_SLOW_HTTP_EVENTS_TO_ENTER: Int = 2
        private const val MIN_REBUFFER_EVENTS_TO_ENTER: Int = 2
        private const val HEALTHY_SIGNALS_TO_EXIT: Int = 2
        private const val BITRATE_SAMPLE_TTL_MS: Long = 15_000L
    }
}
