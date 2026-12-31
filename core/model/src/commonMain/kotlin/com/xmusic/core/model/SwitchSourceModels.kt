package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * 跨平台换源候选曲目。
 */
@Serializable
data class SwitchSourceCandidate(
    val track: Track,
    val score: Int,
    val matchLabel: String
)

/**
 * 跨平台异源映射缓存条目：记录已搜索过的平台、候选列表及最近优选/手动指定的替代源。
 */
@Serializable
data class OtherSourceMapping(
    val candidates: List<SwitchSourceCandidate> = emptyList(),
    val searchedPlatformIds: Set<String> = emptySet(),
    val preferred: Track? = null,
    val isManualPreferred: Boolean = false
)

/**
 * 外部平台歌单链接或 ID 的解析结果。
 */
data class ExternalPlaylistLink(
    val platform: MusicPlatform?,
    val listId: String?,
    val extractedUrl: String? = null,
    val isRawId: Boolean = false,
    val needsRedirectResolve: Boolean = false
)

/**
 * 已解析待确认导入的外部平台歌单快照。
 */
data class ImportedExternalPlaylist(
    val platform: MusicPlatform,
    val listId: String,
    val name: String,
    val author: String = "",
    val coverUrl: String? = null,
    val tracks: List<Track> = emptyList(),
    val totalCount: Int = tracks.size,
    val truncated: Boolean = false
)
