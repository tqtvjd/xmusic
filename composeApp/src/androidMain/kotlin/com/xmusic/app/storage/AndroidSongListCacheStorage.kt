package com.xmusic.app.storage

import android.content.Context
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.SongListItem
import com.xmusic.feature.discover.SongListCacheStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Android 端歌单分类列表本地缓存持久化实现（SharedPreferences + JSON）。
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

    override fun load(key: String): List<SongListItem> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<SongListItem>>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取歌单缓存失败 ($key): ${error.message}")
            emptyList()
        }
    }

    override fun save(key: String, items: List<SongListItem>) {
        runCatching {
            prefs.edit()
                .putString(key, json.encodeToString(items))
                .apply()
        }.onFailure { error ->
            logger.e(TAG, "保存歌单缓存失败 ($key)", error)
        }
    }

    private companion object {
        const val TAG = "AndroidSongListCache"
        const val PREFS_NAME = "xmusic_songlist_cache"
    }
}
