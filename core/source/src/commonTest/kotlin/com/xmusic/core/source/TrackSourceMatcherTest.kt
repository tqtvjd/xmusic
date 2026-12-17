package com.xmusic.core.source

import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TrackSourceMatcherTest {

    private val target = Track(
        id = "wy_1",
        songMid = "1",
        name = "晴天",
        artist = "周杰伦",
        album = "叶惠美",
        durationMs = 269_000L,
        platform = MusicPlatform.WY
    )

    @Test
    fun `高匹配候选应按分数与时长接近度降序排序`() {
        val exactTx = Track(
            id = "tx_1",
            songMid = "tx1",
            name = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            durationMs = 269_500L,
            platform = MusicPlatform.TX
        )
        val liveKw = Track(
            id = "kw_1",
            songMid = "kw1",
            name = "晴天 (Live)",
            artist = "周杰伦",
            album = "演唱会",
            durationMs = 310_000L,
            platform = MusicPlatform.KW
        )
        val unrelated = Track(
            id = "kg_1",
            songMid = "kg1",
            name = "七里香",
            artist = "周杰伦",
            album = "七里香",
            durationMs = 299_000L,
            platform = MusicPlatform.KG
        )

        val ranked = TrackSourceMatcher.rankCandidates(target, listOf(unrelated, liveKw, exactTx, target))
        assertEquals(2, ranked.size)
        assertEquals(MusicPlatform.TX, ranked[0].track.platform)
        assertEquals("最佳匹配", ranked[0].matchLabel)
        assertEquals(MusicPlatform.KW, ranked[1].track.platform)
    }

    @Test
    fun `歌名仅包含且歌手完全不同应被淘汰`() {
        val coverVersion = Track(
            id = "tx_cover",
            songMid = "c1",
            name = "晴天 (翻唱版)",
            artist = "陌生翻唱歌手",
            album = "翻唱集",
            durationMs = 269_000L,
            platform = MusicPlatform.TX
        )
        val score = TrackSourceMatcher.matchScore(target, coverVersion)
        assertTrue(score < 0, "不同歌手的包含型歌名不应匹配通过")
    }
}
