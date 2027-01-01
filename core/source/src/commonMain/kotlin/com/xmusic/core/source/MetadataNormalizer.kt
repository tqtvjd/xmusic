package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.ArtistRef
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.Track
import com.xmusic.core.model.TrackMetadataKeys

/** 仅处理在线元数据。平台适配器负责选取字段并明确单位，不按数值大小猜测单位。 */
object MetadataNormalizer {
    private val whitespace = Regex("""\s+""")
    private val artistSeparator = Regex("""\s+[/、]\s+|、""")
    private val standardKeys = setOf(
        TrackMetadataKeys.ALBUM_ID, TrackMetadataKeys.SONG_ID, TrackMetadataKeys.AUDIO_ID,
        TrackMetadataKeys.HASH, TrackMetadataKeys.LYRIC_URL, TrackMetadataKeys.ARTIST_IDS
    )

    internal fun secondsToMillis(seconds: Long): Long =
        if (seconds in 1L..(Long.MAX_VALUE / 1000L)) seconds * 1000L else 0L

    internal fun text(value: String): String = value.trim().replace(whitespace, " ")

    internal fun cover(value: String?): String? {
        val raw = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val url = if (raw.startsWith("//")) "https:$raw" else raw
        if (!url.startsWith("https://", true) && !url.startsWith("http://", true)) return null
        val host = url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#')
        if (host.isBlank() || host.any { it.isWhitespace() } || url.any { it.isISOControl() }) return null
        return url.replace(" ", "%20")
    }

    /** 网络响应与历史缓存使用同一套校验，保留有效记录的原始顺序。 */
    fun tracks(items: List<Track>, platform: MusicPlatform): List<Track> =
        items.mapNotNull { track(it, platform) }.distinctBy { it.id }

    internal fun <T> checkedParsedPage(
        rawCount: Int,
        parsedCount: Int,
        hasMore: Boolean,
        errorMessage: String,
        build: () -> T
    ): AppResult<T> =
        if (rawCount > 0 && parsedCount == 0 && !hasMore) {
            AppResult.Failure(AppError.ParseError(errorMessage))
        } else {
            AppResult.Success(build())
        }

    private fun SongListItem.validFor(platform: MusicPlatform) =
        this.platform == platform && id.isNotBlank() && name.isNotBlank()

    fun songLists(items: List<SongListItem>, platform: MusicPlatform): List<SongListItem> =
        items.mapNotNull { if (it.validFor(platform)) songList(it) else null }.distinctBy { it.id }

    /** 旧缓存允许同一歌单重复出现，但任何损坏或串平台记录仍使整批失效。 */
    fun cachedSongLists(items: List<SongListItem>, platform: MusicPlatform): List<SongListItem>? =
        items.map { if (it.validFor(platform)) songList(it) else return null }.distinctBy { it.id }

    internal fun track(value: Track, platform: MusicPlatform): Track? {
        if (value.platform != platform || value.id.isBlank() || value.songMid.isBlank() || value.name.isBlank()) {
            return null
        }
        val mid = value.songMid.trim()
        val id = value.id.trim()
        if (platform == MusicPlatform.LOCAL || id != "${platform.id}_$mid") return null
        if (platform == MusicPlatform.KG && value.fileHash?.equals(mid, ignoreCase = true) == false) return null
        val artists = value.artistRefs.mapNotNull {
            val name = text(it.name).ifBlank { return@mapNotNull null }
            ArtistRef(it.id?.trim()?.ifEmpty { null }, name)
        }
        return value.copy(
            id = id,
            songMid = mid,
            name = text(value.name),
            artistRefs = artists,
            artist = artists.joinToString(" / ") { it.name }.ifEmpty {
                text(value.artist).replace(artistSeparator, " / ")
            },
            album = text(value.album),
            durationMs = value.durationMs.coerceAtLeast(0L),
            coverUrl = cover(value.coverUrl),
            availableQualities = AudioQuality.entries.filter { it in value.availableQualities },
            extra = normalizeExtra(value, artists)
        )
    }

    private fun normalizeExtra(track: Track, artists: List<ArtistRef>): Map<String, String> {
        if (track.extra.isEmpty() && artists.isEmpty()) return track.extra
        return buildMap {
            val ids = if (artists.isEmpty()) track.artistIds else artists.map { it.id }
            if (ids.any { it != null }) put(TrackMetadataKeys.ARTIST_IDS, ids.joinToString(",") { it.orEmpty() })
            for ((key, raw) in track.extra) {
                if (key == TrackMetadataKeys.ARTIST_IDS) continue
                if (key !in standardKeys) {
                    put(key, raw)
                } else {
                    raw.trim().takeIf { it.isNotEmpty() }?.let { put(key, it) }
                }
            }
        }
    }

    internal fun songList(item: SongListItem): SongListItem = item.copy(
        id = item.id.trim(),
        name = text(item.name),
        author = text(item.author),
        description = item.description.trim(),
        coverUrl = cover(item.coverUrl),
        playCount = item.playCount.coerceAtLeast(0L),
        trackCount = item.trackCount.coerceAtLeast(0)
    )
}
