package com.xmusic.feature.mine

import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RecentPlaybackTest {
    private val history = (1..14).map {
        Track(id = "$it", songMid = "$it", name = "歌曲$it", artist = "歌手", platform = MusicPlatform.WY)
    }

    @Test
    fun `不超过十首时保留全部记录且隐藏查看全部`() {
        for (count in 0..10) {
            val tracks = history.take(count)
            val recent = RecentPlayback(tracks)
            assertEquals(tracks, recent.tracks)
            assertFalse(recent.hasMore)
        }
    }

    @Test
    fun `超过十首时仅按原顺序取前十首并显示查看全部`() {
        for (count in 11..14) {
            val recent = RecentPlayback(history.take(count))
            assertEquals(history.take(10), recent.tracks)
            assertTrue(recent.hasMore)
        }
    }
}
