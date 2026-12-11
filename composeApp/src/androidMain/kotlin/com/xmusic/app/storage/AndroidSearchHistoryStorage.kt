package com.xmusic.app.storage

import android.content.Context
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.MusicPlatform
import com.xmusic.feature.search.SearchHistoryEntry
import com.xmusic.feature.search.SearchHistoryStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Android 端搜索历史本地持久化实现（SharedPreferences + JSON）。
 *
 * 每条记录以 `[平台标识, 关键词]` 的字符串数组形式保存，聚合搜索的平台标识为空串。
 */
class AndroidSearchHistoryStorage(
    context: Context,
    private val logger: AppLogger
) : SearchHistoryStorage {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override fun load(): List<SearchHistoryEntry> {
        val raw = prefs.getString(KEY_SEARCH_HISTORY, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<List<String>>>(raw).mapNotNull(::decodeRecord)
        }.getOrElse { error ->
            logger.w(TAG, "读取搜索历史失败，回退空列表: ${error.message}")
            emptyList()
        }
    }

    override fun save(entries: List<SearchHistoryEntry>) {
        runCatching {
            prefs.edit()
                .putString(KEY_SEARCH_HISTORY, json.encodeToString(entries.map(::encodeRecord)))
                .apply()
        }.onFailure { error ->
            logger.e(TAG, "保存搜索历史失败", error)
        }
    }

    private fun encodeRecord(entry: SearchHistoryEntry): List<String> =
        listOf(entry.platform?.id.orEmpty(), entry.keyword)

    private fun decodeRecord(record: List<String>): SearchHistoryEntry? {
        if (record.size < 2) return null
        val keyword = record[1]
        if (keyword.isBlank()) return null
        val platformId = record[0]
        val platform = if (platformId.isBlank()) {
            null
        } else {
            MusicPlatform.fromId(platformId) ?: return null
        }
        return SearchHistoryEntry(keyword = keyword, platform = platform)
    }

    private companion object {
        const val TAG = "AndroidSearchHistory"
        const val PREFS_NAME = "xmusic_search_history"
        const val KEY_SEARCH_HISTORY = "search_history"
    }
}
