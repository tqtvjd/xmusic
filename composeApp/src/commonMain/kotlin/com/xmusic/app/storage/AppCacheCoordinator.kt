package com.xmusic.app.storage

import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track

/**
 * 本地缓存占用快照：区分受上限控制的音频流缓存与系统自动管理的图片/元数据缓存。
 */
data class CacheUsageSnapshot(
    val audioBytes: Long = 0L,
    val otherBytes: Long = 0L
) {
    /** 应用当前所有可清理缓存的总磁盘字节数。 */
    val totalBytes: Long
        get() = (audioBytes.coerceAtLeast(0L) + otherBytes.coerceAtLeast(0L))
}

/**
 * 应用级统一缓存门面：聚合音频缓存、图片磁盘缓存与歌词/封面元数据缓存的容量统计与一键清理。
 */
interface AppCacheCoordinator {
    /** 仅通过元数据适配器查询，不触发播放解析或音频加载。 */
    suspend fun findTrack(platform: MusicPlatform, songMid: String): Track?
    /** 统计应用当前所有可清理缓存的分类占用快照。 */
    suspend fun getCacheUsage(): CacheUsageSnapshot

    /** 统计应用当前所有可清理缓存的总磁盘字节数。 */
    suspend fun getTotalCacheSizeBytes(): Long = getCacheUsage().totalBytes

    /** 调整音频流缓存上限（即时触发 LRU 淘汰）。 */
    suspend fun updateMaxAudioCacheSizeBytes(maxBytes: Long)

    /** 一键清空音频缓存、图片缓存与歌词/封面元数据缓存。 */
    suspend fun clearAllCaches()
    suspend fun clearOtherCaches()
}
