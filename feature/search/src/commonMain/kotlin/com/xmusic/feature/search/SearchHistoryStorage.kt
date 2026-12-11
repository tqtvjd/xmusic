package com.xmusic.feature.search

import com.xmusic.core.model.MusicPlatform

/**
 * 单条搜索历史：去首尾空格后的关键词与提交时选中的平台。
 *
 * [platform] 为 `null` 表示提交时处于“聚合搜索”模式。
 */
data class SearchHistoryEntry(
    val keyword: String,
    val platform: MusicPlatform?
)

/**
 * 搜索历史本地持久化接口。
 *
 * 实现约定：读取失败或数据损坏时返回空列表，不得抛出异常；
 * 去重、数量上限与清空策略统一由 [SearchHistoryStore] 负责。
 */
interface SearchHistoryStorage {
    fun load(): List<SearchHistoryEntry>
    fun save(entries: List<SearchHistoryEntry>)
}

/**
 * 默认空实现（用于单元测试或未接入持久化场景）。
 */
object NoOpSearchHistoryStorage : SearchHistoryStorage {
    override fun load(): List<SearchHistoryEntry> = emptyList()
    override fun save(entries: List<SearchHistoryEntry>) = Unit
}
