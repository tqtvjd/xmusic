package com.xmusic.feature.search

import com.xmusic.core.model.MusicPlatform

/**
 * 搜索历史仓储：负责关键词去首尾空格、按「关键词 + 平台」去重、最近置顶与数量上限策略。
 *
 * 仅处理存储与提交时机，不参与历史列表展示与回填。
 */
class SearchHistoryStore(
    private val storage: SearchHistoryStorage,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES
) {
    /**
     * 读取历史记录（最近提交的在前）；持久化数据损坏或读取失败时回退空列表。
     */
    fun load(): List<SearchHistoryEntry> =
        runCatching { storage.load() }
            .getOrElse { emptyList() }
            .normalized()
            .take(maxEntries)

    /**
     * 记录一次已提交的查询并返回最新历史。
     *
     * 关键词去首尾空格后为空时不写入；与已有记录「关键词 + 平台」相同时去重并置顶。
     */
    fun record(keyword: String, platform: MusicPlatform?): List<SearchHistoryEntry> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return load()
        val updated = (listOf(SearchHistoryEntry(trimmed, platform)) + load())
            .normalized()
            .take(maxEntries)
        storage.save(updated)
        return updated
    }

    /** 同一关键词在不同平台的搜索记录相互独立。 */
    fun remove(entry: SearchHistoryEntry): List<SearchHistoryEntry> =
        load().filterNot { it == entry }.also(storage::save)

    /** 一键清空全部历史。 */
    fun clear() {
        storage.save(emptyList())
    }

    private fun List<SearchHistoryEntry>.normalized(): List<SearchHistoryEntry> =
        mapNotNull { entry ->
            val keyword = entry.keyword.trim()
            if (keyword.isEmpty()) null else entry.copy(keyword = keyword)
        }.distinctBy { entry ->
            "${entry.platform?.id ?: AGGREGATE_PLATFORM_KEY}\u0000${entry.keyword}"
        }

    companion object {
        /** 历史记录数量上限。 */
        const val DEFAULT_MAX_ENTRIES: Int = 20

        private const val AGGREGATE_PLATFORM_KEY = "aggregate"
    }
}
