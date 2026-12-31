package com.xmusic.feature.mine

import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackPreferences
import com.xmusic.core.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class CachedAudioStateTest {
    private fun List<CachedSong>.visibleSongs(query: String, filter: CacheFilter, order: CacheSort) =
        sortedCache(order).matchingSongs(query, filter)

    @Test
    fun `未识别完整音频与碎片单独统计且微小用量不显示为零`() {
        val state = CachedAudioState(songs, 12 * 1048576, 3 * 1048576)
        assertEquals(3 * 1048576L, state.unidentifiedBytes)
        assertEquals("<0.1 MB", cacheSize(1024))
        assertEquals("0 MB", cacheSize(0))
    }

    @Test
    fun `万首歌曲排序后可重复筛选且中文按拼音排序`() {
        val many = List(10000) { high.copy(track = high.track.copy(id = it.toString()), touchedMs = it.toLong()) }
        val ordered = many.sortedCache(CacheSort.RECENT)
        assertEquals("9999", ordered.matchingSongs("night", CacheFilter.HIGH).first().track.id)
        assertEquals(0, ordered.matchingSongs("", CacheFilter.STANDARD).size)
        val names = listOf("中", "安").map { flac.copy(track = track.copy(name = it)) }
        assertEquals("安", names.sortedCache(CacheSort.NAME).first().track.name)
    }

    private val track = Track("1", "1", "晴空", "歌手甲", "清晨", platform = MusicPlatform.WY)
    private val flac = CachedSong(track, AudioQuality.FLAC, 5 * 1048576L, 2)
    private val high = CachedSong(track.copy(id = "2", name = "夜色", album = "Night"), AudioQuality.HIGH_320K, 1048576, 3)
    private val songs = listOf(flac, high)

    @Test
    fun `入口仅统计完整歌曲且不限不等于关闭`() {
        val state = CachedAudioState(songs, 9 * 1048576, 3 * 1048576, 1048576, loading = false)
        assertEquals("2 首 · 6 MB", state.subtitle(PlaybackPreferences.CACHE_UNLIMITED))
        assertEquals("音频缓存已关闭", state.subtitle(PlaybackPreferences.CACHE_DISABLED))
    }

    @Test
    fun `组合检索专辑歌手和音质并按访问时间或大小排序`() {
        assertEquals(listOf(high), songs.visibleSongs(" night ", CacheFilter.HIGH, CacheSort.NAME))
        assertEquals(listOf(flac), songs.visibleSongs("歌手", CacheFilter.LOSSLESS, CacheSort.QUALITY))
        assertEquals(emptyList(), songs.visibleSongs("晴空", CacheFilter.STANDARD, CacheSort.SIZE))
        assertEquals(high, songs.visibleSongs("", CacheFilter.ALL, CacheSort.RECENT).first())
        assertEquals(flac, songs.visibleSongs("", CacheFilter.ALL, CacheSort.SIZE).first())
    }

    @Test
    fun `同曲不同平台和音质独立选择`() {
        val hires = flac.copy(quality = AudioQuality.FLAC_24BIT)
        assertNotEquals(flac.key, hires.key)
        assertNotEquals(flac.key, flac.copy(track = track.copy(platform = MusicPlatform.TX)).key)
        assertEquals(listOf(hires, flac), (songs + hires).visibleSongs("", CacheFilter.LOSSLESS, CacheSort.QUALITY))
    }

    @Test
    fun `临时片段缓存比例与未识别片段体积计算正确`() {
        val knownFrag = CachedFragmentItem(track, AudioQuality.FLAC, 300_000L, 1_000_000L, 10L)
        val roundUpFrag = CachedFragmentItem(track, AudioQuality.FLAC, 426_000L, 1_000_000L, 12L)
        val zeroFrag = CachedFragmentItem(track, AudioQuality.FLAC, 0L, 1_000_000L, 15L)
        val unknownTotalFrag = CachedFragmentItem(high.track, AudioQuality.HIGH_320K, 200_000L, null, 20L)
        assertEquals(30, knownFrag.progressPercent)
        assertEquals(43, roundUpFrag.progressPercent)
        assertEquals(0, zeroFrag.progressPercent)
        assertEquals(null, unknownTotalFrag.progressPercent)
        val state = CachedAudioState(
            songs = songs,
            audioBytes = 7 * 1048576L,
            fragmentBytes = 1_000_000L,
            fragments = listOf(knownFrag, unknownTotalFrag)
        )
        assertEquals(500_000L, state.unidentifiedFragmentBytes)
    }
}
