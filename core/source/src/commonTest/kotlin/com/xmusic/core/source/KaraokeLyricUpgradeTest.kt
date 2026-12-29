package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.LyricWord
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.Track
import com.xmusic.core.script.LxScriptEngine
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class KaraokeLyricUpgradeTest {

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun parseKrc正确解析相对行首词元偏移与双轨译文音译() {
        val langJson = """{"content":[{"type":0,"lyricContent":[["gu","shi"],["de","hua"]]},{"type":1,"lyricContent":[["The story"],["of the flower"]]}]}"""
        val langB64 = Base64.encode(langJson.encodeToByteArray())
        val rawKrc = """
            [ti:晴天]
            [language:$langB64]
            [1000,3000]<0,500,0> 故事<500,800,0>的小黄花 
            [5000,2500]<100,400,0>从出生<500,600,0>那年
        """.trimIndent()

        val parsed = KaraokeLyricParser.parseKrc(rawKrc)
        assertNotNull(parsed)
        assertTrue(parsed.isWordByWord)
        assertEquals(2, parsed.lines.size)

        val first = parsed.lines[0]
        assertEquals(1000L, first.timeMs)
        assertEquals(4000L, first.endTimeMs)
        assertEquals("故事的小黄花", first.text)
        assertEquals(first.text, first.words.joinToString("") { it.text })
        assertEquals(1000L, first.words[0].startMs)
        assertEquals(1500L, first.words[1].startMs)
        assertEquals("The story", first.translation)
        assertEquals("gu shi", first.romaji)

        val second = parsed.lines[1]
        assertEquals(5100L, second.words[0].startMs)
        assertEquals("of the flower", second.translation)
        assertEquals("de hua", second.romaji)
    }

    @Test
    fun 非逐字平台先秒出原词并静默升级为跨平台逐字歌词() = runTest {
        val kwTrack = Track(
            id = "kw_1",
            name = "晴天",
            artist = "周杰伦",
            durationMs = 269_000L,
            platform = MusicPlatform.KW,
            songMid = "kw_1"
        )
        val wyCandidate = Track(
            id = "wy_1",
            name = "晴天",
            artist = "周杰伦",
            durationMs = 269_500L,
            platform = MusicPlatform.WY,
            songMid = "wy_1"
        )
        val kwLrc = LrcParser.parse(
            """
            [00:10.00]故事的小黄花
            [00:14.00]从出生那年就飘着
            [00:18.00]童年的荡秋千
            """.trimIndent()
        )
        val wyYrc = KaraokeLyricParser.parseYrc(
            """
            [10200,3000](10200,500,0)故事(10700,500,0)的小黃花
            [14100,3500](14100,600,0)从出生(14700,800,0)那年就飘着
            [18000,3000](18000,500,0)童年的(18500,700,0)荡秋千
            """.trimIndent()
        )!!

        val repo = DefaultMusicSourceRepository(
            providers = listOf(
                StubMetadataProvider(MusicPlatform.KW, lyric = kwLrc),
                StubMetadataProvider(MusicPlatform.WY, searchTracks = listOf(wyCandidate), lyric = wyYrc)
            ),
            scriptEngine = NoOpScriptEngine()
        )

        val preliminaryList = mutableListOf<LyricData>()
        val result = repo.getLyricWithCache(kwTrack) { preliminaryList.add(it) }

        assertEquals(1, preliminaryList.size)
        assertFalse(preliminaryList.first().isWordByWord, "首次应先秒出原平台逐行 LRC")
        assertTrue(result is AppResult.Success)
        assertTrue(result.data.isWordByWord, "应成功升级为跨平台逐字歌词（含繁简归一化匹配）")
    }

    @Test
    fun 跨平台逐字升级存在固定前奏偏差时应自动平移对齐原平台时间轴() = runTest {
        val kwTrack = Track(
            id = "kw_align",
            name = "晴天",
            artist = "周杰伦",
            durationMs = 269_000L,
            platform = MusicPlatform.KW,
            songMid = "kw_align"
        )
        val wyCandidate = Track(
            id = "wy_align",
            name = "晴天",
            artist = "周杰伦",
            durationMs = 269_500L,
            platform = MusicPlatform.WY,
            songMid = "wy_align"
        )
        val kwLrc = LrcParser.parse(
            """
            [00:10.00]故事的小黄花
            [00:14.00]从出生那年就飘着
            [00:18.00]童年的荡秋千
            """.trimIndent()
        )
        // 网易云逐字歌词整体比原平台晚 600ms
        val shiftedYrc = KaraokeLyricParser.parseYrc(
            """
            [10600,3000](10600,500,0)故事(11100,500,0)的小黄花
            [14600,3500](14600,600,0)从出生(15200,800,0)那年就飘着
            [18600,3000](18600,500,0)童年的(19100,700,0)荡秋千
            """.trimIndent()
        )!!

        val repo = DefaultMusicSourceRepository(
            providers = listOf(
                StubMetadataProvider(MusicPlatform.KW, lyric = kwLrc),
                StubMetadataProvider(MusicPlatform.WY, searchTracks = listOf(wyCandidate), lyric = shiftedYrc)
            ),
            scriptEngine = NoOpScriptEngine()
        )

        val result = repo.getLyric(kwTrack)
        assertTrue(result is AppResult.Success)
        assertTrue(result.data.isWordByWord)
        val firstLine = result.data.lines[0]
        assertEquals(10_000L, firstLine.timeMs, "行起点应自动前移 600ms 对齐原平台")
        assertEquals(13_000L, firstLine.endTimeMs, "行终点应同步前移 600ms")
        assertEquals(10_000L, firstLine.words[0].startMs, "逐字起点应同步前移 600ms")
        assertEquals(10_500L, firstLine.words[1].startMs)
    }

    @Test
    fun 跨平台偏差小于刚性阈值或残差抖动过大时保留精准逐字原轴不强行拉偏() = runTest {
        val kwTrack = Track(
            id = "kw_no_shift",
            name = "晴天",
            artist = "周杰伦",
            durationMs = 269_000L,
            platform = MusicPlatform.KW,
            songMid = "kw_no_shift"
        )
        val wyCandidate = kwTrack.copy(id = "wy_no_shift", songMid = "wy_no_shift", platform = MusicPlatform.WY)
        val kwLrc = LrcParser.parse(
            """
            [00:10.00]故事的小黄花
            [00:14.00]从出生那年就飘着
            [00:18.00]童年的荡秋千
            """.trimIndent()
        )
        // 仅差 150ms（属于人工 LRC 常见打轴误差），应升级逐字但不拉偏原 YRC 时间戳
        val slightYrc = KaraokeLyricParser.parseYrc(
            """
            [10150,3000](10150,500,0)故事(10650,500,0)的小黄花
            [14150,3500](14150,600,0)从出生(14750,800,0)那年就飘着
            [18150,3000](18150,500,0)童年的(18650,700,0)荡秋千
            """.trimIndent()
        )!!

        val aligned = KaraokeLyricUpgradeMatcher.alignKaraokeUpgrade(
            targetTrack = kwTrack,
            primaryLyric = kwLrc,
            candidateTrack = wyCandidate,
            candidateLyric = slightYrc
        )
        assertNotNull(aligned)
        assertEquals(10_150L, aligned.lines[0].timeMs, "小幅偏差不应被粗糙 LRC 拉偏")
    }

    @Test
    fun 跨平台整体偏差达到350ms且残差过高无法自动平移时拒绝升级保留原词() {
        val wyTrack = Track(
            id = "wy_2694856702",
            name = "月亮照山川 (DJ版)",
            artist = "窝窝",
            durationMs = 228_046L,
            platform = MusicPlatform.WY,
            songMid = "2694856702"
        )
        val kgCandidate = wyTrack.copy(id = "kg_423", songMid = "kg_423", platform = MusicPlatform.KG, durationMs = 228_000L)
        val wyLrc = LrcParser.parse(
            """
            [00:10.73]月光它落屋檐
            [00:17.97]群山下的少年
            [00:25.34]他的身影浅浅
            [00:33.56]你看繁星闪啊闪
            [00:43.15]你看绵延高山
            """.trimIndent()
        )
        // 偏差分布 -820, -1100, -1200, -210, -180（中位数 -820ms，残差中位数 380ms > 250ms，既不能刚性平移也不应原样替换）
        val kgKrc = KaraokeLyricParser.parseKrc(
            """
            [11550,7000]<0,500,0>月光它落屋檐
            [19070,7000]<0,500,0>群山下的少年
            [26540,7000]<0,500,0>他的身影浅浅
            [33770,7000]<0,500,0>你看繁星闪啊闪
            [43330,2000]<0,500,0>你看绵延高山
            """.trimIndent()
        )!!

        val aligned = KaraokeLyricUpgradeMatcher.alignKaraokeUpgrade(
            targetTrack = wyTrack,
            primaryLyric = wyLrc,
            candidateTrack = kgCandidate,
            candidateLyric = kgKrc
        )
        assertEquals(null, aligned, "存在明显整体快慢且残差过大无法校准时必须拒绝替换")
    }

    @Test
    fun 跨平台时间轴偏移过大或时长差超限时拦截升级保留原词() = runTest {
        val kwTrack = Track(
            id = "kw_2",
            name = "晴天",
            artist = "周杰伦",
            durationMs = 269_000L,
            platform = MusicPlatform.KW,
            songMid = "kw_2"
        )
        val wyDrifted = Track(
            id = "wy_2",
            name = "晴天",
            artist = "周杰伦",
            durationMs = 269_000L,
            platform = MusicPlatform.WY,
            songMid = "wy_2"
        )
        val kwLrc = LrcParser.parse(
            """
            [00:10.00]故事的小黄花
            [00:14.00]从出生那年就飘着
            [00:18.00]童年的荡秋千
            """.trimIndent()
        )
        // 整首慢了 4 秒，必须拒绝替换
        val driftedYrc = KaraokeLyricParser.parseYrc(
            """
            [14000,3000](14000,500,0)故事(14500,500,0)的小黄花
            [18000,3500](18000,600,0)从出生(18600,800,0)那年就飘着
            [22000,3000](22000,500,0)童年的(22500,700,0)荡秋千
            """.trimIndent()
        )!!

        val repo = DefaultMusicSourceRepository(
            providers = listOf(
                StubMetadataProvider(MusicPlatform.KW, lyric = kwLrc),
                StubMetadataProvider(MusicPlatform.WY, searchTracks = listOf(wyDrifted), lyric = driftedYrc)
            ),
            scriptEngine = NoOpScriptEngine()
        )

        val result = repo.getLyric(kwTrack)
        assertTrue(result is AppResult.Success)
        assertFalse(result.data.isWordByWord, "时间轴偏差 4s 必须拦截并保留原平台 LRC")
    }

    @Test
    fun 原平台已是逐字歌词时不触发跨平台搜索() = runTest {
        val wyTrack = Track(
            id = "wy_3",
            name = "晴天",
            artist = "周杰伦",
            durationMs = 269_000L,
            platform = MusicPlatform.WY,
            songMid = "wy_3"
        )
        val wyYrc = KaraokeLyricParser.parseYrc(
            """
            [10000,3000](10000,500,0)故事(10500,500,0)的小黄花
            """.trimIndent()
        )!!
        val kgProvider = StubMetadataProvider(MusicPlatform.KG, lyric = LrcParser.parse(""))
        val repo = DefaultMusicSourceRepository(
            providers = listOf(
                StubMetadataProvider(MusicPlatform.WY, lyric = wyYrc),
                kgProvider
            ),
            scriptEngine = NoOpScriptEngine()
        )

        val result = repo.getLyric(wyTrack)
        assertTrue(result is AppResult.Success)
        assertTrue(result.data.isWordByWord)
        assertEquals(0, kgProvider.searchCount, "原平台已是逐字时不应向其他平台发搜词请求")
    }

    @Test
    fun `弱网或离线状态下应跳过跨平台逐字歌词热升级，直接返回原平台歌词`() = runTest {
        val txTrack = Track(
            id = "tx-weak-1",
            songMid = "tx-weak-1",
            name = "稻香",
            artist = "周杰伦",
            platform = MusicPlatform.TX,
            durationMs = 223_000L
        )
        val txLrc = LyricData(
            rawLrc = "",
            lines = listOf(
                LyricLine(timeMs = 10_000L, text = "对这个世界如果你有太多的抱怨"),
                LyricLine(timeMs = 15_000L, text = "跌倒了就不敢继续往前走"),
                LyricLine(timeMs = 20_000L, text = "为什么人要这么的脆弱堕落")
            )
        )
        val wyCandidate = txTrack.copy(id = "wy-weak-1", songMid = "wy-weak-1", platform = MusicPlatform.WY)
        val wyYrc = LyricData(
            rawLrc = "",
            lines = listOf(
                LyricLine(
                    timeMs = 10_000L,
                    endTimeMs = 14_000L,
                    text = "对这个世界如果你有太多的抱怨",
                    words = listOf(LyricWord(10_000L, 4_000L, "对这个世界如果你有太多的抱怨"))
                ),
                LyricLine(
                    timeMs = 15_000L,
                    endTimeMs = 19_000L,
                    text = "跌倒了就不敢继续往前走",
                    words = listOf(LyricWord(15_000L, 4_000L, "跌倒了就不敢继续往前走"))
                ),
                LyricLine(
                    timeMs = 20_000L,
                    endTimeMs = 24_000L,
                    text = "为什么人要这么的脆弱堕落",
                    words = listOf(LyricWord(20_000L, 4_000L, "为什么人要这么的脆弱堕落"))
                )
            )
        )
        var weak = true
        val memoryStorage = object : TrackMetadataCacheStorage {
            private val lyrics = mutableMapOf<String, TrackMetadataCacheEntry<LyricData>>()
            override suspend fun loadLyric(trackKey: String, nowEpochMs: Long) = lyrics[trackKey]
            override suspend fun saveLyric(trackKey: String, entry: TrackMetadataCacheEntry<LyricData>) {
                lyrics[trackKey] = entry
            }
            override suspend fun loadCover(trackKey: String, nowEpochMs: Long) = null
            override suspend fun saveCover(trackKey: String, entry: TrackMetadataCacheEntry<String>) {}
        }
        val wyProvider = StubMetadataProvider(MusicPlatform.WY, searchTracks = listOf(wyCandidate), lyric = wyYrc)
        val repo = DefaultMusicSourceRepository(
            providers = listOf(
                StubMetadataProvider(MusicPlatform.TX, lyric = txLrc),
                wyProvider
            ),
            scriptEngine = NoOpScriptEngine(),
            metadataCacheStorage = memoryStorage,
            isWeakOrOfflineNetwork = { weak }
        )

        val weakResult = repo.getLyric(txTrack)
        assertTrue(weakResult is AppResult.Success)
        assertEquals(txLrc.lines.size, weakResult.data.lines.size)
        assertEquals(0, wyProvider.searchCount, "弱网下不应发起跨平台逐字歌词并发搜词")

        // 网络恢复后再次拉取该曲歌词：因弱网落盘标记了过期，应先通过 onStale 秒出原词再静默升级为逐字歌词
        weak = false
        var staleDelivered = false
        val recoveredResult = repo.getLyricWithCache(txTrack) { staleDelivered = true }
        assertTrue(staleDelivered, "恢复网络后应先秒出本地已缓存原词")
        assertTrue(recoveredResult is AppResult.Success)
        assertTrue(recoveredResult.data.isWordByWord, "恢复正常网络后应自动静默升级为逐字歌词")
        assertEquals(1, wyProvider.searchCount)
    }

    private class StubMetadataProvider(
        override val platform: MusicPlatform,
        private val searchTracks: List<Track> = emptyList(),
        private val lyric: LyricData
    ) : MusicMetadataProvider {
        var searchCount: Int = 0

        override suspend fun search(keyword: String, page: Int, limit: Int): AppResult<SearchResult> {
            searchCount += 1
            return AppResult.Success(
                SearchResult(tracks = searchTracks, total = searchTracks.size, page = page, pageSize = limit, hasMore = false)
            )
        }

        override suspend fun getLyric(track: Track): AppResult<LyricData> = AppResult.Success(lyric)

        override suspend fun getCover(track: Track): AppResult<String> = AppResult.Success("")
    }

    private class NoOpScriptEngine : LxScriptEngine {
        override val currentInitResult: ScriptInitResult? = null

        override suspend fun loadScript(
            rawScript: String,
            scriptId: String,
            initTimeoutMs: Long
        ): AppResult<ScriptInitResult> = AppResult.Failure(AppError.UnsupportedAction("noop"))

        override suspend fun resolveMusicUrl(
            track: Track,
            quality: AudioQuality,
            timeoutMs: Long
        ): AppResult<ResolvedMusicUrl> = AppResult.Failure(AppError.UnsupportedAction("noop"))

        override fun close() = Unit
    }
}
