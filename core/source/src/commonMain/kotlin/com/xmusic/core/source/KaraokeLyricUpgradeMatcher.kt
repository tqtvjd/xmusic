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
    private const val MAX_COMPATIBLE_RESIDUAL_MEDIAN_MS = 600L
    private const val AUTO_ALIGN_MIN_OFFSET_MS = 250L
    private const val AUTO_ALIGN_MAX_RESIDUAL_MEDIAN_MS = 250L
    private const val MAX_UNSHIFTED_MEDIAN_OFFSET_MS = 350L
    private const val AUTO_ALIGN_MIN_MATCHED_LINES = 3
    private const val MIN_WORD_BY_WORD_LINES = 3

    private data class TimelineAlignmentResult(
        val medianSignedOffsetMs: Long,
        val medianResidualMs: Long,
        val matchedCount: Int
    ) {
        val shouldAutoShift: Boolean
            get() = abs(medianSignedOffsetMs) >= AUTO_ALIGN_MIN_OFFSET_MS &&
                matchedCount >= AUTO_ALIGN_MIN_MATCHED_LINES &&
                medianResidualMs <= AUTO_ALIGN_MAX_RESIDUAL_MEDIAN_MS
    }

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
    ): Boolean = alignKaraokeUpgrade(targetTrack, primaryLyric, candidateTrack, candidateLyric) != null

    /**
     * 校验候选跨平台逐字歌词，并在确认存在刚性固定前奏偏差（偏差达到 [AUTO_ALIGN_MIN_OFFSET_MS]、
     * 匹配行数不少于 [AUTO_ALIGN_MIN_MATCHED_LINES] 且残差中位数不超过 [AUTO_ALIGN_MAX_RESIDUAL_MEDIAN_MS]）时，
     * 按原平台逐行 LRC 的中位数时间差自动平移所有行与逐字时间戳，既消除跨平台整首快慢半拍，
     * 又避免被粗糙的人工逐行 LRC 拉偏精准逐字轴。
     */
    fun alignKaraokeUpgrade(
        targetTrack: Track,
        primaryLyric: LyricData,
        candidateTrack: Track,
        candidateLyric: LyricData
    ): LyricData? {
        if (!candidateLyric.isWordByWord || candidateLyric.lines.size < MIN_WORD_BY_WORD_LINES) {
            return null
        }
        val score = TrackSourceMatcher.matchScore(
            target = targetTrack,
            candidate = candidateTrack,
            strictDurationFilter = true
        )
        if (score < TrackSourceMatcher.MIN_LYRIC_MATCH_SCORE) {
            return null
        }
        if (targetTrack.durationMs > 32_000L && candidateTrack.durationMs > 32_000L) {
            if (abs(targetTrack.durationMs - candidateTrack.durationMs) > MAX_DURATION_DIFF_MS) {
                return null
            }
        }
        val alignment = analyzeTimelineAlignment(primaryLyric.lines, candidateLyric.lines) ?: return null
        if (alignment.shouldAutoShift) {
            return shiftLyricData(candidateLyric, alignment.medianSignedOffsetMs)
        }
        // 存在明显整体快慢偏差（>= 350ms）但因残差略高未触发刚性平移时，拒绝替换，避免把偏慢/偏快的逐字词覆盖原词。
        if (abs(alignment.medianSignedOffsetMs) >= MAX_UNSHIFTED_MEDIAN_OFFSET_MS) {
            return null
        }
        return candidateLyric
    }

    internal fun isTimelineAligned(
        primaryLines: List<LyricLine>,
        candidateLines: List<LyricLine>
    ): Boolean = analyzeTimelineAlignment(primaryLines, candidateLines) != null

    /**
     * 计算将 [candidateLines] 对齐到 [primaryLines] 所需的有符号时间平移量（`primary - candidate`）。
     * 若匹配行不足、整体偏差超过 [MAX_MEDIAN_TIMELINE_DIFF_MS] 或残差离散度过高，返回 `null`。
     */
    internal fun computeAlignedOffsetMs(
        primaryLines: List<LyricLine>,
        candidateLines: List<LyricLine>
    ): Long? = analyzeTimelineAlignment(primaryLines, candidateLines)?.medianSignedOffsetMs

    private fun analyzeTimelineAlignment(
        primaryLines: List<LyricLine>,
        candidateLines: List<LyricLine>
    ): TimelineAlignmentResult? {
        val primaryBody = primaryLines.mapNotNull { line ->
            val norm = normalizeLyricBody(line.text) ?: return@mapNotNull null
            line.timeMs to norm
        }
        val candidateBody = candidateLines.mapNotNull { line ->
            val norm = normalizeLyricBody(line.text) ?: return@mapNotNull null
            line.timeMs to norm
        }
        if (primaryBody.isEmpty() || candidateBody.isEmpty()) return null

        val signedDiffs = mutableListOf<Long>()
        val sampleLimit = primaryBody.size.coerceAtMost(18)
        for (i in 0 until sampleLimit) {
            val (pTime, pText) = primaryBody[i]
            var bestAbsDiff = Long.MAX_VALUE
            var bestSignedDiff = 0L
            for ((cTime, cText) in candidateBody) {
                if (isSameLyricLine(pText, cText)) {
                    val signed = pTime - cTime
                    val absDiff = abs(signed)
                    if (absDiff < bestAbsDiff) {
                        bestAbsDiff = absDiff
                        bestSignedDiff = signed
                    }
                }
            }
            if (bestAbsDiff != Long.MAX_VALUE) {
                signedDiffs.add(bestSignedDiff)
            }
        }

        val requiredMatches = if (primaryBody.size >= 3) 2 else 1
        if (signedDiffs.size < requiredMatches) return null
        signedDiffs.sort()
        val medianSigned = signedDiffs[signedDiffs.size / 2]
        if (abs(medianSigned) > MAX_MEDIAN_TIMELINE_DIFF_MS) return null

        val residuals = signedDiffs.map { abs(it - medianSigned) }.sorted()
        val medianResidual = residuals[residuals.size / 2]
        if (medianResidual > MAX_COMPATIBLE_RESIDUAL_MEDIAN_MS) return null
        return TimelineAlignmentResult(
            medianSignedOffsetMs = medianSigned,
            medianResidualMs = medianResidual,
            matchedCount = signedDiffs.size
        )
    }

    private fun shiftLyricData(lyric: LyricData, deltaMs: Long): LyricData {
        if (deltaMs == 0L) return lyric
        val shiftedLines = lyric.lines.map { line ->
            val shiftedStart = (line.timeMs + deltaMs).coerceAtLeast(0L)
            val shiftedEnd = line.endTimeMs?.let { (it + deltaMs).coerceAtLeast(shiftedStart) }
            val shiftedWords = if (line.words.isEmpty()) {
                emptyList()
            } else {
                line.words.map { word ->
                    val rawStart = word.startMs + deltaMs
                    if (rawStart >= 0L) {
                        word.copy(startMs = rawStart)
                    } else {
                        word.copy(
                            startMs = 0L,
                            durationMs = (rawStart + word.durationMs).coerceAtLeast(0L)
                        )
                    }
                }
            }
            line.copy(
                timeMs = shiftedStart,
                endTimeMs = shiftedEnd,
                words = shiftedWords
            )
        }
        return lyric.copy(lines = shiftedLines)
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
