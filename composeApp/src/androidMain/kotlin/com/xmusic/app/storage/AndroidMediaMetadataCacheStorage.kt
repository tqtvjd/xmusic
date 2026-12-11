package com.xmusic.app.storage

import android.content.Context
import android.content.SharedPreferences
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.LyricData
import com.xmusic.core.source.TrackMetadataCacheEntry
import com.xmusic.core.source.TrackMetadataCacheStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 复用旧偏好文件，按访问顺序淘汰，旧条目首次读取时迁移。 */
class AndroidMediaMetadataCacheStorage(
    context: Context,
    private val logger: AppLogger
) : TrackMetadataCacheStorage {
    private val prefs = context.getSharedPreferences("xmusic_media_metadata_cache", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    private val lyrics = Bucket("lyric_", 200, LyricData.serializer()) {
        json.decodeFromString<LyricData>(it).takeIf { lyric -> lyric.lines.isNotEmpty() }
    }
    private val covers = Bucket("cover_", 400, String.serializer()) {
        it.trim().takeIf(String::isNotEmpty)
    }

    override suspend fun loadLyric(trackKey: String, nowEpochMs: Long) = load(lyrics, trackKey, nowEpochMs)

    override suspend fun saveLyric(trackKey: String, entry: TrackMetadataCacheEntry<LyricData>) =
        save(lyrics, trackKey, entry)

    override suspend fun loadCover(trackKey: String, nowEpochMs: Long) = load(covers, trackKey, nowEpochMs)

    override suspend fun saveCover(trackKey: String, entry: TrackMetadataCacheEntry<String>) =
        save(covers, trackKey, entry)

    private suspend fun <T : Any> load(bucket: Bucket<T>, trackKey: String, nowEpochMs: Long) =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val key = bucket.prefix + trackKey
                val legacyKey = bucket.legacyKey(trackKey)
                val current = readEntry(key) { json.decodeFromString(bucket.serializer, it) }
                val entry = current ?: legacyKey?.let { oldKey ->
                    readEntry(oldKey) { raw -> bucket.decodeLegacy(raw)?.let { TrackMetadataCacheEntry(it) } }
                } ?: return@withLock null
                ensureActive()
                val touched = entry.copy(accessedAtEpochMs = nowEpochMs)
                persist(bucket, key, touched, legacyKey)
                touched
            }
        }

    private suspend fun <T : Any> save(bucket: Bucket<T>, trackKey: String, entry: TrackMetadataCacheEntry<T>) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                ensureActive()
                persist(bucket, bucket.prefix + trackKey, entry, bucket.legacyKey(trackKey))
            }
        }
    }

    private fun <T> readEntry(key: String, decode: (String) -> T?): T? {
        val result = runCatching { prefs.getString(key, null)?.let(decode) }
        if (result.isFailure) {
            logger.w(TAG, "丢弃损坏的媒体元数据缓存")
            prefs.edit().remove(key).apply()
        }
        return result.getOrNull()
    }

    private fun <T : Any> persist(
        bucket: Bucket<T>,
        key: String,
        entry: TrackMetadataCacheEntry<T>,
        legacyKey: String?
    ) {
        runCatching {
            val stored = prefs.all
            val existing = (stored[bucket.indexKey] as? String)?.let {
                runCatching { json.decodeFromString<List<String>>(it) }.getOrNull()
            }.orEmpty()
            val keys = stored.keys.filter { it != bucket.indexKey && it.startsWith(bucket.prefix) }.toSet()
            val indexed = existing.filter { it in keys }.distinct()
            val ranked = (keys - indexed.toSet()).toList() + indexed
            val next = ranked.filterNot { it == key || it == legacyKey } + key
            val overflow = (next.size - bucket.maxEntries).coerceAtLeast(0)
            prefs.edit()
                .removeEntry(legacyKey)
                .putString(key, json.encodeToString(bucket.serializer, entry))
                .apply {
                    next.take(overflow).forEach(::remove)
                    putString(bucket.indexKey, json.encodeToString(next.drop(overflow)))
                }
                .apply()
        }.onFailure { logger.w(TAG, "媒体元数据缓存写入失败") }
    }

    private fun SharedPreferences.Editor.removeEntry(key: String?): SharedPreferences.Editor =
        if (key == null) this else remove(key)

    private class Bucket<T : Any>(
        val prefix: String,
        val maxEntries: Int,
        valueSerializer: KSerializer<T>,
        val decodeLegacy: (String) -> T?
    ) {
        val indexKey = prefix + "index"
        val serializer = TrackMetadataCacheEntry.serializer(valueSerializer)

        fun legacyKey(key: String): String? {
            val platform = key.substringBefore(':')
            val id = key.substringAfter(':', missingDelimiterValue = "")
            return (prefix + id).takeIf { id.startsWith("${platform}_") }
        }
    }

    private companion object {
        const val TAG = "AndroidMediaMetadataCache"
    }
}
