package com.xmusic.feature.discover

import com.xmusic.core.model.SongListItem

/**
 * 歌单分类列表本地缓存持久化接口（按「平台 + 标签 + 排序」键存储首屏）。
 */
interface SongListCacheStorage {
    /**
     * 读取缓存条目（含写入时刻）。
     * 记录不存在或已损坏时返回 null，损坏记录由实现侧丢弃。
     */
    fun loadEntry(key: String): DiscoverCacheEntry<SongListItem>? =
        load(key).takeIf { it.isNotEmpty() }?.let { DiscoverCacheEntry(it, savedAtEpochMs = 0L) }

    /**
     * 写入首屏缓存条目；实现侧负责最近使用排序与容量淘汰。
     */
    fun saveEntry(key: String, items: List<SongListItem>, savedAtEpochMs: Long) = save(key, items)

    /**
     * 兼容旧实现：缺少写入时刻的读取无法判定新鲜期，默认按过期数据处理。
     */
    fun load(key: String): List<SongListItem> = emptyList()

    fun save(key: String, items: List<SongListItem>) = Unit
}

/**
 * 默认空实现（用于单元测试或未接入持久化场景）。
 */
object NoOpSongListCacheStorage : SongListCacheStorage {
    override fun load(key: String): List<SongListItem> = emptyList()
    override fun save(key: String, items: List<SongListItem>) = Unit
}
