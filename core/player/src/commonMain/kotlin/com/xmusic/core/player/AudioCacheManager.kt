package com.xmusic.core.player

/**
 * 跨平台本地音频缓存管理接口。
 */
interface AudioCacheManager {
    suspend fun getCacheSizeBytes(): Long
    fun getMaxCacheSizeBytes(): Long
    suspend fun updateMaxCacheSizeBytes(maxBytes: Long)
    suspend fun clearCache()
    /** 检查指定音质是否有从文件开头到末尾的连续缓存。 */
    suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean
}

/** 保留既有 Media3 缓存键，允许升级后继续使用完整的旧缓存。 */
internal fun audioCacheKey(trackId: String, platformId: String, qualityKey: String): String =
    "${platformId}_${trackId}_${qualityKey}"
