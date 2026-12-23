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

    @Test
    fun `原曲非伴奏时应直接淘汰伴奏版并压低DJ或Live异版本`() {
        val accompaniment = Track(
            id = "tx_inst",
            songMid = "inst1",
            name = "晴天 (伴奏)",
            artist = "周杰伦",
            album = "叶惠美",
            durationMs = 269_000L,
            platform = MusicPlatform.TX
        )
        val djVersion = Track(
            id = "kw_dj",
            songMid = "dj1",
            name = "晴天 (DJ版)",
            artist = "周杰伦",
            album = "DJ合集",
            durationMs = 269_000L,
            platform = MusicPlatform.KW
        )
        val studioVersion = Track(
            id = "kg_studio",
            songMid = "s1",
            name = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            durationMs = 269_000L,
            platform = MusicPlatform.KG
        )

        assertTrue(TrackSourceMatcher.matchScore(target, accompaniment) < 0, "伴奏版应被直接淘汰")
        val djScore = TrackSourceMatcher.matchScore(target, djVersion)
        val studioScore = TrackSourceMatcher.matchScore(target, studioVersion)
        assertTrue(studioScore > djScore, "录音室版得分($studioScore)应显著高于DJ版($djScore)")
    }

    @Test
    fun `清洗装饰后缀与繁简字以及歌手别名后应精准匹配`() {
        val src = Track(
            id = "wy_ost",
            songMid = "ost1",
            name = "青花瓷 (《某某剧集》主题曲) - 国语版",
            artist = "周杰倫 / 合唱嘉宾",
            durationMs = 239_000L,
            platform = MusicPlatform.WY
        )
        val cand = Track(
            id = "tx_clean",
            songMid = "c1",
            name = "青花瓷 (2007专辑版)",
            artist = "周杰伦",
            durationMs = 239_200L,
            platform = MusicPlatform.TX
        )
        val keywords = TrackSourceMatcher.buildSearchKeywords(src)
        assertEquals("青花瓷 周杰倫", keywords.primary)
        assertEquals("青花瓷", keywords.fallbackNameOnly)
        assertTrue(TrackSourceMatcher.matchScore(src, cand) >= 9, "装饰后缀与繁简差异应得到高匹配分")

        val easonSrc = Track(
            id = "wy_eason",
            songMid = "e1",
            name = "十年",
            artist = "陈奕迅 (Eason Chan)",
            durationMs = 205_000L,
            platform = MusicPlatform.WY
        )
        val easonCand = Track(
            id = "kg_eason",
            songMid = "e2",
            name = "十年",
            artist = "Eason Chan",
            durationMs = 205_000L,
            platform = MusicPlatform.KG
        )
        assertTrue(TrackSourceMatcher.matchScore(easonSrc, easonCand) >= 9, "括号内英文别名应匹配成功")
    }

    @Test
    fun `元数据标称30秒试听与非Live异时长应前置淘汰`() {
        val trialCandidate = target.copy(id = "tx_trial", platform = MusicPlatform.TX, durationMs = 30_000L)
        val mismatchCandidate = target.copy(id = "tx_short", platform = MusicPlatform.TX, durationMs = 180_000L)
        assertTrue(TrackSourceMatcher.matchScore(target, trialCandidate) < 0, "标称 30 秒试听切片应直接淘汰")
        assertTrue(TrackSourceMatcher.matchScore(target, mismatchCandidate) < 0, "非 Live 标称时长差 >= 30s 应直接淘汰")
    }

    @Test
    fun `单平台存在5条同曲候选时应全部保留供动态轮转`() {
        val fiveTx = (1..5).map { idx ->
            target.copy(
                id = "tx_$idx",
                songMid = "m$idx",
                platform = MusicPlatform.TX,
                durationMs = target.durationMs + idx * 500L
            )
        }
        val ranked = TrackSourceMatcher.rankCandidates(target, fiveTx)
        assertEquals(5, ranked.size, "单平台 5 条有效候选应全部保留")
    }

    @Test
    fun `连字符歌名与版本词搜索不应被误清洗且错歌不应误匹配`() {
        val antiHero = target.copy(name = "Anti-Hero", artist = "Taylor Swift")
        assertEquals("Anti-Hero Taylor Swift", TrackSourceMatcher.buildSearchKeywords(antiHero).primary)

        val inst = target.copy(name = "青花瓷 (伴奏)", artist = "周杰伦")
        assertTrue(
            TrackSourceMatcher.buildSearchKeywords(inst).primary.contains("伴奏"),
            "伴奏版本词在搜索关键词中必须保留"
        )

        val part1 = target.copy(name = "Love - Part 1", artist = "ArtistA")
        val part2 = target.copy(id = "tx_p2", platform = MusicPlatform.TX, name = "Love - Part 2", artist = "ArtistA")
        assertTrue(TrackSourceMatcher.matchScore(part1, part2) < 0, "Love - Part 1 与 Love - Part 2 不应被洗成同一首歌")
    }
}
