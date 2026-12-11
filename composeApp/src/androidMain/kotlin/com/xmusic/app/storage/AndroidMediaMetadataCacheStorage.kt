package com.xmusic.app.storage

import android.content.Context
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.LyricData
import com.xmusic.core.source.TrackMetadataCacheStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Android 端歌词与封面缓存持久化实现（SharedPreferences + JSON，按最近使用淘汰）。
 */
class AndroidMediaMetadataCacheStorage(
    context: Context,
    private val logger: AppLogger
) : TrackMetadataCacheStorage {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override fun loadLyric(trackKey: String): LyricData? {
        val raw = prefs.getString(LYRIC_PREFIX + trackKey, null) ?: return null
        return runCatching {
            json.decodeFromString<LyricData>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取歌词缓存失败 ($trackKey): ${error.message}")
            null
        }
    }

    override fun saveLyric(trackKey: String, lyric: LyricData) {
        writeEntry(
            prefix = LYRIC_PREFIX,
            trackKey = trackKey,
            value = json.encodeToString(lyric),
            indexKey = LYRIC_INDEX,
            maxEntries = MAX_LYRIC_ENTRIES
        )
    }

    override fun loadCover(trackKey: String): String? =
        prefs.getString(COVER_PREFIX + trackKey, null)

    override fun saveCover(trackKey: String, url: String) {
        writeEntry(
            prefix = COVER_PREFIX,
            trackKey = trackKey,
            value = url,
            indexKey = COVER_INDEX,
            maxEntries = MAX_COVER_ENTRIES
        )
    }

    private fun writeEntry(
        prefix: String,
        trackKey: String,
        value: String,
        indexKey: String,
        maxEntries: Int
    ) {
        runCatching {
            val entryKey = prefix + trackKey
            val index = loadIndex(indexKey).filterNot { it == entryKey } + entryKey
            val overflow = (index.size - maxEntries).coerceAtLeast(0)
            val retained = if (overflow > 0) index.drop(overflow) else index
            val editor = prefs.edit().putString(entryKey, value)
            index.take(overflow).forEach { editor.remove(it) }
            editor.putString(indexKey, json.encodeToString(retained))
            editor.apply()
        }.onFailure { error ->
            logger.e(TAG, "保存媒体元数据缓存失败 ($trackKey)", error)
        }
    }

    private fun loadIndex(indexKey: String): List<String> {
        val raw = prefs.getString(indexKey, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<String>>(raw)
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val TAG = "AndroidMediaMetadataCache"
        const val PREFS_NAME = "xmusic_media_metadata_cache"
        const val LYRIC_PREFIX = "lyric_"
        const val COVER_PREFIX = "cover_"
        const val LYRIC_INDEX = "lyric_index"
        const val COVER_INDEX = "cover_index"
        const val MAX_LYRIC_ENTRIES = 200
        const val MAX_COVER_ENTRIES = 400
    }
}
