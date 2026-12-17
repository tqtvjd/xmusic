package com.xmusic.core.player

import com.xmusic.core.model.AudioQuality
import kotlin.math.abs

/**
 * 轻量音频时长探测器：仅通过文件头/元数据读取音频真实时长（毫秒），不下载整首音频也不写入本地缓存。
 * 返回 null 表示探测失败或超时（不阻断正常播放）。
 */
fun interface AudioDurationProber {
    suspend fun probeDurationMs(url: String, headers: Map<String, String>): Long?
}

/**
 * 试听片段（<= 30 秒非正式音频）与老版本试听脏缓存判定规则。
 */
object TrialClipDetector {
    /** 试听切片上限（留 2 秒容差，覆盖 30.1s~30.8s 常见平台切片）。 */
    const val MAX_TRIAL_DURATION_MS: Long = 32_000L
    /** 实际时长与标称时长差异阈值（毫秒）。 */
    const val DEFAULT_MISMATCH_THRESHOLD_MS: Long = 30_000L

    /**
     * 判断探测出的实际音频时长是否为非正式试听片段。
     * - 有标称时长：若 <=32s 且比标称短超过 20s，或绝对差值超过阈值，判为试听；真实短曲（如标称 25s、实际 25s）不误杀。
     * - 无标称时长（<=0）：实际时长在 1..32s 之间判为试听。
     */
    fun isTrialClip(
        probedDurationMs: Long,
        nominalDurationMs: Long,
        mismatchThresholdMs: Long = DEFAULT_MISMATCH_THRESHOLD_MS
    ): Boolean {
        if (probedDurationMs <= 0L) return false
        if (nominalDurationMs > 0L) {
            val shortTrial = probedDurationMs <= MAX_TRIAL_DURATION_MS &&
                (nominalDurationMs - probedDurationMs) > 20_000L
            return shortTrial || abs(probedDurationMs - nominalDurationMs) > mismatchThresholdMs
        }
        return probedDurationMs <= MAX_TRIAL_DURATION_MS
    }

    /**
     * 基于本地缓存文件字节数与标称时长，零网络开销识别疑似老版本 30 秒试听脏缓存。
     * 仅对标称 >= 90 秒的常规曲目生效，避免误判真实短曲目。
     */
    fun isSuspectedTrialCacheSize(
        cachedBytes: Long,
        nominalDurationMs: Long,
        quality: AudioQuality
    ): Boolean {
        if (cachedBytes <= 0L || nominalDurationMs < 90_000L) return false
        val maxTrialBytes = when (quality) {
            AudioQuality.STANDARD_128K -> 620L * 1024L      // 128kbps × 35s ≈ 560 KB
            AudioQuality.HIGH_320K -> 1_450L * 1024L        // 320kbps × 35s ≈ 1.4 MB
            AudioQuality.FLAC,
            AudioQuality.FLAC_24BIT -> 2_600L * 1024L       // 无损 30s 试听一般 < 2.6 MB
        }
        return cachedBytes <= maxTrialBytes
    }
}
