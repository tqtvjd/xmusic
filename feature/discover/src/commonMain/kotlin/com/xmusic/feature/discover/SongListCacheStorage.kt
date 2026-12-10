package com.xmusic.feature.discover

import com.xmusic.core.model.SongListItem

/**
 * 歌单分类列表本地缓存持久化接口（按分类键存储）。
 */
interface SongListCacheStorage {
    fun load(key: String): List<SongListItem>
    fun save(key: String, items: List<SongListItem>)
}

/**
 * 默认空实现（用于单元测试或未接入持久化场景）。
 */
object NoOpSongListCacheStorage : SongListCacheStorage {
    override fun load(key: String): List<SongListItem> = emptyList()
    override fun save(key: String, items: List<SongListItem>) = Unit
}
