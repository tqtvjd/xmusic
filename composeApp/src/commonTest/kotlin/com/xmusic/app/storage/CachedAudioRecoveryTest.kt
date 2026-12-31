package com.xmusic.app.storage

import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioCacheInventory
import com.xmusic.core.player.AudioCacheManager
import com.xmusic.core.player.CachedAudioEntry
import com.xmusic.core.player.CachedFile
import com.xmusic.core.player.CachedFragment
import com.xmusic.core.player.MissingAudio
import com.xmusic.core.model.PlaybackPreferences
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CachedAudioRecoveryTest {
    private class Fixture : AudioCacheManager, AppCacheCoordinator {
        val file = MissingAudio(MusicPlatform.WY, "123", AudioQuality.FLAC)
        val track = Track("wy_123", "123", "样例", "歌手", platform = MusicPlatform.WY)
        var embedded: Track? = null
        var remote: Track? = track
        var saved: Track? = null
        var lookups = 0
        var removed = false

        override suspend fun inventory(knownTracks: List<Track>): AudioCacheInventory {
            if (removed) return AudioCacheInventory()
            val entry = saved?.let { CachedFile(CachedAudioEntry(it, file.quality, null), 100L, 20L) }
            return AudioCacheInventory(listOfNotNull(entry), 100L, missing = if (entry == null) listOf(file) else emptyList())
        }
        override suspend fun embeddedTrack(file: MissingAudio) = embedded
        override suspend fun restoreMetadata(file: MissingAudio, track: Track): Boolean {
            if (removed) return false
            saved = track
            return true
        }
        override suspend fun findTrack(platform: MusicPlatform, songMid: String): Track? {
            lookups++
            return remote
        }
        override suspend fun getCacheUsage() = CacheUsageSnapshot(100L)
        override suspend fun getCacheSizeBytes() = 100L
        override fun getMaxCacheSizeBytes() = 512L
        override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String) = !removed
        override suspend fun clearAllCaches() = error("补全不应清理文件")
        override suspend fun clearOtherCaches() = error("补全不应清理片段")
        override suspend fun clearCache() = error("补全不应清理音频")
        override suspend fun updateMaxAudioCacheSizeBytes(maxBytes: Long) = error("不应调整上限")
        override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = error("不应调整上限")
    }

    @Test
    fun `只在详情页补全且重建页面后离线不再查平台`() = runTest {
        val f = Fixture()
        val vm = CachedAudioViewModel(f, f)
        vm.refresh(false)
        assertEquals(0, f.lookups)
        vm.refresh(true, recover = true)
        assertEquals(1, vm.state.value.songs.size)
        assertEquals(100L, vm.state.value.audioBytes)
        f.remote = null
        val reopened = CachedAudioViewModel(f, f)
        reopened.refresh(true, recover = true)
        assertEquals(f.track, reopened.state.value.songs.single().track)
        assertEquals(1, f.lookups)
    }

    @Test
    fun `本地有标签时不联网且错误平台不能覆盖缓存`() = runTest {
        val f = Fixture()
        f.embedded = f.track
        CachedAudioViewModel(f, f).refresh(true, recover = true)
        assertEquals(0, f.lookups)
        assertEquals(f.track, f.saved)
        val bad = Fixture()
        bad.remote = bad.track.copy(platform = MusicPlatform.KG)
        val vm = CachedAudioViewModel(bad, bad)
        repeat(2) { vm.refresh(true, recover = true) }
        assertTrue(vm.state.value.songs.isEmpty())
        assertEquals(100L, vm.state.value.unidentifiedBytes)
        assertEquals(1, bad.lookups)
    }

    @Test
    fun `调大缓存上限不触发重扫且删除和清空片段静默生效`() = runTest {
        var inventoryCalls = 0
        var evictedKey: String? = null
        var clearedIncomplete = false
        var updatedLimit = -1L
        val fragTrack = Track("wy_456", "456", "片段曲", "歌手", platform = MusicPlatform.WY)
        val fragEntry = CachedAudioEntry(fragTrack, AudioQuality.HIGH_320K, null)
        var currentFragments = listOf(CachedFragment(fragEntry, 40L, 100L, 99L))

        var diskBytes = 140L
        val cache = object : AudioCacheManager {
            override suspend fun inventory(knownTracks: List<Track>): AudioCacheInventory {
                inventoryCalls++
                val fragBytes = currentFragments.sumOf { it.cachedBytes }
                return AudioCacheInventory(
                    entries = emptyList(),
                    audioBytes = 100L + fragBytes,
                    incompleteBytes = fragBytes,
                    fragments = currentFragments
                )
            }
            override suspend fun getCacheSizeBytes() = diskBytes
            override fun getMaxCacheSizeBytes() = 512L
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) { updatedLimit = maxBytes }
            override suspend fun clearCache() {}
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String) = false
            override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) {
                evictedKey = "${platformId}_${trackId}_${qualityKey}"
                currentFragments = emptyList()
            }
            override suspend fun clearIncomplete() {
                clearedIncomplete = true
                currentFragments = emptyList()
            }
        }
        val coordinator = object : AppCacheCoordinator {
            override suspend fun findTrack(platform: MusicPlatform, songMid: String): Track? = null
            override suspend fun getCacheUsage() = CacheUsageSnapshot(140L, 20L)
            override suspend fun updateMaxAudioCacheSizeBytes(maxBytes: Long) = cache.updateMaxCacheSizeBytes(maxBytes)
            override suspend fun clearAllCaches() {}
            override suspend fun clearOtherCaches() {}
        }

        val vm = CachedAudioViewModel(cache, coordinator)
        vm.refresh(true)
        assertEquals(1, inventoryCalls)
        assertEquals(1, vm.state.value.fragments.size)
        assertEquals(40, vm.state.value.fragments.single().progressPercent)

        assertTrue(vm.setLimit(1024L))
        assertEquals(1024L, updatedLimit)
        assertEquals(1, inventoryCalls)
        assertFalse(vm.state.value.busy)

        assertTrue(vm.setLimit(50L))
        assertEquals(2, inventoryCalls)
        assertFalse(vm.state.value.busy)

        // 后台磁盘体积已变动时，即使选择更大的上限也应静默重扫保持一致
        diskBytes = 200L
        assertTrue(vm.setLimit(1024L))
        assertEquals(3, inventoryCalls)
        assertFalse(vm.state.value.busy)

        assertTrue(vm.deleteFragment(vm.state.value.fragments.single()))
        assertEquals("wy_wy_456_320k", evictedKey)
        assertTrue(vm.state.value.fragments.isEmpty())
        assertEquals(4, inventoryCalls)

        currentFragments = listOf(CachedFragment(fragEntry, 40L, 100L, 99L))
        vm.refresh(false)
        assertEquals(1, vm.state.value.fragments.size)
        assertTrue(vm.clearFragments())
        assertTrue(clearedIncomplete)
        assertTrue(vm.state.value.fragments.isEmpty())
        assertTrue(vm.setLimit(PlaybackPreferences.CACHE_DISABLED))
    }
}
