package com.xmusic.core.player

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * 跨平台本地音频缓存管理接口。
 */
interface AudioCacheManager {
    /** 每次清空全部缓存后发射递增版本号，供播控层及时作废已预取的本地缓存计划。 */
    val clearEvents: Flow<Long> get() = emptyFlow()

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
}

/** 保留既有 Media3 缓存键，允许升级后继续使用完整的旧缓存。 */
internal fun audioCacheKey(trackId: String, platformId: String, qualityKey: String): String =
    "${platformId}_${trackId}_${qualityKey}"
