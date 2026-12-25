package com.xmusic.core.source

import com.xmusic.core.model.LyricData
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.LyricWord
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.abs

/**
 * 卡拉 OK 逐字歌词解析器（支持网易云 YRC、酷狗 KRC、QQ QRC 明文格式及与译文/罗马音双轨道合并）。
 */
object KaraokeLyricParser {

    private val krcJson = Json { ignoreUnknownKeys = true }

    /** 酷狗 KRC 二进制头魔数 "krc1" */
    private val krcMagic = byteArrayOf(0x6B, 0x72, 0x63, 0x31)

    /** 酷狗 KRC 16 字节固定异或掩码 */
    private val krcXorKey = byteArrayOf(
        64, 71, 97, 119, 94, 50, 116, 71,
        81, 54, 49, 45, -50, -46, 110, 105
    )

    /** YRC/QRC/KRC 行头：[startMs,durationMs] */
    private val lineHeaderRegex = Regex("""^\[(\d+),(\d+)](.*)$""")

    /** 网易云 YRC 词元时间标签：(startMs,durationMs,0) */
    private val yrcWordTagRegex = Regex("""\((\d+),(\d+),\d+\)""")

    /** 酷狗 KRC 词元时间标签：<wordOffsetMs,durationMs,0> */
    private val krcWordTagRegex = Regex("""<(\d+),(\d+),\d+>""")

    /** 酷狗 KRC 头部附带的多语言轨道（Base64 JSON）：[language:xxxx] */
    private val krcLanguageRegex = Regex("""^\[language:([^]]+)]$""")

    /** QQ QRC 词元时间标签：(startMs,durationMs) */
    private val qrcWordTagRegex = Regex("""\((\d+),(\d+)\)""")

    /** 歌词头部全局偏移标签（与 LrcParser 语义保持一致）：[offset:±ms] */
    private val offsetTagRegex = Regex("""^\[offset:\s*([+-]?\d+)\s*]$""", RegexOption.IGNORE_CASE)

    /** 逐字行与 LRC 译文/罗马音行的匹配容差（YRC 起点与 LRC 常有几十毫秒偏差）。 */
    private const val AUX_LINE_MATCH_TOLERANCE_MS = 180L

    private fun extractOffsetMs(raw: String): Long {
        var offsetMs = 0L
        for (rawLine in raw.lineSequence()) {
            val match = offsetTagRegex.matchEntire(rawLine.trim()) ?: continue
            offsetMs = match.groupValues[1].toLongOrNull() ?: 0L
        }
        return offsetMs
    }

    /**
     * 平移单个词元起点；当负偏移导致起点早于 0ms 时，同步截断被裁掉的前段时长，避免与后续词元重叠。
     */
    private fun shiftWord(rawStartMs: Long, durationMs: Long, offsetMs: Long, text: String): LyricWord {
        val shiftedStart = rawStartMs + offsetMs
        return if (shiftedStart >= 0L) {
            LyricWord(startMs = shiftedStart, durationMs = durationMs, text = text)
        } else {
            LyricWord(startMs = 0L, durationMs = (shiftedStart + durationMs).coerceAtLeast(0L), text = text)
        }
    }

    private fun shiftLines(lines: List<LyricLine>, offsetMs: Long): List<LyricLine> {
        if (offsetMs == 0L) return lines
        return lines.map { line ->
            val shiftedStart = (line.timeMs + offsetMs).coerceAtLeast(0L)
            val shiftedEnd = line.endTimeMs?.let { (it + offsetMs).coerceAtLeast(shiftedStart) }
            val shiftedWords = if (line.words.isEmpty()) {
                emptyList()
            } else {
                line.words.map { w -> shiftWord(w.startMs, w.durationMs, offsetMs, w.text) }
            }
            line.copy(
                timeMs = shiftedStart,
                endTimeMs = shiftedEnd,
                words = shiftedWords
            )
        }.sortedBy { it.timeMs }
    }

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
        val mainOffsetMs = extractOffsetMs(rawYrc)
        val rawMainLines = parseYrcLines(rawYrc, applyOffset = false)
        if (rawMainLines.isEmpty()) return null

        val (transLines, transHasOffset) = resolveAuxTrack(rawTranslation, fallbackTranslation)
        val (romajiLines, romajiHasOffset) = resolveAuxTrack(rawRomaji, fallbackRomaji)

        // 若辅助轨道本身不带 [offset:]，先在未偏移时间戳下对齐合并再统一应用主轨道偏移，避免整首译文/罗马音丢失。
        var merged = rawMainLines
        if (transLines.isNotEmpty() && !transHasOffset) {
            merged = mergeAuxLines(merged, transLines) { line, text -> line.copy(translation = text) }
        }
        if (romajiLines.isNotEmpty() && !romajiHasOffset) {
            merged = mergeAuxLines(merged, romajiLines) { line, text -> line.copy(romaji = text) }
        }
        if (mainOffsetMs != 0L) {
            merged = shiftLines(merged, mainOffsetMs)
        }
        if (transLines.isNotEmpty() && transHasOffset) {
            merged = mergeAuxLines(merged, transLines) { line, text -> line.copy(translation = text) }
        }
        if (romajiLines.isNotEmpty() && romajiHasOffset) {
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
        val mainOffsetMs = extractOffsetMs(rawQrc)
        val rawMainLines = parseQrcLines(rawQrc, applyOffset = false)
        if (rawMainLines.isEmpty()) return null

        val (transLines, transHasOffset) = parseAuxTrack(rawTranslation)
        val (romajiLines, romajiHasOffset) = parseAuxTrack(rawRomaji)
        var merged = rawMainLines
        if (transLines.isNotEmpty() && !transHasOffset) {
            merged = mergeAuxLines(merged, transLines) { line, text -> line.copy(translation = text) }
        }
        if (romajiLines.isNotEmpty() && !romajiHasOffset) {
            merged = mergeAuxLines(merged, romajiLines) { line, text -> line.copy(romaji = text) }
        }
        if (mainOffsetMs != 0L) {
            merged = shiftLines(merged, mainOffsetMs)
        }
        if (transLines.isNotEmpty() && transHasOffset) {
            merged = mergeAuxLines(merged, transLines) { line, text -> line.copy(translation = text) }
        }
        if (romajiLines.isNotEmpty() && romajiHasOffset) {
            merged = mergeAuxLines(merged, romajiLines) { line, text -> line.copy(romaji = text) }
        }
        return LyricData(
            rawLrc = rawQrc,
            lines = merged,
            rawTranslationLrc = rawTranslation
        )
    }

    /**
     * 解密并解压酷狗 KRC 二进制字节（验证 `krc1` 头 → 16 字节 XOR → Zlib 解压 → UTF-8 文本）。
     */
    fun decryptKrcBytes(encrypted: ByteArray): String? {
        if (encrypted.size <= krcMagic.size) return null
        for (i in krcMagic.indices) {
            if (encrypted[i] != krcMagic[i]) return null
        }
        val xored = ByteArray(encrypted.size - krcMagic.size)
        for (i in xored.indices) {
            xored[i] = (encrypted[i + krcMagic.size].toInt() xor krcXorKey[i % krcXorKey.size].toInt()).toByte()
        }
        val inflated = inflateZlib(xored) ?: return null
        return inflated.decodeToString().removePrefix("\uFEFF")
    }

    /**
     * 解析酷狗 KRC 明文逐字歌词（`[lineStart,lineDur]<wordOffset,wordDur,0>词...`），
     * 并自动提取 `[language:...]` 中的译文（`type=1`）与音译/罗马音（`type=0`）。
     */
    fun parseKrc(rawKrc: String): LyricData? {
        if (rawKrc.isBlank()) return null
        val offsetMs = extractOffsetMs(rawKrc)
        var languageBase64: String? = null
        val mainLines = mutableListOf<LyricLine>()

        for (rawLine in rawKrc.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            val langMatch = krcLanguageRegex.matchEntire(trimmed)
            if (langMatch != null) {
                languageBase64 = langMatch.groupValues[1].trim()
                continue
            }
            val header = lineHeaderRegex.matchEntire(trimmed) ?: continue
            val lineStart = header.groupValues[1].toLongOrNull() ?: continue
            val lineDur = header.groupValues[2].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val body = header.groupValues[3]
            if (body.isBlank()) continue

            val tags = krcWordTagRegex.findAll(body).toList()
            if (tags.isEmpty()) continue
            val rawWords = mutableListOf<LyricWord>()
            for (i in tags.indices) {
                val tag = tags[i]
                val wordOffsetMs = tag.groupValues[1].toLongOrNull() ?: continue
                val wordDur = tag.groupValues[2].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                val textStart = tag.range.last + 1
                val textEnd = if (i + 1 < tags.size) tags[i + 1].range.first else body.length
                val wText = body.substring(textStart, textEnd)
                if (wText.isEmpty()) continue
                rawWords.add(
                    shiftWord(
                        rawStartMs = lineStart + wordOffsetMs,
                        durationMs = wordDur,
                        offsetMs = offsetMs,
                        text = wText
                    )
                )
            }
            val words = trimWords(rawWords)
            if (words.isEmpty()) continue
            val fullText = words.joinToString(separator = "") { it.text }
            val adjustedStart = (lineStart + offsetMs).coerceAtLeast(0L)
            val adjustedEnd = (lineStart + lineDur + offsetMs).coerceAtLeast(adjustedStart)
            mainLines.add(
                LyricLine(
                    timeMs = adjustedStart,
                    text = fullText,
                    endTimeMs = adjustedEnd,
                    words = words
                )
            )
        }
        if (mainLines.isEmpty()) return null

        val (translations, romajis) = parseKrcLanguageTracks(languageBase64)
        val merged = mainLines.mapIndexed { index, line ->
            val trans = translations.getOrNull(index)?.takeIf { it.isNotBlank() }
            val roma = romajis.getOrNull(index)?.takeIf { it.isNotBlank() }
            if (trans != null || roma != null) {
                line.copy(translation = trans, romaji = roma)
            } else {
                line
            }
        }.sortedBy { it.timeMs }

        return LyricData(
            rawLrc = rawKrc,
            lines = merged
        )
    }

    @OptIn(ExperimentalEncodingApi::class)
    private fun parseKrcLanguageTracks(languageBase64: String?): Pair<List<String>, List<String>> {
        if (languageBase64.isNullOrBlank()) return emptyList<String>() to emptyList()
        return runCatching {
            val decoded = Base64.decode(languageBase64).decodeToString()
            val root = krcJson.parseToJsonElement(decoded) as? JsonObject ?: return emptyList<String>() to emptyList()
            val contentArray = root["content"] as? JsonArray ?: return emptyList<String>() to emptyList()
            var translations: List<String> = emptyList()
            var romajis: List<String> = emptyList()
            for (element in contentArray) {
                val obj = element as? JsonObject ?: continue
                val type = obj["type"]?.jsonPrimitive?.intOrNull ?: continue
                val rows = obj["lyricContent"] as? JsonArray ?: continue
                val lines = rows.map { rowElem ->
                    val arr = rowElem as? JsonArray ?: return@map ""
                    val tokens = arr.mapNotNull { it.jsonPrimitive.contentOrNull }
                    if (type == 0) {
                        tokens.joinToString(" ").replace(Regex("\\s+"), " ").trim()
                    } else {
                        tokens.joinToString("").trim()
                    }
                }
                when (type) {
                    1 -> if (translations.isEmpty()) translations = lines
                    0 -> if (romajis.isEmpty()) romajis = lines
                }
            }
            translations to romajis
        }.getOrDefault(emptyList<String>() to emptyList())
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

    private fun parseYrcLines(raw: String, applyOffset: Boolean = true): List<LyricLine> {
        val offsetMs = if (applyOffset) extractOffsetMs(raw) else 0L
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
                rawWords.add(shiftWord(rawStartMs = wStart, durationMs = wDur, offsetMs = offsetMs, text = wText))
            }
            val words = trimWords(rawWords)
            if (words.isEmpty()) continue
            val fullText = words.joinToString(separator = "") { it.text }
            val adjustedStart = (lineStart + offsetMs).coerceAtLeast(0L)
            val adjustedEnd = (lineStart + lineDur + offsetMs).coerceAtLeast(adjustedStart)

            result.add(
                LyricLine(
                    timeMs = adjustedStart,
                    text = fullText,
                    endTimeMs = adjustedEnd,
                    words = words
                )
            )
        }
        return result.sortedBy { it.timeMs }
    }

    private fun parseQrcLines(raw: String, applyOffset: Boolean = true): List<LyricLine> {
        val offsetMs = if (applyOffset) extractOffsetMs(raw) else 0L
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
                rawWords.add(shiftWord(rawStartMs = wStart, durationMs = wDur, offsetMs = offsetMs, text = wText))
            }
            val words = trimWords(rawWords)
            if (words.isEmpty()) continue
            val fullText = words.joinToString(separator = "") { it.text }
            val adjustedStart = (lineStart + offsetMs).coerceAtLeast(0L)
            val adjustedEnd = (lineStart + lineDur + offsetMs).coerceAtLeast(adjustedStart)

            result.add(
                LyricLine(
                    timeMs = adjustedStart,
                    text = fullText,
                    endTimeMs = adjustedEnd,
                    words = words
                )
            )
        }
        return result.sortedBy { it.timeMs }
    }

    private fun resolveAuxTrack(primary: String?, fallback: String?): Pair<List<LyricLine>, Boolean> {
        val first = parseAuxTrack(primary)
        if (first.first.isNotEmpty()) return first
        return parseAuxTrack(fallback)
    }

    /** 辅助轨道（译文/罗马音）既可能是标准 LRC，也可能是 YRC/QRC 格式，统一解析并返回其是否自带 `[offset:]`。 */
    private fun parseAuxTrack(raw: String?): Pair<List<LyricLine>, Boolean> {
        if (raw.isNullOrBlank()) return emptyList<LyricLine>() to false
        val hasOffset = extractOffsetMs(raw) != 0L
        val lrcLines = LrcParser.parse(raw).lines
        if (lrcLines.isNotEmpty()) return lrcLines to hasOffset
        val yrcLines = parseYrcLines(raw)
        if (yrcLines.isNotEmpty()) return yrcLines to hasOffset
        return parseQrcLines(raw) to hasOffset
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
