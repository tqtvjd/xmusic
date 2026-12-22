package com.xmusic.app.storage

/**
 * 应用级统一缓存门面：聚合音频缓存、图片磁盘缓存与歌词/封面元数据缓存的容量统计与一键清理。
 */
interface AppCacheCoordinator {
    /** 统计应用当前所有可清理缓存的总磁盘字节数。 */
    suspend fun getTotalCacheSizeBytes(): Long

    /** 调整音频流缓存上限（即时触发 LRU 淘汰）。 */
    suspend fun updateMaxAudioCacheSizeBytes(maxBytes: Long)

    /** 一键清空音频缓存、图片缓存与歌词/封面元数据缓存。 */
    suspend fun clearAllCaches()
}
