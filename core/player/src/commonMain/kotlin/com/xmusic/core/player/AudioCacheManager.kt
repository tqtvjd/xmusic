package com.xmusic.core.player

/**
 * 跨平台本地音频缓存管理接口。
 */
interface AudioCacheManager {
    suspend fun getCacheSizeBytes(): Long
    fun getMaxCacheSizeBytes(): Long
    suspend fun updateMaxCacheSizeBytes(maxBytes: Long)
    suspend fun clearCache()
    fun isTrackCached(trackId: String, platformId: String, qualityKey: String): Boolean
}
