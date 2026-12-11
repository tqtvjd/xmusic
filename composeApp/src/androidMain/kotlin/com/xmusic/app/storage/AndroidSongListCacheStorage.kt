package com.xmusic.app.storage

import android.content.Context
import android.content.SharedPreferences
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.SongListItem
import com.xmusic.feature.discover.DiscoverCacheEntry
import com.xmusic.feature.discover.DiscoverCacheIndex
import com.xmusic.feature.discover.DiscoverCacheIndexEntry
import com.xmusic.feature.discover.SongListCacheStorage
import com.xmusic.feature.discover.currentEpochMillis
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Android 端歌单分类列表本地缓存持久化实现（SharedPreferences + JSON）。
 * 条目附带写入时刻，索引按最近使用排序并限制 32 键 / 8 MiB，损坏记录直接丢弃。
 */
class AndroidSongListCacheStorage(
    context: Context,
    private val logger: AppLogger
) : SongListCacheStorage {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val index = DiscoverCacheIndex()

    init {
        restoreIndex()
    }

    override fun loadEntry(key: String): DiscoverCacheEntry<SongListItem>? {
        val raw = prefs.getString(key, null) ?: return null
        val entry = decodeEntry(raw)
        if (entry == null) {
            logger.w(TAG, "丢弃损坏的歌单缓存 ($key)")
            dropEntry(key)
            return null
        }
        touch(key, raw.utf8Size())
        return entry
    }

    override fun saveEntry(key: String, items: List<SongListItem>, savedAtEpochMs: Long) {
        runCatching {
            val raw = buildJsonObject {
                put("savedAt", JsonPrimitive(savedAtEpochMs))
                put("items", json.encodeToJsonElement(items))
            }.toString()
            val evicted = index.onAccess(key, raw.utf8Size())
            val editor = prefs.edit().putString(key, raw)
            evicted.forEach { editor.remove(it) }
            writeIndex(editor)
            editor.apply()
        }.onFailure { error ->
            logger.e(TAG, "保存歌单缓存失败 ($key)", error)
        }
    }

    override fun load(key: String): List<SongListItem> = loadEntry(key)?.items.orEmpty()

    override fun save(key: String, items: List<SongListItem>) = saveEntry(key, items, currentEpochMillis())

    /**
     * 读取条目：新格式为 {savedAt, items}；旧版本仅保存列表，按过期数据迁移。
     */
    private fun decodeEntry(raw: String): DiscoverCacheEntry<SongListItem>? {
        val element = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: return null
        if (element is JsonArray) {
            return runCatching {
                DiscoverCacheEntry(json.decodeFromJsonElement<List<SongListItem>>(element), 0L)
            }.getOrNull()
        }
        val obj = element as? JsonObject ?: return null
        val savedAt = runCatching { obj["savedAt"]?.jsonPrimitive?.longOrNull }.getOrNull() ?: return null
        val itemsElement = obj["items"] ?: return null
        val items = runCatching {
            json.decodeFromJsonElement<List<SongListItem>>(itemsElement)
        }.getOrNull() ?: return null
        return DiscoverCacheEntry(items, savedAt)
    }

    private fun touch(key: String, sizeBytes: Long) {
        val evicted = index.onAccess(key, sizeBytes)
        val editor = prefs.edit()
        evicted.forEach { editor.remove(it) }
        writeIndex(editor)
        editor.apply()
    }

    private fun dropEntry(key: String) {
        index.remove(key)
        val editor = prefs.edit().remove(key)
        writeIndex(editor)
        editor.apply()
    }

    private fun restoreIndex() {
        val raw = prefs.getString(INDEX_KEY, null) ?: return
        val array = runCatching { json.parseToJsonElement(raw) as? JsonArray }.getOrNull() ?: return
        val entries = array.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val key = runCatching { obj["key"]?.jsonPrimitive?.content }.getOrNull()
                ?: return@mapNotNull null
            val size = runCatching { obj["size"]?.jsonPrimitive?.longOrNull }.getOrNull()
                ?: return@mapNotNull null
            if (!prefs.contains(key)) return@mapNotNull null
            DiscoverCacheIndexEntry(key, size)
        }
        index.restore(entries)
    }

    private fun writeIndex(editor: SharedPreferences.Editor) {
        val array = buildJsonArray {
            index.snapshot().forEach { entry ->
                add(buildJsonObject {
                    put("key", JsonPrimitive(entry.key))
                    put("size", JsonPrimitive(entry.sizeBytes))
                })
            }
        }
        editor.putString(INDEX_KEY, array.toString())
    }

    private fun String.utf8Size(): Long = toByteArray(Charsets.UTF_8).size.toLong()

    private companion object {
        const val TAG = "AndroidSongListCache"
        const val PREFS_NAME = "xmusic_songlist_cache"
        const val INDEX_KEY = "__cache_index__"
    }
}
