package com.xmusic.core.source

import com.xmusic.core.model.LyricData
import com.xmusic.core.model.LyricLine
import kotlin.math.abs

/**
 * 标准 LRC 歌词解析器（支持多时间戳展开、offset 偏移、非法行容错与翻译歌词时间轴合并）。
 */
object LrcParser {

    private val timeTagRegex = Regex("""\[(\d{1,3}):(\d{1,2})(?:\.(\d{1,3}))?]""")
    private val offsetTagRegex = Regex("""^\[offset:\s*([+-]?\d+)\s*]$""", RegexOption.IGNORE_CASE)

    private const val TRANSLATION_MATCH_TOLERANCE_MS = 50L

    fun parse(rawLrc: String, rawTranslationLrc: String? = null): LyricData {
        val mainLines = parseRawLines(rawLrc)
        val translationLines = if (!rawTranslationLrc.isNullOrBlank()) {
            parseRawLines(rawTranslationLrc)
        } else {
            emptyList()
        }

        val merged = if (translationLines.isEmpty()) {
            mainLines
        } else {
            mergeTranslations(mainLines, translationLines)
        }

        return LyricData(
            rawLrc = rawLrc,
            lines = merged,
            rawTranslationLrc = rawTranslationLrc
        )
    }

    private fun parseRawLines(rawLrc: String): List<LyricLine> {
        if (rawLrc.isBlank()) return emptyList()

        val lines = rawLrc.split('\n')
        var offsetMs = 0L
        for (line in lines) {
            val trimmed = line.trim()
            val offsetMatch = offsetTagRegex.matchEntire(trimmed)
            if (offsetMatch != null) {
                offsetMs = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
            }
        }

        val result = mutableListOf<LyricLine>()
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            val matches = timeTagRegex.findAll(line).toList()
            if (matches.isEmpty()) continue

            val text = timeTagRegex.replace(line, "").trim()
            if (text.isEmpty()) continue

            for (match in matches) {
                val minutes = match.groupValues[1].toLongOrNull() ?: continue
                val seconds = match.groupValues[2].toLongOrNull() ?: continue
                val fractionRaw = match.groupValues[3]
                val millis = when (fractionRaw.length) {
                    0 -> 0L
                    1 -> (fractionRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fractionRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fractionRaw.substring(0, 3).toLongOrNull() ?: 0L
                }
                val rawTimeMs = minutes * 60_000L + seconds * 1_000L + millis
                val adjustedTimeMs = (rawTimeMs + offsetMs).coerceAtLeast(0L)
                result.add(LyricLine(timeMs = adjustedTimeMs, text = text))
            }
        }

        return result.sortedBy { it.timeMs }
    }

    private fun mergeTranslations(
        mainLines: List<LyricLine>,
        translationLines: List<LyricLine>
    ): List<LyricLine> {
        if (translationLines.isEmpty()) return mainLines
        // mainLines 与 translationLines 均已按 timeMs 升序排列，使用双指针 O(N + M) 查找最近翻译行
        var cursor = 0
        val lastIdx = translationLines.lastIndex
        return mainLines.map { line ->
            while (cursor < lastIdx &&
                abs(translationLines[cursor + 1].timeMs - line.timeMs) <=
                abs(translationLines[cursor].timeMs - line.timeMs)
            ) {
                cursor++
            }
            val candidate = translationLines[cursor]
            if (abs(candidate.timeMs - line.timeMs) <= TRANSLATION_MATCH_TOLERANCE_MS) {
                line.copy(translation = candidate.text)
            } else {
                line
            }
        }
    }
}
