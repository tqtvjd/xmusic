package com.xmusic.feature.discover

import com.xmusic.core.model.Track

/**
 * 排行榜曲目列表本地缓存持久化接口（按「平台 + 榜单分类」键存储）。
 */
interface LeaderboardCacheStorage {
    fun load(key: String): List<Track>
    fun save(key: String, tracks: List<Track>)
}

/**
 * 默认空实现（用于单元测试或未接入持久化场景）。
 */
object NoOpLeaderboardCacheStorage : LeaderboardCacheStorage {
    override fun load(key: String): List<Track> = emptyList()
    override fun save(key: String, tracks: List<Track>) = Unit
}
