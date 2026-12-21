package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AutoSwitchSourcePlaybackTest {

    private class SimpleFakeEngine(
        private val durationOverride: (Track) -> Long = { it.durationMs }
    ) : AudioPlayerEngine {
        private val _engineState = MutableStateFlow(PlayerEngineState())
        override val engineState: StateFlow<PlayerEngineState> = _engineState.asStateFlow()
        val prepared = mutableListOf<Track>()
        val preparedUrls = mutableListOf<String>()
        val appended = mutableListOf<Track>()
        val appendedCached = mutableListOf<Track>()
        var pauseCalls = 0
        var clearUpcomingCalls = 0
        private var mediaItemChangedListener: ((String, Boolean) -> Unit)? = null

        fun emitState(state: PlayerEngineState) {
            _engineState.value = state
        }

        fun emitMediaItemChanged(mediaId: String, naturallyEnded: Boolean = true) {
            mediaItemChangedListener?.invoke(mediaId, naturallyEnded)
        }

        override fun prepareAndPlay(track: Track, resolvedUrl: ResolvedMusicUrl) {
            prepareAndPlay(track, resolvedUrl, 0L, true)
        }

        override fun prepareAndPlay(
            track: Track,
            resolvedUrl: ResolvedMusicUrl,
            startPositionMs: Long,
            playWhenReady: Boolean
        ) {
            prepared.add(track)
            preparedUrls.add(resolvedUrl.url)
            _engineState.value = PlayerEngineState(
                status = if (playWhenReady) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                positionMs = startPositionMs,
                durationMs = durationOverride(track),
                mediaId = track.id
            )
        }

        override fun appendToPlaylist(track: Track, resolvedUrl: ResolvedMusicUrl): Boolean {
            appended.add(track)
            return true
        }

        override fun appendCachedToPlaylist(track: Track, quality: AudioQuality): Boolean {
            appendedCached.add(track)
            return true
        }

        override fun play() {}
        override fun pause() {
            pauseCalls++
        }
        override fun clearUpcoming() {
            clearUpcomingCalls++
        }
        override fun seekTo(positionMs: Long) {}
        override fun stop() {
            _engineState.value = PlayerEngineState(status = PlaybackStatus.IDLE)
        }
        override fun setOnMediaItemChangedListener(listener: (String, Boolean) -> Unit) {
            mediaItemChangedListener = listener
        }
        override fun setOnTrackEndedListener(listener: () -> Unit) {}
        override fun release() {}
    }

    private val wyTrack = Track(
        id = "wy_1",
        songMid = "1",
        name = "晴天",
        artist = "周杰伦",
        durationMs = 269_000L,
        coverUrl = "https://example.com/cover.jpg",
        platform = MusicPlatform.WY
    )

    private val txFallback = Track(
        id = "tx_1",
        songMid = "tx1",
        name = "晴天",
        artist = "周杰伦",
        durationMs = 269_000L,
        coverUrl = null,
        platform = MusicPlatform.TX
    )

    private val secondTrack = Track(
        id = "kw_2",
        songMid = "2",
        name = "七里香",
        artist = "周杰伦",
        durationMs = 299_000L,
        platform = MusicPlatform.KW
    )

    @Test
    fun `直链解析失败时自动换源成功并保留原封面与队列位置`() = runTest {
        val engine = SimpleFakeEngine()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.platform == MusicPlatform.WY) {
                    AppResult.Failure(AppError.PlaybackError("VIP受限"))
                } else {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(txFallback) }
        )

        controller.playQueue(listOf(wyTrack, secondTrack), 0)
        runCurrent()

        assertEquals(wyTrack, controller.state.value.currentTrack)
        assertEquals(MusicPlatform.TX, engine.prepared.last().platform)
        assertEquals("https://example.com/cover.jpg", controller.state.value.currentTrack?.coverUrl)
        assertTrue(controller.state.value.isSourceSwitched)
        assertNotNull(controller.state.value.sourceSwitchNotice)
        assertEquals(2, controller.state.value.queue.size)
        assertEquals(secondTrack.id, controller.state.value.queue[1].id)
    }

    @Test
    fun `检测到30秒试听片段时优先自动换源而非直接跳过`() = runTest {
        val engine = SimpleFakeEngine(
            durationOverride = { track ->
                if (track.platform == MusicPlatform.WY) 30_000L else track.durationMs
            }
        )
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(txFallback) },
            isSmartSkipEnabled = { true }
        )

        controller.playQueue(listOf(wyTrack, secondTrack), 0)
        runCurrent()

        assertEquals(wyTrack, controller.state.value.currentTrack)
        assertEquals(MusicPlatform.TX, engine.prepared.last().platform)
        assertEquals(0, controller.state.value.currentIndex)
        assertTrue(controller.state.value.isSourceSwitched)
    }

    @Test
    fun `30秒试听自动换源全部失败且开启智能跳过时兜底跳过下一首`() = runTest {
        val engine = SimpleFakeEngine(
            durationOverride = { track ->
                if (track.platform == MusicPlatform.WY) 30_000L else track.durationMs
            }
        )
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.platform == MusicPlatform.TX) {
                    AppResult.Failure(AppError.PlaybackError("候选不可用"))
                } else {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(txFallback) },
            isSmartSkipEnabled = { true }
        )

        controller.playQueue(listOf(wyTrack, secondTrack), 0)
        runCurrent()

        assertEquals(secondTrack.id, controller.state.value.currentTrack?.id)
        assertEquals(1, controller.state.value.currentIndex)
    }

    @Test
    fun `手动换源应保持原曲身份并使用指定平台`() = runTest {
        val engine = SimpleFakeEngine()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope
        )

        controller.playQueue(listOf(wyTrack, secondTrack), 0)
        runCurrent()
        assertEquals(MusicPlatform.WY, controller.state.value.currentTrack?.platform)

        controller.switchTrackSource(txFallback, wyTrack)
        runCurrent()

        assertEquals(wyTrack, controller.state.value.currentTrack)
        assertEquals(MusicPlatform.TX, engine.prepared.last().platform)
        assertEquals("https://example.com/cover.jpg", controller.state.value.currentTrack?.coverUrl)
        assertTrue(controller.state.value.isSourceSwitched)
        assertEquals(0, controller.state.value.currentIndex)
    }

    @Test
    fun `试听判定应识别30秒切片与时长偏差且不误杀真实短曲`() {
        assertTrue(TrialClipDetector.isTrialClip(probedDurationMs = 30_500L, nominalDurationMs = 240_000L))
        assertTrue(TrialClipDetector.isTrialClip(probedDurationMs = 30_000L, nominalDurationMs = 0L))
        assertFalse(TrialClipDetector.isTrialClip(probedDurationMs = 25_000L, nominalDurationMs = 25_000L))
        assertTrue(TrialClipDetector.isTrialClip(210_000L, 240_000L))
        assertFalse(TrialClipDetector.isTrialClip(210_001L, 240_000L))
    }

    @Test
    fun `起播前轻量探测命中30秒试听时直接拦截换源且不将原直链送入引擎`() = runTest {
        val engine = SimpleFakeEngine()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(txFallback) },
            durationProber = AudioDurationProber { url, _ ->
                if ("wy_1" in url) 30_200L else 269_000L
            }
        )

        controller.playQueue(listOf(wyTrack), 0)
        runCurrent()

        assertEquals(1, engine.prepared.size, "原平台 30 秒试听直链不应送入播放器引擎")
        assertEquals(MusicPlatform.TX, engine.prepared.first().platform)
        assertTrue(controller.state.value.isSourceSwitched)
    }

    @Test
    fun `预加载下一首命中30秒试听时自动跳过试听候选并预置完整版`() = runTest {
        val engine = SimpleFakeEngine()
        val trialCandidate = Track(
            id = "kg_trial",
            songMid = "kg",
            name = "七里香",
            artist = "周杰伦",
            durationMs = 299_000L,
            platform = MusicPlatform.KG
        )
        val fullCandidate = Track(
            id = "tx_full",
            songMid = "tx2",
            name = "七里香",
            artist = "周杰伦",
            durationMs = 299_000L,
            platform = MusicPlatform.TX
        )
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { target ->
                if (target.id == secondTrack.id) listOf(trialCandidate, fullCandidate) else emptyList()
            },
            durationProber = AudioDurationProber { url, _ ->
                when {
                    "wy_1" in url -> wyTrack.durationMs
                    "kw_2" in url || "kg_trial" in url -> 30_000L
                    else -> 299_000L
                }
            }
        )

        controller.playQueue(listOf(wyTrack, secondTrack), 0)
        runCurrent()

        assertEquals(1, engine.appended.size)
        assertEquals(fullCandidate.id, engine.appended.first().id)
        assertEquals(secondTrack, controller.state.value.queue[1])
    }

    @Test
    fun `预加载命中疑似老版本30秒脏缓存时优先在线换源并自愈清理脏缓存`() = runTest {
        val engine = SimpleFakeEngine()
        val evictedKeys = mutableListOf<String>()
        val fakeCache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes(): Long = 480L * 1024L
            override fun getMaxCacheSizeBytes(): Long = 512L * 1024L * 1024L
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) {}
            override suspend fun clearCache() {}
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean =
                trackId == secondTrack.id
            override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String) = 30_000L
            override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) {
                evictedKeys.add("${platformId}_${trackId}_${qualityKey}")
            }
        }
        val fullCandidate = Track(
            id = "tx_clean",
            songMid = "tx2",
            name = "七里香",
            artist = "周杰伦",
            durationMs = 299_000L,
            platform = MusicPlatform.TX
        )
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = fakeCache,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(fullCandidate) },
            durationProber = AudioDurationProber { url, _ ->
                when {
                    wyTrack.id in url -> wyTrack.durationMs
                    secondTrack.id in url -> 30_000L
                    else -> secondTrack.durationMs
                }
            }
        )

        controller.playQueue(listOf(wyTrack, secondTrack), 0)
        runCurrent()

        assertTrue(engine.appendedCached.isEmpty(), "疑似旧版 30 秒脏缓存不应直接预置")
        assertEquals(fullCandidate.id, engine.appended.firstOrNull()?.id)
        assertTrue(evictedKeys.any { secondTrack.id in it }, "换源成功后应自愈清理旧版 30 秒脏缓存")
    }

    @Test
    fun `纯离线换源失败时应保留疑似旧版缓存但不能盲目预置`() = runTest {
        val engine = SimpleFakeEngine()
        val evictedKeys = mutableListOf<String>()
        val fakeCache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes(): Long = 480L * 1024L
            override fun getMaxCacheSizeBytes(): Long = 512L * 1024L * 1024L
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) {}
            override suspend fun clearCache() {}
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean =
                trackId == secondTrack.id
            override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) {
                evictedKeys.add("${platformId}_${trackId}_${qualityKey}")
            }
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.id == wyTrack.id) {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
                } else {
                    AppResult.Failure(AppError.PlaybackError("无网络连接"))
                }
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = fakeCache,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { emptyList() }
        )

        controller.playQueue(listOf(wyTrack, secondTrack), 0)
        runCurrent()

        assertTrue(engine.appendedCached.isEmpty())
        assertTrue(evictedKeys.isEmpty(), "离线兜底期间不得误删本地缓存")
    }

    @Test
    fun `平台健康度应按成功加1失败减1并在正负5区间钳制排序`() {
        val tracker = PlatformPriorityTracker()
        repeat(8) { tracker.recordSuccess(MusicPlatform.TX) }
        repeat(8) { tracker.recordFailure(MusicPlatform.KW) }
        assertEquals(5, tracker.scoreOf(MusicPlatform.TX))
        assertEquals(-5, tracker.scoreOf(MusicPlatform.KW))
        assertEquals(0, tracker.scoreOf(MusicPlatform.KG))

        val sorted = tracker.sortCandidatesByPriority(listOf(secondTrack, wyTrack, txFallback))
        assertEquals(listOf(MusicPlatform.TX, MusicPlatform.WY, MusicPlatform.KW), sorted.map { it.platform })
    }

    @Test
    fun `双路并行换源竞速时快候选率先返回完整版应立刻胜出`() = runTest {
        val engine = SimpleFakeEngine()
        val tracker = PlatformPriorityTracker()
        val slowCandidate = Track(
            id = "kw_slow",
            songMid = "kw1",
            name = "晴天",
            artist = "周杰伦",
            durationMs = 269_000L,
            platform = MusicPlatform.KW
        )
        val fastCandidate = Track(
            id = "tx_fast",
            songMid = "tx1",
            name = "晴天",
            artist = "周杰伦",
            durationMs = 269_000L,
            platform = MusicPlatform.TX
        )
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                when (track.id) {
                    wyTrack.id -> AppResult.Failure(AppError.PlaybackError("原源失败"))
                    slowCandidate.id -> {
                        delay(4_000L)
                        AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/slow.mp3", quality, track.platform))
                    }
                    else -> {
                        delay(150L)
                        AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/fast.mp3", quality, track.platform))
                    }
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(slowCandidate, fastCandidate) },
            durationProber = AudioDurationProber { _, _ -> 269_000L },
            platformPriorityTracker = tracker
        )

        controller.playQueue(listOf(wyTrack), 0)
        advanceTimeBy(300L)
        runCurrent()

        assertEquals(wyTrack, controller.state.value.currentTrack)
        assertEquals(MusicPlatform.TX, engine.prepared.last().platform)
        assertEquals(1, tracker.scoreOf(MusicPlatform.TX))
        assertEquals(-1, tracker.scoreOf(MusicPlatform.WY))
    }

    @Test
    fun `并行竞速中快候选为30秒试听时应忽略并采用慢候选完整版`() = runTest {
        val engine = SimpleFakeEngine()
        val tracker = PlatformPriorityTracker()
        val fastTrial = Track(
            id = "kg_fast_trial",
            songMid = "kg1",
            name = "晴天",
            artist = "周杰伦",
            durationMs = 269_000L,
            platform = MusicPlatform.KG
        )
        val slowFull = Track(
            id = "tx_slow_full",
            songMid = "tx1",
            name = "晴天",
            artist = "周杰伦",
            durationMs = 269_000L,
            platform = MusicPlatform.TX
        )
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                when (track.id) {
                    wyTrack.id -> AppResult.Failure(AppError.PlaybackError("原源失败"))
                    fastTrial.id -> {
                        delay(80L)
                        AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/trial.mp3", quality, track.platform))
                    }
                    else -> {
                        delay(350L)
                        AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/full.mp3", quality, track.platform))
                    }
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(fastTrial, slowFull) },
            durationProber = AudioDurationProber { url, _ ->
                if ("trial" in url) 30_000L else 269_000L
            },
            platformPriorityTracker = tracker
        )

        controller.playQueue(listOf(wyTrack), 0)
        advanceTimeBy(500L)
        runCurrent()

        assertEquals(wyTrack, controller.state.value.currentTrack)
        assertEquals(MusicPlatform.TX, engine.prepared.last().platform)
        assertEquals(-1, tracker.scoreOf(MusicPlatform.KG))
        assertEquals(1, tracker.scoreOf(MusicPlatform.TX))
    }

    @Test
    fun `开启自动换源时原平台死源5秒超时即快切换源无需等待15秒`() = runTest {
        val engine = SimpleFakeEngine()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.id == wyTrack.id) {
                    delay(15_000L)
                    AppResult.Failure(AppError.Timeout("死源"))
                } else {
                    delay(100L)
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(txFallback) },
            durationProber = AudioDurationProber { _, _ -> 269_000L }
        )

        controller.playQueue(listOf(wyTrack), 0)
        advanceTimeBy(5_200L)
        runCurrent()

        assertEquals(wyTrack, controller.state.value.currentTrack)
        assertEquals(MusicPlatform.TX, engine.prepared.last().platform)
        assertTrue(controller.state.value.isSourceSwitched)
    }

    @Test
    fun `正常原平台超过1点2秒未返回时提前拉起换源对冲竞速并在1点5秒内起播`() = runTest {
        val engine = SimpleFakeEngine()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.id == wyTrack.id) {
                    delay(10_000L)
                    AppResult.Failure(AppError.Timeout("慢源"))
                } else {
                    delay(150L)
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(txFallback) },
            durationProber = AudioDurationProber { _, _ -> 269_000L }
        )

        controller.playQueue(listOf(wyTrack), 0)
        advanceTimeBy(1_500L)
        runCurrent()

        assertEquals(wyTrack, controller.state.value.currentTrack)
        assertEquals(MusicPlatform.TX, engine.prepared.last().platform)
        assertTrue(controller.state.value.isSourceSwitched)
    }

    @Test
    fun `原平台健康分为负1时0延迟并行发车换源200ms内胜出`() = runTest {
        val engine = SimpleFakeEngine()
        val tracker = PlatformPriorityTracker()
        tracker.recordFailure(MusicPlatform.WY) // -1
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.id == wyTrack.id) {
                    delay(3_000L)
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/slow.mp3", quality, track.platform))
                } else {
                    delay(120L)
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/fast.mp3", quality, track.platform))
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(txFallback) },
            durationProber = AudioDurationProber { _, _ -> 269_000L },
            platformPriorityTracker = tracker
        )

        controller.playQueue(listOf(wyTrack), 0)
        advanceTimeBy(200L)
        runCurrent()

        assertEquals(wyTrack, controller.state.value.currentTrack)
        assertEquals(MusicPlatform.TX, engine.prepared.last().platform)
        assertTrue(controller.state.value.isSourceSwitched)
    }

    @Test
    fun `原平台连续失败2次触发短期熔断后起播直接跳过原平台走高分平台`() = runTest {
        val engine = SimpleFakeEngine()
        val tracker = PlatformPriorityTracker()
        tracker.recordFailure(MusicPlatform.WY)
        tracker.recordFailure(MusicPlatform.WY) // -2 -> 熔断
        tracker.recordSuccess(MusicPlatform.TX) // +1
        var wyResolveCalls = 0
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.platform == MusicPlatform.WY) {
                    wyResolveCalls++
                    AppResult.Failure(AppError.PlaybackError("原平台已挂"))
                } else {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(txFallback) },
            durationProber = AudioDurationProber { _, _ -> 269_000L },
            platformPriorityTracker = tracker
        )

        controller.playQueue(listOf(wyTrack), 0)
        runCurrent()

        assertEquals(0, wyResolveCalls, "熔断期间不应再请求原平台")
        assertEquals(wyTrack, controller.state.value.currentTrack)
        assertEquals(MusicPlatform.TX, engine.prepared.last().platform)
        assertTrue(controller.state.value.isSourceSwitched)
    }

    @Test
    fun `自动换源命中自带不同封面的候选时优先保留原曲封面防止闪烁`() = runTest {
        val engine = SimpleFakeEngine()
        val txWithDifferentCover = txFallback.copy(coverUrl = "https://other-platform.example.com/different.jpg")
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.platform == MusicPlatform.WY) {
                    AppResult.Failure(AppError.PlaybackError("VIP受限"))
                } else {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(txWithDifferentCover) }
        )

        controller.playQueue(listOf(wyTrack), 0)
        runCurrent()

        assertEquals(wyTrack, controller.state.value.currentTrack)
        assertEquals(MusicPlatform.TX, engine.prepared.last().platform)
        assertEquals(
            wyTrack.coverUrl,
            controller.state.value.currentTrack?.coverUrl,
            "原曲已有封面时，自动换源应保持原曲封面不变"
        )
    }

    @Test
    fun `切歌并发换源期间旧曲目延迟进度回调与预置切项均被拦截不抢进度条`() = runTest {
        val engine = SimpleFakeEngine()
        val thirdTrack = secondTrack.copy(id = "kw_3", name = "夜曲", coverUrl = "https://example.com/c3.jpg")
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.id == secondTrack.id) {
                    delay(500L)
                }
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { emptyList() }
        )

        // 先播放第 0 首，推进到 120 秒
        controller.playQueue(listOf(wyTrack, secondTrack, thirdTrack), 0)
        runCurrent()
        engine.emitState(
            PlayerEngineState(
                status = PlaybackStatus.PLAYING,
                positionMs = 120_000L,
                durationMs = wyTrack.durationMs,
                mediaId = wyTrack.id
            )
        )
        runCurrent()
        assertEquals(120_000L, controller.state.value.positionMs)

        // 切换到第 1 首（解析耗时 500ms），验证立即清理预置项并暂停旧曲目
        val pauseBefore = engine.pauseCalls
        val clearBefore = engine.clearUpcomingCalls
        controller.playQueue(listOf(wyTrack, secondTrack, thirdTrack), 1)
        assertTrue(engine.pauseCalls > pauseBefore, "切不同曲目时应立即暂停旧引擎")
        assertTrue(engine.clearUpcomingCalls > clearBefore, "切歌时应立即清理旧预置项")

        // 解析期间：旧曲目迟到回报 121 秒进度，且旧队列触发自动切项到第 2 首
        engine.emitState(
            PlayerEngineState(
                status = PlaybackStatus.PLAYING,
                positionMs = 121_000L,
                durationMs = wyTrack.durationMs,
                mediaId = wyTrack.id
            )
        )
        engine.emitMediaItemChanged(thirdTrack.id, naturallyEnded = true)
        runCurrent()

        assertEquals(secondTrack.id, controller.state.value.currentTrack?.id, "旧队列自动切项不得抢占目标曲目")
        assertEquals(0L, controller.state.value.positionMs, "旧曲目进度不得污染新曲目进度条")

        // 目标曲目解析完成起播后，再次注入旧曲目迟到回调仍被拦截
        advanceTimeBy(600L)
        runCurrent()
        assertEquals(secondTrack.id, controller.state.value.currentTrack?.id)
        engine.emitState(
            PlayerEngineState(
                status = PlaybackStatus.PLAYING,
                positionMs = 122_000L,
                durationMs = wyTrack.durationMs,
                mediaId = wyTrack.id
            )
        )
        runCurrent()
        assertEquals(0L, controller.state.value.positionMs, "起播后旧曲目残留回调仍不得拉扯进度条")
    }

    @Test
    fun `快速连续切歌3首且并发换源乱序返回时单一通道仅起播最终目标曲目`() = runTest {
        val engine = SimpleFakeEngine()
        val trackA = wyTrack.copy(id = "a_1", name = "歌曲A")
        val trackB = wyTrack.copy(id = "b_2", name = "歌曲B")
        val trackC = wyTrack.copy(id = "c_3", name = "歌曲C")
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                // 故意让先切出的 A/B 比最后切出的 C 更晚返回，制造乱序竞争
                when (track.id) {
                    trackA.id -> delay(900L)
                    trackB.id -> delay(600L)
                    trackC.id -> delay(200L)
                }
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { emptyList() }
        )

        val queue = listOf(trackA, trackB, trackC)
        controller.playQueue(queue, 0)
        advanceTimeBy(50L)
        controller.playQueue(queue, 1)
        advanceTimeBy(50L)
        controller.playQueue(queue, 2)

        advanceTimeBy(1_500L)
        runCurrent()

        assertEquals(trackC.id, controller.state.value.currentTrack?.id)
        assertEquals(listOf(trackC.id), engine.prepared.map { it.id }, "单一播放通道应仅向引擎投递最终目标曲目")
    }

    @Test
    fun `能播优先模式下原平台偏好音质为试听片段时自动尝试同平台其他音质拿到完整版`() = runTest {
        val engine = SimpleFakeEngine()
        val settings = kotlinx.coroutines.flow.MutableStateFlow(
            com.xmusic.core.model.PlaybackPreferences(
                autoSwitchSource = true,
                autoSwitchSourceMode = com.xmusic.core.model.AutoSwitchSourceMode.PLAYABLE_FIRST
            )
        )
        val resolver = object : PlayUrlResolver {
            override suspend fun resolve(track: Track, preferredQuality: AudioQuality): AppResult<ResolvedMusicUrl> =
                resolve(track, preferredQuality, allowFallback = true)

            override suspend fun resolve(
                track: Track,
                preferredQuality: AudioQuality,
                allowFallback: Boolean
            ): AppResult<ResolvedMusicUrl> {
                return when (preferredQuality) {
                    AudioQuality.STANDARD_128K -> AppResult.Success(
                        ResolvedMusicUrl("https://cdn.example.com/trial_128k.mp3", AudioQuality.STANDARD_128K, track.platform)
                    )
                    AudioQuality.HIGH_320K -> AppResult.Success(
                        ResolvedMusicUrl("https://cdn.example.com/full_320k.mp3", AudioQuality.HIGH_320K, track.platform)
                    )
                    else -> AppResult.Failure(AppError.ScriptExecutionFailed("无该音质"))
                }
            }
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = resolver,
            engine = engine,
            scope = backgroundScope,
            pluginSettings = settings,
            fallbackProvider = TrackSourceFallbackProvider { emptyList() },
            durationProber = AudioDurationProber { url, _ ->
                if ("trial" in url) 30_000L else wyTrack.durationMs
            }
        )

        controller.setPreferredQuality(AudioQuality.STANDARD_128K)
        controller.playTrack(wyTrack)
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(listOf("https://cdn.example.com/full_320k.mp3"), engine.preparedUrls)
    }

    @Test
    fun `音质优先模式先跨平台找偏好音质全无时再回退其他音质`() = runTest {
        val engine = SimpleFakeEngine()
        val settings = kotlinx.coroutines.flow.MutableStateFlow(
            com.xmusic.core.model.PlaybackPreferences(
                autoSwitchSource = true,
                autoSwitchSourceMode = com.xmusic.core.model.AutoSwitchSourceMode.QUALITY_FIRST
            )
        )
        val kwCandidate = wyTrack.copy(id = "kw_99", songMid = "99", platform = MusicPlatform.KW)
        var kwHasFlac = true
        val resolver = object : PlayUrlResolver {
            override suspend fun resolve(track: Track, preferredQuality: AudioQuality): AppResult<ResolvedMusicUrl> =
                resolve(track, preferredQuality, allowFallback = true)

            override suspend fun resolve(
                track: Track,
                preferredQuality: AudioQuality,
                allowFallback: Boolean
            ): AppResult<ResolvedMusicUrl> {
                return when {
                    track.platform == MusicPlatform.WY && preferredQuality == AudioQuality.FLAC && !allowFallback ->
                        AppResult.Failure(AppError.ScriptExecutionFailed("网易无 FLAC"))
                    track.platform == MusicPlatform.WY && allowFallback ->
                        AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/wy_128k.mp3", AudioQuality.STANDARD_128K, MusicPlatform.WY))
                    track.platform == MusicPlatform.KW && preferredQuality == AudioQuality.FLAC && kwHasFlac ->
                        AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/kw_flac.flac", AudioQuality.FLAC, MusicPlatform.KW))
                    else ->
                        AppResult.Failure(AppError.ScriptExecutionFailed("无可用音质"))
                }
            }
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = resolver,
            engine = engine,
            scope = backgroundScope,
            pluginSettings = settings,
            fallbackProvider = TrackSourceFallbackProvider { listOf(kwCandidate) }
        )

        controller.setPreferredQuality(AudioQuality.FLAC)
        controller.playTrack(wyTrack)
        runCurrent()

        // 第一阶段：酷我有 FLAC，应优先换源至酷我 FLAC，而不是降级播网易 128k
        assertEquals(listOf("https://cdn.example.com/kw_flac.flac"), engine.preparedUrls)

        // 若所有平台都无 FLAC，则进入第二阶段回退播网易 128k 保证能播
        kwHasFlac = false
        controller.playTrack(wyTrack.copy(id = "wy_2"))
        runCurrent()
        assertEquals("https://cdn.example.com/wy_128k.mp3", engine.preparedUrls.last())
    }

    @Test
    fun `禁止换源模式不触发候选平台且兼容旧版布尔偏好映射`() = runTest {
        assertEquals(
            com.xmusic.core.model.AutoSwitchSourceMode.PLAYABLE_FIRST,
            com.xmusic.core.model.PlaybackPreferences(autoSwitchSource = true, autoSwitchSourceMode = null).effectiveAutoSwitchSourceMode
        )
        assertEquals(
            com.xmusic.core.model.AutoSwitchSourceMode.DISABLED,
            com.xmusic.core.model.PlaybackPreferences(autoSwitchSource = false, autoSwitchSourceMode = null).effectiveAutoSwitchSourceMode
        )

        val engine = SimpleFakeEngine()
        var fallbackQueried = false
        val settings = kotlinx.coroutines.flow.MutableStateFlow(
            com.xmusic.core.model.PlaybackPreferences(
                autoSwitchSource = false,
                autoSwitchSourceMode = com.xmusic.core.model.AutoSwitchSourceMode.DISABLED
            )
        )
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { _, _ -> AppResult.Failure(AppError.ScriptExecutionFailed("原平台失败")) },
            engine = engine,
            scope = backgroundScope,
            pluginSettings = settings,
            fallbackProvider = TrackSourceFallbackProvider {
                fallbackQueried = true
                listOf(wyTrack.copy(id = "kw_1", platform = MusicPlatform.KW))
            }
        )

        controller.playTrack(wyTrack)
        runCurrent()
        assertFalse(fallbackQueried)
        assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
    }
}
