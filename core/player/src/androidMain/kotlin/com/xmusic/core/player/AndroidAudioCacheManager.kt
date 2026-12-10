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
import androidx.media3.datasource.cache.SimpleCache
import com.xmusic.core.model.PlaybackPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.TreeSet
import java.util.concurrent.atomic.AtomicLong

/**
 * Android 端基于 Media3 SimpleCache 的本地音频缓存管理器：
 * 支持动态调整最大缓存容量（即时生效 LRU 淘汰）、关闭写入与一键清空。
 */
@OptIn(UnstableApi::class)
class AndroidAudioCacheManager private constructor(
    context: Context,
    initialMaxBytes: Long
) : AudioCacheManager {

    private val appContext = context.applicationContext
    private val maxBytesRef = AtomicLong(initialMaxBytes)
    private val evictor = DynamicLruCacheEvictor(maxBytesRef)
    private val cacheDir = File(appContext.cacheDir, "audio_cache")
    private val databaseProvider = StandaloneDatabaseProvider(appContext)
    private val simpleCache: SimpleCache = SimpleCache(cacheDir, evictor, databaseProvider)

    fun createDataSourceFactory(upstreamFactory: DataSource.Factory): DataSource.Factory {
        val cacheWriteSinkFactory = DynamicCacheDataSinkFactory(simpleCache, maxBytesRef)
        return CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setCacheWriteDataSinkFactory(cacheWriteSinkFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    override suspend fun getCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        runCatching { simpleCache.cacheSpace }.getOrDefault(0L)
    }

    override fun getMaxCacheSizeBytes(): Long = maxBytesRef.get()

    override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = withContext(Dispatchers.IO) {
        maxBytesRef.set(maxBytes)
        if (maxBytes == PlaybackPreferences.CACHE_DISABLED) {
            clearAllSpans()
        } else if (maxBytes > 0L) {
            evictor.evictToLimit(simpleCache, 0L)
        }
    }

    override suspend fun clearCache() = withContext(Dispatchers.IO) {
        clearAllSpans()
    }

    override fun isTrackCached(trackId: String, platformId: String, qualityKey: String): Boolean {
        val key = "${platformId}_${trackId}_${qualityKey}"
        return runCatching {
            simpleCache.getCachedBytes(key, 0L, Long.MAX_VALUE) > 0L
        }.getOrDefault(false)
    }

    private fun clearAllSpans() {
        runCatching {
            val keys = simpleCache.keys.toList()
            for (key in keys) {
                simpleCache.removeResource(key)
            }
        }
    }

    companion object {
        @Volatile
        private var instance: AndroidAudioCacheManager? = null

        fun getOrCreate(
            context: Context,
            initialMaxBytes: Long = PlaybackPreferences.DEFAULT_MAX_CACHE_BYTES
        ): AndroidAudioCacheManager {
            return instance ?: synchronized(this) {
                instance ?: AndroidAudioCacheManager(context, initialMaxBytes).also {
                    instance = it
                }
            }
        }
    }
}

/**
 * 支持运行时动态调整上限的 LRU 缓存淘汰器。
 */
@OptIn(UnstableApi::class)
private class DynamicLruCacheEvictor(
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
        while (true) {
            val candidate: CacheSpan? = synchronized(this) {
                if (currentSize + requiredSpace > limit && leastRecentlyUsed.isNotEmpty()) {
                    leastRecentlyUsed.first()
                } else {
                    null
                }
            }
            if (candidate == null) break
            cache.removeSpan(candidate)
        }
    }
}

/**
 * 动态缓存写入 DataSink 工厂：当容量上限设为 0（关闭缓存）时跳过写入，否则正常写入 SimpleCache。
 */
@OptIn(UnstableApi::class)
private class DynamicCacheDataSinkFactory(
    cache: Cache,
    private val maxBytesRef: AtomicLong
) : DataSink.Factory {

    private val delegate = CacheDataSink.Factory().setCache(cache)

    override fun createDataSink(): DataSink {
        return if (maxBytesRef.get() == PlaybackPreferences.CACHE_DISABLED) {
            NoOpDataSink
        } else {
            delegate.createDataSink()
        }
    }

    private object NoOpDataSink : DataSink {
        override fun open(dataSpec: DataSpec) = Unit
        override fun write(buffer: ByteArray, offset: Int, length: Int) = Unit
        override fun close() = Unit
    }
}
