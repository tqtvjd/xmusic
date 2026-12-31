package com.xmusic.core.player

import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CacheTrackIndexTest {
    private val song = Track("a_b", "mid", "旧歌曲", "歌手", platform = MusicPlatform.WY)
    private val index = CacheTrackIndex(listOf(song))

    @Test
    fun `缺失标签仅接收规范键并还原原始歌曲标识`() {
        val file = MissingAudio.parse("wy_wy_a_b_flac")
        assertEquals("a_b", file?.songMid)
        val canonical = song.copy(id = "wy_a_b", songMid = "a_b")
        assertEquals(true, file?.matches(canonical))
        assertEquals(false, file?.matches(canonical.copy(platform = MusicPlatform.KG)))
        assertEquals(false, file?.matches(canonical.copy(songMid = "wy_a_b")))
        listOf("wy_1_flac", "tx_wy_1_flac", "wy_wy_1_invalid", "local_local_1_flac",
            "wy_wy_a?b_flac", "wy_wy__128k", "wy_wy_a_FLAC").forEach {
            assertNull(MissingAudio.parse(it))
        }
    }

    @Test
    fun `含下划线的旧缓存仅按精确键恢复且不捏造时长`() {
        val entry = index.resolve("wy_a_b_flac", null)
        assertEquals(song, entry?.track)
        assertEquals(AudioQuality.FLAC, entry?.quality)
        assertNull(entry?.durationMs)
        assertNull(index.resolve("kw_a_b_flac", null))
        assertNull(index.resolve("wy_a_b_unknown", null))
        assertNull(index.resolve("wy_a_b_FLAC", null))
    }

    @Test
    fun `冲突的标签不能被当作可删除的另一首歌曲`() {
        val entry = CachedAudioEntry(song, AudioQuality.FLAC, 100L)
        assertNull(index.resolve("wy_other_flac", entry))
        assertEquals(100L, index.resolve("wy_a_b_flac", entry)?.durationMs)
    }
}
