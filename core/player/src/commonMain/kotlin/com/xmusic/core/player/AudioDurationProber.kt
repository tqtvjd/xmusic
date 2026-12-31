package com.xmusic.core.player

import com.xmusic.core.model.AudioQuality
import kotlin.math.abs

/**
 * 音频直链两段式探测结果。
 */
sealed interface StreamProbeResult {
    /** 探测出真实音频时长（毫秒）。 */
    data class Duration(val durationMs: Long, val fromHeader: Boolean = false) : StreamProbeResult
    /** 极速预检确认链接失效（如 403/404/5xx 或非音频错误页）。 */
    data class Invalid(val reason: String) : StreamProbeResult
    /** 极速预检按文件总字节数与码率保守下界确认属于试听短片。 */
    data class SuspectedTrial(val contentBytes: Long) : StreamProbeResult
    /** 无法确认时长（超时或无头流），交由 L2 兜底及 Media3 运行时自愈。 */
    data object Unknown : StreamProbeResult
}

/**
 * 轻量音频时长探测器：仅通过文件头/元数据读取音频真实时长（毫秒），不下载整首音频也不写入本地缓存。
 * 返回 null 表示探测失败或超时，由解析器补查。
 */
fun interface AudioDurationProber {
    suspend fun probeDurationMs(url: String, headers: Map<String, String>): Long?

    /**
     * 两段式直链探测（默认回退至 [probeDurationMs]，保持向后兼容）。
     */
    suspend fun probeStream(
        url: String,
        headers: Map<String, String>,
        quality: AudioQuality,
        nominalDurationMs: Long
    ): StreamProbeResult {
        val duration = probeDurationMs(url, headers)
        return if (duration != null && duration > 0L) {
            StreamProbeResult.Duration(duration)
        } else {
            StreamProbeResult.Unknown
        }
    }
}

/**
 * 按标称时长和实测时长判断试听片段。
 */
object TrialClipDetector {
    /** 试听切片上限（留 2 秒容差，覆盖 30.1s~30.8s 常见平台切片）。 */
    const val MAX_TRIAL_DURATION_MS: Long = 32_000L
    /** 实际时长与标称时长差异阈值（毫秒）。 */
    const val DEFAULT_MISMATCH_THRESHOLD_MS: Long = 30_000L

    /**
     * 判断探测出的实际音频时长是否为非正式试听片段。
     * - 有标称时长时按毫秒绝对差判定，差值达到阈值即拒绝。
     * - 无标称时长（<=0）：实际时长在 1..32s 之间判为试听。
     */
    fun isTrialClip(
        probedDurationMs: Long,
        nominalDurationMs: Long,
        mismatchThresholdMs: Long = DEFAULT_MISMATCH_THRESHOLD_MS
    ): Boolean {
        if (probedDurationMs <= 0L) return false
        if (nominalDurationMs > 0L) {
            if (abs(probedDurationMs - nominalDurationMs) >= mismatchThresholdMs) return true
            // 原曲标称超过试听上限，但实测总时长 <= 32s，同样视为试听片段（避免误杀本身 <= 32s 的真短曲）。
            return nominalDurationMs > MAX_TRIAL_DURATION_MS && probedDurationMs <= MAX_TRIAL_DURATION_MS
        }
        return probedDurationMs <= MAX_TRIAL_DURATION_MS
    }
}
