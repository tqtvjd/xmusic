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

    /** 读取完整缓存的音频时长，未知时禁止按文件大小推断。 */
    suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String): Long? = null

    /** 读取指定缓存条目的完整字节大小（未知时返回 null），用于零网络识别疑似 30 秒试听脏缓存。 */
    suspend fun getCachedContentLength(trackId: String, platformId: String, qualityKey: String): Long? = null

    /** 移除指定曲目与音质的本地缓存（用于自愈清理老版本遗留的 30 秒试听脏缓存）。 */
    suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) {}
}

/** 保留既有 Media3 缓存键，允许升级后继续使用完整的旧缓存。 */
internal fun audioCacheKey(trackId: String, platformId: String, qualityKey: String): String =
    "${platformId}_${trackId}_${qualityKey}"
