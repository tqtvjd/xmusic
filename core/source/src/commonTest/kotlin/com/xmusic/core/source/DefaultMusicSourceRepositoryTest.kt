package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.isSourceCooldown
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.ScriptInitResult
import com.xmusic.core.model.ScriptMeta
import com.xmusic.core.model.ScriptSourceCapability
import com.xmusic.core.model.Track
import com.xmusic.core.script.LxScriptEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DefaultMusicSourceRepositoryTest {

    private class FakeProvider(override val platform: MusicPlatform) : MusicMetadataProvider {
        var searchCalled = false
        override suspend fun search(keyword: String, page: Int, limit: Int): AppResult<SearchResult> {
            searchCalled = true
            return AppResult.Success(
                SearchResult(
                    tracks = listOf(Track("${platform.id}_1", "1", keyword, "歌手", platform = platform)),
                    total = 1,
                    page = page,
                    pageSize = limit,
                    hasMore = false
                )
            )
        }

        override suspend fun getLyric(track: Track): AppResult<LyricData> {
            return AppResult.Success(LyricData(rawLrc = "[00:00.00]歌词"))
        }
    }

    private class FakeScriptEngine(
        override val currentInitResult: ScriptInitResult? = null,
        private val resolver: (Track, AudioQuality) -> AppResult<ResolvedMusicUrl>
    ) : LxScriptEngine {
        override val currentSessionGeneration = 1L
        val attemptedQualities = mutableListOf<AudioQuality>()

        override suspend fun loadScript(rawScript: String, scriptId: String, initTimeoutMs: Long) =
            AppResult.Failure(AppError.UnsupportedAction("unused"))

        override suspend fun resolveMusicUrl(
            track: Track,
            quality: AudioQuality,
            timeoutMs: Long
        ): AppResult<ResolvedMusicUrl> {
            attemptedQualities.add(quality)
            return resolver(track, quality)
        }

        override fun close() = Unit
    }

    private class LyricProvider(
        override val platform: MusicPlatform,
        private val lyricLines: List<LyricLine>,
        private val searchTracks: List<Track> = emptyList()
    ) : MusicMetadataProvider {
        var lyricCalls = 0
        var coverCalls = 0

        override suspend fun search(keyword: String, page: Int, limit: Int): AppResult<SearchResult> {
            return AppResult.Success(
                SearchResult(
                    tracks = searchTracks,
                    total = searchTracks.size,
                    page = page,
                    pageSize = limit,
                    hasMore = false
                )
            )
        }

        override suspend fun getCover(track: Track): AppResult<String> {
            coverCalls++
            return AppResult.Failure(AppError.UnsupportedAction("unused"))
        }

        override suspend fun getLyric(track: Track): AppResult<LyricData> {
            lyricCalls++
            return AppResult.Success(
                LyricData(rawLrc = lyricLines.joinToString("\n"), lines = lyricLines)
            )
        }
    }

    private class FakeMetadataCacheStorage(
        var lyric: LyricData? = null,
        var cover: String? = null
    ) : TrackMetadataCacheStorage {
        override suspend fun loadLyric(trackKey: String, nowEpochMs: Long) =
            lyric?.let { TrackMetadataCacheEntry(it, nowEpochMs) }

        override suspend fun saveLyric(trackKey: String, entry: TrackMetadataCacheEntry<LyricData>) {
            lyric = entry.value
        }

        override suspend fun loadCover(trackKey: String, nowEpochMs: Long) =
            cover?.let { TrackMetadataCacheEntry(it, nowEpochMs) }

        override suspend fun saveCover(trackKey: String, entry: TrackMetadataCacheEntry<String>) {
            cover = entry.value
        }
    }

    private val kwTrack = Track("kw_1", "1", "测试", "歌手", platform = MusicPlatform.KW)

    @Test
    fun `空关键词不请求网络且未支持平台返回 UnsupportedAction`() = runTest {
        val kwProvider = FakeProvider(MusicPlatform.KW)
        val engine = FakeScriptEngine { _, _ -> AppResult.Failure(AppError.ScriptInitFailed("未初始化")) }
        val repo = DefaultMusicSourceRepository(listOf(kwProvider), engine)

        val emptyRes = repo.search(MusicPlatform.KW, "   ")
        assertIs<AppResult.Success<SearchResult>>(emptyRes)
        assertTrue(emptyRes.data.tracks.isEmpty())
        assertTrue(!kwProvider.searchCalled)

        val unsupported = repo.search(MusicPlatform.TX, "测试")
        assertIs<AppResult.Failure>(unsupported)
        assertIs<AppError.UnsupportedAction>(unsupported.error)
    }

    @Test
    fun `整源维护时不逐档重复解析`() = runTest {
        val engine = FakeScriptEngine { _, _ ->
            AppResult.Failure(AppError.ScriptExecutionFailed("音源正在维护，预计完成时间待定"))
        }
        val repo = DefaultMusicSourceRepository(listOf(FakeProvider(MusicPlatform.KW)), engine)
        val result = repo.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.FLAC, allowFallback = true)
        assertIs<AppResult.Failure>(result)
        assertEquals(1, engine.attemptedQualities.size)
    }

    @Test
    fun `高音质解析失败时自动降级到可用音质`() = runTest {
        val initResult = ScriptInitResult(
            meta = ScriptMeta("s1", "测试源"),
            sources = mapOf(
                "kw" to ScriptSourceCapability(
                    platformId = "kw",
                    name = "酷我",
                    actions = listOf("musicUrl"),
                    qualities = listOf("128k", "320k", "flac")
                )
            )
        )
        val engine = FakeScriptEngine(initResult) { track, quality ->
            if (quality == AudioQuality.HIGH_320K) {
                AppResult.Success(ResolvedMusicUrl("https://mock.local/320.mp3", quality, track.platform))
            } else {
                AppResult.Failure(AppError.ScriptExecutionFailed("该音质暂不可用"))
            }
        }
        val repo = DefaultMusicSourceRepository(listOf(FakeProvider(MusicPlatform.KW)), engine)

        val result = repo.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.FLAC, allowFallback = true)

        assertIs<AppResult.Success<ResolvedMusicUrl>>(result)
        assertEquals(AudioQuality.HIGH_320K, result.data.quality)
        assertEquals(listOf(AudioQuality.FLAC, AudioQuality.HIGH_320K), engine.attemptedQualities)
    }

    @Test
    fun `禁用降级或脚本未初始化时不重试`() = runTest {
        val noFallbackEngine = FakeScriptEngine { _, _ ->
            AppResult.Failure(AppError.ScriptExecutionFailed("失败"))
        }
        val repo1 = DefaultMusicSourceRepository(listOf(FakeProvider(MusicPlatform.KW)), noFallbackEngine)
        val r1 = repo1.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.FLAC, allowFallback = false)
        assertIs<AppResult.Failure>(r1)
        assertEquals(listOf(AudioQuality.FLAC), noFallbackEngine.attemptedQualities)

        val uninitEngine = FakeScriptEngine { _, _ ->
            AppResult.Failure(AppError.ScriptInitFailed("尚未初始化"))
        }
        val repo2 = DefaultMusicSourceRepository(listOf(FakeProvider(MusicPlatform.KW)), uninitEngine)
        val r2 = repo2.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.FLAC, allowFallback = true)
        assertIs<AppResult.Failure>(r2)
        assertIs<AppError.ScriptInitFailed>(r2.error)
        assertEquals(listOf(AudioQuality.FLAC), uninitEngine.attemptedQualities)
    }

    @Test
    fun `相同歌曲与音质命中直链缓存且失效后重新解析`() = runTest {
        var callCount = 0
        val engine = FakeScriptEngine { track, quality ->
            callCount++
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${track.id}_$callCount.mp3", quality, track.platform))
        }
        val repo = DefaultMusicSourceRepository(listOf(FakeProvider(MusicPlatform.KW)), engine)

        val first = repo.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.STANDARD_128K)
        assertIs<AppResult.Success<ResolvedMusicUrl>>(first)
        assertEquals(1, callCount)

        val second = repo.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.STANDARD_128K)
        assertIs<AppResult.Success<ResolvedMusicUrl>>(second)
        assertEquals(1, callCount)
        assertEquals(first.data.url, second.data.url)

        repo.invalidatePlayUrlCache(kwTrack, AudioQuality.STANDARD_128K)

        val third = repo.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.STANDARD_128K)
        assertIs<AppResult.Success<ResolvedMusicUrl>>(third)
        assertEquals(2, callCount)
    }

    @Test
    fun `原平台歌词为空时按同名歌曲跨平台补取`() = runTest {
        val target = Track(
            id = "kw_1",
            songMid = "1",
            name = "夜曲",
            artist = "周杰伦",
            album = "十一月的萧邦",
            durationMs = 227_000L,
            platform = MusicPlatform.KW
        )
        val candidate = Track(
            id = "tx_2",
            songMid = "2",
            name = "夜曲",
            artist = "周杰伦",
            album = "十一月的萧邦",
            durationMs = 228_000L,
            platform = MusicPlatform.TX
        )
        val kwProvider = LyricProvider(MusicPlatform.KW, lyricLines = emptyList())
        val txProvider = LyricProvider(
            platform = MusicPlatform.TX,
            lyricLines = listOf(LyricLine(1_000L, "夜曲")),
            searchTracks = listOf(candidate)
        )
        val repo = DefaultMusicSourceRepository(
            providers = listOf(kwProvider, txProvider),
            scriptEngine = FakeScriptEngine { _, _ ->
                AppResult.Failure(AppError.ScriptExecutionFailed("unused"))
            }
        )

        val result = repo.getLyric(target)

        assertIs<AppResult.Success<LyricData>>(result)
        assertEquals(listOf("夜曲"), result.data.lines.map { it.text })
    }

    @Test
    fun `跨平台匹配不到同名歌曲时保留原平台空歌词结果`() = runTest {
        val target = Track(
            id = "kw_1",
            songMid = "1",
            name = "夜曲",
            artist = "周杰伦",
            durationMs = 227_000L,
            platform = MusicPlatform.KW
        )
        val unrelated = Track(
            id = "tx_3",
            songMid = "3",
            name = "稻香",
            artist = "周杰伦",
            durationMs = 223_000L,
            platform = MusicPlatform.TX
        )
        val kwProvider = LyricProvider(MusicPlatform.KW, lyricLines = emptyList())
        val txProvider = LyricProvider(
            platform = MusicPlatform.TX,
            lyricLines = listOf(LyricLine(1_000L, "稻香")),
            searchTracks = listOf(unrelated)
        )
        val repo = DefaultMusicSourceRepository(
            providers = listOf(kwProvider, txProvider),
            scriptEngine = FakeScriptEngine { _, _ ->
                AppResult.Failure(AppError.ScriptExecutionFailed("unused"))
            }
        )

        val result = repo.getLyric(target)

        assertIs<AppResult.Success<LyricData>>(result)
        assertTrue(result.data.lines.isEmpty())
    }

    @Test
    fun `歌词命中本地缓存时不再请求平台`() = runTest {
        val track = Track(
            id = "kw_1",
            songMid = "1",
            name = "夜曲",
            artist = "周杰伦",
            platform = MusicPlatform.KW
        )
        val provider = LyricProvider(MusicPlatform.KW, lyricLines = emptyList())
        val storage = FakeMetadataCacheStorage(
            lyric = LyricData(rawLrc = "cached", lines = listOf(LyricLine(1_000L, "缓存歌词")))
        )
        val repo = DefaultMusicSourceRepository(
            providers = listOf(provider),
            scriptEngine = FakeScriptEngine { _, _ ->
                AppResult.Failure(AppError.ScriptExecutionFailed("unused"))
            },
            metadataCacheStorage = storage
        )

        val result = repo.getLyric(track)

        assertIs<AppResult.Success<LyricData>>(result)
        assertEquals("cached", result.data.rawLrc)
        assertEquals(0, provider.lyricCalls)
    }

    @Test
    fun `封面命中本地缓存时不再请求平台`() = runTest {
        val track = Track(
            id = "kw_1",
            songMid = "1",
            name = "夜曲",
            artist = "周杰伦",
            platform = MusicPlatform.KW
        )
        val provider = LyricProvider(MusicPlatform.KW, lyricLines = emptyList())
        val storage = FakeMetadataCacheStorage(cover = "https://cached.jpg")
        val repo = DefaultMusicSourceRepository(
            providers = listOf(provider),
            scriptEngine = FakeScriptEngine { _, _ ->
                AppResult.Failure(AppError.ScriptExecutionFailed("unused"))
            },
            metadataCacheStorage = storage
        )

        val result = repo.getCover(track)

        assertIs<AppResult.Success<String>>(result)
        assertEquals("https://cached.jpg", result.data)
        assertEquals(0, provider.coverCalls)
    }

    @Test
    fun `偏好低音质不可用时按先降后升就近顺序尝试其他音质`() = runTest {
        val track = Track(
            id = "kw_10",
            songMid = "10",
            name = "七里香",
            artist = "周杰伦",
            platform = MusicPlatform.KW
        )
        val attemptedFrom128 = mutableListOf<AudioQuality>()
        val repo128 = DefaultMusicSourceRepository(
            providers = emptyList(),
            scriptEngine = FakeScriptEngine { _, quality ->
                attemptedFrom128 += quality
                if (quality == AudioQuality.FLAC) {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/flac.flac", quality, MusicPlatform.KW))
                } else {
                    AppResult.Failure(AppError.ScriptExecutionFailed("无该音质"))
                }
            }
        )
        val res128 = repo128.resolvePlayUrl(track, preferredQuality = AudioQuality.STANDARD_128K, allowFallback = true)
        assertIs<AppResult.Success<ResolvedMusicUrl>>(res128)
        assertEquals(AudioQuality.FLAC, res128.data.quality)
        assertEquals(listOf(AudioQuality.STANDARD_128K, AudioQuality.HIGH_320K, AudioQuality.FLAC), attemptedFrom128)

        val attemptedFrom320 = mutableListOf<AudioQuality>()
        val repo320 = DefaultMusicSourceRepository(
            providers = emptyList(),
            scriptEngine = FakeScriptEngine { _, quality ->
                attemptedFrom320 += quality
                if (quality == AudioQuality.FLAC) {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/flac2.flac", quality, MusicPlatform.KW))
                } else {
                    AppResult.Failure(AppError.ScriptExecutionFailed("无该音质"))
                }
            }
        )
        val res320 = repo320.resolvePlayUrl(track, preferredQuality = AudioQuality.HIGH_320K, allowFallback = true)
        assertIs<AppResult.Success<ResolvedMusicUrl>>(res320)
        assertEquals(AudioQuality.FLAC, res320.data.quality)
        assertEquals(listOf(AudioQuality.HIGH_320K, AudioQuality.STANDARD_128K, AudioQuality.FLAC), attemptedFrom320)
    }

    @Test
    fun `歌词兜底拦截同名异歌手且高分同歌手候选优先于逐字平台低分候选`() = runTest {
        val targetSihai = Track(
            id = "kw_sihai",
            songMid = "sihai_1",
            name = "水星逆行",
            artist = "四海foresea",
            album = "水星逆行",
            durationMs = 215_000L,
            platform = MusicPlatform.KW
        )
        val wyWrongArtist = Track(
            id = "wy_shiga",
            songMid = "shiga_1",
            name = "水星逆行",
            artist = "连诗雅",
            album = "水星逆行",
            durationMs = 215_000L,
            platform = MusicPlatform.WY
        )
        val wyLowScoreSameArtist = Track(
            id = "wy_sihai_dj",
            songMid = "sihai_dj",
            name = "水星逆行 (DJ版)",
            artist = "四海foresea",
            album = "DJ合集",
            durationMs = 215_000L,
            platform = MusicPlatform.WY
        )
        val txExactSameArtist = Track(
            id = "tx_sihai",
            songMid = "tx_sihai_1",
            name = "水星逆行",
            artist = "四海foresea",
            album = "水星逆行",
            durationMs = 215_200L,
            platform = MusicPlatform.TX
        )

        // 场景1：仅 WY 存在连诗雅同名歌曲时，必须拦截并保留原平台空歌词，绝不错配连诗雅歌词
        val repoOnlyWrongArtist = DefaultMusicSourceRepository(
            providers = listOf(
                LyricProvider(MusicPlatform.KW, lyricLines = emptyList()),
                LyricProvider(
                    platform = MusicPlatform.WY,
                    lyricLines = listOf(LyricLine(1_000L, "连诗雅版本歌词")),
                    searchTracks = listOf(wyWrongArtist)
                )
            ),
            scriptEngine = FakeScriptEngine { _, _ -> AppResult.Failure(AppError.ScriptExecutionFailed("unused")) }
        )
        val wrongArtistResult = repoOnlyWrongArtist.getLyric(targetSihai)
        assertIs<AppResult.Success<LyricData>>(wrongArtistResult)
        assertTrue(wrongArtistResult.data.lines.isEmpty(), "绝不能将连诗雅的同名歌词匹配给四海foresea")

        // 场景2：TX 有高分原版，WY 仅有低分 DJ 异版本时，TX 高分候选必须优先于 WY 逐字平台加成
        val repoRanking = DefaultMusicSourceRepository(
            providers = listOf(
                LyricProvider(MusicPlatform.KW, lyricLines = emptyList()),
                LyricProvider(
                    platform = MusicPlatform.WY,
                    lyricLines = listOf(LyricLine(1_000L, "WY_DJ版歌词")),
                    searchTracks = listOf(wyWrongArtist, wyLowScoreSameArtist)
                ),
                LyricProvider(
                    platform = MusicPlatform.TX,
                    lyricLines = listOf(LyricLine(1_000L, "四海foresea原版歌词")),
                    searchTracks = listOf(txExactSameArtist)
                )
            ),
            scriptEngine = FakeScriptEngine { _, _ -> AppResult.Failure(AppError.ScriptExecutionFailed("unused")) }
        )
        val rankedResult = repoRanking.getLyric(targetSihai)
        assertIs<AppResult.Success<LyricData>>(rankedResult)
        assertEquals(listOf("四海foresea原版歌词"), rankedResult.data.lines.map { it.text })
    }

    @Test
    fun `手动换歌词支持跨平台与同平台多版本搜索并直拉原始歌词不触发热升级`() = runTest {
        val target = Track(
            id = "wy_orig",
            songMid = "orig",
            name = "月亮照山川 (DJ版)",
            artist = "窝窝",
            durationMs = 228_000L,
            platform = MusicPlatform.WY
        )
        val wySamePlatformAlt = target.copy(id = "wy_alt", songMid = "alt", name = "月亮照山川 (DJ版)", durationMs = 228_100L)
        val kgCand = target.copy(id = "kg_1", songMid = "kg1", name = "月亮照山川 (DJ默涵版)", durationMs = 228_050L, platform = MusicPlatform.KG)
        val kwOther = target.copy(id = "kw_other", songMid = "kw1", name = "完全不同的歌", artist = "其他歌手", durationMs = 200_000L, platform = MusicPlatform.KW)

        val wyProvider = LyricProvider(
            platform = MusicPlatform.WY,
            lyricLines = listOf(LyricLine(1_000L, "原平台直拉歌词")),
            searchTracks = listOf(wySamePlatformAlt)
        )
        val kgProvider = LyricProvider(
            platform = MusicPlatform.KG,
            lyricLines = listOf(LyricLine(1_000L, "酷狗歌词")),
            searchTracks = listOf(kgCand)
        )
        val kwProvider = LyricProvider(
            platform = MusicPlatform.KW,
            lyricLines = listOf(LyricLine(1_000L, "酷我自定义关键词歌词")),
            searchTracks = listOf(kwOther)
        )

        val repo = DefaultMusicSourceRepository(
            providers = listOf(wyProvider, kgProvider, kwProvider),
            scriptEngine = FakeScriptEngine { _, _ -> AppResult.Failure(AppError.ScriptExecutionFailed("unused")) }
        )

        val autoCandidates = assertIs<AppResult.Success<List<com.xmusic.core.model.LyricSearchCandidate>>>(
            repo.searchLyricCandidates(target)
        ).data
        assertEquals(2, autoCandidates.size, "默认按曲目搜索应包含同平台与跨平台匹配候选并过滤无关曲目")
        assertTrue(autoCandidates.any { it.track.id == "wy_alt" })
        assertTrue(autoCandidates.any { it.track.id == "kg_1" })

        val customCandidates = assertIs<AppResult.Success<List<com.xmusic.core.model.LyricSearchCandidate>>>(
            repo.searchLyricCandidates(target, keyword = "完全不同的歌")
        ).data
        assertEquals(3, customCandidates.size, "自定义关键词搜索应保留全部搜索结果供用户挑选")

        val direct = assertIs<AppResult.Success<LyricData>>(repo.getLyricDirect(wySamePlatformAlt)).data
        assertEquals(listOf("原平台直拉歌词"), direct.lines.map { it.text })
    }

    @Test
    fun `聚合脚本识别与放宽单音质解析超时`() = runTest {
        val normalInit = ScriptInitResult(
            meta = ScriptMeta("normal", "普通单源脚本"),
            sources = mapOf(
                "kw" to ScriptSourceCapability("kw", "酷我", actions = listOf("musicUrl"), qualities = listOf("128k", "320k"))
            )
        )
        val aggregateInit = ScriptInitResult(
            meta = ScriptMeta("agg", "仓库音源整合", description = "把多个音源合成一个"),
            sources = mapOf(
                "kw" to ScriptSourceCapability("kw", "酷我", actions = listOf("musicUrl"), qualities = listOf("128k", "320k"))
            )
        )
        val renamedAggregateInit = ScriptInitResult(
            meta = ScriptMeta(
                id = "renamed",
                name = "我的自定义源",
                rawScript = "var providers=[]; request({ method: 'HEAD', headers: { Range: 'bytes=0-2047' } });"
            ),
            sources = mapOf(
                "wy" to ScriptSourceCapability("wy", "网易云"),
                "tx" to ScriptSourceCapability("tx", "QQ"),
                "kw" to ScriptSourceCapability("kw", "酷我")
            )
        )
        assertFalse(isAggregateScript(normalInit))
        assertTrue(isAggregateScript(aggregateInit))
        assertTrue(isAggregateScript(renamedAggregateInit))

        class DelayedScriptEngine(override val currentInitResult: ScriptInitResult?) : LxScriptEngine {
            override val currentSessionGeneration = 1L
            val attempted = mutableListOf<AudioQuality>()
            override suspend fun loadScript(rawScript: String, scriptId: String, initTimeoutMs: Long) =
                AppResult.Failure(AppError.UnsupportedAction("unused"))
            override suspend fun resolveMusicUrl(track: Track, quality: AudioQuality, timeoutMs: Long): AppResult<ResolvedMusicUrl> {
                attempted.add(quality)
                if (quality == AudioQuality.HIGH_320K) {
                    delay(4_500L)
                }
                return AppResult.Success(ResolvedMusicUrl("https://mock.local/${quality.lxKey}.mp3", quality, track.platform))
            }
            override fun close() = Unit
        }

        val normalEngine = DelayedScriptEngine(normalInit)
        val normalRepo = DefaultMusicSourceRepository(emptyList(), normalEngine)
        val normalRes = assertIs<AppResult.Success<ResolvedMusicUrl>>(
            normalRepo.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.HIGH_320K, allowFallback = true)
        )
        assertEquals(AudioQuality.STANDARD_128K, normalRes.data.quality)
        assertEquals(listOf(AudioQuality.HIGH_320K, AudioQuality.STANDARD_128K), normalEngine.attempted)

        val aggEngine = DelayedScriptEngine(aggregateInit)
        val aggRepo = DefaultMusicSourceRepository(emptyList(), aggEngine)
        val aggRes = assertIs<AppResult.Success<ResolvedMusicUrl>>(
            aggRepo.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.HIGH_320K, allowFallback = true)
        )
        assertEquals(AudioQuality.HIGH_320K, aggRes.data.quality)
        assertEquals(listOf(AudioQuality.HIGH_320K), aggEngine.attempted)

        // 多线路关键词（apiList + Promise.any）应命中聚合识别
        val routeAggregateInit = ScriptInitResult(
            meta = ScriptMeta(
                id = "custom_agg",
                name = "自定义多线路脚本",
                version = "1.0.0",
                rawScript = "const apiList = []; Promise.any(apiList.map(item => fetch(item)));"
            ),
            sources = mapOf(
                "wy" to ScriptSourceCapability("wy", "网易云"),
                "tx" to ScriptSourceCapability("tx", "QQ"),
                "kw" to ScriptSourceCapability("kw", "酷我")
            )
        )
        assertTrue(isAggregateScript(routeAggregateInit))

        // 普通多平台单源脚本即使含 apis 映射与 for/forEach 循环也不应被误判为聚合脚本
        val normalMultiPlatformInit = ScriptInitResult(
            meta = ScriptMeta(
                id = "normal_multi",
                name = "普通多平台单源",
                version = "1.0.0",
                rawScript = "const apis = { wy: 'a', tx: 'b', kw: 'c' }; for (let i = 0; i < 3; i++) {} Object.keys(apis).forEach(k => k);"
            ),
            sources = mapOf(
                "wy" to ScriptSourceCapability("wy", "网易云"),
                "tx" to ScriptSourceCapability("tx", "QQ"),
                "kw" to ScriptSourceCapability("kw", "酷我"),
                "kg" to ScriptSourceCapability("kg", "酷狗"),
                "mg" to ScriptSourceCapability("mg", "咪咕")
            )
        )
        assertFalse(isAggregateScript(normalMultiPlatformInit))

        // 普通脚本返回含 " | " 的单曲错误不应触发聚合脚本动态升级
        val plainPipeErrorRepo = DefaultMusicSourceRepository(
            providers = emptyList(),
            scriptEngine = FakeScriptEngine(normalMultiPlatformInit) { _, _ ->
                AppResult.Failure(AppError.ScriptExecutionFailed("获取失败 | 403"))
            }
        )
        plainPipeErrorRepo.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.HIGH_320K, allowFallback = false)
        assertFalse(plainPipeErrorRepo.isAggregateScriptActive())

        // 运行时返回多路汇总错误后，后续音质应自适应放宽至 8.5s
        class RuntimeAggregateEngine : LxScriptEngine {
            override val currentInitResult = normalInit
            override val currentSessionGeneration = 2L
            val attempted = mutableListOf<AudioQuality>()
            override suspend fun loadScript(rawScript: String, scriptId: String, initTimeoutMs: Long) =
                AppResult.Failure(AppError.UnsupportedAction("unused"))
            override suspend fun resolveMusicUrl(track: Track, quality: AudioQuality, timeoutMs: Long): AppResult<ResolvedMusicUrl> {
                attempted.add(quality)
                if (quality == AudioQuality.HIGH_320K) {
                    return AppResult.Failure(AppError.ScriptExecutionFailed("所有API均失败(320k) [a:失败 | b:失败]"))
                }
                delay(4_500L)
                return AppResult.Success(ResolvedMusicUrl("https://mock.local/${quality.lxKey}.mp3", quality, track.platform))
            }
            override fun close() = Unit
        }
        val runtimeRepo = DefaultMusicSourceRepository(emptyList(), RuntimeAggregateEngine())
        val runtimeRes = assertIs<AppResult.Success<ResolvedMusicUrl>>(
            runtimeRepo.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.HIGH_320K, allowFallback = true)
        )
        assertEquals(AudioQuality.STANDARD_128K, runtimeRes.data.quality)
    }

    @Test
    fun `脚本返回所有线路冷却中时立即短路不再重试剩余音质`() = runTest {
        val kwTrack = Track(
            id = "kw_cooldown",
            songMid = "cooldown_1",
            name = "晴天",
            artist = "周杰伦",
            platform = MusicPlatform.KW
        )
        val attempted = mutableListOf<AudioQuality>()
        val repo = DefaultMusicSourceRepository(
            providers = emptyList(),
            scriptEngine = FakeScriptEngine { _, quality ->
                attempted += quality
                AppResult.Failure(AppError.ScriptExecutionFailed("所有可用线路均在冷却中，请稍后再试"))
            }
        )
        val res = repo.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.HIGH_320K, allowFallback = true)
        val fail = assertIs<AppResult.Failure>(res)
        assertTrue(fail.error.isSourceCooldown())
        assertEquals(listOf(AudioQuality.HIGH_320K), attempted)
    }

    @Test
    fun `聚合脚本返回多音质穷举失败时跳过已声明失败音质不重复请求`() = runTest {
        val kwTrack = Track(
            id = "kw_exhausted_all",
            songMid = "exhausted_all",
            name = "我偏要",
            artist = "歌手",
            platform = MusicPlatform.KW,
            availableQualities = listOf(AudioQuality.STANDARD_128K, AudioQuality.HIGH_320K, AudioQuality.FLAC)
        )
        val attempted = mutableListOf<AudioQuality>()
        val repo = DefaultMusicSourceRepository(
            providers = emptyList(),
            scriptEngine = FakeScriptEngine { _, quality ->
                attempted += quality
                AppResult.Failure(
                    AppError.ScriptExecutionFailed(
                        "所有API均失败(flac) [a:无] || 所有API均失败(320k) [a:无] || 所有API均失败(128k) [a:无]"
                    )
                )
            }
        )
        val res = repo.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.FLAC, allowFallback = true)
        assertIs<AppResult.Failure>(res)
        assertEquals(listOf(AudioQuality.FLAC), attempted)
    }

    @Test
    fun `聚合脚本仅返回单个音质穷举失败时仍正常降级请求其他音质`() = runTest {
        val kwTrack = Track(
            id = "kw_exhausted_single",
            songMid = "exhausted_single",
            name = "测试曲",
            artist = "歌手",
            platform = MusicPlatform.KW
        )
        val attempted = mutableListOf<AudioQuality>()
        val repo = DefaultMusicSourceRepository(
            providers = emptyList(),
            scriptEngine = FakeScriptEngine { _, quality ->
                attempted += quality
                if (quality == AudioQuality.FLAC) {
                    AppResult.Failure(AppError.ScriptExecutionFailed("所有API均失败(flac) [a:不支持]"))
                } else {
                    AppResult.Success(ResolvedMusicUrl("https://mock.local/${quality.lxKey}.mp3", quality, MusicPlatform.KW))
                }
            }
        )
        val res = assertIs<AppResult.Success<ResolvedMusicUrl>>(
            repo.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.FLAC, allowFallback = true)
        )
        assertEquals(AudioQuality.HIGH_320K, res.data.quality)
        assertEquals(listOf(AudioQuality.FLAC, AudioQuality.HIGH_320K), attempted)
    }

    @Test
    fun `普通单源脚本报错不含穷举标记时保持原有降级链`() = runTest {
        val kwTrack = Track(
            id = "kw_normal_fail",
            songMid = "normal_fail",
            name = "普通曲",
            artist = "歌手",
            platform = MusicPlatform.KW
        )
        val attempted = mutableListOf<AudioQuality>()
        val repo = DefaultMusicSourceRepository(
            providers = emptyList(),
            scriptEngine = FakeScriptEngine { _, quality ->
                attempted += quality
                if (quality == AudioQuality.STANDARD_128K) {
                    AppResult.Success(ResolvedMusicUrl("https://mock.local/128k.mp3", quality, MusicPlatform.KW))
                } else {
                    AppResult.Failure(AppError.ScriptExecutionFailed("暂无该音质资源(320k)"))
                }
            }
        )
        val res = assertIs<AppResult.Success<ResolvedMusicUrl>>(
            repo.resolvePlayUrl(kwTrack, preferredQuality = AudioQuality.FLAC, allowFallback = true)
        )
        assertEquals(AudioQuality.STANDARD_128K, res.data.quality)
        assertEquals(listOf(AudioQuality.FLAC, AudioQuality.HIGH_320K, AudioQuality.STANDARD_128K), attempted)
    }
}
