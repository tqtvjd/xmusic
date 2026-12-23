package com.xmusic.core.player

import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.Track
import kotlin.math.abs
import kotlin.math.floor

/** 用户级歌词偏移步进：0.5 秒。 */
const val LYRIC_OFFSET_STEP_MS: Long = 500L

/** 用户级歌词偏移上限：正向 +10 秒。 */
const val LYRIC_OFFSET_LIMIT_MS: Long = 10_000L

/**
 * 歌词偏移持久化键：与元数据缓存键（`platform.id:id`）保持同一格式，避免多维度错位。
 */
fun Track.lyricOffsetKey(): String = "${platform.id}:$id"

/**
 * 将任意毫秒值吸附到 0.5 秒步进并钳制到 ±10 秒。
 *
 * 舍入对正负对称（半值远离 0）：`+750 → +1000`、`-750 → -1000`。
 * 正负语义：正值表示歌词整体延后，负值表示提前。
 */
fun normalizeLyricOffset(rawMs: Long): Long {
    val magnitudeMs = abs(rawMs)
    val steps = floor(magnitudeMs.toDouble() / LYRIC_OFFSET_STEP_MS + 0.5).toLong()
    val steppedMs = steps * LYRIC_OFFSET_STEP_MS
    return if (rawMs < 0) {
        (-steppedMs).coerceAtLeast(-LYRIC_OFFSET_LIMIT_MS)
    } else {
        steppedMs.coerceAtMost(LYRIC_OFFSET_LIMIT_MS)
    }
}

/** 偏移值展示文本，如 `+1.0 s`、`−0.5 s`、`0.0 s`；减号与步进按钮保持同一字形。 */
fun formatLyricOffset(offsetMs: Long): String {
    if (offsetMs == 0L) return "0.0 s"
    val absMs = abs(offsetMs)
    val wholeSeconds = absMs / 1_000L
    val tenths = (absMs % 1_000L) / 100L
    val sign = if (offsetMs > 0L) "+" else "−"
    return "$sign$wholeSeconds.$tenths s"
}

/**
 * 单行歌词渲染进度快照（兼容普通逐行 LRC 与逐字卡拉 OK 歌词）。
 */
data class LyricLineProgress(
    val lineIndex: Int,
    /** 当前正在唱的字词索引；普通 LRC（无逐字）为 -1。 */
    val activeWordIndex: Int = -1,
    /** 当前字词内部进度（0f..1f）；普通 LRC 为 1f。 */
    val activeWordFraction: Float = 1f,
    /** 当前行整体已唱比例（0f..1f）；普通 LRC 为 1f，逐字模式由各词元字符长度加权。 */
    val lineFraction: Float = 1f,
    /** 当前行已唱完的精确字符数（整数位为已完成字符数，小数位为当前字推进比例）。 */
    val sungCharCount: Float = 0f,
    /** 是否为逐字卡拉 OK 歌词。 */
    val isWordByWord: Boolean = false
)

/**
 * 歌词时间轴换算器：显示定位、点击跳转与逐字卡拉 OK 进度推导共用同一份偏移换算，
 * 避免出现「歌词显示对齐了、点击却跳错位置」或「桌面与全屏进度不一致」。
 *
 * 解析后的 [LyricLine.timeMs] 已包含 LRC `[offset]`，
 * 因此这里叠加的是用户偏移，等价于「行时间戳 + LRC offset + 用户偏移」。
 */
class LyricTimeline(val offsetMs: Long) {

    /** 显示定位：用播放进度减去总偏移，得到用于查找歌词的时间轴位置；与跳转对称钳制到 0。 */
    fun lookupPositionMs(playbackPositionMs: Long): Long =
        (playbackPositionMs - offsetMs).coerceAtLeast(0L)

    /** 点击第 i 行：跳转到该行时间戳加上总偏移；播放位置不能为负，同样钳制到 0。 */
    fun seekPositionMs(lineTimeMs: Long): Long = (lineTimeMs + offsetMs).coerceAtLeast(0L)

    /**
     * 计算指定行在 [playbackPositionMs] 时刻的卡拉 OK 推进进度。
     *
     * - 普通 LRC（`words` 为空）：直接返回整行高亮（`lineFraction = 1f`，`isWordByWord = false`）。
     * - 逐字歌词（`words` 非空）：精确定位当前词元并计算已唱字符数 [LyricLineProgress.sungCharCount]，
     *   供桌面歌词或全屏播放页结合字体测量实现像素级平滑染色。
     */
    fun resolveLineProgress(
        lines: List<LyricLine>,
        lineIndex: Int,
        playbackPositionMs: Long
    ): LyricLineProgress {
        val line = lines.getOrNull(lineIndex)
            ?: return LyricLineProgress(lineIndex = -1, lineFraction = 0f, sungCharCount = 0f)
        if (!line.hasWordTimings) {
            return LyricLineProgress(
                lineIndex = lineIndex,
                activeWordIndex = -1,
                activeWordFraction = 1f,
                lineFraction = 1f,
                sungCharCount = line.text.length.toFloat(),
                isWordByWord = false
            )
        }

        val words = line.words
        val totalChars = words.sumOf { it.text.length }.coerceAtLeast(1)
        val lookupMs = lookupPositionMs(playbackPositionMs)

        if (lookupMs <= words.first().startMs) {
            return LyricLineProgress(
                lineIndex = lineIndex,
                activeWordIndex = 0,
                activeWordFraction = 0f,
                lineFraction = 0f,
                sungCharCount = 0f,
                isWordByWord = true
            )
        }

        var completedChars = 0
        for (i in words.indices) {
            val word = words[i]
            val wordLen = word.text.length
            val endMs = word.endMs
            if (lookupMs >= endMs) {
                completedChars += wordLen
                continue
            }
            if (lookupMs < word.startMs) {
                // 落在前一个词结束与当前词开始之间的停顿间隙
                val fraction = (completedChars.toFloat() / totalChars).coerceIn(0f, 1f)
                return LyricLineProgress(
                    lineIndex = lineIndex,
                    activeWordIndex = i,
                    activeWordFraction = 0f,
                    lineFraction = fraction,
                    sungCharCount = completedChars.toFloat(),
                    isWordByWord = true
                )
            }
            val duration = word.durationMs.coerceAtLeast(1L)
            val wordFraction = ((lookupMs - word.startMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
            val sungChars = completedChars + wordLen * wordFraction
            return LyricLineProgress(
                lineIndex = lineIndex,
                activeWordIndex = i,
                activeWordFraction = wordFraction,
                lineFraction = (sungChars / totalChars).coerceIn(0f, 1f),
                sungCharCount = sungChars,
                isWordByWord = true
            )
        }

        return LyricLineProgress(
            lineIndex = lineIndex,
            activeWordIndex = words.lastIndex,
            activeWordFraction = 1f,
            lineFraction = 1f,
            sungCharCount = totalChars.toFloat(),
            isWordByWord = true
        )
    }
}

/**
 * 根据当前播放时间定位应高亮的歌词行索引（纯函数，便于单测与跨端复用）。
 *
 * 显示定位统一使用 `播放进度 − 总偏移`，与点击歌词跳转共用 [LyricTimeline]。
 */
fun findActiveLyricIndex(
    lines: List<LyricLine>,
    positionMs: Long,
    offsetMs: Long = 0L
): Int {
    if (lines.isEmpty()) return -1
    val lookupPositionMs = LyricTimeline(offsetMs).lookupPositionMs(positionMs)
    if (lookupPositionMs < lines.first().timeMs) return -1
    var low = 0
    var high = lines.lastIndex
    var result = -1
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (lines[mid].timeMs <= lookupPositionMs) {
            result = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return result
}

/**
 * 用户点击某行歌词后的高亮接管区间（毫秒，闭区间）。
 *
 * 接管期间该行保持高亮，不再按播放位置推导；播放位置越过 [endMs] 或回退到 [startMs] 之前时接管结束。
 */
data class LyricHighlightPin(val index: Int, val startMs: Long, val endMs: Long) {

    /** 播放位置是否仍落在接管区间内。 */
    fun holdsAt(positionMs: Long): Boolean = positionMs in startMs..endMs
}

/**
 * 计算点击第 [index] 行后的高亮接管区间。
 */
fun lyricHighlightPin(
    lines: List<LyricLine>,
    index: Int,
    offsetMs: Long
): LyricHighlightPin? {
    val line = lines.getOrNull(index) ?: return null
    val startMs = LyricTimeline(offsetMs).seekPositionMs(line.timeMs)
    val nextLine = lines.getOrNull(index + 1)
    val endMs = if (nextLine == null) {
        Long.MAX_VALUE
    } else {
        startMs + (nextLine.timeMs - line.timeMs).coerceAtLeast(0L)
    }
    return LyricHighlightPin(index = index, startMs = startMs, endMs = endMs)
}
