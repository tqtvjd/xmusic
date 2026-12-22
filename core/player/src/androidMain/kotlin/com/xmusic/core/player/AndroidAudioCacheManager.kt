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
import androidx.media3.datasource.cache.SimpleCache
import com.xmusic.core.model.PlaybackPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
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
    private val cacheWrites = AudioCacheWritePolicy(simpleCache, maxBytesRef)
    private val clearVersion = AtomicLong(0L)
    private val _clearEvents = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    override val clearEvents: Flow<Long> = _clearEvents.asSharedFlow()
    @Volatile
    private var limitConfigured = initialMaxBytes != null

    fun createDataSourceFactory(upstreamFactory: DataSource.Factory): DataSource.Factory {
        val streamingFactory = CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setCacheWriteDataSinkFactory { DynamicCacheDataSink(cacheWrites) }
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val cacheOnlyFactory = CacheDataSource.Factory()
            .setCache(simpleCache)
            .setCacheWriteDataSinkFactory(null)
        val onlineFactory = DataSource.Factory {
            if (isCacheEnabled()) streamingFactory.createDataSource() else upstreamFactory.createDataSource()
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
            _clearEvents.tryEmit(clearVersion.incrementAndGet())
        } else if (maxBytes > 0L) {
            evictor.evictToLimit(simpleCache, 0L)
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
        _clearEvents.tryEmit(clearVersion.incrementAndGet())
        Unit
    }

    override suspend fun isTrackFullyCached(
        trackId: String,
        platformId: String,
        qualityKey: String
    ): Boolean = withContext(Dispatchers.IO) {
        isFullyCached(audioCacheKey(trackId, platformId, qualityKey))
    }

    override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String): Long? =
        suspendCancellableCoroutine { continuation ->
            val key = audioCacheKey(trackId, platformId, qualityKey)
            val future = try {
                metadataReaders.submit {
                    if (continuation.isActive) continuation.resumeWith(runCatching { readDuration(key) })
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

    private fun readDuration(key: String): Long? {
        if (!isFullyCached(key)) return null
        val spans = simpleCache.getCachedSpans(key)
        val length = ContentMetadata.getContentLength(simpleCache.getContentMetadata(key))
        val source = object : android.media.MediaDataSource() {
            override fun getSize() = length
            override fun close() = Unit
            override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                if (position >= length) return -1
                val span = spans.firstOrNull { position >= it.position && position - it.position < it.length }
                    ?: return -1
                val file = span.file ?: return -1
                return java.io.RandomAccessFile(file, "r").use { input ->
                    input.seek(position - span.position)
                    input.read(buffer, offset, minOf(size.toLong(), span.length - input.filePointer).toInt())
                }
            }
        }
        val reader = android.media.MediaMetadataRetriever()
        return try {
            reader.setDataSource(source)
            reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } finally {
            reader.release()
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

/** 与 SimpleCache 使用同一把锁，清理前开始的写入无法在清理后提交。 */
@OptIn(UnstableApi::class)
internal class AudioCacheWritePolicy(
    private val cache: Cache,
    private val maxBytesRef: AtomicLong
) {
    private var generation = 0L

    fun clear() = synchronized(cache) {
        generation++
        cache.keys.toList().forEach(cache::removeResource)
    }

    /** 淘汰单曲脏缓存并递增写代数，阻止淘汰前已打开的旧流在之后 commitFile 写回磁盘。 */
    fun evict(key: String) = synchronized(cache) {
        generation++
        cache.removeResource(key)
    }

    fun cacheForWrite(): Cache? = synchronized(cache) {
        if (maxBytesRef.get() == PlaybackPreferences.CACHE_DISABLED) return@synchronized null
        val openedGeneration = generation
        object : Cache by cache {
            override fun commitFile(file: File, length: Long) {
                synchronized(cache) {
                    if (openedGeneration == generation && maxBytesRef.get() != PlaybackPreferences.CACHE_DISABLED) {
                        cache.commitFile(file, length)
                    } else if (!file.delete() && file.exists()) {
                        throw IOException("无法删除已失效的缓存片段")
                    }
                }
            }
        }
    }
}

/** 每次开启写入时观察最新策略，关闭缓存后仍可继续流式播放。 */
@OptIn(UnstableApi::class)
private class DynamicCacheDataSink(private val cacheWrites: AudioCacheWritePolicy) : DataSink {
    private var current: DataSink? = null

    override fun open(dataSpec: DataSpec) {
        current = cacheWrites.cacheForWrite()?.let { CacheDataSink.Factory().setCache(it).createDataSink() }
        current?.open(dataSpec)
    }

    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        current?.write(buffer, offset, length)
    }

    override fun close() {
        val sink = current
        current = null
        sink?.close()
    }
}
