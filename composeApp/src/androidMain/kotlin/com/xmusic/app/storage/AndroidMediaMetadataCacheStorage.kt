package com.xmusic.app.storage

import android.content.Context
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.OtherSourceMapping
import com.xmusic.core.source.TrackMetadataCacheEntry
import com.xmusic.core.source.TrackMetadataCacheStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/**
 * 基于应用私有缓存目录的媒体元数据（歌词/封面 URL）文件存储：
 * - 按桶分目录（`lyrics/`、`covers/`）独立单文件存储，彻底消除 `SharedPreferences` 单 XML 全量重写放大；
 * - 读取命中仅更新文件 `lastModified`，不再重写文件内容或扫描全量索引；
 * - 首次读取若未命中文件，只读回退旧版 `SharedPreferences` 并平滑迁移至新目录；
 * - 支持统一容量统计 [getCacheSizeBytes] 与一键清空 [clearAll]。
 */
class AndroidMediaMetadataCacheStorage(
    context: Context,
    private val logger: AppLogger
) : TrackMetadataCacheStorage {
    private val appContext = context.applicationContext
    private val rootDir = File(appContext.cacheDir, CACHE_DIR_NAME)
    private val legacyPrefs by lazy {
        appContext.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    private val lyrics = Bucket(
        dir = File(rootDir, "lyrics"),
        prefix = "lyric_",
        maxEntries = 200,
        valueSerializer = LyricData.serializer()
    ) {
        json.decodeFromString<LyricData>(it).takeIf { lyric -> lyric.lines.isNotEmpty() }
    }
    private val covers = Bucket(
        dir = File(rootDir, "covers"),
        prefix = "cover_",
        maxEntries = 400,
        valueSerializer = String.serializer()
    ) {
        it.trim().takeIf(String::isNotEmpty)
    }
    private val otherSources = Bucket(
        dir = File(rootDir, "other_sources"),
        prefix = "other_source_",
        maxEntries = 500,
        valueSerializer = OtherSourceMapping.serializer()
    ) { null }

    override suspend fun loadLyric(trackKey: String, nowEpochMs: Long) = load(lyrics, trackKey, nowEpochMs)

    override suspend fun saveLyric(trackKey: String, entry: TrackMetadataCacheEntry<LyricData>) =
        save(lyrics, trackKey, entry)

    override suspend fun loadCover(trackKey: String, nowEpochMs: Long) = load(covers, trackKey, nowEpochMs)

    override suspend fun saveCover(trackKey: String, entry: TrackMetadataCacheEntry<String>) =
        save(covers, trackKey, entry)

    override suspend fun loadOtherSources(trackKey: String, nowEpochMs: Long) =
        load(otherSources, trackKey, nowEpochMs)

    override suspend fun saveOtherSources(trackKey: String, entry: TrackMetadataCacheEntry<OtherSourceMapping>) =
        save(otherSources, trackKey, entry)

    override suspend fun removeOtherSources(trackKey: String) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                ensureActive()
                runCatching { otherSources.fileFor(trackKey).delete() }
            }
        }
    }

    /** 统计歌词与封面文件缓存的实际磁盘字节数。 */
    suspend fun getCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        mutex.withLock {
            directorySizeBytes(rootDir)
        }
    }

    /** 清空全部歌词/封面文件缓存及可能残留的旧版偏好缓存。 */
    suspend fun clearAll() = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching { rootDir.deleteRecursively() }
                .onFailure { logger.w(TAG, "清空媒体元数据缓存目录失败", it) }
            runCatching { legacyPrefs.edit().clear().apply() }
        }
    }

    private suspend fun <T : Any> load(bucket: Bucket<T>, trackKey: String, nowEpochMs: Long) =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val file = bucket.fileFor(trackKey)
                val fromFile = readEntryFile(file, bucket.serializer)
                if (fromFile != null) {
                    ensureActive()
                    // 仅刷新文件最后修改时间用于 LRU 淘汰，零内容重写。
                    runCatching { file.setLastModified(nowEpochMs) }
                    return@withLock fromFile.copy(accessedAtEpochMs = nowEpochMs)
                }
                val migrated = readLegacyEntry(bucket, trackKey) ?: return@withLock null
                ensureActive()
                val touched = migrated.copy(accessedAtEpochMs = nowEpochMs)
                writeEntryFile(bucket, trackKey, touched)
                removeLegacyEntry(bucket, trackKey)
                touched
            }
        }

    private suspend fun <T : Any> save(bucket: Bucket<T>, trackKey: String, entry: TrackMetadataCacheEntry<T>) {
        withContext(Dispatchers.IO) {
            mutex.withLock {
                ensureActive()
                writeEntryFile(bucket, trackKey, entry)
            }
        }
    }

    private fun <T : Any> readEntryFile(
        file: File,
        serializer: KSerializer<TrackMetadataCacheEntry<T>>
    ): TrackMetadataCacheEntry<T>? {
        if (!file.isFile) return null
        val result = runCatching { json.decodeFromString(serializer, file.readText()) }
        if (result.isFailure) {
            logger.w(TAG, "丢弃损坏的媒体元数据缓存文件: ${file.name}")
            runCatching { file.delete() }
        }
        return result.getOrNull()
    }

    private fun <T : Any> writeEntryFile(
        bucket: Bucket<T>,
        trackKey: String,
        entry: TrackMetadataCacheEntry<T>
    ) {
        val target = bucket.fileFor(trackKey)
        val temp = File(bucket.dir, "${target.name}.tmp")
        runCatching {
            if (!bucket.dir.exists()) bucket.dir.mkdirs()
            temp.writeText(json.encodeToString(bucket.serializer, entry))
            if (!temp.renameTo(target)) {
                target.writeText(temp.readText())
            }
            val accessedAt = entry.accessedAtEpochMs
            if (accessedAt != null && accessedAt > 0L) {
                runCatching { target.setLastModified(accessedAt) }
            }
            trimBucketIfNeeded(bucket, keepFile = target)
        }.onFailure { logger.w(TAG, "媒体元数据缓存写入失败", it) }
        if (temp.exists()) runCatching { temp.delete() }
    }

    private fun trimBucketIfNeeded(bucket: Bucket<*>, keepFile: File) {
        val files = bucket.dir.listFiles { file -> file.isFile && file.name.endsWith(".json") } ?: return
        val overflow = files.size - bucket.maxEntries
        if (overflow <= 0) return
        files.filterNot { it == keepFile }
            .sortedBy { it.lastModified() }
            .take(overflow)
            .forEach { runCatching { it.delete() } }
    }

    private fun <T : Any> readLegacyEntry(bucket: Bucket<T>, trackKey: String): TrackMetadataCacheEntry<T>? {
        val key = bucket.prefix + trackKey
        val legacyKey = bucket.legacyKey(trackKey)
        val rawCurrent = legacyPrefs.getString(key, null)
        if (rawCurrent != null) {
            val decoded = runCatching { json.decodeFromString(bucket.serializer, rawCurrent) }
            if (decoded.isSuccess) return decoded.getOrNull()
            logger.w(TAG, "丢弃损坏的旧版媒体元数据缓存: $key")
            legacyPrefs.edit().remove(key).apply()
        }
        return legacyKey?.let { oldKey ->
            val rawOld = legacyPrefs.getString(oldKey, null) ?: return@let null
            val decoded = runCatching {
                bucket.decodeLegacy(rawOld)?.let { TrackMetadataCacheEntry(it) }
            }
            if (decoded.isFailure) {
                logger.w(TAG, "丢弃损坏的旧版媒体元数据缓存: $oldKey")
                legacyPrefs.edit().remove(oldKey).apply()
            }
            decoded.getOrNull()
        }
    }

    private fun removeLegacyEntry(bucket: Bucket<*>, trackKey: String) {
        val key = bucket.prefix + trackKey
        val legacyKey = bucket.legacyKey(trackKey)
        if (!legacyPrefs.contains(key) && (legacyKey == null || !legacyPrefs.contains(legacyKey))) return
        legacyPrefs.edit()
            .remove(key)
            .apply { if (legacyKey != null) remove(legacyKey) }
            .apply()
    }

    private fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    private class Bucket<T : Any>(
        val dir: File,
        val prefix: String,
        val maxEntries: Int,
        valueSerializer: KSerializer<T>,
        val decodeLegacy: (String) -> T?
    ) {
        val serializer = TrackMetadataCacheEntry.serializer(valueSerializer)

        fun fileFor(trackKey: String): File = File(dir, "${sha256Hex(trackKey)}.json")

        fun legacyKey(key: String): String? {
            val platform = key.substringBefore(':')
            val id = key.substringAfter(':', missingDelimiterValue = "")
            return (prefix + id).takeIf { id.startsWith("${platform}_") }
        }
    }

    private companion object {
        const val TAG = "AndroidMediaMetadataCache"
        const val CACHE_DIR_NAME = "media_metadata_cache"
        const val LEGACY_PREFS_NAME = "xmusic_media_metadata_cache"

        fun sha256Hex(value: String): String {
            val bytes = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            return buildString(bytes.size * 2) {
                for (b in bytes) {
                    val v = b.toInt() and 0xFF
                    append(HEX_CHARS[v ushr 4])
                    append(HEX_CHARS[v and 0x0F])
                }
            }
        }

        const val HEX_CHARS = "0123456789abcdef"
    }
}
