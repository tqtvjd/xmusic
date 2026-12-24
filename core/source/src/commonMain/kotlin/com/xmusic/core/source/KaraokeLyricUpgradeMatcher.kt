package com.xmusic.core.source

import com.xmusic.core.model.LyricData
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import kotlin.math.abs

/**
 * 跨平台逐字歌词优先匹配与时间轴一致性校验器。
 *
 * 目标：在原平台仅返回逐行 LRC 时，以比换源音频更严格的时间轴门槛，
 * 从支持逐字歌词的平台（WY / KG）匹配同版本逐字歌词并无缝热升级；
 * 若存在前奏长度差异、不同编曲版本或文本不匹配，宁可保留原平台逐行 LRC，绝不误替换。
 */
internal object KaraokeLyricUpgradeMatcher {

    /** 当前支持原生逐字歌词的优先平台顺序。 */
    val KARAOKE_PLATFORMS: List<MusicPlatform> = listOf(
        MusicPlatform.WY,
        MusicPlatform.KG
    )

    private const val MAX_DURATION_DIFF_MS = 3_500L
    private const val MAX_MEDIAN_TIMELINE_DIFF_MS = 1_500L
    private const val MIN_WORD_BY_WORD_LINES = 3

    private val creditLinePrefixRegex = Regex(
        """^(作词|作曲|编曲|制作人|演唱|词|曲|混音|母带|录音|和声|吉他|贝斯|鼓|弦乐|监制|出品|发行|lyricist|composer|arranger|producer)\s*[:：]""",
        RegexOption.IGNORE_CASE
    )

    /**
     * 校验候选跨平台逐字歌词是否与原平台曲目及逐行 LRC 同版本且时间轴对齐。
     */
    fun isCompatibleKaraokeUpgrade(
        targetTrack: Track,
        primaryLyric: LyricData,
        candidateTrack: Track,
        candidateLyric: LyricData
    ): Boolean {
        if (!candidateLyric.isWordByWord || candidateLyric.lines.size < MIN_WORD_BY_WORD_LINES) {
            return false
        }
        val score = TrackSourceMatcher.matchScore(
            target = targetTrack,
            candidate = candidateTrack,
            strictDurationFilter = true
        )
        if (score < TrackSourceMatcher.MIN_LYRIC_MATCH_SCORE) {
            return false
        }
        if (targetTrack.durationMs > 32_000L && candidateTrack.durationMs > 32_000L) {
            if (abs(targetTrack.durationMs - candidateTrack.durationMs) > MAX_DURATION_DIFF_MS) {
                return false
            }
        }
        return isTimelineAligned(primaryLyric.lines, candidateLyric.lines)
    }

    internal fun isTimelineAligned(
        primaryLines: List<LyricLine>,
        candidateLines: List<LyricLine>
    ): Boolean {
        val primaryBody = primaryLines.mapNotNull { line ->
            val norm = normalizeLyricBody(line.text) ?: return@mapNotNull null
            line.timeMs to norm
        }
        val candidateBody = candidateLines.mapNotNull { line ->
            val norm = normalizeLyricBody(line.text) ?: return@mapNotNull null
            line.timeMs to norm
        }
        if (primaryBody.isEmpty() || candidateBody.isEmpty()) return false

        val diffs = mutableListOf<Long>()
        val sampleLimit = primaryBody.size.coerceAtMost(18)
        for (i in 0 until sampleLimit) {
            val (pTime, pText) = primaryBody[i]
            var bestDiff = Long.MAX_VALUE
            for ((cTime, cText) in candidateBody) {
                if (isSameLyricLine(pText, cText)) {
                    val diff = abs(pTime - cTime)
                    if (diff < bestDiff) bestDiff = diff
                }
            }
            if (bestDiff != Long.MAX_VALUE) {
                diffs.add(bestDiff)
            }
        }

        val requiredMatches = if (primaryBody.size >= 3) 2 else 1
        if (diffs.size < requiredMatches) return false
        diffs.sort()
        val median = diffs[diffs.size / 2]
        return median <= MAX_MEDIAN_TIMELINE_DIFF_MS
    }

    private fun normalizeLyricBody(text: String): String? {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || creditLinePrefixRegex.containsMatchIn(trimmed)) return null
        val normalized = TrackSourceMatcher.normalize(trimmed)
        return normalized.takeIf { it.length >= 2 }
    }

    private fun isSameLyricLine(a: String, b: String): Boolean {
        if (a == b) return true
        val minLen = minOf(a.length, b.length)
        val maxLen = maxOf(a.length, b.length)
        if (minLen < 4 || minLen.toFloat() / maxLen.toFloat() < 0.72f) return false
        return a.contains(b) || b.contains(a)
    }
}
