package com.xmusic.core.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSink
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.SimpleCache
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackPreferences
import com.xmusic.core.model.Track
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.io.File
import java.io.IOException
import java.util.TreeSet
import java.util.concurrent.atomic.AtomicLong

/**
 * Android 端基于 Media3 SimpleCache 的本地音频缓存管理器：
 * 支持动态调整最大缓存容量（即时生效 LRU 淘汰）、关闭写入与一键清空。
 */
@OptIn(UnstableApi::class)
class AndroidAudioCacheManager private constructor(
    context: Context,
    initialMaxBytes: Long?
) : AudioCacheManager {

    private val appContext = context.applicationContext
    // 服务可能先启动。宿主提供保存的档位前，初始化缓存时暂不淘汰旧文件。
    private val maxBytesRef = AtomicLong(initialMaxBytes ?: PlaybackPreferences.CACHE_UNLIMITED)
    private val evictor = DynamicLruCacheEvictor(maxBytesRef)
    private val cacheDir = File(appContext.cacheDir, "audio_cache")
    private val databaseProvider = StandaloneDatabaseProvider(appContext)
    private val simpleCache: SimpleCache = SimpleCache(cacheDir, evictor, databaseProvider)
    // 原生元数据调用可能不响应中断。使用有界守护线程池，避免底层卡死时任务无限堆积。
    private val metadataReaders = ThreadPoolExecutor(
        2,
        2,
        0L,
        TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(4),
        { task -> Thread(task, "xmusic-cache-duration").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy()
    )
    private val completed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    override val completedEvents: Flow<Unit> = completed.asSharedFlow()
    private val cacheWrites = AudioCacheWritePolicy(simpleCache, maxBytesRef) { completed.tryEmit(Unit) }
    private val writeTracker = ActiveCacheWriteTracker()
    private val clearVersion = AtomicLong(0L)
    private val _clearEvents = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    override val clearEvents: Flow<Long> = _clearEvents.asSharedFlow()
    @Volatile
    private var limitConfigured = initialMaxBytes != null

    fun createDataSourceFactory(upstreamFactory: DataSource.Factory): DataSource.Factory {
        val streamingFactory = CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setCacheWriteDataSinkFactory { DynamicCacheDataSink(cacheWrites, writeTracker) }
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val cacheOnlyFactory = CacheDataSource.Factory()
            .setCache(simpleCache)
            .setCacheWriteDataSinkFactory(null)
        val onlineFactory = DataSource.Factory {
            if (isCacheEnabled()) {
                TailCompletingDataSource(streamingFactory.createDataSource()) { key, start ->
                    isCacheEnabled() && (start == 0L || simpleCache.isCached(key, 0, start))
                }
            } else {
                upstreamFactory.createDataSource()
            }
        }
        return DataSource.Factory {
            AudioPlaybackDataSource(onlineFactory, cacheOnlyFactory, ::isFullyCached, upstreamFactory)
        }
    }

    override suspend fun getCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        runCatching { simpleCache.cacheSpace }.getOrDefault(0L)
    }

    override fun getMaxCacheSizeBytes(): Long =
        if (limitConfigured) maxBytesRef.get() else PlaybackPreferences.DEFAULT_MAX_CACHE_BYTES

    override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = withContext(Dispatchers.IO) {
        synchronized(simpleCache) {
            applyLimit(maxBytes)
            limitConfigured = true
        }
    }

    private fun applyLimit(maxBytes: Long) {
        maxBytesRef.set(maxBytes)
        if (maxBytes == PlaybackPreferences.CACHE_DISABLED) {
            cacheWrites.clear()
            writeTracker.signalInvalidated()
            _clearEvents.tryEmit(clearVersion.incrementAndGet())
        } else if (maxBytes > 0L) {
            val before = simpleCache.cacheSpace
            evictor.evictToLimit(simpleCache, 0L)
            if (simpleCache.cacheSpace != before) {
                _clearEvents.tryEmit(clearVersion.incrementAndGet())
            }
        }
    }

    /** 媒体服务可能先以默认容量创建缓存，宿主装配后应用已保存的容量。 */
    private fun applyInitialLimit(maxBytes: Long) {
        if (limitConfigured) return
        synchronized(simpleCache) {
            if (!limitConfigured) {
                applyLimit(maxBytes)
                limitConfigured = true
            }
        }
    }

    override suspend fun clearCache() = withContext(Dispatchers.IO) {
        cacheWrites.clear()
        writeTracker.signalInvalidated()
        _clearEvents.tryEmit(clearVersion.incrementAndGet())
        Unit
    }

    override suspend fun isTrackFullyCached(
        trackId: String,
        platformId: String,
        qualityKey: String
    ): Boolean = withContext(Dispatchers.IO) {
        val key = audioCacheKey(trackId, platformId, qualityKey)
        if (isFullyCached(key)) return@withContext true
        if (!isCacheEnabled()) return@withContext false
        writeTracker.awaitSettled(key, ACTIVE_WRITE_SETTLE_TIMEOUT_MS)
        isFullyCached(key)
    }

    override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String): Long? {
        val key = audioCacheKey(trackId, platformId, qualityKey)
        val cached = synchronized(simpleCache) {
            if (!isFullyCached(key)) return null
            simpleCache.getContentMetadata(key).get(META_DURATION_MS, -1L)
        }
        if (cached > 0L) return cached
        return suspendCancellableCoroutine { continuation ->
            val future = try {
                metadataReaders.submit {
                    val measured = readDuration(key)
                    if (measured != null && measured > 0L) {
                        synchronized(simpleCache) {
                            if (isFullyCached(key)) {
                                runCatching {
                                    simpleCache.applyContentMetadataMutations(
                                        key,
                                        ContentMetadataMutations().set(META_DURATION_MS, measured)
                                    )
                                }
                            }
                        }
                    }
                    if (continuation.isActive) continuation.resumeWith(Result.success(measured))
                }
            } catch (_: RejectedExecutionException) {
                if (continuation.isActive) continuation.resumeWith(Result.success(null))
                return@suspendCancellableCoroutine
            }
            continuation.invokeOnCancellation {
                future.cancel(true)
                metadataReaders.purge()
            }
        }
    }

    private fun readDuration(key: String): Long? = readTags(key) { reader ->
        reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
    }

    /** 只从现有分片读取标签，不经过网络数据源。原生读取异常不能挂起等待中的协程。 */
    private fun <T> readTags(key: String, extract: (android.media.MediaMetadataRetriever) -> T): T? = try {
        withCachedMedia(key, extract)
    } catch (_: Exception) {
        null
    }

    private fun <T> withCachedMedia(key: String, extract: (android.media.MediaMetadataRetriever) -> T): T? {
        if (!isFullyCached(key)) return null
        val spans = simpleCache.getCachedSpans(key).sortedBy { it.position }
        val length = ContentMetadata.getContentLength(simpleCache.getContentMetadata(key))
        val source = object : android.media.MediaDataSource() {
            private val openFiles = HashMap<File, java.io.RandomAccessFile>()

            override fun getSize() = length

            @Synchronized
            override fun close() {
                openFiles.values.forEach { runCatching { it.close() } }
                openFiles.clear()
            }

            @Synchronized
            override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                if (position >= length) return -1
                val span = spans.firstOrNull { position >= it.position && position - it.position < it.length }
                    ?: return -1
                val file = span.file ?: return -1
                val input = openFiles.getOrPut(file) { java.io.RandomAccessFile(file, "r") }
                input.seek(position - span.position)
                return input.read(buffer, offset, minOf(size.toLong(), span.length - input.filePointer).toInt())
            }
        }
        val reader = android.media.MediaMetadataRetriever()
        return try {
            reader.setDataSource(source)
            extract(reader)
        } finally {
            runCatching { reader.release() }
            runCatching { source.close() }
        }
    }

    override suspend fun embeddedTrack(file: MissingAudio): Track? = withTimeoutOrNull(1500L) {
        suspendCancellableCoroutine { continuation ->
            val future = try {
                metadataReaders.submit {
                    val result = readTags(file.key) { reader ->
                        fun tag(code: Int) = reader.extractMetadata(code)?.trim()?.take(512).orEmpty()
                        val title = tag(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE)
                        if (title.isBlank()) return@readTags null
                        Track(
                            id = file.trackId, songMid = file.songMid, platform = file.platform, name = title,
                            artist = tag(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST)
                                .ifBlank { tag(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST) },
                            album = tag(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUM)
                        )
                    }
                    continuation.resumeWith(Result.success(result))
                }
            } catch (_: RejectedExecutionException) {
                continuation.resumeWith(Result.success(null))
                return@suspendCancellableCoroutine
            }
            continuation.invokeOnCancellation { future.cancel(true); metadataReaders.purge() }
        }
    }

    override suspend fun evictTrackCache(
        trackId: String,
        platformId: String,
        qualityKey: String
    ) = withContext(Dispatchers.IO) {
        val key = audioCacheKey(trackId, platformId, qualityKey)
        runCatching { cacheWrites.evict(key) }
        Unit
    }

    override suspend fun deleteCachedSongs(entries: List<CachedAudioEntry>) = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext
        try {
            entries.forEach { entry ->
                cacheWrites.evict(audioCacheKey(entry.track.id, entry.track.platform.id, entry.quality.lxKey))
            }
        } finally {
            _clearEvents.tryEmit(clearVersion.incrementAndGet())
        }
        Unit
    }

    override suspend fun recordTrackMetadata(
        track: Track,
        qualityKey: String,
        durationMs: Long?,
        originTrack: Track?
    ) = withContext(Dispatchers.IO) {
        val key = audioCacheKey(track.id, track.platform.id, qualityKey)
        synchronized(simpleCache) {
            if (!isCacheEnabled()) return@withContext
            val existing = simpleCache.getContentMetadata(key)
            val mutations = trackTags(track, qualityKey)
            val effectiveDuration = durationMs?.takeIf { it > 0L }
                ?: track.durationMs.takeIf { it > 0L && existing.get(META_DURATION_MS, -1L) <= 0L }
            if (effectiveDuration != null && durationMs != null && durationMs > 0L) {
                mutations.set(META_DURATION_MS, durationMs)
            }
            if (originTrack != null && (originTrack.id != track.id || originTrack.platform != track.platform)) {
                val originKey = "${originTrack.platform.id}:${originTrack.id}"
                val merged = mergeOriginTrackKeys(existing.get(META_ORIGIN_KEYS, null as String?), originKey)
                mutations.set(META_ORIGIN_KEYS, merged)
            }
            runCatching { simpleCache.applyContentMetadataMutations(key, mutations) }
        }
        Unit
    }

    private fun trackTags(track: Track, qualityKey: String): ContentMetadataMutations {
        val tags = ContentMetadataMutations()
            .set(META_TRACK_ID, track.id).set(META_PLATFORM_ID, track.platform.id)
            .set(META_QUALITY_KEY, qualityKey).set(META_NAME, track.name.take(512))
            .set(META_ARTIST, track.artist.take(512)).set(META_ALBUM, track.album.take(512))
        track.coverUrl?.takeIf { it.startsWith("https://") && it.length <= 2048 }?.let { tags.set(META_COVER, it) }
        return tags
    }

    override suspend fun restoreMetadata(file: MissingAudio, track: Track): Boolean = withContext(Dispatchers.IO) {
        synchronized(simpleCache) {
            // 读取标签或等待平台响应期间，用户可能清理了文件，或播放器已补齐了标签。
            if (!file.matches(track) || !isFullyCached(file.key) || readEntry(file.key) != null) return@synchronized false
            simpleCache.applyContentMetadataMutations(file.key, trackTags(track, file.quality.lxKey))
            true
        }
    }

    override suspend fun listCompleteCachedEntries(): List<CachedAudioEntry> = synchronized(simpleCache) {
        if (!isCacheEnabled()) return@synchronized emptyList()
        simpleCache.keys.mapNotNull { key ->
            if (simpleCache.coversAudioFile(key)) readEntry(key) else null
        }
    }

    private fun readEntry(key: String): CachedAudioEntry? {
        val meta = simpleCache.getContentMetadata(key)
        val id = meta.get(META_TRACK_ID, null as String?)?.takeIf { it.isNotBlank() } ?: return null
        val platform = MusicPlatform.fromId(meta.get(META_PLATFORM_ID, "") ?: "") ?: return null
        val quality = AudioQuality.fromLxKey(meta.get(META_QUALITY_KEY, "") ?: "") ?: return null
        val name = meta.get(META_NAME, null as String?)?.takeIf { it.isNotBlank() } ?: return null
        val duration = meta.get(META_DURATION_MS, -1L).takeIf { it > 0L }
        return CachedAudioEntry(
            track = Track(
                id = id,
                songMid = id.removePrefix("${platform.id}_"),
                name = name,
                artist = meta.get(META_ARTIST, "") ?: "",
                album = meta.get(META_ALBUM, "") ?: "",
                coverUrl = meta.get(META_COVER, null as String?),
                durationMs = duration ?: 0L,
                platform = platform
            ),
            quality = quality,
            durationMs = duration,
            originTrackKeys = parseOriginTrackKeys(meta.get(META_ORIGIN_KEYS, null as String?))
        )
    }

    override suspend fun inventory(knownTracks: List<Track>): AudioCacheInventory = withContext(Dispatchers.IO) {
        val index = CacheTrackIndex(knownTracks)
        val files = mutableListOf<CachedFile>()
        val missing = mutableListOf<MissingAudio>()
        val fragments = mutableListOf<CachedFragment>()
        var total = 0L
        var incomplete = 0L
        // 每次仅锁一首，避免大曲库统计长时间占用播放读写锁。
        for (key in simpleCache.keys) {
            synchronized(simpleCache) {
                val spans = simpleCache.getCachedSpans(key)
                val bytes = spans.sumOf { it.length }
                total += bytes
                if (!simpleCache.coversAudioFile(key)) {
                    if (bytes > 0L) {
                        incomplete += bytes
                        val entry = index.resolve(key, readEntry(key))
                        if (entry != null) {
                            val totalBytes = ContentMetadata
                                .getContentLength(simpleCache.getContentMetadata(key))
                                .takeIf { it > 0L }
                            val lastTouchMs = spans.maxOfOrNull { it.lastTouchTimestamp } ?: 0L
                            fragments.add(CachedFragment(entry, bytes, totalBytes, lastTouchMs))
                        }
                    }
                } else {
                    // 旧版本可能缺少歌曲标签，完整文件不计入可清理片段。
                    val stored = readEntry(key)
                    if (stored == null) MissingAudio.parse(key)?.let(missing::add)
                    val entry = index.resolve(key, stored) ?: return@synchronized
                    files.add(CachedFile(entry, bytes, spans.maxOfOrNull { it.lastTouchTimestamp } ?: 0L))
                }
            }
        }
        AudioCacheInventory(files, total, incomplete, missing, fragments)
    }

    override suspend fun clearIncomplete() = withContext(Dispatchers.IO) {
        cacheWrites.clearIncomplete()
    }

    private fun isFullyCached(key: String): Boolean = synchronized(simpleCache) {
        isCacheEnabled() && simpleCache.coversAudioFile(key)
    }

    private fun isCacheEnabled(): Boolean =
        limitConfigured && maxBytesRef.get() != PlaybackPreferences.CACHE_DISABLED

    companion object {
        @Volatile
        private var instance: AndroidAudioCacheManager? = null

        fun getOrCreate(
            context: Context,
            initialMaxBytes: Long? = null
        ): AndroidAudioCacheManager {
            val manager = instance ?: synchronized(this) {
                instance ?: AndroidAudioCacheManager(context, initialMaxBytes).also {
                    instance = it
                }
            }
            initialMaxBytes?.let(manager::applyInitialLimit)
            return manager
        }
    }
}

/**
 * 支持运行时动态调整上限的 LRU 缓存淘汰器。
 */
@OptIn(UnstableApi::class)
internal class DynamicLruCacheEvictor(
    private val maxBytesRef: AtomicLong
) : CacheEvictor {

    private val leastRecentlyUsed = TreeSet<CacheSpan> { lhs, rhs ->
        val delta = lhs.lastTouchTimestamp - rhs.lastTouchTimestamp
        if (delta == 0L) {
            lhs.compareTo(rhs)
        } else if (lhs.lastTouchTimestamp < rhs.lastTouchTimestamp) {
            -1
        } else {
            1
        }
    }
    private var currentSize: Long = 0L

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() {
        // 初始化时无需额外动作
    }

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        val required = if (length == C.LENGTH_UNSET.toLong()) 0L else length
        evictToLimit(cache, required)
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        synchronized(this) {
            leastRecentlyUsed.add(span)
            currentSize += span.length
        }
        evictToLimit(cache, 0L)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        synchronized(this) {
            leastRecentlyUsed.remove(span)
            currentSize = (currentSize - span.length).coerceAtLeast(0L)
        }
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    fun evictToLimit(cache: Cache, requiredSpace: Long) {
        val limit = maxBytesRef.get()
        if (limit < 0L) return // -1 表示不限容量
        val skipped = HashSet<CacheSpan>()
        while (true) {
            val candidate: CacheSpan? = synchronized(this) {
                if (currentSize + requiredSpace <= limit || leastRecentlyUsed.isEmpty()) {
                    null
                } else {
                    leastRecentlyUsed.firstOrNull { it !in skipped }
                }
            }
            if (candidate == null) break
            cache.removeSpan(candidate)
            val stillPresent = synchronized(this) { candidate in leastRecentlyUsed }
            if (stillPresent) {
                // 正在播放中的 CacheSpan 处于 locked 状态，removeSpan 会静默跳过，避免死循环
                skipped.add(candidate)
            }
        }
    }
}

@OptIn(UnstableApi::class)
internal fun Cache.coversAudioFile(key: String): Boolean {
    val length = ContentMetadata.getContentLength(getContentMetadata(key))
    return length > 0 && isCached(key, 0, length)
}

private const val META_DURATION_MS = "xmusic_duration_ms"
private const val META_TRACK_ID = "xmusic_track_id"
private const val META_PLATFORM_ID = "xmusic_platform"
private const val META_QUALITY_KEY = "xmusic_quality"
private const val META_NAME = "xmusic_name"
private const val META_ARTIST = "xmusic_artist"
private const val META_COVER = "xmusic_cover"
private const val META_ALBUM = "xmusic_album"
private const val META_ORIGIN_KEYS = "xmusic_origin_keys"
private const val MAX_ORIGIN_TRACK_KEYS = 8

/** 合并并去重换源原曲键列表（保留最新 [maxEntries] 条，避免元数据无限膨胀）。 */
internal fun mergeOriginTrackKeys(
    existing: String?,
    newKey: String,
    maxEntries: Int = MAX_ORIGIN_TRACK_KEYS
): String {
    val trimmedNew = newKey.trim()
    val items = existing.orEmpty()
        .lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() && it != trimmedNew }
        .toMutableList()
    if (trimmedNew.isNotEmpty()) {
        items.add(trimmedNew)
    }
    return items.takeLast(maxEntries).joinToString("\n")
}

internal fun parseOriginTrackKeys(raw: String?): Set<String> =
    raw.orEmpty()
        .lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .toSet()

/** 与 SimpleCache 使用同一把锁，清理前开始的写入无法在清理后提交。 */
@OptIn(UnstableApi::class)
internal class AudioCacheWritePolicy(
    private val cache: Cache,
    private val maxBytesRef: AtomicLong,
    private val onComplete: () -> Unit = {}
) {
    // 写入句柄随流回收，按键失效避免删除一首时中断其他歌曲的缓存。
    private val writers = java.util.WeakHashMap<Any, String?>()

    fun clear() = synchronized(cache) {
        writers.clear()
        cache.keys.toList().forEach(cache::removeResource)
    }

    fun clearIncomplete() {
        // 逐键复核，避免长时间占用播放读写锁或误删确认期间刚写完的歌曲。
        for (key in cache.keys.toList()) {
            synchronized(cache) {
                if (!cache.coversAudioFile(key) && cache.getCachedSpans(key).isNotEmpty()) evict(key)
            }
        }
    }

    /** 淘汰指定歌曲，并拒绝此歌曲的旧写入。 */
    fun evict(key: String) = synchronized(cache) {
        writers.entries.removeAll { it.value == key }
        cache.removeResource(key)
    }

    /** 仅清理同平台同曲目的更低音质旧缓存（不同平台允许各自保留，不跨平台互删），且不影响其他写入。 */
    private fun evictSupersededCachesLocked(key: String) {
        val separatorIndex = key.lastIndexOf('_')
        if (separatorIndex > 0 && separatorIndex + 1 < key.length) {
            val prefix = key.substring(0, separatorIndex)
            val quality = AudioQuality.fromLxKey(key.substring(separatorIndex + 1))
            quality?.lowerQualitiesAscending()?.forEach { lower ->
                val lowerKey = "${prefix}_${lower.lxKey}"
                if (lowerKey != key) {
                    evict(lowerKey)
                }
            }
        }
    }

    fun cacheForWrite(key: String? = null): Cache? = synchronized(cache) {
        if (maxBytesRef.get() == PlaybackPreferences.CACHE_DISABLED) return@synchronized null
        val token = Any()
        writers[token] = key
        object : Cache by cache {
            override fun commitFile(file: File, length: Long) {
                synchronized(cache) {
                    if (writers.containsKey(token) && maxBytesRef.get() != PlaybackPreferences.CACHE_DISABLED) {
                        cache.commitFile(file, length)
                        if (key != null && cache.coversAudioFile(key)) {
                            evictSupersededCachesLocked(key)
                            onComplete()
                        }
                    } else if (!file.delete() && file.exists()) {
                        throw IOException("无法删除已失效的缓存片段")
                    }
                }
            }
        }
    }
}

private const val CACHE_FRAGMENT_SIZE_BYTES = 1L * 1024L * 1024L
private const val ACTIVE_WRITE_SETTLE_TIMEOUT_MS = 250L

/**
 * 追踪正在进行中的缓存写入会话；当刚播完的曲目尾分片仍在关闭提交中时，
 * 允许短暂等待 `commitFile` 完成，避免立即切回时误判为未完整缓存。
 */
internal class ActiveCacheWriteTracker {
    private val lock = Any()
    private val activeCounts = HashMap<String, Int>()
    private val waiters = HashMap<String, CompletableDeferred<Unit>>()

    fun onWriteOpen(key: String) {
        synchronized(lock) {
            activeCounts[key] = (activeCounts[key] ?: 0) + 1
        }
    }

    fun onWriteClose(key: String) {
        val toComplete = synchronized(lock) {
            val current = activeCounts[key] ?: return
            if (current <= 1) {
                activeCounts.remove(key)
                waiters.remove(key)
            } else {
                activeCounts[key] = current - 1
                null
            }
        }
        toComplete?.complete(Unit)
    }

    fun signalInvalidated() {
        val toComplete = synchronized(lock) {
            val list = waiters.values.toList()
            waiters.clear()
            list
        }
        toComplete.forEach { it.complete(Unit) }
    }

    suspend fun awaitSettled(key: String, timeoutMs: Long) {
        val deferred = synchronized(lock) {
            if ((activeCounts[key] ?: 0) <= 0) return
            waiters.getOrPut(key) { CompletableDeferred() }
        }
        withTimeoutOrNull(timeoutMs) {
            deferred.await()
        }
    }
}

/** 每次开启写入时观察最新策略，关闭缓存后仍可继续流式播放。 */
@OptIn(UnstableApi::class)
private class DynamicCacheDataSink(
    private val cacheWrites: AudioCacheWritePolicy,
    private val writeTracker: ActiveCacheWriteTracker
) : DataSink {
    private var current: DataSink? = null
    private var currentKey: String? = null

    override fun open(dataSpec: DataSpec) {
        val sink = cacheWrites.cacheForWrite(dataSpec.key)?.let {
            CacheDataSink.Factory()
                .setCache(it)
                .setFragmentSize(CACHE_FRAGMENT_SIZE_BYTES)
                .createDataSink()
        }
        sink?.open(dataSpec)
        current = sink
        if (sink != null) {
            val key = dataSpec.key
            currentKey = key
            if (key != null) writeTracker.onWriteOpen(key)
        } else {
            currentKey = null
        }
    }

    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        current?.write(buffer, offset, length)
    }

    override fun close() {
        val sink = current
        val key = currentKey
        current = null
        currentKey = null
        try {
            sink?.close()
        } finally {
            if (key != null) writeTracker.onWriteClose(key)
        }
    }
}
