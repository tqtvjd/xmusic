package com.xmusic.core.model

/**
 * 跨平台换源候选曲目。
 */
data class SwitchSourceCandidate(
    val track: Track,
    val score: Int,
    val matchLabel: String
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
