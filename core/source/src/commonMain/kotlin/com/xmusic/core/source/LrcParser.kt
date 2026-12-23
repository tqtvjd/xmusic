package com.xmusic.core.source

import com.xmusic.core.model.LyricData
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.LyricWord
import kotlin.math.abs

/**
 * 标准 LRC 歌词解析器（支持多时间戳展开、offset 偏移、增强 LRC 逐字标签、非法行容错与译文/罗马音合并）。
 */
object LrcParser {

    private val timeTagRegex = Regex("""\[(\d{1,3}):(\d{1,2})(?:\.(\d{1,3}))?]""")
    private val enhancedWordTagRegex = Regex("""<(\d{1,3}):(\d{1,2})(?:\.(\d{1,3}))?>""")
    private val offsetTagRegex = Regex("""^\[offset:\s*([+-]?\d+)\s*]$""", RegexOption.IGNORE_CASE)

    private const val TRANSLATION_MATCH_TOLERANCE_MS = 50L

    fun parse(
        rawLrc: String,
        rawTranslationLrc: String? = null,
        rawRomajiLrc: String? = null
    ): LyricData {
        val mainLines = parseRawLines(rawLrc)
        val translationLines = if (!rawTranslationLrc.isNullOrBlank()) {
            parseRawLines(rawTranslationLrc)
        } else {
            emptyList()
        }
        val romajiLines = if (!rawRomajiLrc.isNullOrBlank()) {
            parseRawLines(rawRomajiLrc)
        } else {
            emptyList()
        }

        var merged = if (translationLines.isEmpty()) {
            mainLines
        } else {
            mergeAuxLines(mainLines, translationLines) { line, text -> line.copy(translation = text) }
        }
        if (romajiLines.isNotEmpty()) {
            merged = mergeAuxLines(merged, romajiLines) { line, text -> line.copy(romaji = text) }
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

            val bodyAfterTimeTags = timeTagRegex.replace(line, "").trim()
            if (bodyAfterTimeTags.isEmpty()) continue
            val parsedWords = KaraokeLyricParser.trimWords(parseEnhancedWords(bodyAfterTimeTags, offsetMs))
            val text = if (parsedWords.isNotEmpty()) {
                parsedWords.joinToString(separator = "") { it.text }
            } else {
                bodyAfterTimeTags
            }
            if (text.isEmpty()) continue

            for (match in matches) {
                val rawTimeMs = parseTimeMatchMs(match) ?: continue
                val adjustedTimeMs = (rawTimeMs + offsetMs).coerceAtLeast(0L)
                // 增强 LRC 逐字时间戳通常只适用于单时间戳行；多时间戳复用行保留纯文本避免时间错位
                val lineWords = if (matches.size == 1) parsedWords else emptyList()
                result.add(
                    LyricLine(
                        timeMs = adjustedTimeMs,
                        text = text,
                        words = lineWords
                    )
                )
            }
        }

        return result.sortedBy { it.timeMs }
    }

    private fun parseTimeMatchMs(match: MatchResult): Long? {
        val minutes = match.groupValues[1].toLongOrNull() ?: return null
        val seconds = match.groupValues[2].toLongOrNull() ?: return null
        val fractionRaw = match.groupValues[3]
        val millis = when (fractionRaw.length) {
            0 -> 0L
            1 -> (fractionRaw.toLongOrNull() ?: 0L) * 100L
            2 -> (fractionRaw.toLongOrNull() ?: 0L) * 10L
            else -> fractionRaw.substring(0, 3).toLongOrNull() ?: 0L
        }
        return minutes * 60_000L + seconds * 1_000L + millis
    }

    private fun parseEnhancedWords(body: String, offsetMs: Long): List<LyricWord> {
        if (!body.contains('<')) return emptyList()
        val matches = enhancedWordTagRegex.findAll(body).toList()
        if (matches.isEmpty()) return emptyList()
        val timedTokens = mutableListOf<Pair<Long, String>>()
        for (i in matches.indices) {
            val startMs = ((parseTimeMatchMs(matches[i]) ?: continue) + offsetMs).coerceAtLeast(0L)
            val textStart = matches[i].range.last + 1
            val textEnd = if (i + 1 < matches.size) matches[i + 1].range.first else body.length
            val tokenText = body.substring(textStart, textEnd)
            if (tokenText.isNotEmpty()) {
                timedTokens.add(startMs to tokenText)
            }
        }
        if (timedTokens.isEmpty()) return emptyList()
        return timedTokens.mapIndexed { idx, (startMs, tokenText) ->
            val nextStart = timedTokens.getOrNull(idx + 1)?.first
            val durationMs = if (nextStart != null && nextStart > startMs) {
                nextStart - startMs
            } else {
                // 末词给默认 400ms 渲染时长
                400L
            }
            LyricWord(startMs = startMs, durationMs = durationMs, text = tokenText)
        }
    }

    private fun mergeAuxLines(
        mainLines: List<LyricLine>,
        auxLines: List<LyricLine>,
        apply: (LyricLine, String) -> LyricLine
    ): List<LyricLine> {
        if (auxLines.isEmpty()) return mainLines
        // mainLines 与 auxLines 均已按 timeMs 升序排列，使用双指针 O(N + M) 查找最近匹配行
        var cursor = 0
        val lastIdx = auxLines.lastIndex
        return mainLines.map { line ->
            while (cursor < lastIdx &&
                abs(auxLines[cursor + 1].timeMs - line.timeMs) <=
                abs(auxLines[cursor].timeMs - line.timeMs)
            ) {
                cursor++
            }
            val candidate = auxLines[cursor]
            if (abs(candidate.timeMs - line.timeMs) <= TRANSLATION_MATCH_TOLERANCE_MS) {
                apply(line, candidate.text)
            } else {
                line
            }
        }
    }
}
