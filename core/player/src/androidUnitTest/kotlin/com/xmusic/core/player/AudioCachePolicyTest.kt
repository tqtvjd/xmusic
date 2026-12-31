package com.xmusic.core.player

import androidx.annotation.OptIn
import androidx.media3.common.DataReader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.DefaultContentMetadata
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(UnstableApi::class)
class AudioCachePolicyTest {
    @Test
    fun `音频帧结束后分次读完尾部标签且不越界`() {
        var written = 3_600_000L
        val total = written + 12_345
        val reader = DataReader { _, _, length ->
            minOf(length, 1024).also { written += it }
        }
        readAudioTail(reader, total - written)
        assertEquals(total, written)
    }

    @Test
    fun `未知长度已读完或剩余过多时不补读`() {
        val reader = DataReader { _, _, _ -> error("不应读取") }
        for (remaining in listOf(-1L, 0L, 65537L)) readAudioTail(reader, remaining)
    }

    @Test
    fun `尾部提前结束或断网不重试也不抛出播放异常`() {
        for (result in listOf(-1, 0, null)) {
            var calls = 0
            readAudioTail(DataReader { _, _, _ ->
                calls++
                if (calls == 1) 10 else result ?: throw IOException("连接中断")
            }, 128)
            assertEquals(2, calls)
        }
    }

    @Test
    fun `删除单曲不会中断无关的在途写入且旧流无法复活该曲`() {
        val media = FakeCache()
        val policy = AudioCacheWritePolicy(media.cache, AtomicLong(512))
        val first = assertNotNull(policy.cacheForWrite("first"))
        val second = assertNotNull(policy.cacheForWrite("second"))
        policy.evict("first")
        val discarded = PendingFile("first")
        val kept = PendingFile("second")
        first.commitFile(discarded, 2L)
        second.commitFile(kept, 2L)
        assertTrue(discarded.deleted)
        assertEquals(listOf<File>(kept), media.committed)
    }

    @Test
    fun `清理其他缓存保留连续完整文件和仅有元数据的记录`() {
        val media = FakeCache()
        media.entries["完整"] = CachedAudio(12, listOf(0L..5L, 6L..11L))
        media.entries["空洞"] = CachedAudio(12, listOf(0L..4L, 6L..11L))
        media.entries["未知长度"] = CachedAudio(null, listOf(0L..4L))
        media.entries["元数据"] = CachedAudio(null, emptyList())
        AudioCacheWritePolicy(media.cache, AtomicLong(512)).clearIncomplete()
        assertEquals(setOf("完整", "元数据"), media.entries.keys)
    }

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

    @Test
    fun `高音质完整缓存落盘后自动清理同曲目低音质缓存，未完整落盘前不清理`() {
        val media = FakeCache()
        var completions = 0
        val policy = AudioCacheWritePolicy(media.cache, AtomicLong(1024L * 1024L)) { completions++ }
        val lowKey = audioCacheKey("wy_1", "wy", "128k")
        val midKey = audioCacheKey("wy_1", "wy", "320k")
        val highKey = audioCacheKey("wy_1", "wy", "flac")
        val otherTrackKey = audioCacheKey("wy_2", "wy", "128k")

        media.entries[lowKey] = CachedAudio(100L, listOf(0L..99L))
        media.entries[midKey] = CachedAudio(200L, listOf(0L..199L))
        media.entries[otherTrackKey] = CachedAudio(100L, listOf(0L..99L))

        val highWriter = assertNotNull(policy.cacheForWrite(highKey))
        // 高音质仅写入前半段（尚未完整落盘）
        media.entries[highKey] = CachedAudio(400L, listOf(0L..199L))
        highWriter.commitFile(PendingFile("part1"), 200L)
        assertEquals(0, completions)
        assertTrue(media.cache.coversAudioFile(lowKey), "高音质未完整落盘前不得提前删除旧低音质缓存")
        assertTrue(media.cache.coversAudioFile(midKey))

        // 高音质完整落盘
        media.entries[highKey] = CachedAudio(400L, listOf(0L..399L))
        highWriter.commitFile(PendingFile("part2"), 200L)
        assertEquals(1, completions)
        assertFalse(media.cache.coversAudioFile(lowKey), "高音质完整落盘后应自动移除 128k 旧缓存")
        assertFalse(media.cache.coversAudioFile(midKey), "高音质完整落盘后应自动移除 320k 旧缓存")
        assertTrue(media.cache.coversAudioFile(highKey))
        assertTrue(media.cache.coversAudioFile(otherTrackKey), "不应误删其他曲目缓存")
    }

    @Test
    fun `不同平台同一曲目缓存互不删除，且原曲归属列表去重并保留最新8条`() {
        val media = FakeCache()
        val policy = AudioCacheWritePolicy(media.cache, AtomicLong(1024L * 1024L))
        val wyKey = audioCacheKey("wy_1", "wy", "128k")
        val kwKey = audioCacheKey("kw_9", "kw", "flac")
        media.entries[wyKey] = CachedAudio(100L, listOf(0L..99L))

        val kwWriter = assertNotNull(policy.cacheForWrite(kwKey))
        media.entries[kwKey] = CachedAudio(400L, listOf(0L..399L))
        kwWriter.commitFile(PendingFile("kw_full"), 400L)

        assertTrue(media.cache.coversAudioFile(wyKey), "不同平台同曲目缓存应允许各自保留")
        assertTrue(media.cache.coversAudioFile(kwKey))

        var merged = ""
        for (i in 1..10) {
            merged = mergeOriginTrackKeys(merged, "kg:kg_$i")
        }
        // 重复追加已有 key 应去重并移至末尾
        merged = mergeOriginTrackKeys(merged, "kg:kg_5")
        val parsed = parseOriginTrackKeys(merged)
        assertEquals(8, parsed.size)
        assertFalse("kg:kg_1" in parsed)
        assertFalse("kg:kg_2" in parsed)
        assertTrue("kg:kg_5" in parsed)
        assertTrue("kg:kg_10" in parsed)
    }

    @Test
    fun `ActiveCacheWriteTracker 在活跃写入关闭后立即唤醒，清空时唤醒且不泄漏计数`() = runBlocking {
        val tracker = ActiveCacheWriteTracker()
        val key = audioCacheKey("wy_1", "wy", "320k")

        // 1. 无活跃写入时立即返回
        tracker.awaitSettled(key, 500L)

        // 2. 多并发写入时，必须等到全部关闭（计数归零）才唤醒
        tracker.onWriteOpen(key)
        tracker.onWriteOpen(key)
        var settled = false
        val waiter = async {
            tracker.awaitSettled(key, 2_000L)
            settled = true
        }
        yield()
        assertFalse(settled)

        tracker.onWriteClose(key)
        yield()
        assertFalse(settled, "仍有 1 个活跃写入未关闭，不应提前唤醒")

        tracker.onWriteClose(key)
        waiter.await()
        assertTrue(settled)

        // 3. signalInvalidated 立即唤醒等待者，且后续延迟到达的 onWriteClose 不会异常或破坏状态
        val key2 = audioCacheKey("wy_2", "wy", "flac")
        tracker.onWriteOpen(key2)
        var invalidatedSettled = false
        val waiter2 = async {
            tracker.awaitSettled(key2, 2_000L)
            invalidatedSettled = true
        }
        yield()
        assertFalse(invalidatedSettled)
        tracker.signalInvalidated()
        waiter2.await()
        assertTrue(invalidatedSettled)
        tracker.onWriteClose(key2)
        tracker.awaitSettled(key2, 100L)

        // 4. 超时未关闭时正常返回不卡死
        val key3 = audioCacheKey("wy_3", "wy", "128k")
        tracker.onWriteOpen(key3)
        tracker.awaitSettled(key3, 20L)
        tracker.onWriteClose(key3)
        delay(1L)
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
                "getCachedSpans" -> {
                    val key = args[0] as String
                    entries[key]?.spans.orEmpty().mapTo(java.util.TreeSet()) {
                        CacheSpan(key, it.first, it.last - it.first + 1, 1L, File(key))
                    }
                }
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
