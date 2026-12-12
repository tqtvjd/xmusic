package com.xmusic.feature.player

import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.Track
import com.xmusic.core.source.metadataCacheKey
import kotlin.math.abs
import kotlin.math.floor

/** 用户级歌词偏移步进：0.5 秒。 */
const val LYRIC_OFFSET_STEP_MS: Long = 500L

/** 用户级歌词偏移上限：正向 +10 秒。 */
const val LYRIC_OFFSET_LIMIT_MS: Long = 10_000L

/**
 * 歌词偏移持久化键：与元数据缓存键共用同一份实现，避免以后增加维度时静默错位。
 */
fun Track.lyricOffsetKey(): String = metadataCacheKey()

/**
 * 将任意毫秒值吸附到 0.5 秒步进并钳制到 ±10 秒。
 *
 * 舍入对正负对称（半值远离 0）：`+750 → +1000`、`-750 → -1000`。
 * 正负语义：正值表示歌词整体延后，负值表示提前；负方向与正方向同为 ±10 秒自由可调，
 * 不再按首行时间收紧，避免首行落在 0 秒的曲目完全无法提前。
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
 * 歌词时间轴换算器：显示定位与点击跳转必须共用同一份偏移换算，
 * 避免出现「歌词显示对齐了、点击却跳错位置」。
 *
 * 解析后的 [com.xmusic.core.model.LyricLine.timeMs] 已包含 LRC `[offset]`，
 * 因此这里叠加的是用户偏移，等价于「行时间戳 + LRC offset + 用户偏移」。
 */
class LyricTimeline(val offsetMs: Long) {

    /** 显示定位：用播放进度减去总偏移，得到用于查找歌词的时间轴位置；与跳转对称钳制到 0。 */
    fun lookupPositionMs(playbackPositionMs: Long): Long =
        (playbackPositionMs - offsetMs).coerceAtLeast(0L)

    /** 点击第 i 行：跳转到该行时间戳加上总偏移；播放位置不能为负，同样钳制到 0。 */
    fun seekPositionMs(lineTimeMs: Long): Long = (lineTimeMs + offsetMs).coerceAtLeast(0L)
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
 *
 * 起点与点击跳转位置一致（行时间戳 + 总偏移，钳到 0）；
 * 终点取「起点 + 当前行到下一行的时间间隔」，而不是直接换算下一行时间，
 * 这样偏移被钳到 0 时（例如首行 1.0s、偏移 −10s）接管不会立刻失效，
 * 被点的行仍能正确高亮。末行没有下一行，接管持续到切歌或再次点击。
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
