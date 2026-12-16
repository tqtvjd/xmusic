package com.xmusic.core.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.DefaultContentMetadata
import java.io.File
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(UnstableApi::class)
class AudioCachePolicyTest {
    @Test
    fun `只有长度已知且从开头到末尾无空洞才是完整缓存`() {
        val media = FakeCache()
        val track = audioCacheKey("kw_1", "kw", "128k")
        val otherQuality = audioCacheKey("kw_1", "kw", "flac")
        val otherTrack = audioCacheKey("kw_2", "kw", "128k")
        media.entries[otherQuality] = CachedAudio(12, listOf(0L..11L))

        media.entries[track] = CachedAudio(null, listOf(0L..11L))
        assertFalse(media.cache.coversAudioFile(track))
        media.entries[track] = CachedAudio(12, listOf(0L..5L))
        assertFalse(media.cache.coversAudioFile(track))
        media.entries[track] = CachedAudio(12, listOf(6L..11L))
        assertFalse(media.cache.coversAudioFile(track))
        media.entries[track] = CachedAudio(12, listOf(0L..3L, 5L..11L))
        assertFalse(media.cache.coversAudioFile(track))
        media.entries[track] = CachedAudio(12, listOf(0L..5L, 6L..11L))
        assertTrue(media.cache.coversAudioFile(track))
        assertTrue(media.cache.coversAudioFile(otherQuality))
        assertFalse(media.cache.coversAudioFile(otherTrack))
    }

    @Test
    fun `清理期间打开的旧写入不能在清理后提交`() {
        val media = FakeCache()
        val policy = AudioCacheWritePolicy(media.cache, AtomicLong(512))
        val committedKey = audioCacheKey("kw_1", "kw", "128k")
        media.entries[committedKey] = CachedAudio(12, listOf(0L..11L))
        val oldWrite = assertNotNull(policy.cacheForWrite())

        policy.clear()
        val newWrite = assertNotNull(policy.cacheForWrite())
        val oldFile = PendingFile("old")
        val newFile = PendingFile("new")
        newWrite.commitFile(newFile, 5)
        oldWrite.commitFile(oldFile, 8)

        assertFalse(media.cache.coversAudioFile(committedKey))
        assertEquals(listOf<File>(newFile), media.committed)
        assertTrue(oldFile.deleted)
        assertFalse(newFile.deleted)
    }

    @Test
    fun `关闭并重新开启缓存后仍拒绝关闭前的写入`() {
        val media = FakeCache()
        val limit = AtomicLong(512)
        val policy = AudioCacheWritePolicy(media.cache, limit)
        val oldWrite = assertNotNull(policy.cacheForWrite())

        limit.set(0)
        policy.clear()
        assertNull(policy.cacheForWrite())
        limit.set(512)

        val oldFile = PendingFile("old")
        oldWrite.commitFile(oldFile, 8)
        assertTrue(media.committed.isEmpty())
        assertTrue(oldFile.deleted)
        assertNotNull(policy.cacheForWrite())
    }

    @Test
    fun `淘汰器跳过被锁定的分片且全部锁定时不死循环`() {
        val limit = AtomicLong(100L)
        val evictor = DynamicLruCacheEvictor(limit)
        val lockedSpan = CacheSpan("locked_track", 0L, 80L, 1L, File("locked"))
        val removableSpan = CacheSpan("free_track", 0L, 80L, 2L, File("free"))
        val removed = mutableListOf<String>()
        lateinit var proxyCache: Cache
        proxyCache = Proxy.newProxyInstance(Cache::class.java.classLoader, arrayOf(Cache::class.java)) { _, method, args ->
            when (method.name) {
                "removeSpan" -> {
                    val span = args[0] as CacheSpan
                    if (span.key != lockedSpan.key) {
                        removed.add(span.key)
                        evictor.onSpanRemoved(proxyCache, span)
                    }
                    Unit
                }
                else -> error("未实现缓存方法 ${method.name}")
            }
        } as Cache

        evictor.onSpanAdded(proxyCache, lockedSpan)
        evictor.onSpanAdded(proxyCache, removableSpan)

        // 触发后应跳过 lockedSpan 并成功移除 removableSpan
        assertEquals(listOf("free_track"), removed)

        // 将上限调小至 10L，此时仅剩 lockedSpan 且无法移除，必须正常退出而非死循环
        limit.set(10L)
        evictor.evictToLimit(proxyCache, 0L)
        assertEquals(listOf("free_track"), removed)
    }

    private data class CachedAudio(val length: Long?, val spans: List<LongRange>) {
        val metadata: ContentMetadata
            get() = length?.let {
                DefaultContentMetadata(
                    mapOf(ContentMetadata.KEY_CONTENT_LENGTH to ByteBuffer.allocate(Long.SIZE_BYTES).putLong(it).array())
                )
            } ?: DefaultContentMetadata.EMPTY
    }

    private class PendingFile(name: String) : File(name) {
        var deleted = false

        override fun delete(): Boolean {
            deleted = true
            return true
        }
    }

    private class FakeCache {
        val entries = mutableMapOf<String, CachedAudio>()
        val committed = mutableListOf<File>()
        val cache: Cache = Proxy.newProxyInstance(Cache::class.java.classLoader, arrayOf(Cache::class.java)) { _, method, args ->
            when (method.name) {
                "getKeys" -> entries.keys
                "removeResource" -> entries.remove(args[0] as String)
                "getContentMetadata" -> entries[args[0] as String]?.metadata ?: DefaultContentMetadata.EMPTY
                "isCached" -> {
                    val spans = entries[args[0] as String]?.spans.orEmpty()
                    val position = args[1] as Long
                    val length = args[2] as Long
                    (position until position + length).all { offset -> spans.any { offset in it } }
                }
                "commitFile" -> committed.add(args[0] as File)
                else -> error("未实现缓存方法 ${method.name}")
            }
        } as Cache
    }
}
