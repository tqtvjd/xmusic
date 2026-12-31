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
    val coverResolvedByRepository: Boolean = false,
    /** 上游提供的歌手边界及对应编号。旧缓存未存此字段时回退到文本。 */
    val artistRefs: List<ArtistRef> = emptyList()
) {
    // 保持已有序列化格式，业务层只读具名属性，不依赖扩展字段的存储键。
    private fun field(key: String): String? = extra[key]?.trim()?.ifEmpty { null }

    val albumId: String? get() = field(TrackMetadataKeys.ALBUM_ID)
    val audioId: String? get() = field(TrackMetadataKeys.AUDIO_ID)
    val songId: String? get() = field(TrackMetadataKeys.SONG_ID)
    val fileHash: String? get() = field(TrackMetadataKeys.HASH)
    val lyricUrl: String? get() = field(TrackMetadataKeys.LYRIC_URL)

    /** 缺失的中间编号保留原位，避免合唱歌手与编号错配。 */
    val artistIds: List<String?>
        get() = if (artistRefs.isNotEmpty()) artistRefs.map { it.id } else
            field(TrackMetadataKeys.ARTIST_IDS)?.split(',')?.map { it.trim().ifEmpty { null } }.orEmpty()
}
