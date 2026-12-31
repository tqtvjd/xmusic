package com.xmusic.core.player

import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.Track
import com.xmusic.core.model.MusicPlatform
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** 本地完整缓存条目元数据（由底层缓存引擎原子持久化，用于快速命中、跨平台匹配与缓存管理）。 */
data class CachedAudioEntry(
    val track: Track,
    val quality: AudioQuality,
    val durationMs: Long?,
    val originTrackKeys: Set<String> = emptySet()
)

/** 管理页按需读取分片统计，播放路径无需遍历所有分片。 */
data class AudioCacheInventory(
    val entries: List<CachedFile> = emptyList(),
    val audioBytes: Long = 0,
    val incompleteBytes: Long = 0,
    val missing: List<MissingAudio> = emptyList(),
    val fragments: List<CachedFragment> = emptyList()
)

/** 未完整缓存的音频临时片段条目（已识别曲目、已缓存字节、总字节与最近访问时间）。 */
data class CachedFragment(
    val entry: CachedAudioEntry,
    val cachedBytes: Long,
    val totalBytes: Long?,
    val lastTouchMs: Long
)

/** 仅允许按本应用生成的规范键回填，不能从未知缓存键拼接任意请求。 */
data class MissingAudio(val platform: MusicPlatform, val songMid: String, val quality: AudioQuality) {
    val trackId = "${platform.id}_$songMid"
    internal val key = audioCacheKey(trackId, platform.id, quality.lxKey)

    fun matches(track: Track) = track.platform == platform && track.id == trackId &&
        track.songMid == songMid && track.name.isNotBlank()

    companion object {
        private val safeId = Regex("[A-Za-z0-9_-]{1,128}")

        internal fun parse(key: String): MissingAudio? {
            val platform = MusicPlatform.fromId(key.substringBefore('_')) ?: return null
            if (platform == MusicPlatform.LOCAL) return null
            val quality = AudioQuality.fromLxKey(key.substringAfterLast('_')) ?: return null
            val mid = key.substringBeforeLast('_').removePrefix("${platform.id}_${platform.id}_")
            if (!safeId.matches(mid)) return null
            return MissingAudio(platform, mid, quality).takeIf { it.key == key }
        }
    }
}

data class CachedFile(val entry: CachedAudioEntry, val bytes: Long, val lastTouchMs: Long)

/**
 * 跨平台本地音频缓存管理接口。
 */
interface AudioCacheManager {
    /** 用户删除歌曲或清空全部缓存后发射递增版本号，供播控层及时作废已预取的本地缓存计划。 */
    val clearEvents: Flow<Long> get() = emptyFlow()

    /** 完整音频落盘后通知可见的缓存列表刷新。 */
    val completedEvents: Flow<Unit> get() = emptyFlow()

    suspend fun inventory(knownTracks: List<Track> = emptyList()): AudioCacheInventory = AudioCacheInventory(audioBytes = getCacheSizeBytes())
    suspend fun clearIncomplete() {}
    suspend fun embeddedTrack(file: MissingAudio): Track? = null
    suspend fun restoreMetadata(file: MissingAudio, track: Track): Boolean = false

    suspend fun getCacheSizeBytes(): Long
    fun getMaxCacheSizeBytes(): Long
    suspend fun updateMaxCacheSizeBytes(maxBytes: Long)
    suspend fun clearCache()
    /** 检查指定音质是否有从文件开头到末尾的连续缓存。 */
    suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean

    /** 读取完整缓存的音频时长，未知时禁止按文件大小推断。 */
    suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String): Long? = null

    /** 移除指定曲目与音质的本地缓存（用于自愈清理老版本遗留的 30 秒试听脏缓存）。 */
    suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) {}

    /** 按平台、歌曲与音质批量删除，完成后一次性通知播控刷新预取。 */
    suspend fun deleteCachedSongs(entries: List<CachedAudioEntry>) {
        entries.forEach { evictTrackCache(it.track.id, it.track.platform.id, it.quality.lxKey) }
    }

    /** 记录缓存曲目元数据（实测时长、歌名/歌手/专辑及换源原曲归属），用于后续 O(1) 秒取与跨平台缓存匹配。 */
    suspend fun recordTrackMetadata(
        track: Track,
        qualityKey: String,
        durationMs: Long? = null,
        originTrack: Track? = null
    ) {}

    /** 列出当前所有完整缓存条目及其元数据。 */
    suspend fun listCompleteCachedEntries(): List<CachedAudioEntry> = emptyList()
}

/** 仅按平台和原始歌曲 ID 精确关联，不用歌名猜测旧文件归属。 */
internal class CacheTrackIndex(tracks: List<Track>) {
    private val known = buildMap<String, Track> {
        for (track in tracks) {
            if (track.id.isBlank() || track.name.isBlank() || track.platform == MusicPlatform.LOCAL) continue
            val key = "${track.platform.id}_${track.id}"
            if (get(key)?.coverUrl.isNullOrBlank()) put(key, track)
        }
    }

    fun resolve(key: String, stored: CachedAudioEntry?): CachedAudioEntry? {
        val quality = AudioQuality.fromLxKey(key.substringAfterLast('_')) ?: return null
        val candidate = known[key.substringBeforeLast('_')]
        val valid = stored?.takeIf { audioCacheKey(it.track.id, it.track.platform.id, it.quality.lxKey) == key }
        if (candidate == null || audioCacheKey(candidate.id, candidate.platform.id, quality.lxKey) != key) return valid
        return valid?.copy(track = candidate.copy(coverUrl = candidate.coverUrl ?: valid.track.coverUrl))
            ?: CachedAudioEntry(candidate, quality, null)
    }
}

/** 保留既有 Media3 缓存键，允许升级后继续使用完整的旧缓存。 */
internal fun audioCacheKey(trackId: String, platformId: String, qualityKey: String): String =
    "${platformId}_${trackId}_${qualityKey}"
