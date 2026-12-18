package com.xmusic.core.player

import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * 平台播放健康度动态评分与短期熔断器（进程内有界评分 [-5, +5]）：
 * - 解析且非试听成功：健康分 +1，并立即解除该平台熔断；
 * - 解析失败、超时或返回 30 秒试听：健康分 -1；
 * - 健康分 <= -2 时进入短期熔断（默认 10 分钟），起播直接跳过该死源平台优先走高分平台；
 *   超过熔断窗口后自动放行探活一次，防止平台恢复后被永久拉黑。
 */
class PlatformPriorityTracker(
    private val minScore: Int = DEFAULT_MIN_SCORE,
    private val maxScore: Int = DEFAULT_MAX_SCORE,
    private val circuitBreakThreshold: Int = DEFAULT_CIRCUIT_BREAK_THRESHOLD,
    private val circuitBreakDuration: Duration = DEFAULT_CIRCUIT_BREAK_DURATION,
    private val timeSource: TimeSource = TimeSource.Monotonic
) {
    private val scores = mutableMapOf<MusicPlatform, Int>()
    private val circuitOpenedAt = mutableMapOf<MusicPlatform, TimeMark>()

    fun scoreOf(platform: MusicPlatform): Int = scores[platform] ?: 0

    fun recordSuccess(platform: MusicPlatform): Int {
        val next = (scoreOf(platform) + 1).coerceIn(minScore, maxScore)
        scores[platform] = next
        circuitOpenedAt.remove(platform)
        return next
    }

    fun recordFailure(platform: MusicPlatform): Int {
        val next = (scoreOf(platform) - 1).coerceIn(minScore, maxScore)
        scores[platform] = next
        if (next <= circuitBreakThreshold) {
            circuitOpenedAt[platform] = timeSource.markNow()
        }
        return next
    }

    /**
     * 判断该平台当前是否处于短期熔断状态（连续失败 >= 2 次且仍在熔断窗口内）。
     * 超过熔断时长后自动解除熔断，允许重新探活。
     */
    fun isCircuitBroken(platform: MusicPlatform): Boolean {
        val openedAt = circuitOpenedAt[platform] ?: return false
        if (openedAt.elapsedNow() >= circuitBreakDuration) {
            circuitOpenedAt.remove(platform)
            // 半开恢复至 -1（并行竞速态），避免刚恢复就因单次慢响应卡住用户
            if (scoreOf(platform) <= circuitBreakThreshold) {
                scores[platform] = circuitBreakThreshold + 1
            }
            return false
        }
        return scoreOf(platform) <= circuitBreakThreshold
    }

    /**
     * 在保持跨平台候选去重的前提下，按平台健康度从高到低排序（同分保持原有匹配顺序）。
     */
    fun sortCandidatesByPriority(candidates: List<Track>): List<Track> {
        if (candidates.size <= 1) return candidates
        return candidates
            .withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<Track>> { scoreOf(it.value.platform) }
                    .thenBy { it.index }
            )
            .map { it.value }
    }

    /**
     * 汇总当前非零平台健康分，供调试日志输出（纯只读快照，不触发状态变更）。
     */
    fun summary(): String {
        val snapshot = scores.entries.toList()
        if (snapshot.isEmpty()) return "默认(0)"
        return snapshot
            .sortedByDescending { it.value }
            .joinToString(", ") { (platform, score) ->
                val sign = if (score > 0) "+$score" else "$score"
                val openedAt = circuitOpenedAt[platform]
                val broken = openedAt != null &&
                    openedAt.elapsedNow() < circuitBreakDuration &&
                    score <= circuitBreakThreshold
                val tag = if (broken) "·熔断" else ""
                "${platform.displayName}($sign$tag)"
            }
    }

    companion object {
        const val DEFAULT_MIN_SCORE: Int = -5
        const val DEFAULT_MAX_SCORE: Int = 5
        const val DEFAULT_CIRCUIT_BREAK_THRESHOLD: Int = -2
        val DEFAULT_CIRCUIT_BREAK_DURATION: Duration = 10.minutes
    }
}
