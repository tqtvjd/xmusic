package com.xmusic.feature.discover

import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.source.MetadataNormalizer
import com.xmusic.core.source.leaderboardCacheKey
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * 发现页首屏缓存条目：数据与写入时刻。
 */
data class DiscoverCacheEntry<T>(
    val items: List<T>,
    val savedAtEpochMs: Long
)

/** 旧缓存可能早于字段校验上线，若内容损坏则按未命中处理。 */
internal fun LeaderboardCacheStorage.loadBoard(key: String, platform: MusicPlatform) =
    loadEntry(key)?.validated { MetadataNormalizer.tracks(it, platform) }

internal fun SongListCacheStorage.loadLists(key: String, platform: MusicPlatform) =
    loadEntry(key)?.let { entry ->
        MetadataNormalizer.cachedSongLists(entry.items, platform)?.let { entry.copy(items = it) }
    }

private inline fun <T> DiscoverCacheEntry<T>.validated(normalize: (List<T>) -> List<T>): DiscoverCacheEntry<T>? {
    val valid = normalize(items)
    return if (valid.size == items.size) copy(items = valid) else null
}

/**
 * 发现页缓存索引项：查询键与序列化后的字节数。
 */
data class DiscoverCacheIndexEntry(
    val key: String,
    val sizeBytes: Long
)

/**
 * 发现页首屏缓存策略：新鲜期、容量上限与查询键规则。
 */
object DiscoverCachePolicy {
    /** 歌单广场首屏新鲜期：30 分钟。 */
    const val SONG_LIST_FRESHNESS_MS = 30 * 60 * 1000L

    /** 排行榜首屏新鲜期：60 分钟。 */
    const val LEADERBOARD_FRESHNESS_MS = 60 * 60 * 1000L

    /** 每类缓存最多保留的查询键数量。 */
    const val MAX_QUERY_KEYS = 32

    /** 每类缓存最多保留的序列化字节数（8 MiB）。 */
    const val MAX_SERIALIZED_BYTES = 8L * 1024 * 1024

    /** 歌单广场缓存键：平台 + 标签 + 排序。 */
    fun songListKey(platform: MusicPlatform, sortId: String, tagId: String?): String =
        "${platform.id}_${sortId}_${tagId.orEmpty()}"

    fun leaderboardKey(platform: MusicPlatform, bangId: String): String = leaderboardCacheKey(platform, bangId)

    /**
     * 判断条目是否仍处于新鲜期；系统时间回拨或负年龄视为过期。
     */
    fun isFresh(entry: DiscoverCacheEntry<*>, nowEpochMs: Long, freshnessMs: Long): Boolean {
        val age = nowEpochMs - entry.savedAtEpochMs
        return age >= 0L && age < freshnessMs
    }
}

/**
 * 当前墙钟时间（毫秒），供跨进程重启后的新鲜期判定。
 */
@OptIn(ExperimentalTime::class)
fun currentEpochMillis(): Long = Clock.System.now().toEpochMilliseconds()

/**
 * 发现页缓存 LRU 索引：维护查询键的最近使用顺序，并按 32 键 / 8 MiB 给出淘汰键。
 */
class DiscoverCacheIndex(
    private val maxKeys: Int = DiscoverCachePolicy.MAX_QUERY_KEYS,
    private val maxBytes: Long = DiscoverCachePolicy.MAX_SERIALIZED_BYTES
) {
    private val sizes = LinkedHashMap<String, Long>()

    fun restore(orderedEntries: List<DiscoverCacheIndexEntry>) {
        sizes.clear()
        orderedEntries.forEach { sizes[it.key] = it.sizeBytes.coerceAtLeast(0L) }
    }

    fun remove(key: String) {
        sizes.remove(key)
    }

    /**
     * 记录一次写入或命中访问（移到最近使用端），返回需要从存储中删除的键。
     */
    fun onAccess(key: String, sizeBytes: Long): List<String> {
        sizes.remove(key)
        sizes[key] = sizeBytes.coerceAtLeast(0L)
        return evictOverflow()
    }

    fun snapshot(): List<DiscoverCacheIndexEntry> =
        sizes.map { DiscoverCacheIndexEntry(it.key, it.value) }

    fun totalBytes(): Long = sizes.values.sum()

    private fun evictOverflow(): List<String> {
        val evicted = mutableListOf<String>()
        var total = totalBytes()
        val iterator = sizes.entries.iterator()
        while (iterator.hasNext() && (sizes.size > maxKeys || total > maxBytes)) {
            val entry = iterator.next()
            iterator.remove()
            evicted += entry.key
            total -= entry.value
        }
        return evicted
    }
}
