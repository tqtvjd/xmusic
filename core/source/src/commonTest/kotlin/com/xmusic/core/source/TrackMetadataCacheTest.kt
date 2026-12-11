package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
class TrackMetadataCacheTest {
    private class Fixture {
        var now = 900_000L
        val entries = mutableMapOf<String, TrackMetadataCacheEntry<String>>()
        val cache = TrackMetadataCache(
            freshMs = 1_000L,
            maxNegativeEntries = 2,
            nowEpochMs = { now },
            read = { key, _ -> entries[key] },
            write = { key, entry -> entries[key] = entry },
            hasValue = String::isNotBlank
        )
    }

    @Test
    fun `仍新鲜的同曲目缓存不请求 到期后更新写入时间`() = runTest {
        val fixture = Fixture()
        fixture.entries["kw:1"] = TrackMetadataCacheEntry("旧歌词", fixture.now - 999L)

        val fresh = fixture.cache.resolve("kw:1", {}) { error("新鲜缓存无需回源") }
        assertEquals(AppResult.Success("旧歌词"), fresh)

        fixture.now++
        val expired = fixture.cache.resolve("kw:1", {}) { MetadataFetch(AppResult.Success("新歌词")) }
        assertEquals(AppResult.Success("新歌词"), expired)
        assertEquals(fixture.now, fixture.entries.getValue("kw:1").writtenAtEpochMs)
    }

    @Test
    fun `无时间戳的旧条目先展示 并发刷新失败后仍可离线使用`() = runTest {
        val fixture = Fixture()
        fixture.entries["kw:1"] = TrackMetadataCacheEntry("旧封面")
        val release = CompletableDeferred<Unit>()
        val served = mutableListOf<String>()
        var calls = 0
        val fetch: suspend () -> MetadataFetch<String> = {
            calls++
            release.await()
            MetadataFetch(AppResult.Failure(AppError.Network("模拟断网")))
        }

        val first = async { fixture.cache.resolve("kw:1", served::add, fetch) }
        val second = async { fixture.cache.resolve("kw:1", served::add, fetch) }
        runCurrent()
        assertEquals(listOf("旧封面", "旧封面"), served)
        assertEquals(1, calls)
        release.complete(Unit)

        assertEquals(AppResult.Success("旧封面"), first.await())
        assertEquals(AppResult.Success("旧封面"), second.await())
        assertEquals(TrackMetadataCacheEntry("旧封面"), fixture.entries["kw:1"])
        fixture.cache.resolve("kw:1", {}, fetch)
        assertEquals(2, calls)
    }

    @Test
    fun `等待者接手被取消的刷新且不复用失败或取消结果`() = runTest {
        val fixture = Fixture()
        val first = async {
            fixture.cache.resolve("wy:1", {}) { awaitCancellation() }
        }
        val waiting = async {
            fixture.cache.resolve("wy:1", {}) { MetadataFetch(AppResult.Success("可用数据")) }
        }
        runCurrent()
        first.cancelAndJoin()

        assertEquals(AppResult.Success("可用数据"), waiting.await())
        assertEquals("可用数据", fixture.entries["wy:1"]?.value)
    }

    @Test
    fun `确认无结果后五分钟内免查 网络失败仍可重试`() = runTest {
        val fixture = Fixture()
        var calls = 0
        val absent: suspend () -> MetadataFetch<String> = {
            calls++
            MetadataFetch(AppResult.Success(""), confirmedMissing = true)
        }
        assertEquals(AppResult.Success(""), fixture.cache.resolve("kw:1", {}, absent))
        fixture.now += 299_999L
        fixture.cache.resolve("kw:1", {}, absent)
        assertEquals(1, calls)

        fixture.now++
        assertIs<AppResult.Failure>(
            fixture.cache.resolve("kw:1", {}) { MetadataFetch(AppResult.Failure(AppError.Network("模拟断网"))) }
        )
        fixture.cache.resolve("kw:1", {}, absent)
        assertEquals(2, calls)
    }

    @Test
    fun `相同曲目标识在不同平台互不复用`() = runTest {
        val fixture = Fixture()
        val kw = Track("1", "1", "同标识", "歌手", platform = MusicPlatform.KW)
        val wy = kw.copy(platform = MusicPlatform.WY)
        fixture.cache.resolve(kw.metadataCacheKey(), {}) { MetadataFetch(AppResult.Success("酷我结果")) }
        val result = fixture.cache.resolve(wy.metadataCacheKey(), {}) { MetadataFetch(AppResult.Success("网易云结果")) }

        assertEquals(AppResult.Success("网易云结果"), result)
        assertEquals(setOf("kw:1", "wy:1"), fixture.entries.keys)
    }
}
