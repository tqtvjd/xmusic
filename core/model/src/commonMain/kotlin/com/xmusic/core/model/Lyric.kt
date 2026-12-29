package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * 逐字/逐词元歌词时间片段（兼容 YRC / QRC / KRC 等卡拉 OK 逐字歌词）。
 */
@Serializable
data class LyricWord(
    /** 相对歌曲起点的绝对开始时间（毫秒）。 */
    val startMs: Long,
    /** 当前字/词元持续时长（毫秒）。 */
    val durationMs: Long,
    /** 当前字或英文词段文本。 */
    val text: String
) {
    /** 当前字/词元结束时间（毫秒）。 */
    val endMs: Long get() = startMs + durationMs.coerceAtLeast(0L)
}

/**
 * 单行解析后的歌词。
 *
 * 新增字段均提供默认值，保证与历史磁盘缓存 JSON 完全向后兼容。
 */
@Serializable
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val translation: String? = null,
    /** 行结束时间（毫秒）；逐字格式自带，普通 LRC 为 null（可由下一行时间推导）。 */
    val endTimeMs: Long? = null,
    /** 音译/罗马音文本（预留扩展）。 */
    val romaji: String? = null,
    /** 逐字时间轴列表；为空表示普通逐行 LRC，非空表示卡拉 OK 逐字歌词。 */
    val words: List<LyricWord> = emptyList()
) {
    /** 当前行是否包含逐字时间轴。 */
    val hasWordTimings: Boolean get() = words.isNotEmpty()
}

/**
 * 歌曲歌词集合模型。
 */
@Serializable
data class LyricData(
    val rawLrc: String,
    val lines: List<LyricLine> = emptyList(),
    val rawTranslationLrc: String? = null
) {
    /** 当前歌词是否包含逐字卡拉 OK 时间轴。 */
    val isWordByWord: Boolean get() = lines.any { it.hasWordTimings }
}

/**
 * 手动换歌词候选曲目（跨平台/同平台多版本搜索结果，预留供 UI 展示与点选）。
 */
@Serializable
data class LyricSearchCandidate(
    val track: Track,
    val score: Int,
    val matchLabel: String,
    val isWordByWord: Boolean? = null
)
