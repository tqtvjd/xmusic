package com.xmusic.core.source

import com.xmusic.core.model.LyricData
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.LyricWord
import kotlin.math.abs

/**
 * 卡拉 OK 逐字歌词解析器（支持网易云 YRC、QQ QRC 明文格式及与译文/罗马音双轨道合并）。
 */
object KaraokeLyricParser {

    /** YRC/QRC 行头：[startMs,durationMs] */
    private val lineHeaderRegex = Regex("""^\[(\d+),(\d+)](.*)$""")

    /** 网易云 YRC 词元时间标签：(startMs,durationMs,0) */
    private val yrcWordTagRegex = Regex("""\((\d+),(\d+),\d+\)""")

    /** QQ QRC 词元时间标签：(startMs,durationMs) */
    private val qrcWordTagRegex = Regex("""\((\d+),(\d+)\)""")

    /** 逐字行与 LRC 译文/罗马音行的匹配容差（YRC 起点与 LRC 常有几十毫秒偏差）。 */
    private const val AUX_LINE_MATCH_TOLERANCE_MS = 180L

    /**
     * 解析网易云 YRC 逐字歌词，并合并译文与罗马音轨道（支持主/备候选按解析非空回退）。
     * 若 [rawYrc] 不包含有效逐字行，返回 `null`，调用方可无缝回退至标准 [LrcParser]。
     */
    fun parseYrc(
        rawYrc: String,
        rawTranslation: String? = null,
        rawRomaji: String? = null,
        fallbackTranslation: String? = null,
        fallbackRomaji: String? = null
    ): LyricData? {
        if (rawYrc.isBlank()) return null
        val mainLines = parseYrcLines(rawYrc)
        if (mainLines.isEmpty()) return null

        val transLines = resolveAuxTrack(rawTranslation, fallbackTranslation)
        val romajiLines = resolveAuxTrack(rawRomaji, fallbackRomaji)

        var merged = if (transLines.isNotEmpty()) {
            mergeAuxLines(mainLines, transLines) { line, text -> line.copy(translation = text) }
        } else {
            mainLines
        }
        if (romajiLines.isNotEmpty()) {
            merged = mergeAuxLines(merged, romajiLines) { line, text -> line.copy(romaji = text) }
        }

        return LyricData(
            rawLrc = rawYrc,
            lines = merged,
            rawTranslationLrc = rawTranslation?.takeIf { it.isNotBlank() } ?: fallbackTranslation
        )
    }

    /**
     * 解析 QQ 音乐 QRC 明文逐字歌词（`[start,dur]词(start,dur)...`）。
     */
    fun parseQrcText(
        rawQrc: String,
        rawTranslation: String? = null,
        rawRomaji: String? = null
    ): LyricData? {
        if (rawQrc.isBlank()) return null
        val mainLines = parseQrcLines(rawQrc)
        if (mainLines.isEmpty()) return null

        val transLines = parseAuxTrack(rawTranslation)
        val romajiLines = parseAuxTrack(rawRomaji)
        var merged = if (transLines.isNotEmpty()) {
            mergeAuxLines(mainLines, transLines) { line, text -> line.copy(translation = text) }
        } else {
            mainLines
        }
        if (romajiLines.isNotEmpty()) {
            merged = mergeAuxLines(merged, romajiLines) { line, text -> line.copy(romaji = text) }
        }
        return LyricData(
            rawLrc = rawQrc,
            lines = merged,
            rawTranslationLrc = rawTranslation
        )
    }

    /**
     * 同步裁剪逐字列表的首尾空白，确保 `words.joinToString("") { it.text } == line.text` 恒等，
     * 防止 `sungCharCount` 与渲染文本字符索引错位。
     */
    internal fun trimWords(rawWords: List<LyricWord>): List<LyricWord> {
        if (rawWords.isEmpty()) return emptyList()
        val list = rawWords.toMutableList()
        while (list.isNotEmpty()) {
            val first = list.first()
            val trimmed = first.text.trimStart()
            if (trimmed.isEmpty()) {
                list.removeAt(0)
            } else {
                if (trimmed != first.text) list[0] = first.copy(text = trimmed)
                break
            }
        }
        while (list.isNotEmpty()) {
            val lastIdx = list.lastIndex
            val last = list[lastIdx]
            val trimmed = last.text.trimEnd()
            if (trimmed.isEmpty()) {
                list.removeAt(lastIdx)
            } else {
                if (trimmed != last.text) list[lastIdx] = last.copy(text = trimmed)
                break
            }
        }
        return list
    }

    private fun parseYrcLines(raw: String): List<LyricLine> {
        val result = mutableListOf<LyricLine>()
        for (rawLine in raw.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("{")) continue
            val header = lineHeaderRegex.matchEntire(trimmed) ?: continue
            val lineStart = header.groupValues[1].toLongOrNull() ?: continue
            val lineDur = header.groupValues[2].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val body = header.groupValues[3]
            if (body.isBlank()) continue

            // 按相邻时间标签区间切分文本，完整保留歌词中的圆括号如 "(Live)"
            val tags = yrcWordTagRegex.findAll(body).toList()
            if (tags.isEmpty()) continue
            val rawWords = mutableListOf<LyricWord>()
            for (i in tags.indices) {
                val tag = tags[i]
                val wStart = tag.groupValues[1].toLongOrNull() ?: continue
                val wDur = tag.groupValues[2].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                val textStart = tag.range.last + 1
                val textEnd = if (i + 1 < tags.size) tags[i + 1].range.first else body.length
                val wText = body.substring(textStart, textEnd)
                if (wText.isEmpty()) continue
                rawWords.add(LyricWord(startMs = wStart, durationMs = wDur, text = wText))
            }
            val words = trimWords(rawWords)
            if (words.isEmpty()) continue
            val fullText = words.joinToString(separator = "") { it.text }

            result.add(
                LyricLine(
                    timeMs = lineStart,
                    text = fullText,
                    endTimeMs = lineStart + lineDur,
                    words = words
                )
            )
        }
        return result.sortedBy { it.timeMs }
    }

    private fun parseQrcLines(raw: String): List<LyricLine> {
        val result = mutableListOf<LyricLine>()
        for (rawLine in raw.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            val header = lineHeaderRegex.matchEntire(trimmed) ?: continue
            val lineStart = header.groupValues[1].toLongOrNull() ?: continue
            val lineDur = header.groupValues[2].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val body = header.groupValues[3]
            if (body.isBlank()) continue

            // 按相邻 (start,dur) 标签前驱区间切分文本，完整保留歌词中的圆括号
            val tags = qrcWordTagRegex.findAll(body).toList()
            if (tags.isEmpty()) continue
            val rawWords = mutableListOf<LyricWord>()
            var textStart = 0
            for (tag in tags) {
                val wStart = tag.groupValues[1].toLongOrNull()
                val wDur = tag.groupValues[2].toLongOrNull()?.coerceAtLeast(0L)
                val wText = body.substring(textStart, tag.range.first)
                textStart = tag.range.last + 1
                if (wStart == null || wDur == null || wText.isEmpty()) continue
                rawWords.add(LyricWord(startMs = wStart, durationMs = wDur, text = wText))
            }
            val words = trimWords(rawWords)
            if (words.isEmpty()) continue
            val fullText = words.joinToString(separator = "") { it.text }

            result.add(
                LyricLine(
                    timeMs = lineStart,
                    text = fullText,
                    endTimeMs = lineStart + lineDur,
                    words = words
                )
            )
        }
        return result.sortedBy { it.timeMs }
    }

    private fun resolveAuxTrack(primary: String?, fallback: String?): List<LyricLine> {
        val first = parseAuxTrack(primary)
        if (first.isNotEmpty()) return first
        return parseAuxTrack(fallback)
    }

    /** 辅助轨道（译文/罗马音）既可能是标准 LRC，也可能是 YRC/QRC 格式，统一解析为 `(timeMs, text)`。 */
    private fun parseAuxTrack(raw: String?): List<LyricLine> {
        if (raw.isNullOrBlank()) return emptyList()
        val lrcLines = LrcParser.parse(raw).lines
        if (lrcLines.isNotEmpty()) return lrcLines
        val yrcLines = parseYrcLines(raw)
        if (yrcLines.isNotEmpty()) return yrcLines
        return parseQrcLines(raw)
    }

    private fun mergeAuxLines(
        mainLines: List<LyricLine>,
        auxLines: List<LyricLine>,
        apply: (LyricLine, String) -> LyricLine
    ): List<LyricLine> {
        if (auxLines.isEmpty()) return mainLines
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
            if (abs(candidate.timeMs - line.timeMs) <= AUX_LINE_MATCH_TOLERANCE_MS) {
                apply(line, candidate.text)
            } else {
                line
            }
        }
    }
}
