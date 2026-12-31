package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * [Track.extra] 中的标准曲目扩展键。
 */
object TrackMetadataKeys {
    const val ARTIST_IDS = "artistIds"
    const val ALBUM_ID = "albumId"
    const val AUDIO_ID = "audioId"
    const val SONG_ID = "songId"
    const val HASH = "hash"
    const val LYRIC_URL = "lyricUrl"
}

/**
 * 曲目关联的歌手引用（用于多歌手选择与详情跳转）。
 */
@Serializable
data class ArtistRef(
    val id: String? = null,
    val name: String
)

/**
 * 歌手详情页中的专辑摘要条目。
 */
@Serializable
data class ArtistAlbumItem(
    val id: String,
    val name: String,
    val artist: String = "",
    val coverUrl: String? = null,
    val releaseDate: String = "",
    val trackCount: Int = 0,
    val platform: MusicPlatform
)

/**
 * 歌手详情领域模型（支持原生接口或降级检索聚合结果）。
 */
@Serializable
data class ArtistDetail(
    val id: String,
    val name: String,
    val alias: String = "",
    val avatarUrl: String? = null,
    val platform: MusicPlatform,
    val songCount: Int = 0,
    val albumCount: Int = 0,
    val bio: String = "",
    val hotTracks: List<Track> = emptyList(),
    val albums: List<ArtistAlbumItem> = emptyList(),
    val isFallbackSearch: Boolean = false
)

/**
 * 专辑详情领域模型（支持原生接口或降级检索聚合结果）。
 */
@Serializable
data class AlbumDetail(
    val id: String,
    val name: String,
    val artist: String = "",
    val artistIds: List<String> = emptyList(),
    val coverUrl: String? = null,
    val platform: MusicPlatform,
    val releaseDate: String = "",
    val company: String = "",
    val bio: String = "",
    val tracks: List<Track> = emptyList(),
    val isFallbackSearch: Boolean = false
)

private val ARTIST_SPLIT_REGEX = Regex("""\s+/\s+|、|\s*[,＆&]\s+""")

/**
 * 将 [Track.artist] 拆分为去重后的 [ArtistRef] 列表，并按位置对齐 [TrackMetadataKeys.ARTIST_IDS]。
 */
fun parseTrackArtistRefs(track: Track): List<ArtistRef> {
    if (track.artistRefs.isNotEmpty()) {
        return track.artistRefs.distinctBy { it.id to it.name.lowercase() }
    }
    val rawIds = track.artistIds
    val rawNames = track.artist
        .split(ARTIST_SPLIT_REGEX)
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    if (rawNames.isEmpty()) return emptyList()
    val seen = LinkedHashSet<String>(rawNames.size)
    val refs = ArrayList<ArtistRef>(rawNames.size)
    rawNames.forEachIndexed { index, name ->
        val key = name.lowercase()
        if (seen.add(key)) {
            refs += ArtistRef(
                id = rawIds.getOrNull(index),
                name = name
            )
        }
    }
    return refs
}
