package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * 统一歌曲领域模型。
 */
@Serializable
data class Track(
    val id: String,
    val songMid: String,
    val name: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val coverUrl: String? = null,
    val platform: MusicPlatform,
    val availableQualities: List<AudioQuality> = emptyList(),
    val extra: Map<String, String> = emptyMap(),
    val coverResolvedByRepository: Boolean = false
)
