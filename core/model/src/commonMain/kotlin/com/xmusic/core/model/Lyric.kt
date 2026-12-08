package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * 单行解析后的歌词。
 */
@Serializable
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val translation: String? = null
)

/**
 * 歌曲歌词集合模型。
 */
@Serializable
data class LyricData(
    val rawLrc: String,
    val lines: List<LyricLine> = emptyList(),
    val rawTranslationLrc: String? = null
)
