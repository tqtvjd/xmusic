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

    @Test
    fun `同名不同歌手歌曲水星逆行在歌词和换源场景均应拦截`() {
        val targetSihai = Track(
            id = "kw_sihai",
            songMid = "sihai_1",
            name = "水星逆行",
            artist = "四海foresea",
            album = "水星逆行",
            durationMs = 215_000L,
            platform = MusicPlatform.KW
        )
        val candidateShiga = Track(
            id = "wy_shiga",
            songMid = "shiga_1",
            name = "水星逆行",
            artist = "连诗雅",
            album = "水星逆行",
            durationMs = 215_500L,
            platform = MusicPlatform.WY
        )

        // 歌词匹配场景（allowSingerMismatch = false）必须严格拦截
        assertTrue(
            TrackSourceMatcher.matchScore(
                targetSihai,
                candidateShiga,
                strictDurationFilter = false,
                allowSingerMismatch = false
            ) < 0,
            "同名异歌手在歌词匹配中必须被拦截"
        )
        // 单曲专辑名与歌名相同时，换源场景（allowSingerMismatch = true）同样不得误放行
        assertTrue(
            TrackSourceMatcher.matchScore(
                targetSihai,
                candidateShiga,
                strictDurationFilter = true,
                allowSingerMismatch = true
            ) < 0,
            "单曲同名专辑不足以证明同名异歌手为同一首歌"
        )
        assertTrue(
            TrackSourceMatcher.rankCandidates(targetSihai, listOf(candidateShiga)).isEmpty(),
            "同名异歌手不应进入换源候选列表"
        )

        // 单曲专辑带 (Single) / - Single / (单曲) 后缀时同样不得绕过同名异歌手拦截
        for (singleAlbum in listOf("水星逆行 (Single)", "水星逆行 - Single", "水星逆行 (单曲)", "水星逆行 - EP")) {
            val s1 = targetSihai.copy(album = singleAlbum)
            val s2 = candidateShiga.copy(album = singleAlbum)
            assertTrue(
                TrackSourceMatcher.matchScore(s1, s2, strictDurationFilter = true, allowSingerMismatch = true) < 0,
                "带单曲后缀的同名专辑《$singleAlbum》不得绕过同名异歌手防线"
            )
        }
    }

    @Test
    fun `未知歌手允许兜底且跨语种艺名仅在非单曲同专辑近时长下允许换源`() {
        val unknownArtistCandidate = target.copy(
            id = "tx_unknown",
            platform = MusicPlatform.TX,
            artist = ""
        )
        assertTrue(
            TrackSourceMatcher.matchScore(target, unknownArtistCandidate, allowSingerMismatch = false) >= TrackSourceMatcher.MIN_LYRIC_MATCH_SCORE,
            "候选歌手为空时应保留未知歌手兜底能力"
        )

        val crossLangCandidate = target.copy(
            id = "tx_en",
            platform = MusicPlatform.TX,
            artist = "Jay Chou",
            album = "叶惠美",
            durationMs = target.durationMs + 1_000L
        )
        assertTrue(
            TrackSourceMatcher.matchScore(target, crossLangCandidate, allowSingerMismatch = false) < 0,
            "歌词匹配场景严禁零歌手分命中"
        )
        assertTrue(
            TrackSourceMatcher.matchScore(target, crossLangCandidate, allowSingerMismatch = true) >= TrackSourceMatcher.MIN_SWITCH_MATCH_SCORE,
            "换源场景在非单曲同专辑且时长差 <= 3s 的极强证据下允许跨语种艺名兜底"
        )
    }

    @Test
    fun `合唱与独唱部分重叠时时长差超6秒应拦截且不同时长DJ版应拦截`() {
        val duetTrack = Track(
            id = "wy_2752391304",
            songMid = "2752391304",
            name = "月亮照山川",
            artist = "窝窝 / 如風",
            album = "月亮照山川",
            durationMs = 208_980L,
            platform = MusicPlatform.WY
        )
        val soloDifferentSong = Track(
            id = "kg_solo",
            songMid = "kg_solo",
            name = "月亮照山川",
            artist = "窝窝",
            album = "月亮照山川",
            durationMs = 197_000L,
            platform = MusicPlatform.KG
        )
        val sameDuetMissingFeat = soloDifferentSong.copy(id = "kg_same", durationMs = 204_500L)
        val exactDuet = duetTrack.copy(id = "kg_duet", platform = MusicPlatform.KG, durationMs = 208_500L)

        assertTrue(
            TrackSourceMatcher.matchScore(duetTrack, soloDifferentSong, strictDurationFilter = true) < 0,
            "合唱与独唱部分歌手重叠且时长差 > 6s 应拦截（避免同名异曲）"
        )
        val partialScore = TrackSourceMatcher.matchScore(duetTrack, sameDuetMissingFeat, strictDurationFilter = true)
        val exactScore = TrackSourceMatcher.matchScore(duetTrack, exactDuet, strictDurationFilter = true)
        assertTrue(partialScore >= TrackSourceMatcher.MIN_SWITCH_MATCH_SCORE, "时长差 <= 6s 的缺标合唱仍允许匹配")
        assertTrue(exactScore > partialScore, "完整歌手匹配得分应高于部分重叠")

        val dj228 = Track(
            id = "wy_dj",
            songMid = "2694856702",
            name = "月亮照山川 (DJ版)",
            artist = "窝窝",
            album = "月亮照山川",
            durationMs = 228_046L,
            platform = MusicPlatform.WY
        )
        val dj206 = dj228.copy(id = "kg_dj_206", platform = MusicPlatform.KG, name = "月亮照山川 (DJLHN版)", durationMs = 206_000L)
        val dj228Same = dj228.copy(id = "kg_dj_228", platform = MusicPlatform.KG, name = "月亮照山川 (DJ默涵版)", durationMs = 228_000L)
        assertTrue(TrackSourceMatcher.matchScore(dj228, dj206, strictDurationFilter = true) < 0, "不同编曲 DJ 版时长差 > 10s 应拦截")
        assertTrue(TrackSourceMatcher.matchScore(dj228, dj228Same, strictDurationFilter = true) >= TrackSourceMatcher.MIN_SWITCH_MATCH_SCORE)
    }
}
