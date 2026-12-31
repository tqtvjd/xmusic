package com.xmusic.feature.mine

import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.PlaybackPreferences
import com.xmusic.core.model.Track
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.time.Clock

data class CachedSong(val track: Track, val quality: AudioQuality, val bytes: Long, val touchedMs: Long) {
    val key = "${track.platform.id}:${track.id}:${quality.lxKey}"
}

data class CachedFragmentItem(
    val track: Track,
    val quality: AudioQuality,
    val cachedBytes: Long,
    val totalBytes: Long?,
    val touchedMs: Long
) {
    val key = "${track.platform.id}:${track.id}:${quality.lxKey}"
    val progressPercent: Int? = totalBytes?.takeIf { it > 0L }?.let { total ->
        if (cachedBytes <= 0L) 0
        else ((cachedBytes.toDouble() / total.toDouble()) * 100.0).roundToInt().coerceIn(1, 99)
    }
}

data class CachedAudioState(
    val songs: List<CachedSong> = emptyList(),
    val audioBytes: Long = 0,
    val fragmentBytes: Long = 0,
    val otherBytes: Long = 0,
    val loading: Boolean = true,
    val failed: Boolean = false,
    val busy: Boolean = false,
    val fragments: List<CachedFragmentItem> = emptyList()
) {
    val completeBytes = songs.sumOf { it.bytes }
    val unidentifiedBytes = (audioBytes - fragmentBytes - completeBytes).coerceAtLeast(0L)
    val unidentifiedFragmentBytes = (fragmentBytes - fragments.sumOf { it.cachedBytes }).coerceAtLeast(0L)
    fun subtitle(limit: Long) = when {
        limit == PlaybackPreferences.CACHE_DISABLED -> "音频缓存已关闭"
        failed -> "缓存索引读取失败"
        loading -> "加载中"
        songs.isEmpty() -> "暂无已缓存歌曲"
        else -> "${songs.size} 首 · ${cacheSize(completeBytes)}"
    }
}

internal fun cacheSize(bytes: Long): String {
    if (bytes in 1..52428L) return "<0.1 MB"
    val unit = if (bytes >= 1073741824L) 1024L else 1L
    val tenths = (bytes / (1048576.0 * unit) * 10).roundToLong()
    val number = if (tenths % 10 == 0L) (tenths / 10).toString() else (tenths / 10.0).toString()
    return number + if (unit == 1L) " MB" else " GB"
}

internal enum class CacheFilter(val label: String) {
    ALL("全部"), LOSSLESS("无损"), HIGH("高品质"), STANDARD("标准");

    fun matches(quality: AudioQuality) = when (this) {
        ALL -> true
        LOSSLESS -> quality.isLossless
        HIGH -> quality == AudioQuality.HIGH_320K
        STANDARD -> quality == AudioQuality.STANDARD_128K
    }
}

internal enum class CacheSort(val label: String) {
    RECENT("最近播放"), SIZE("体积最大"), QUALITY("音质最高"), NAME("歌名 A–Z")
}

internal fun List<CachedSong>.sortedCache(sort: CacheSort): List<CachedSong> = when (sort) {
    CacheSort.RECENT -> sortedByDescending { it.touchedMs }
    CacheSort.SIZE -> sortedByDescending { it.bytes }
    CacheSort.QUALITY -> sortedWith(compareByDescending<CachedSong> { it.quality }.thenByDescending { it.bytes })
    CacheSort.NAME -> {
        val key = createFavoriteTextSortKeyFactory()
        map { key(it.track.name) to it }.sortedBy { it.first }.map { it.second }
    }
}

internal fun qualityBadgeLabel(quality: AudioQuality): String = when (quality) {
    AudioQuality.FLAC_24BIT -> "Hi-Res"
    AudioQuality.FLAC -> "FLAC"
    else -> quality.lxKey
}

internal fun relativeTouchLabel(touchedMs: Long): String {
    if (touchedMs <= 0L) return ""
    val elapsed = (Clock.System.now().toEpochMilliseconds() - touchedMs) / 60000
    return when {
        elapsed < 1 -> "刚刚"
        elapsed < 60 -> "$elapsed 分钟前"
        elapsed < 1440 -> "${elapsed / 60} 小时前"
        else -> "${elapsed / 1440} 天前"
    }
}

internal fun List<CachedSong>.matchingSongs(query: String, filter: CacheFilter): List<CachedSong> {
    val term = query.trim()
    if (term.isEmpty() && filter == CacheFilter.ALL) return this
    return filter { song ->
        val track = song.track
        filter.matches(song.quality) && (term.isEmpty() || track.name.contains(term, true) ||
            track.artist.contains(term, true) || track.album.contains(term, true))
    }
}

