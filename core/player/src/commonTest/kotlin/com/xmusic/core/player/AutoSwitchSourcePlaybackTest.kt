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
        val loadingStatusHistory = mutableListOf<String?>()
        var pauseCalls = 0
        var clearUpcomingCalls = 0
        private var mediaItemChangedListener: ((String, Boolean) -> Unit)? = null
        private var trackEndedListener: (() -> Unit)? = null

        override fun updateLoadingStatus(statusText: String?) {
            if (loadingStatusHistory.lastOrNull() != statusText || loadingStatusHistory.isEmpty()) {
                loadingStatusHistory.add(statusText)
            }
        }

        fun emitState(state: PlayerEngineState) {
            _engineState.value = state
        }

        fun triggerTrackEnded() {
            trackEndedListener?.invoke()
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

        override fun prepareCachedAndPlay(
            track: Track,
            quality: AudioQuality,
            startPositionMs: Long,
            playWhenReady: Boolean
        ): Boolean {
            prepared.add(track)
            _engineState.value = PlayerEngineState(
                status = if (playWhenReady) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                positionMs = startPositionMs,
                durationMs = durationOverride(track),
                mediaId = track.id
            )
            return true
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
        override fun setOnTrackEndedListener(listener: () -> Unit) {
            trackEndedListener = listener
        }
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
    fun `正常原平台超过2点5秒未返回时拉起换源并在3秒内起播`() = runTest {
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
        advanceTimeBy(2_000L)
        runCurrent()
        assertTrue(engine.prepared.isEmpty(), "2.5 秒宽限期内不应提前拉起换源")

        advanceTimeBy(1_000L)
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

    @Test
    fun `健康原平台2点5秒内返回时不触发跨平台搜源`() = runTest {
        val engine = SimpleFakeEngine()
        var searchCalls = 0
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                delay(400L)
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider {
                searchCalls++
                listOf(txFallback)
            },
            durationProber = AudioDurationProber { _, _ -> 269_000L }
        )

        controller.playTrack(wyTrack)
        advanceTimeBy(500L)
        runCurrent()

        assertEquals(0, searchCalls, "健康原平台在宽限期内返回不应浪费跨平台搜源")
        assertEquals(MusicPlatform.WY, engine.prepared.last().platform)
        assertFalse(controller.state.value.isSourceSwitched)
    }

    @Test
    fun `同批搜索候选优先选时长确定的L1源而将时长未知的L2往后排`() = runTest {
        val engine = SimpleFakeEngine()
        val kwFallback = txFallback.copy(id = "kw_1", platform = MusicPlatform.KW)
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                when (track.platform) {
                    MusicPlatform.WY -> AppResult.Failure(AppError.PlaybackError("原平台无版权"))
                    MusicPlatform.TX -> {
                        delay(50L)
                        AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/tx_unknown.mp3", quality, track.platform))
                    }
                    MusicPlatform.KW -> {
                        delay(200L)
                        AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/kw_verified.mp3", quality, track.platform))
                    }
                    else -> AppResult.Failure(AppError.PlaybackError("不可用"))
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(txFallback, kwFallback) },
            durationProber = AudioDurationProber { url, _ ->
                if (url.contains("tx_unknown")) null else 269_000L
            }
        )

        controller.playTrack(wyTrack)
        advanceTimeBy(500L)
        runCurrent()

        assertEquals(MusicPlatform.KW, engine.prepared.last().platform, "应优先选择时长确定的 KW(L1) 而非先返回的 TX(L2)")
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `原曲无标称时长但实测大于32秒应直接作为L1放行`() = runTest {
        val engine = SimpleFakeEngine()
        val noNominalTrack = wyTrack.copy(durationMs = 0L)
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { false },
            durationProber = AudioDurationProber { _, _ -> 210_000L }
        )

        controller.playTrack(noNominalTrack)
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(noNominalTrack.id, engine.prepared.last().id)
    }

    @Test
    fun `L2放行后Media3起播确认时长合格时5秒切走应保留缓存`() = runTest {
        val engine = SimpleFakeEngine(durationOverride = { 0L })
        val evicted = mutableListOf<String>()
        val fakeCache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes(): Long = 0L
            override fun getMaxCacheSizeBytes(): Long = 100L * 1024 * 1024
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) {}
            override suspend fun clearCache() {}
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean = false
            override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) {
                evicted += "${platformId}_${trackId}_${qualityKey}"
            }
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = fakeCache,
            isAutoSwitchSourceEnabled = { false },
            durationProber = AudioDurationProber { _, _ -> null }
        )

        controller.playQueue(listOf(wyTrack, secondTrack), 0)
        runCurrent()
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)

        // 起播 1 秒后 Media3 回调真实时长 269s（合格），解除未验证标记
        engine.emitState(
            PlayerEngineState(
                status = PlaybackStatus.PLAYING,
                positionMs = 1_000L,
                durationMs = 269_000L,
                mediaId = wyTrack.id
            )
        )
        runCurrent()
        // 第 5 秒主动切歌
        engine.emitState(
            PlayerEngineState(
                status = PlaybackStatus.PLAYING,
                positionMs = 5_000L,
                durationMs = 269_000L,
                mediaId = wyTrack.id
            )
        )
        runCurrent()
        controller.skipToNext()
        runCurrent()

        assertTrue(evicted.isEmpty(), "Media3 已确认时长合格，第 5 秒切走应保留缓存")
        assertEquals(secondTrack.id, controller.state.value.currentTrack?.id)
    }

    @Test
    fun `L2放行后Media3未确认时长且听不满10秒切歌应静默删缓存且不反向换源`() = runTest {
        val engine = SimpleFakeEngine(durationOverride = { 0L })
        val evicted = mutableListOf<String>()
        val invalidated = mutableListOf<String>()
        val fakeCache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes(): Long = 0L
            override fun getMaxCacheSizeBytes(): Long = 100L * 1024 * 1024
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) {}
            override suspend fun clearCache() {}
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean = false
            override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) {
                evicted += "${platformId}_${trackId}_${qualityKey}"
            }
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = fakeCache,
            isAutoSwitchSourceEnabled = { false },
            durationProber = AudioDurationProber { _, _ -> null },
            invalidateUrl = { invalidated += it.id }
        )

        controller.playQueue(listOf(wyTrack, secondTrack), 0)
        runCurrent()
        // 听了 5 秒，Media3 仍未上报时长（durationMs = 0）
        engine.emitState(
            PlayerEngineState(
                status = PlaybackStatus.PLAYING,
                positionMs = 5_000L,
                durationMs = 0L,
                mediaId = wyTrack.id
            )
        )
        runCurrent()
        controller.skipToNext()
        runCurrent()

        assertTrue(evicted.any { it.contains(wyTrack.id) }, "未确认时长且听不满 10 秒切歌应清理缓存")
        assertTrue(wyTrack.id in invalidated, "应同步失效未验证短听直链")
        assertEquals(secondTrack.id, controller.state.value.currentTrack?.id, "不应反向换源打断用户切歌")
    }

    @Test
    fun `L2放行后无头流播到30秒自然结束应删缓存排除坏源并重新换源`() = runTest {
        val engine = SimpleFakeEngine(durationOverride = { 0L })
        val evicted = mutableListOf<String>()
        val fakeCache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes(): Long = 0L
            override fun getMaxCacheSizeBytes(): Long = 100L * 1024 * 1024
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) {}
            override suspend fun clearCache() {}
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean = false
            override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) {
                evicted += "${platformId}_${trackId}_${qualityKey}"
            }
        }
        var searchCount = 0
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = fakeCache,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider {
                searchCount++
                // 首次搜源空，模拟只能 L2 放行原源；重换源时给出 TX 完整源
                if (searchCount == 1) emptyList() else listOf(txFallback)
            },
            durationProber = AudioDurationProber { url, _ ->
                if (url.contains(wyTrack.id)) null else 269_000L
            }
        )

        controller.playQueue(listOf(wyTrack, secondTrack), 0)
        runCurrent()
        assertEquals(wyTrack.id, engine.prepared.last().id)

        // 无头流 durationMs=0，播到 30 秒自然 EOF
        engine.emitState(
            PlayerEngineState(
                status = PlaybackStatus.PLAYING,
                positionMs = 30_000L,
                durationMs = 0L,
                mediaId = wyTrack.id
            )
        )
        runCurrent()
        engine.triggerTrackEnded()
        runCurrent()

        assertTrue(evicted.any { it.contains(wyTrack.id) }, "30 秒自然结束应清理坏缓存")
        assertEquals(wyTrack.id, controller.state.value.currentTrack?.id, "应留在当前曲目并重新换源而非直接跳下一首")
        assertEquals(MusicPlatform.TX, engine.prepared.last().platform, "应排除 WY 坏平台并换源至 TX")
        assertTrue(controller.state.value.isSourceSwitched)
    }

    @Test
    fun `存在预置下一项时L2无头流播到30秒自然切项应拦截删缓存并重换源`() = runTest {
        val engine = SimpleFakeEngine(durationOverride = { 0L })
        val evicted = mutableListOf<String>()
        val fakeCache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes(): Long = 0L
            override fun getMaxCacheSizeBytes(): Long = 100L * 1024 * 1024
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) {}
            override suspend fun clearCache() {}
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean = false
            override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) {
                evicted += "${platformId}_${trackId}_${qualityKey}"
            }
        }
        var searchCount = 0
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = fakeCache,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { target ->
                if (target.id == wyTrack.id) {
                    searchCount++
                    if (searchCount == 1) emptyList() else listOf(txFallback)
                } else emptyList()
            },
            durationProber = AudioDurationProber { url, _ ->
                if (url.contains(wyTrack.id)) null else 269_000L
            }
        )

        controller.playQueue(listOf(wyTrack, secondTrack), 0)
        advanceTimeBy(3_000L) // 让 prefetch 把 secondTrack 预置进队列
        runCurrent()
        assertEquals(wyTrack.id, engine.prepared.last().id)

        // 模拟 L2 无头流播到 30 秒，Media3 因有预置项直接触发 mediaItemChanged(secondTrack, naturallyEnded=true)
        engine.emitState(
            PlayerEngineState(
                status = PlaybackStatus.PLAYING,
                positionMs = 30_000L,
                durationMs = 0L,
                mediaId = wyTrack.id
            )
        )
        runCurrent()
        engine.emitMediaItemChanged(secondTrack.id, naturallyEnded = true)
        runCurrent()

        assertTrue(evicted.any { it.contains(wyTrack.id) }, "预置切项路径同样应清理坏缓存")
        assertEquals(wyTrack.id, controller.state.value.currentTrack?.id, "应拦截切入下一首并留在当前曲目重换源")
        assertEquals(MusicPlatform.TX, engine.prepared.last().platform, "应排除 WY 并换源至 TX")
    }

    @Test
    fun `连续两个L2源在Media3实测试听时应排除并继续换到第三个完整平台`() = runTest {
        val engine = SimpleFakeEngine(durationOverride = { 0L })
        val kwFallback = txFallback.copy(id = "kw_ok", platform = MusicPlatform.KW)
        var round = 0
        val multiController = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider {
                round++
                when (round) {
                    1 -> emptyList() // 第 1 轮仅 WY(L2)
                    2 -> listOf(txFallback) // 第 2 轮仅 TX(L2)
                    else -> listOf(txFallback, kwFallback) // 第 3 轮排除 WY/TX，命中 KW(L1)
                }
            },
            durationProber = AudioDurationProber { url, _ ->
                if (url.contains("kw_ok")) 269_000L else null
            }
        )

        multiController.playTrack(wyTrack)
        runCurrent()
        assertEquals(MusicPlatform.WY, engine.prepared.last().platform)

        // WY 实测 30s 试听 -> 排除 WY，换到 TX(L2)
        engine.emitState(
            PlayerEngineState(
                status = PlaybackStatus.PLAYING,
                positionMs = 1_000L,
                durationMs = 30_000L,
                mediaId = wyTrack.id
            )
        )
        runCurrent()
        assertEquals(MusicPlatform.TX, engine.prepared.last().platform)

        // TX 也实测 30s 试听 -> 排除 WY+TX，继续换到 KW(L1)
        engine.emitState(
            PlayerEngineState(
                status = PlaybackStatus.PLAYING,
                positionMs = 1_000L,
                durationMs = 30_000L,
                mediaId = txFallback.id
            )
        )
        runCurrent()
        assertEquals(MusicPlatform.KW, engine.prepared.last().platform)
        assertEquals(PlaybackStatus.PLAYING, multiController.state.value.status)
    }

    @Test
    fun `试听判定覆盖总时长小于30秒且不误杀本身短于30秒的曲目`() {
        assertTrue(TrialClipDetector.isTrialClip(probedDurationMs = 25_000L, nominalDurationMs = 50_000L))
        assertFalse(TrialClipDetector.isTrialClip(probedDurationMs = 20_000L, nominalDurationMs = 20_000L))
        assertTrue(TrialClipDetector.isTrialClip(probedDurationMs = 30_000L, nominalDurationMs = 0L))
        assertFalse(TrialClipDetector.isTrialClip(probedDurationMs = 180_000L, nominalDurationMs = 0L))
    }

    @Test
    fun `健康原平台1秒成功时提前并发预搜元数据但不解析候选直链`() = runTest {
        val engine = SimpleFakeEngine()
        var searchCalls = 0
        val resolvedIds = mutableListOf<String>()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                resolvedIds += track.id
                if (track.id == wyTrack.id) delay(1_200L)
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider {
                searchCalls++
                listOf(txFallback)
            },
            durationProber = AudioDurationProber { _, _ -> wyTrack.durationMs }
        )

        controller.playTrack(wyTrack)
        advanceTimeBy(1_500L)
        runCurrent()

        assertEquals(1, searchCalls, "超过 800ms 应已提前并发预搜元数据")
        assertEquals(listOf(wyTrack.id), resolvedIds, "原平台 2.5s 内成功不应调用任何候选直链解析")
        assertEquals(wyTrack.id, engine.prepared.last().id)
    }

    @Test
    fun `单平台独占5条候选时动态吃满配额依次尝试直到第5条成功`() = runTest {
        val engine = SimpleFakeEngine()
        val fiveTx = (1..5).map { idx ->
            txFallback.copy(id = "tx_only_$idx", songMid = "m$idx")
        }
        val attemptedIds = mutableListOf<String>()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                attemptedIds += track.id
                if (track.id == "tx_only_5") {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/tx_only_5.mp3", quality, track.platform))
                } else {
                    AppResult.Failure(AppError.PlaybackError("不可播"))
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { fiveTx },
            durationProber = AudioDurationProber { _, _ -> wyTrack.durationMs }
        )

        controller.playTrack(wyTrack)
        runCurrent()

        assertEquals("tx_only_5", engine.prepared.last().id, "单平台 5 条候选应全部保留并成功命中最末条")
        assertTrue(fiveTx.all { it.id in attemptedIds }, "前 4 条失败后第 5 条应被正常调度")
    }

    @Test
    fun `同分下原平台同曲第2版本优先于其他平台且受平台权重控制`() = runTest {
        val engine = SimpleFakeEngine()
        val wyAlt = wyTrack.copy(id = "wy_alt_2", songMid = "alt2")
        val resolveOrder = mutableListOf<String>()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                resolveOrder += track.id
                when (track.id) {
                    wyTrack.id -> AppResult.Failure(AppError.PlaybackError("VIP受限"))
                    wyAlt.id -> AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/wy_alt_2.mp3", quality, MusicPlatform.WY))
                    else -> {
                        delay(100L)
                        AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
                    }
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(txFallback, wyAlt) },
            durationProber = AudioDurationProber { _, _ -> wyTrack.durationMs }
        )

        controller.playTrack(wyTrack)
        runCurrent()

        assertEquals(wyAlt.id, engine.prepared.last().id, "同分时应优先出队并命中原平台同曲第 2 版本")
        assertEquals(wyAlt.id, resolveOrder[1], "原平台第 2 版本应排在其他同分平台之前出队")
    }

    @Test
    fun `有损音质命中试听时优先向上跨档尝试FLAC完整版`() = runTest {
        val engine = SimpleFakeEngine()
        val triedQualities = mutableListOf<AudioQuality>()
        val trackWithFlac = wyTrack.copy(
            availableQualities = listOf(AudioQuality.STANDARD_128K, AudioQuality.HIGH_320K, AudioQuality.FLAC)
        )
        val resolver = object : PlayUrlResolver {
            override suspend fun resolve(track: Track, preferredQuality: AudioQuality): AppResult<ResolvedMusicUrl> =
                resolve(track, preferredQuality, allowFallback = true)

            override suspend fun resolve(
                track: Track,
                preferredQuality: AudioQuality,
                allowFallback: Boolean
            ): AppResult<ResolvedMusicUrl> {
                triedQualities += preferredQuality
                return when (preferredQuality) {
                    AudioQuality.HIGH_320K -> AppResult.Success(
                        ResolvedMusicUrl("https://cdn.example.com/trial_320k.mp3", AudioQuality.HIGH_320K, track.platform)
                    )
                    AudioQuality.FLAC -> AppResult.Success(
                        ResolvedMusicUrl("https://cdn.example.com/full_flac.flac", AudioQuality.FLAC, track.platform)
                    )
                    else -> AppResult.Failure(AppError.PlaybackError("无该音质"))
                }
            }
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = resolver,
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { emptyList() },
            durationProber = object : AudioDurationProber {
                override suspend fun probeDurationMs(url: String, headers: Map<String, String>): Long? = null
                override suspend fun probeStream(
                    url: String,
                    headers: Map<String, String>,
                    quality: AudioQuality,
                    nominalDurationMs: Long
                ): StreamProbeResult = if ("trial" in url) {
                    StreamProbeResult.SuspectedTrial(480_000L)
                } else {
                    StreamProbeResult.Duration(wyTrack.durationMs)
                }
            }
        )

        controller.setPreferredQuality(AudioQuality.HIGH_320K)
        controller.playTrack(trackWithFlac)
        runCurrent()

        assertEquals(listOf(AudioQuality.HIGH_320K, AudioQuality.FLAC), triedQualities, "320k 试听后应优先跳试 FLAC 而非先试 128k")
        assertEquals(listOf("https://cdn.example.com/full_flac.flac"), engine.preparedUrls)
    }

    @Test
    fun `手动换源成功失败回滚切歌及清空队列时activeSourcePlatform准确同步`() = runTest {
        val engine = SimpleFakeEngine()
        val kgReplacement = wyTrack.copy(id = "kg_bad", platform = MusicPlatform.KG)
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.platform == MusicPlatform.KG) {
                    AppResult.Failure(AppError.ScriptExecutionFailed("酷狗源不可用"))
                } else {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
                }
            },
            engine = engine,
            scope = backgroundScope
        )

        // 1. 正常起播原曲（WY）
        controller.playQueue(listOf(wyTrack, secondTrack), 0)
        runCurrent()
        assertEquals(false, controller.state.value.isSourceSwitched)
        assertEquals(MusicPlatform.WY, controller.state.value.activeSourcePlatform)

        // 2. 手动换源到 TX 成功：isSourceSwitched = true，activeSourcePlatform = TX
        controller.switchTrackSource(replacement = txFallback, targetTrack = wyTrack)
        runCurrent()
        assertEquals(true, controller.state.value.isSourceSwitched)
        assertEquals(MusicPlatform.TX, controller.state.value.activeSourcePlatform)
        assertEquals("已换源至 ${MusicPlatform.TX.displayName}", controller.state.value.sourceSwitchNotice)

        // 3. 再次手动换源到 KG 失败：回滚回 TX，保留 isSourceSwitched = true 与 activeSourcePlatform = TX，并给出清晰回滚提示
        val prevErrorRev = controller.state.value.errorRevision
        controller.switchTrackSource(replacement = kgReplacement, targetTrack = wyTrack)
        runCurrent()
        assertEquals(true, controller.state.value.isSourceSwitched)
        assertEquals(MusicPlatform.TX, controller.state.value.activeSourcePlatform)
        assertTrue(controller.state.value.errorRevision > prevErrorRev)
        val errorMsg = controller.state.value.error?.message.orEmpty()
        assertTrue(errorMsg.contains("换源失败") && errorMsg.contains("已恢复原音源播放"), "回滚错误提示应清晰可读: $errorMsg")

        // 4. 切到下一首：activeSourcePlatform 切换为新曲原平台
        controller.skipToNext()
        runCurrent()
        assertEquals(false, controller.state.value.isSourceSwitched)
        assertEquals(secondTrack.platform, controller.state.value.activeSourcePlatform)

        // 5. 清空队列：重置为 null
        controller.clearQueue()
        runCurrent()
        assertEquals(false, controller.state.value.isSourceSwitched)
        assertEquals(null, controller.state.value.activeSourcePlatform)
    }

    @Test
    fun `已换源后再次手动换源解析等待期不闪烁丢失当前播放平台且选回原曲不误标已换源`() = runTest {
        val engine = SimpleFakeEngine()
        val kgGate = kotlinx.coroutines.CompletableDeferred<AppResult<ResolvedMusicUrl>>()
        val kgReplacement = wyTrack.copy(id = "kg_slow", platform = MusicPlatform.KG)
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.platform == MusicPlatform.KG) {
                    kgGate.await()
                } else {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
                }
            },
            engine = engine,
            scope = backgroundScope
        )

        // 1. 起播 WY -> 手动换源到 TX
        controller.playTrack(wyTrack)
        runCurrent()
        controller.switchTrackSource(replacement = txFallback, targetTrack = wyTrack)
        runCurrent()
        assertEquals(true, controller.state.value.isSourceSwitched)
        assertEquals(MusicPlatform.TX, controller.state.value.activeSourcePlatform)

        // 2. 再次手动换源到 KG（解析挂起等待期）：LOADING 态下必须保持已换源与 TX，不可闪回原平台
        controller.switchTrackSource(replacement = kgReplacement, targetTrack = wyTrack)
        runCurrent()
        assertEquals(PlaybackStatus.LOADING, controller.state.value.status)
        assertEquals(true, controller.state.value.isSourceSwitched)
        assertEquals(MusicPlatform.TX, controller.state.value.activeSourcePlatform)

        // 3. 解析完成后切换到 KG
        kgGate.complete(
            AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/kg_slow.mp3", AudioQuality.STANDARD_128K, MusicPlatform.KG))
        )
        runCurrent()
        assertEquals(true, controller.state.value.isSourceSwitched)
        assertEquals(MusicPlatform.KG, controller.state.value.activeSourcePlatform)

        // 4. 手动选回原曲（同平台同 ID）：不应误标 isSourceSwitched = true
        controller.switchTrackSource(replacement = wyTrack, targetTrack = wyTrack)
        runCurrent()
        assertEquals(false, controller.state.value.isSourceSwitched)
        assertEquals(MusicPlatform.WY, controller.state.value.activeSourcePlatform)
        assertEquals(null, controller.state.value.activeSourceTrack)
    }

    @Test
    fun `自动或手动换源后暴露目标平台原始曲目并联动歌词控制器且回滚恢复原词`() = runTest {
        val engine = SimpleFakeEngine()
        val kgDifferentMeta = Track(
            id = "kg_dj_real",
            songMid = "kg_dj_real",
            name = "月亮照山川 (DJ默涵版)",
            artist = "窝窝",
            durationMs = 269_000L,
            platform = MusicPlatform.KG
        )
        val failGate = kotlinx.coroutines.CompletableDeferred<AppResult<ResolvedMusicUrl>>()
        val failTx = wyTrack.copy(id = "tx_fail", platform = MusicPlatform.TX, name = "晴天-TX")

        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                when (track.platform) {
                    MusicPlatform.WY -> AppResult.Failure(AppError.PlaybackError("WY VIP 限制"))
                    MusicPlatform.KG -> AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/kg.mp3", quality, MusicPlatform.KG))
                    MusicPlatform.TX -> failGate.await()
                    else -> AppResult.Failure(AppError.UnsupportedAction("unused"))
                }
            },
            fallbackProvider = TrackSourceFallbackProvider { listOf(kgDifferentMeta) },
            isAutoSwitchSourceEnabled = { true },
            engine = engine,
            scope = backgroundScope
        )
        val lyricController = LyricController(
            lyricProvider = LyricProvider { track, _ ->
                AppResult.Success(
                    com.xmusic.core.model.LyricData(
                        rawLrc = "[00:01.00]${track.platform.id}:${track.name}",
                        lines = listOf(com.xmusic.core.model.LyricLine(1_000L, "${track.platform.id}:${track.name}"))
                    )
                )
            },
            scope = backgroundScope,
            initialDemandActive = true
        ).also { it.attach(controller) }

        // 1. WY 自动换源到 KG：activeSourceTrack 必须保留 KG 的真实歌名而不是被 WY 覆写
        controller.playTrack(wyTrack)
        advanceTimeBy(3_000L)
        runCurrent()
        assertEquals(true, controller.state.value.isSourceSwitched)
        assertEquals(kgDifferentMeta, controller.state.value.activeSourceTrack)
        assertEquals("kg:月亮照山川 (DJ默涵版)", lyricController.state.value.lyricLines.first().text)

        // 2. 手动换源到 TX 失败回滚：应恢复 KG 的 activeSourceTrack 与歌词
        controller.switchTrackSource(replacement = failTx, targetTrack = wyTrack)
        runCurrent()
        failGate.complete(AppResult.Failure(AppError.PlaybackError("TX 失败")))
        runCurrent()
        assertEquals(true, controller.state.value.isSourceSwitched)
        assertEquals(MusicPlatform.KG, controller.state.value.activeSourcePlatform)
        assertEquals(kgDifferentMeta, controller.state.value.activeSourceTrack)
        assertEquals("kg:月亮照山川 (DJ默涵版)", lyricController.state.value.lyricLines.first().text)
    }

    @Test
    fun `冷启动系统恢复允许脚本从null首次初始化并成功换源交付`() = runTest {
        val engine = SimpleFakeEngine()
        var generation: Long? = null
        var ensureCalls = 0
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.platform == MusicPlatform.WY) {
                    AppResult.Failure(AppError.PlaybackError("原源无版权"))
                } else {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/tx.mp3", quality, MusicPlatform.TX))
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(txFallback) },
            scriptGeneration = { generation },
            ensureScriptReady = {
                ensureCalls++
                generation = 1L
                true
            }
        )

        controller.restoreSnapshot(
            com.xmusic.core.model.PlaybackSnapshot(
                queue = listOf(wyTrack),
                currentIndex = 0,
                positionMs = 25_000L
            ),
            autoPlay = false
        )
        runCurrent()

        val request = controller.resolveSystemResume()
        assertNotNull(request, "冷启动从 null 初始化为 1L 不应被误杀")
        assertEquals(1, ensureCalls)
        assertEquals(MusicPlatform.TX, request.track.platform)
        assertTrue(request.accept())
        runCurrent()

        val state = controller.state.value
        assertTrue(state.isSourceSwitched)
        assertEquals(MusicPlatform.TX, state.activeSourcePlatform)
        assertEquals("已换源至 ${MusicPlatform.TX.displayName}", state.sourceSwitchNotice)
        assertTrue(state.sourceSwitchRevision > 0L)
        assertEquals(null, engine.loadingStatusHistory.lastOrNull())
    }

    @Test
    fun `系统恢复解析期间脚本代次从1变为2时仍拒绝交付`() = runTest {
        val engine = SimpleFakeEngine()
        var generation: Long? = 1L
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                generation = 2L
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/wy.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            scriptGeneration = { generation },
            ensureScriptReady = { true }
        )

        controller.restoreSnapshot(
            com.xmusic.core.model.PlaybackSnapshot(
                queue = listOf(wyTrack),
                currentIndex = 0,
                positionMs = 15_000L
            ),
            autoPlay = false
        )
        runCurrent()

        val request = controller.resolveSystemResume()
        assertEquals(null, request)
        assertEquals(null, engine.loadingStatusHistory.lastOrNull())
    }

    @Test
    fun `冷启动前台起播先确保脚本就绪且仅解析一次并按顺序流转加载状态`() = runTest {
        val engine = SimpleFakeEngine()
        var generation: Long? = null
        var ensureCalls = 0
        var resolveCalls = 0
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                resolveCalls++
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/wy.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            scriptGeneration = { generation },
            ensureScriptReady = {
                ensureCalls++
                generation = 1L
                true
            }
        )

        controller.playTrack(wyTrack)
        runCurrent()

        assertEquals(1, ensureCalls)
        assertEquals(1, resolveCalls, "首次初始化脚本后不应重复触发二次解析")
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(
            listOf(LOADING_TRACK_STATUS, LOADING_SCRIPT_STATUS, LOADING_TRACK_STATUS, null),
            engine.loadingStatusHistory
        )
    }

    @Test
    fun `脚本未就绪但本地完整缓存存在时仍可离线播放`() = runTest {
        val engine = SimpleFakeEngine()
        var ensureCalls = 0
        val fakeCache = object : AudioCacheManager {
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean = true
            override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String): Long = 269_000L
            override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) = Unit
            override suspend fun getCacheSizeBytes(): Long = 0L
            override fun getMaxCacheSizeBytes(): Long = 0L
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
            override suspend fun clearCache() = Unit
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { _, _ -> AppResult.Failure(AppError.ScriptInitFailed("无脚本")) },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = fakeCache,
            scriptGeneration = { null },
            ensureScriptReady = {
                ensureCalls++
                false
            }
        )

        controller.playTrack(wyTrack)
        runCurrent()

        assertEquals(0, ensureCalls, "命中本地完整缓存时不应被脚本初始化阻塞")
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(null, engine.loadingStatusHistory.lastOrNull())
    }

    @Test
    fun `加载中点击暂停立即清除通知栏加载状态`() = runTest {
        val engine = SimpleFakeEngine()
        val gate = kotlinx.coroutines.CompletableDeferred<AppResult<ResolvedMusicUrl>>()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { _, _ -> gate.await() },
            engine = engine,
            scope = backgroundScope,
            scriptGeneration = { 1L }
        )

        controller.playTrack(wyTrack)
        runCurrent()
        assertEquals(LOADING_TRACK_STATUS, engine.loadingStatusHistory.lastOrNull())

        controller.pause()
        runCurrent()
        assertEquals(null, engine.loadingStatusHistory.lastOrNull())

        gate.cancel()
    }

    @Test
    fun `音质优先模式下本地已有低音质完整缓存时优先秒播不走网络`() = runTest {
        val engine = SimpleFakeEngine()
        var networkResolveCount = 0
        val settings = kotlinx.coroutines.flow.MutableStateFlow(
            com.xmusic.core.model.PlaybackPreferences(
                autoSwitchSource = true,
                autoSwitchSourceMode = com.xmusic.core.model.AutoSwitchSourceMode.QUALITY_FIRST
            )
        )
        val cache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes(): Long = 0L
            override fun getMaxCacheSizeBytes(): Long = 512L * 1024 * 1024
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
            override suspend fun clearCache() = Unit
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean =
                trackId == wyTrack.id && platformId == wyTrack.platform.id && qualityKey == AudioQuality.STANDARD_128K.lxKey
            override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String): Long = 269_000L
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { _, _ ->
                networkResolveCount++
                AppResult.Failure(AppError.ScriptExecutionFailed("不应发起网络请求"))
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = cache,
            pluginSettings = settings,
            fallbackProvider = TrackSourceFallbackProvider { emptyList() }
        )

        controller.setPreferredQuality(AudioQuality.FLAC)
        controller.playTrack(wyTrack)
        runCurrent()

        assertEquals(0, networkResolveCount)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(AudioQuality.STANDARD_128K, controller.state.value.activeQuality)
    }

    @Test
    fun `手动切高音质跳过低音质缓存并记录元数据，手动换源成功时记录原曲归属，失败回滚时不记录`() = runTest {
        val engine = SimpleFakeEngine()
        val recordedMetadata = mutableListOf<String>()
        var failHighQuality = false
        val cache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes(): Long = 0L
            override fun getMaxCacheSizeBytes(): Long = 512L * 1024 * 1024
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
            override suspend fun clearCache() = Unit
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean =
                trackId == wyTrack.id && platformId == wyTrack.platform.id && qualityKey == AudioQuality.STANDARD_128K.lxKey
            override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String): Long = 269_000L
            override suspend fun recordTrackMetadata(
                track: Track,
                qualityKey: String,
                durationMs: Long?,
                originTrack: Track?
            ) {
                val originTag = originTrack?.let { "${it.platform.id}:${it.id}" } ?: "none"
                recordedMetadata += "${track.platform.id}:${track.id}:$qualityKey<-$originTag"
            }
        }
        val kwAlt = wyTrack.copy(id = "kw_99", songMid = "99", platform = MusicPlatform.KW)
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (failHighQuality && quality == AudioQuality.FLAC) {
                    AppResult.Failure(AppError.ScriptExecutionFailed("无损解析失败"))
                } else {
                    val resolvedQuality = if (track.platform == MusicPlatform.KW) AudioQuality.FLAC else quality
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}_${resolvedQuality.lxKey}", resolvedQuality, track.platform))
                }
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = cache
        )

        // 先以 128k 缓存起播
        controller.setPreferredQuality(AudioQuality.STANDARD_128K)
        controller.playTrack(wyTrack)
        runCurrent()
        assertEquals(AudioQuality.STANDARD_128K, controller.state.value.activeQuality)
        assertTrue("wy:wy_1:128k<-none" in recordedMetadata)
        recordedMetadata.clear()

        // 1. 手动升至 FLAC 失败时，不得记录新音质元数据
        failHighQuality = true
        controller.setPreferredQuality(AudioQuality.FLAC)
        runCurrent()
        assertTrue(recordedMetadata.isEmpty())

        // 2. 手动升至 FLAC 成功时，应跳过旧 128k 缓存并记录 FLAC 元数据
        failHighQuality = false
        controller.setPreferredQuality(AudioQuality.STANDARD_128K)
        controller.playTrack(wyTrack)
        runCurrent()
        recordedMetadata.clear()
        controller.setPreferredQuality(AudioQuality.FLAC)
        runCurrent()
        assertTrue("wy:wy_1:flac<-none" in recordedMetadata)

        // 3. 手动换源至酷我 FLAC 时，应记录原曲归属 wy:wy_1
        recordedMetadata.clear()
        controller.switchTrackSource(kwAlt, wyTrack)
        runCurrent()
        assertEquals(listOf("kw:kw_99:flac<-wy:wy_1"), recordedMetadata)
    }

    @Test
    fun `换源记忆与跨平台本地缓存命中可零网络秒播并正确标记换源状态`() = runTest {
        val engine = SimpleFakeEngine()
        var networkCalls = 0
        val kgTrack = wyTrack.copy(id = "kg_1", songMid = "kg_1", name = "白日梦醒", platform = MusicPlatform.KG)
        val wyCached = wyTrack.copy(id = "wy_88", songMid = "wy_88", name = "白日梦醒（少年版）", platform = MusicPlatform.WY)
        val kwCachedHigh = wyTrack.copy(id = "kw_77", songMid = "kw_77", name = "白日梦醒", platform = MusicPlatform.KW)
        val kwCachedLow = wyTrack.copy(id = "kw_66", songMid = "kw_66", name = "白日梦醒", platform = MusicPlatform.KW)

        val entries = mutableListOf(
            CachedAudioEntry(
                track = wyCached,
                quality = AudioQuality.STANDARD_128K,
                durationMs = 269_000L,
                originTrackKeys = setOf("kg:kg_1")
            ),
            CachedAudioEntry(
                track = kwCachedHigh,
                quality = AudioQuality.HIGH_320K,
                durationMs = 269_000L
            ),
            CachedAudioEntry(
                track = kwCachedLow,
                quality = AudioQuality.STANDARD_128K,
                durationMs = 269_000L
            )
        )
        val cache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes(): Long = 0L
            override fun getMaxCacheSizeBytes(): Long = 512L * 1024 * 1024
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
            override suspend fun clearCache() = Unit
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean = false
            override suspend fun listCompleteCachedEntries(): List<CachedAudioEntry> = entries
        }
        val settings = kotlinx.coroutines.flow.MutableStateFlow(
            com.xmusic.core.model.PlaybackPreferences(
                autoSwitchSource = true,
                autoSwitchSourceMode = com.xmusic.core.model.AutoSwitchSourceMode.PLAYABLE_FIRST
            )
        )
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { _, _ ->
                networkCalls++
                AppResult.Failure(AppError.ScriptExecutionFailed("不应发起网络解析"))
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = cache,
            pluginSettings = settings,
            cachedTrackMatchScore = { target, candidate ->
                if (target.name == candidate.name) 8 else -1
            }
        )

        // 1. 通过 originTrackKeys 命中改名后的网易云缓存，零网络秒播且正确标记换源
        controller.setPreferredQuality(AudioQuality.HIGH_320K)
        controller.playTrack(kgTrack)
        runCurrent()
        assertEquals(0, networkCalls)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertTrue(controller.state.value.isSourceSwitched)
        assertEquals(MusicPlatform.WY, controller.state.value.activeSourcePlatform)
        assertEquals(wyCached.id, controller.state.value.activeSourceTrack?.id)

        // 2. 无 originTrackKeys 映射时，通过 cachedTrackMatchScore 择优命中更高音质（320k > 128k）
        val anotherKg = kgTrack.copy(id = "kg_2", songMid = "kg_2")
        entries[0] = entries[0].copy(originTrackKeys = emptySet())
        controller.playTrack(anotherKg)
        runCurrent()
        assertEquals(0, networkCalls)
        assertEquals(MusicPlatform.KW, controller.state.value.activeSourcePlatform)
        assertEquals(AudioQuality.HIGH_320K, controller.state.value.activeQuality)

        // 3. 关闭自动换源后，绝不跨平台命中别平台缓存
        settings.value = com.xmusic.core.model.PlaybackPreferences(
            autoSwitchSource = false,
            autoSwitchSourceMode = com.xmusic.core.model.AutoSwitchSourceMode.DISABLED
        )
        controller.playTrack(anotherKg)
        runCurrent()
        assertTrue(networkCalls > 0)
        assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
    }

    @Test
    fun `自动换源搜索到的备选曲目若本地已有完整缓存则直接命中不走网络`() = runTest {
        val engine = SimpleFakeEngine()
        var kwResolveCalls = 0
        val kwAlt = wyTrack.copy(id = "kw_local", songMid = "kw_local", platform = MusicPlatform.KW)
        val cache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes(): Long = 0L
            override fun getMaxCacheSizeBytes(): Long = 512L * 1024 * 1024
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
            override suspend fun clearCache() = Unit
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean =
                trackId == kwAlt.id && platformId == MusicPlatform.KW.id && qualityKey == AudioQuality.STANDARD_128K.lxKey
            override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String): Long = 269_000L
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, _ ->
                if (track.platform == MusicPlatform.KW) kwResolveCalls++
                AppResult.Failure(AppError.ScriptExecutionFailed("无直链"))
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = cache,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(kwAlt) }
        )

        controller.playTrack(wyTrack)
        runCurrent()

        assertEquals(0, kwResolveCalls, "备选曲目本地已有缓存时不应再发网络解析请求")
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(MusicPlatform.KW, controller.state.value.activeSourcePlatform)
    }

    @Test
    fun `同平台返回线路冷却中时立即跳过该平台剩余版本并换源至其他平台起播`() = runTest {
        val engine = SimpleFakeEngine()
        val txAlt1 = wyTrack.copy(id = "tx_1", songMid = "tx_1", platform = MusicPlatform.TX)
        val txAlt2 = wyTrack.copy(id = "tx_2", songMid = "tx_2", name = "${wyTrack.name} (DJ版)", platform = MusicPlatform.TX)
        val txAlt3 = wyTrack.copy(id = "tx_3", songMid = "tx_3", name = "${wyTrack.name} (Live)", platform = MusicPlatform.TX)
        val kgAlt = wyTrack.copy(id = "kg_1", songMid = "kg_1", platform = MusicPlatform.KG)
        val kwAlt = wyTrack.copy(id = "kw_1", songMid = "kw_1", platform = MusicPlatform.KW)
        val resolvedIds = mutableListOf<String>()

        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, _ ->
                resolvedIds += track.id
                when (track.platform) {
                    MusicPlatform.WY -> AppResult.Failure(AppError.ScriptExecutionFailed("原平台无版权"))
                    MusicPlatform.TX -> AppResult.Failure(AppError.ScriptExecutionFailed("所有可用线路均在冷却中，请稍后再试"))
                    MusicPlatform.KG -> {
                        delay(500L)
                        AppResult.Failure(AppError.ScriptExecutionFailed("酷狗暂无资源"))
                    }
                    MusicPlatform.KW -> {
                        delay(200L)
                        AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/kw.mp3", AudioQuality.STANDARD_128K, MusicPlatform.KW))
                    }
                    else -> AppResult.Failure(AppError.ScriptExecutionFailed("不支持"))
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(txAlt1, txAlt2, txAlt3, kgAlt, kwAlt) }
        )

        controller.playTrack(wyTrack)
        advanceTimeBy(3_500L)
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(MusicPlatform.KW, controller.state.value.activeSourcePlatform)
        // TX 第 1 首报冷却中后，tx_2 和 tx_3 不应再被尝试
        assertEquals(1, resolvedIds.count { it.startsWith("tx_") }, "冷却平台其余版本应被立即跳过: $resolvedIds")
    }

    private val alternatives = listOf(MusicPlatform.TX, MusicPlatform.KW, MusicPlatform.KG, MusicPlatform.MG)
        .map { wyTrack.copy(id = it.id, songMid = it.id, platform = it) }

    private class PerformanceLog : com.xmusic.core.model.AppLogger by com.xmusic.core.model.NoOpAppLogger {
        val lines = mutableListOf<String>()
        override fun playback(tag: String, message: String) { lines += message }
    }

    private fun emptyRoutes() = AppResult.Failure(AppError.ScriptExecutionFailed("无有效链接", routesExhausted = true))

    @Test
    fun `后台预取失败与前台起播日志分离且预取不制造前台失败`() = runTest {
        val log = PerformanceLog()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track == secondTrack) emptyRoutes()
                else AppResult.Success(ResolvedMusicUrl("https://example.com/full", quality, track.platform))
            },
            engine = SimpleFakeEngine(), scope = backgroundScope, logger = log
        )
        controller.playQueue(listOf(wyTrack, secondTrack))
        runCurrent()
        assertEquals(1, log.lines.count { "event=PLAYING_READY scope=FRONT" in it })
        assertTrue(log.lines.any { "event=PREFETCH_DONE scope=PREFETCH" in it && "ok=false" in it })
        assertTrue(log.lines.any { "event=RESOLVE_SUMMARY scope=PREFETCH" in it && "outcome=FAILED" in it })
        assertFalse(log.lines.any { "scope=FRONT" in it && "ok=false" in it })
    }

    @Test
    fun `多平台无链接且另一平台超时才提前结束最后一路卡住的查询并保留在途预检`() = runTest {
        for (probing in listOf(false, true)) {
            val log = PerformanceLog()
            val scores = PlatformPriorityTracker()
            val controller = DefaultAudioPlayerController(
                urlResolver = PlayUrlResolver { track, quality ->
                    when (track.platform) {
                        MusicPlatform.TX, MusicPlatform.KW -> { delay(1_000L); emptyRoutes() }
                        MusicPlatform.KG -> {
                            delay(if (probing) 9_500L else 30_000L)
                            AppResult.Success(ResolvedMusicUrl("https://example.com/full", quality, track.platform))
                        }
                        else -> { delay(30_000L); emptyRoutes() }
                    }
                },
                engine = SimpleFakeEngine(), scope = backgroundScope, logger = log, platformPriorityTracker = scores,
                isAutoSwitchSourceEnabled = { true }, isAggregateScript = { true },
                durationProber = AudioDurationProber { _, _ -> delay(2_000L); wyTrack.durationMs },
                fallbackProvider = TrackSourceFallbackProvider { alternatives.take(3) }
            )
            controller.playTrack(wyTrack)
            advanceTimeBy(16_100L)
            assertEquals(0, scores.scoreOf(MusicPlatform.KG))
            if (probing) {
                advanceTimeBy(1_500L)
                assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
                assertFalse(log.lines.any { "EARLY_TIMEOUT" in it })
            } else {
                assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
                assertTrue(log.lines.any { "EARLY_TIMEOUT" in it })
                assertEquals(1, log.lines.count { "event=LOAD_START" in it })
            }
        }
    }

    @Test
    fun `同平台两次明确无链接后等待其他在途来源但不封死第三个版本`() = runTest {
        for (otherWins in listOf(true, false)) {
            val calls = mutableListOf<String>()
            val versions = (1..3).map { txFallback.copy(id = "v$it") }
            val controller = DefaultAudioPlayerController(
                urlResolver = PlayUrlResolver { track, quality ->
                    calls += track.id
                    if (track == wyTrack) delay(if (otherWins) 4_950L else 30_000L)
                    if (track == versions.last() || track == wyTrack && otherWins) {
                        AppResult.Success(ResolvedMusicUrl("https://example.com/full", quality, track.platform))
                    } else emptyRoutes()
                },
                engine = SimpleFakeEngine(), scope = backgroundScope,
                isAutoSwitchSourceEnabled = { true }, isAggregateScript = { true },
                fallbackProvider = TrackSourceFallbackProvider { versions }
            )
            controller.playTrack(wyTrack)
            advanceTimeBy(4_900L)
            assertEquals(listOf(wyTrack.id, "v1", "v2"), calls)
            advanceTimeBy(200L)
            assertEquals(!otherWins, "v3" in calls)
            assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        }
    }

    @Test
    fun `聚合空响应重试只请求新增版本且下次用户点播仍可探活`() = runTest {
        val calls = mutableListOf<String>()
        var searches = 0
        val fresh = txFallback.copy(id = "fresh")
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                calls += track.id
                if (track == fresh || calls.count { it == wyTrack.id } > 1) {
                    AppResult.Success(ResolvedMusicUrl("https://example.com/full", quality, track.platform))
                } else emptyRoutes()
            },
            engine = SimpleFakeEngine(), scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true }, isAggregateScript = { true },
            fallbackProvider = TrackSourceFallbackProvider {
                if (++searches == 1) listOf(txFallback) else listOf(txFallback, fresh)
            }
        )
        controller.playTrack(wyTrack)
        runCurrent()
        assertEquals(listOf(wyTrack.id, txFallback.id, fresh.id), calls)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        controller.playTrack(wyTrack)
        runCurrent()
        assertEquals(2, calls.count { it == wyTrack.id })
    }

    @Test
    fun `快速起播及重试性能日志不包含脚本原文地址和曲目信息`() = runTest {
        val log = PerformanceLog()
        var attempts = 0
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (++attempts == 1) AppResult.Failure(AppError.ScriptExecutionFailed("secret https://example.com/token"))
                else AppResult.Success(ResolvedMusicUrl("https://example.com/secret", quality, track.platform))
            }, engine = SimpleFakeEngine(), scope = backgroundScope, logger = log
        )
        controller.playTrack(wyTrack)
        runCurrent()
        val ready = log.lines.single { "event=PLAYING_READY" in it }
        assertTrue("scope=FRONT" in ready && "attempt=2" in ready && "targetType=STREAM" in ready)
        assertTrue(log.lines.any { "outcome=RETRY" in it })
        assertTrue(log.lines.none { "secret" in it || "https://" in it || wyTrack.id in it || wyTrack.name in it })
    }

    @Test
    fun `宽限内仅领先主源的正分异平台可以提前补位`() = runTest {
        for (primaryScore in 0..1) {
            val scores = PlatformPriorityTracker()
            repeat(primaryScore) { scores.recordSuccess(MusicPlatform.WY) }
            scores.recordSuccess(MusicPlatform.TX)
            val calls = mutableListOf<MusicPlatform>()
            val controller = DefaultAudioPlayerController(
                urlResolver = PlayUrlResolver { track, quality ->
                    calls += track.platform
                    if (track.platform == MusicPlatform.WY) delay(3_000L)
                    AppResult.Success(ResolvedMusicUrl("https://example.com/full", quality, track.platform))
                },
                engine = SimpleFakeEngine(), scope = backgroundScope, platformPriorityTracker = scores,
                isAutoSwitchSourceEnabled = { true }, isAggregateScript = { true },
                fallbackProvider = TrackSourceFallbackProvider { alternatives.reversed() }
            )
            controller.playTrack(wyTrack)
            advanceTimeBy(1_100L)
            assertEquals(listOf(MusicPlatform.WY), calls)
            advanceTimeBy(2_000L)
            val expected = if (primaryScore == 0) MusicPlatform.TX else MusicPlatform.WY
            assertEquals(expected, controller.state.value.activeSourcePlatform)
            assertEquals(if (primaryScore == 0) 0 else 2, scores.scoreOf(MusicPlatform.WY))
            assertEquals(if (primaryScore == 0) 2 else 1, calls.size)
        }
    }

    @Test
    fun `负分历史映射不抢健康首选但新候选失败仍可回退旧映射`() = runTest {
        val scores = PlatformPriorityTracker()
        scores.recordFailure(MusicPlatform.TX)
        val calls = mutableListOf<MusicPlatform>()
        val provider = PlatformSearches.withResult(
            supportedPlatforms = { setOf(MusicPlatform.KW, MusicPlatform.TX) },
            cachedLookup = { _, _ -> listOf(txFallback) }
        ) { _, platform ->
            CandidateSearchResult.Found(alternatives.filter { it.platform == platform && platform == MusicPlatform.KW })
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                calls += track.platform
                when (track.platform) {
                    MusicPlatform.WY -> { delay(30_000L); AppResult.Failure(AppError.Timeout("慢源")) }
                    MusicPlatform.TX -> AppResult.Success(ResolvedMusicUrl("https://example.com/full", quality, track.platform))
                    else -> AppResult.Failure(AppError.ScriptExecutionFailed("无结果"))
                }
            },
            engine = SimpleFakeEngine(), scope = backgroundScope, platformPriorityTracker = scores,
            isAutoSwitchSourceEnabled = { true }, isAggregateScript = { true }, fallbackProvider = provider
        )
        controller.playTrack(wyTrack)
        advanceTimeBy(4_100L)
        assertEquals(listOf(MusicPlatform.WY, MusicPlatform.KW, MusicPlatform.TX), calls)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `历史映射解析停滞会提前补搜新平台且不重复匹配记录`() = runTest {
        val calls = mutableListOf<String>()
        val provider = PlatformSearches.withResult(
            supportedPlatforms = { setOf(MusicPlatform.KW, MusicPlatform.TX) },
            cachedLookup = { _, _ -> listOf(txFallback) }
        ) { _, platform ->
            CandidateSearchResult.Found(if (platform == MusicPlatform.TX) listOf(txFallback) else listOf(alternatives[1]))
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                calls += track.id
                if (track.platform != MusicPlatform.KW) delay(30_000L)
                AppResult.Success(ResolvedMusicUrl("https://example.com/full", quality, track.platform))
            },
            engine = SimpleFakeEngine(), scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true }, isAggregateScript = { true }, fallbackProvider = provider
        )
        controller.playTrack(wyTrack)
        advanceTimeBy(5_600L)
        assertEquals(listOf(wyTrack.id, txFallback.id, alternatives[1].id), calls)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `聚合错版重试跳过旧版本但允许同平台新版本且不丢失错版证据`() = runTest {
        for (newVersion in listOf(false, true)) {
            val calls = mutableListOf<String>()
            var searches = 0
            val fresh = txFallback.copy(id = "tx_new", songMid = "new")
            val controller = DefaultAudioPlayerController(
                urlResolver = PlayUrlResolver { track, quality ->
                    calls += track.id
                    AppResult.Success(ResolvedMusicUrl("https://example.com/${track.id}", quality, track.platform))
                },
                engine = SimpleFakeEngine(), scope = backgroundScope,
                isAutoSwitchSourceEnabled = { true }, isAggregateScript = { true },
                durationProber = AudioDurationProber { url, _ -> if (url.endsWith(fresh.id)) wyTrack.durationMs else 150_000L },
                fallbackProvider = TrackSourceFallbackProvider {
                    searches++
                    if (newVersion && searches > 1) listOf(txFallback, fresh) else listOf(txFallback)
                }
            )
            controller.playTrack(wyTrack)
            runCurrent()
            assertEquals(2, searches)
            assertEquals(1, calls.count { it == txFallback.id })
            if (newVersion) {
                assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
                assertEquals(fresh.id, calls.last())
            } else {
                assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
                assertTrue(controller.state.value.error?.message.orEmpty().contains("时长"))
            }
        }
    }

    @Test
    fun `错版补搜排除已耗尽的慢版本但允许瞬时故障恢复`() = runTest {
        val calls = mutableListOf<MusicPlatform>()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                calls += track.platform
                when (track.platform) {
                    MusicPlatform.TX -> {
                        delay(30_000L)
                        AppResult.Failure(AppError.Timeout("慢源"))
                    }
                    MusicPlatform.KW -> if (calls.count { it == MusicPlatform.KW } == 1) {
                        AppResult.Failure(AppError.Network("网络闪断"))
                    } else AppResult.Success(ResolvedMusicUrl("https://example.com/ok", quality, track.platform))
                    else -> AppResult.Success(ResolvedMusicUrl("https://example.com/wrong", quality, track.platform))
                }
            },
            engine = SimpleFakeEngine(), scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true }, isAggregateScript = { true },
            durationProber = AudioDurationProber { url, _ -> if (url.endsWith("ok")) wyTrack.durationMs else 150_000L },
            fallbackProvider = TrackSourceFallbackProvider { alternatives.take(2) }
        )
        controller.playTrack(wyTrack)
        advanceTimeBy(12_100L)
        assertEquals(listOf(MusicPlatform.WY, MusicPlatform.TX, MusicPlatform.KW, MusicPlatform.KW), calls)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `切歌后慢历史映射不得触发旧曲补搜或结算健康分`() = runTest {
        val scores = PlatformPriorityTracker()
        var searches = 0
        val provider = PlatformSearches.withResult(
            supportedPlatforms = { setOf(MusicPlatform.TX) },
            cachedLookup = { _, _ -> listOf(txFallback) }
        ) { _, _ ->
            searches++
            CandidateSearchResult.Found(emptyList())
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.id != secondTrack.id) delay(30_000L)
                AppResult.Success(ResolvedMusicUrl("https://example.com/full", quality, track.platform))
            },
            engine = SimpleFakeEngine(), scope = backgroundScope, platformPriorityTracker = scores,
            isAutoSwitchSourceEnabled = { true }, isAggregateScript = { true }, fallbackProvider = provider
        )
        controller.playTrack(wyTrack)
        advanceTimeBy(4_400L)
        controller.playTrack(secondTrack)
        advanceTimeBy(25_000L)
        assertEquals(0, searches)
        assertEquals(0, scores.scoreOf(MusicPlatform.TX))
        assertEquals(secondTrack.id, controller.state.value.currentTrack?.id)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `无成功记录的慢备选满一秒半仅增开异平台一路且胜出后取消慢请求`() = runTest {
        val calls = mutableListOf<MusicPlatform>()
        var active = 0
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                calls += track.platform
                active++
                try {
                    delay(if (track.platform == MusicPlatform.KW) 100L else 60_000L)
                    AppResult.Success(ResolvedMusicUrl("https://example.com/full", quality, track.platform))
                } finally {
                    active--
                }
            },
            engine = SimpleFakeEngine(), scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true }, isAggregateScript = { true },
            fallbackProvider = TrackSourceFallbackProvider {
                listOf(txFallback) + alternatives
            }
        )
        controller.playTrack(wyTrack)
        advanceTimeBy(4_500L)
        assertEquals(listOf(MusicPlatform.WY, MusicPlatform.TX), calls)
        advanceTimeBy(200L)
        assertEquals(listOf(MusicPlatform.WY, MusicPlatform.TX, MusicPlatform.KW), calls)
        assertEquals(MusicPlatform.KW, controller.state.value.activeSourcePlatform)
        assertEquals(0, active)
    }

    @Test
    fun `聚合整轮超时和多路耗尽都不重跑且仅结算已超时平台`() = runTest {
        for (count in listOf(2, 4)) {
            val scores = PlatformPriorityTracker()
            val calls = mutableListOf<String>()
            val controller = DefaultAudioPlayerController(
                urlResolver = PlayUrlResolver { track, _ ->
                    calls += track.id
                    delay(60_000L)
                    AppResult.Failure(AppError.Timeout("慢源"))
                },
                engine = SimpleFakeEngine(), scope = backgroundScope,
                isAutoSwitchSourceEnabled = { true }, isAggregateScript = { true },
                platformPriorityTracker = scores,
                fallbackProvider = TrackSourceFallbackProvider { alternatives.take(count) }
            )
            controller.playTrack(wyTrack)
            advanceTimeBy(23_100L)
            assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
            advanceTimeBy(26_000L)
            assertEquals(count + 1, calls.size)
            assertEquals(-1, scores.scoreOf(MusicPlatform.WY))
            assertEquals(0, scores.scoreOf(MusicPlatform.KG))
        }
    }

    @Test
    fun `聚合整轮截止前返回的时长未知候选仍可兜底`() = runTest {
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                delay(if (track.platform == MusicPlatform.KG) 4_000L else 60_000L)
                AppResult.Success(ResolvedMusicUrl("https://example.com/live", quality, track.platform))
            },
            engine = SimpleFakeEngine(), scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true }, isAggregateScript = { true },
            durationProber = AudioDurationProber { _, _ -> null },
            fallbackProvider = TrackSourceFallbackProvider { alternatives }
        )
        controller.playTrack(wyTrack)
        advanceTimeBy(23_100L)
        assertEquals(MusicPlatform.KG, controller.state.value.activeSourcePlatform)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `聚合竞速最后半秒返回的已验证链接仍能胜出`() = runTest {
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                delay(if (track.platform == MusicPlatform.KG) 6_500L else 60_000L)
                AppResult.Success(ResolvedMusicUrl("https://example.com/late", quality, track.platform))
            },
            engine = SimpleFakeEngine(), scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true }, isAggregateScript = { true },
            fallbackProvider = TrackSourceFallbackProvider { alternatives }
        )
        controller.playTrack(wyTrack)
        advanceTimeBy(22_600L)
        assertEquals(MusicPlatform.KG, controller.state.value.activeSourcePlatform)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `聚合脚本瞬时故障仍允许恢复重试`() = runTest {
        var calls = 0
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (++calls == 1) AppResult.Failure(AppError.Timeout("短暂故障"))
                else AppResult.Success(ResolvedMusicUrl("https://example.com/recovered", quality, track.platform))
            },
            engine = SimpleFakeEngine(), scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true }, isAggregateScript = { true },
            fallbackProvider = TrackSourceFallbackProvider { emptyList() }
        )
        controller.playTrack(wyTrack)
        runCurrent()
        assertEquals(2, calls)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `聚合脚本模式下快速备选保持单并发且平台超时后不再连撞同平台其余版本`() = runTest {
        val engine = SimpleFakeEngine()
        val txAlt1 = wyTrack.copy(id = "tx_a1", songMid = "tx_a1", platform = MusicPlatform.TX)
        val txAlt2 = wyTrack.copy(id = "tx_a2", songMid = "tx_a2", name = "${wyTrack.name} (现场版)", platform = MusicPlatform.TX)
        val kwAlt = wyTrack.copy(id = "kw_a1", songMid = "kw_a1", platform = MusicPlatform.KW)
        var activeCount = 0
        var maxObservedActive = 0
        val resolvedIds = mutableListOf<String>()

        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, _ ->
                if (track.platform != MusicPlatform.WY) {
                    activeCount++
                    if (activeCount > maxObservedActive) maxObservedActive = activeCount
                }
                try {
                    resolvedIds += track.id
                    when (track.platform) {
                        MusicPlatform.WY -> {
                            delay(3_000L)
                            AppResult.Failure(AppError.Timeout("原平台超时"))
                        }
                        MusicPlatform.TX -> {
                            delay(200L)
                            AppResult.Failure(AppError.Timeout("TX 超时"))
                        }
                        MusicPlatform.KW -> {
                            delay(100L)
                            AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/kw_agg.mp3", AudioQuality.STANDARD_128K, MusicPlatform.KW))
                        }
                        else -> AppResult.Failure(AppError.ScriptExecutionFailed("不支持"))
                    }
                } finally {
                    if (track.platform != MusicPlatform.WY) {
                        activeCount--
                    }
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            isAggregateScript = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(txAlt1, txAlt2, kwAlt) }
        )

        controller.playTrack(wyTrack)
        advanceTimeBy(5_000L)
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(MusicPlatform.KW, controller.state.value.activeSourcePlatform)
        assertTrue(maxObservedActive <= 2, "聚合脚本模式下主源失败后备选并发不超过两路")
        assertEquals(1, resolvedIds.count { it.startsWith("tx_") }, "聚合脚本下 TX 超时后不应继续连撞 tx_a2: $resolvedIds")
    }

    @Test
    fun `聚合脚本模式下同平台单曲快速失败UNAVAILABLE时仍允许串行尝试同平台下一版本`() = runTest {
        val engine = SimpleFakeEngine()
        val txAlt1 = wyTrack.copy(id = "tx_u1", songMid = "tx_u1", platform = MusicPlatform.TX)
        val txAlt2 = wyTrack.copy(id = "tx_u2", songMid = "tx_u2", name = "${wyTrack.name} (Live)", platform = MusicPlatform.TX)
        var activeCount = 0
        var maxObservedActive = 0
        val resolvedIds = mutableListOf<String>()

        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, _ ->
                if (track.platform != MusicPlatform.WY) {
                    activeCount++
                    if (activeCount > maxObservedActive) maxObservedActive = activeCount
                }
                try {
                    resolvedIds += track.id
                    when (track.id) {
                        wyTrack.id -> AppResult.Failure(AppError.ScriptExecutionFailed("原平台无版权"))
                        txAlt1.id -> {
                            delay(50L)
                            AppResult.Failure(AppError.ScriptExecutionFailed("单曲无版权"))
                        }
                        txAlt2.id -> {
                            delay(50L)
                            AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/tx_u2.mp3", AudioQuality.STANDARD_128K, MusicPlatform.TX))
                        }
                        else -> AppResult.Failure(AppError.ScriptExecutionFailed("不支持"))
                    }
                } finally {
                    if (track.platform != MusicPlatform.WY) {
                        activeCount--
                    }
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            isAggregateScript = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(txAlt1, txAlt2) }
        )

        controller.playTrack(wyTrack)
        advanceTimeBy(4_000L)
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(MusicPlatform.TX, controller.state.value.activeSourcePlatform)
        assertEquals(1, maxObservedActive, "聚合脚本模式下同平台兜底也应保持单并发")
        assertEquals(listOf(wyTrack.id, txAlt1.id, txAlt2.id), resolvedIds)
    }

    @Test
    fun `候选实测大于90秒的完整错版不再轮询同曲其他音质`() = runTest {
        val engine = SimpleFakeEngine()
        val kgWrongVersion = wyTrack.copy(
            id = "kg_wrong_ver",
            songMid = "kg_wrong_ver",
            platform = MusicPlatform.KG,
            availableQualities = listOf(AudioQuality.STANDARD_128K, AudioQuality.HIGH_320K, AudioQuality.FLAC)
        )
        val txRightVersion = wyTrack.copy(id = "tx_right", songMid = "tx_right", platform = MusicPlatform.TX)
        val kgRequestedQualities = mutableListOf<AudioQuality>()

        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                when (track.id) {
                    wyTrack.id -> AppResult.Failure(AppError.ScriptExecutionFailed("原平台无版权"))
                    kgWrongVersion.id -> {
                        kgRequestedQualities += quality
                        AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/kg_wrong_${quality.lxKey}.mp3", quality, MusicPlatform.KG))
                    }
                    txRightVersion.id -> AppResult.Success(
                        ResolvedMusicUrl("https://cdn.example.com/tx_right.flac", quality, MusicPlatform.TX)
                    )
                    else -> AppResult.Failure(AppError.ScriptExecutionFailed("无"))
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            durationProber = AudioDurationProber { url, _ ->
                if ("kg_wrong" in url) 205_000L else wyTrack.durationMs
            },
            fallbackProvider = TrackSourceFallbackProvider { listOf(kgWrongVersion, txRightVersion) }
        )

        controller.playTrack(wyTrack)
        advanceTimeBy(4_000L)
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(MusicPlatform.TX, controller.state.value.activeSourcePlatform)
        assertEquals(listOf(AudioQuality.STANDARD_128K), kgRequestedQualities, "大于90秒的完整错版应直接跳过同曲其余音质")
    }

    @Test
    fun `聚合脚本健康原源3秒返回时不触发备选解析而快速失败仍立即开闸`() = runTest {
        val engine = SimpleFakeEngine()
        val kgAlt = wyTrack.copy(id = "kg_alt_grace", songMid = "kg_alt_grace", platform = MusicPlatform.KG)
        var altRequested = false

        val slowPrimaryController = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                when (track.id) {
                    wyTrack.id -> {
                        delay(3_000L)
                        AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/wy_3s.mp3", quality, MusicPlatform.WY))
                    }
                    kgAlt.id -> {
                        altRequested = true
                        AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/kg_fast.mp3", quality, MusicPlatform.KG))
                    }
                    else -> AppResult.Failure(AppError.ScriptExecutionFailed("无"))
                }
            },
            engine = engine,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            isAggregateScript = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(kgAlt) }
        )

        slowPrimaryController.playTrack(wyTrack)
        advanceTimeBy(4_000L)
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, slowPrimaryController.state.value.status)
        assertEquals(MusicPlatform.WY, slowPrimaryController.state.value.activeSourcePlatform)
        assertFalse(altRequested, "聚合脚本 4s 宽限期内健康原源 3s 返回不应触发备选解析")

        val engine2 = SimpleFakeEngine()
        var fastFailAltRequested = false
        val fastFailController = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                when (track.id) {
                    wyTrack.id -> {
                        delay(300L)
                        AppResult.Failure(AppError.ScriptExecutionFailed("无版权"))
                    }
                    kgAlt.id -> {
                        fastFailAltRequested = true
                        AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/kg_fast2.mp3", quality, MusicPlatform.KG))
                    }
                    else -> AppResult.Failure(AppError.ScriptExecutionFailed("无"))
                }
            },
            engine = engine2,
            scope = backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            isAggregateScript = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(kgAlt) }
        )

        fastFailController.playTrack(wyTrack)
        advanceTimeBy(2_000L)
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, fastFailController.state.value.status)
        assertEquals(MusicPlatform.KG, fastFailController.state.value.activeSourcePlatform)
        assertTrue(fastFailAltRequested, "原源 300ms 快速失败应立即开闸触发备选平台")
    }

    @Test
    fun `预取无缝切入自动换源曲目后记录缓存元数据，切到下一首再立刻切回可零网络秒播`() = runTest {
        val engine = SimpleFakeEngine()
        val track1 = wyTrack.copy(id = "wy_prev", songMid = "prev", name = "第一首")
        val track2Origin = wyTrack.copy(id = "wy_mid", songMid = "mid", name = "第二首")
        val track2Switched = track2Origin.copy(id = "kw_mid", songMid = "kw_mid", platform = MusicPlatform.KW)
        val track3 = wyTrack.copy(id = "wy_next", songMid = "next", name = "第三首")

        val storedEntries = mutableListOf<CachedAudioEntry>()
        val cache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes(): Long = 0L
            override fun getMaxCacheSizeBytes(): Long = 512L * 1024 * 1024
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
            override suspend fun clearCache() = Unit
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean = false
            override suspend fun recordTrackMetadata(
                track: Track,
                qualityKey: String,
                durationMs: Long?,
                originTrack: Track?
            ) {
                val quality = AudioQuality.fromLxKey(qualityKey) ?: return
                val originKey = originTrack?.let { "${it.platform.id}:${it.id}" }
                storedEntries.removeAll { it.track.id == track.id && it.track.platform == track.platform && it.quality == quality }
                storedEntries += CachedAudioEntry(
                    track = track,
                    quality = quality,
                    durationMs = durationMs ?: track.durationMs,
                    originTrackKeys = setOfNotNull(originKey)
                )
            }
            override suspend fun listCompleteCachedEntries(): List<CachedAudioEntry> = storedEntries.toList()
        }

        var resolveCallsForTrack2 = 0
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.id == track2Origin.id) {
                    resolveCallsForTrack2++
                    AppResult.Failure(AppError.ScriptExecutionFailed("原平台无版权"))
                } else if (track.id == track2Switched.id) {
                    resolveCallsForTrack2++
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
                } else {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
                }
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = cache,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { track ->
                if (track.id == track2Origin.id) listOf(track2Switched) else emptyList()
            }
        )

        // 1. 起播第一首，自动预取第二首（触发换源至 kw_mid）
        controller.playQueue(listOf(track1, track2Origin, track3), startIndex = 0)
        runCurrent()
        assertEquals(1, engine.appended.size)
        assertEquals(track2Switched.id, engine.appended.first().id)

        // 2. 模拟底层引擎自然无缝切入第二首（走 enterEngineItem）
        val callsBeforeTransition = resolveCallsForTrack2
        engine.emitState(
            PlayerEngineState(
                status = PlaybackStatus.PLAYING,
                positionMs = 0L,
                durationMs = track2Origin.durationMs,
                mediaId = track2Switched.id
            )
        )
        engine.emitMediaItemChanged(track2Switched.id, naturallyEnded = true)
        runCurrent()
        assertEquals(track2Origin.id, controller.state.value.currentTrack?.id)
        assertTrue(controller.state.value.isSourceSwitched)
        assertTrue(
            storedEntries.any {
                it.track.id == track2Switched.id &&
                    "${track2Origin.platform.id}:${track2Origin.id}" in it.originTrackKeys
            },
            "预取无缝切入后必须记录换源归属元数据"
        )

        // 3. 切到第三首后，立即 skipToPrevious 切回第二首：应直接命中跨平台缓存，零网络请求
        controller.skipToNext()
        runCurrent()
        assertEquals(track3.id, controller.state.value.currentTrack?.id)

        val preparedBeforeBack = engine.prepared.size
        controller.skipToPrevious()
        runCurrent()
        assertEquals(track2Origin.id, controller.state.value.currentTrack?.id)
        assertEquals(callsBeforeTransition, resolveCallsForTrack2, "切回已缓存的换源曲目不应重新发起网络解析")
        assertEquals(preparedBeforeBack + 1, engine.prepared.size)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `后台锁屏恢复命中换源流后记录缓存元数据，后续再次切回可零网络命中缓存`() = runTest {
        val engine = SimpleFakeEngine()
        val switchedTrack = wyTrack.copy(id = "tx_lockscreen", songMid = "tx_ls", platform = MusicPlatform.TX)
        val storedEntries = mutableListOf<CachedAudioEntry>()
        val cache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes(): Long = 0L
            override fun getMaxCacheSizeBytes(): Long = 512L * 1024 * 1024
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
            override suspend fun clearCache() = Unit
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean = false
            override suspend fun recordTrackMetadata(
                track: Track,
                qualityKey: String,
                durationMs: Long?,
                originTrack: Track?
            ) {
                val quality = AudioQuality.fromLxKey(qualityKey) ?: return
                val originKey = originTrack?.let { "${it.platform.id}:${it.id}" }
                storedEntries += CachedAudioEntry(
                    track = track,
                    quality = quality,
                    durationMs = durationMs ?: track.durationMs,
                    originTrackKeys = setOfNotNull(originKey)
                )
            }
            override suspend fun listCompleteCachedEntries(): List<CachedAudioEntry> = storedEntries.toList()
        }

        var resolveCalls = 0
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                resolveCalls++
                if (track.platform == MusicPlatform.WY) {
                    AppResult.Failure(AppError.ScriptExecutionFailed("无版权"))
                } else {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
                }
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = cache,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(switchedTrack) }
        )

        controller.restoreSnapshot(
            com.xmusic.core.model.PlaybackSnapshot(
                queue = listOf(wyTrack),
                currentIndex = 0,
                positionMs = 25_000L
            ),
            autoPlay = false
        )
        runCurrent()

        val request = controller.resolveSystemResume()
        assertNotNull(request)
        assertTrue(request.accept())
        runCurrent()

        assertTrue(
            storedEntries.any {
                it.track.id == switchedTrack.id &&
                    "${wyTrack.platform.id}:${wyTrack.id}" in it.originTrackKeys
            },
            "锁屏系统恢复接受后必须写入换源缓存元数据"
        )

        val callsAfterResume = resolveCalls
        controller.playTrack(wyTrack)
        runCurrent()
        assertEquals(callsAfterResume, resolveCalls, "后续再次播放原曲应直接命中本地换源缓存")
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `自动换源命中持久化异源映射时跳过全网搜索并回写优选`() = runTest {
        val engine = SimpleFakeEngine()
        val settings = MutableStateFlow(
            com.xmusic.core.model.PlaybackPreferences(
                autoSwitchSource = true,
                autoSwitchSourceMode = com.xmusic.core.model.AutoSwitchSourceMode.PLAYABLE_FIRST
            )
        )
        val cachedKw = wyTrack.copy(id = "kw_cached", songMid = "cached", platform = MusicPlatform.KW)
        var networkSearchCount = 0
        val remembered = mutableListOf<Triple<Track, Track, Boolean>>()
        val provider = PlatformSearches.withResult(
            supportedPlatforms = { setOf(MusicPlatform.WY, MusicPlatform.KW, MusicPlatform.TX) },
            includeOriginalPlatform = true,
            cachedLookup = { _, allowed -> listOf(cachedKw).filter { it.platform in allowed } }
        ) { _, _ ->
            networkSearchCount++
            CandidateSearchResult.Found(emptyList())
        }

        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.platform == MusicPlatform.WY) {
                    AppResult.Failure(AppError.ScriptExecutionFailed("无版权"))
                } else {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
                }
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(
                fallbackProvider = provider,
                durationProber = AudioDurationProber { _, _ -> wyTrack.durationMs },
                onSwitchSourceSucceeded = { original, replacement, isManual ->
                    remembered += Triple(original, replacement, isManual)
                }
            ),
            policy = PlaybackPolicyConfig(pluginSettings = settings)
        )

        controller.playTrack(wyTrack)
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(cachedKw.id, engine.prepared.single().id)
        assertEquals(0, networkSearchCount, "命中持久化异源映射不应触发全网搜歌")
        assertEquals(1, remembered.size)
        assertEquals(cachedKw.id, remembered.single().second.id)
        assertFalse(remembered.single().third)
    }

    @Test
    fun `持久化异源映射全部失效时自动降级全网补搜不死循环`() = runTest {
        val engine = SimpleFakeEngine()
        val settings = MutableStateFlow(
            com.xmusic.core.model.PlaybackPreferences(
                autoSwitchSource = true,
                autoSwitchSourceMode = com.xmusic.core.model.AutoSwitchSourceMode.PLAYABLE_FIRST
            )
        )
        val staleKw = wyTrack.copy(id = "kw_stale", songMid = "stale", platform = MusicPlatform.KW)
        val freshTx = wyTrack.copy(id = "tx_fresh", songMid = "fresh", platform = MusicPlatform.TX)
        var networkSearchCount = 0
        val provider = PlatformSearches.withResult(
            supportedPlatforms = { setOf(MusicPlatform.WY, MusicPlatform.KW, MusicPlatform.TX) },
            includeOriginalPlatform = false,
            cachedLookup = { _, _ -> listOf(staleKw) }
        ) { _, platform ->
            networkSearchCount++
            if (platform == MusicPlatform.TX) {
                CandidateSearchResult.Found(listOf(freshTx))
            } else {
                CandidateSearchResult.Found(emptyList())
            }
        }

        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.id == freshTx.id) {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/tx_fresh.mp3", quality, MusicPlatform.TX))
                } else {
                    AppResult.Failure(AppError.ScriptExecutionFailed("失效"))
                }
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(
                fallbackProvider = provider,
                durationProber = AudioDurationProber { _, _ -> wyTrack.durationMs }
            ),
            policy = PlaybackPolicyConfig(pluginSettings = settings)
        )

        controller.playTrack(wyTrack)
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(freshTx.id, engine.prepared.single().id)
        assertTrue(networkSearchCount > 0, "缓存候选全部失效后应降级触发一次全网补搜")
    }

    @Test
    fun `音质优先一阶段按脚本声明音质裁剪不支持高音质的平台`() = runTest {
        val engine = SimpleFakeEngine()
        val settings = MutableStateFlow(
            com.xmusic.core.model.PlaybackPreferences(
                autoSwitchSource = true,
                autoSwitchSourceMode = com.xmusic.core.model.AutoSwitchSourceMode.QUALITY_FIRST
            )
        )
        val searchedInStrictPhase = mutableListOf<MusicPlatform>()
        val txCandidate = wyTrack.copy(id = "tx_flac", songMid = "flac", platform = MusicPlatform.TX)
        val provider = PlatformSearches.withResult(
            supportedPlatforms = { setOf(MusicPlatform.WY, MusicPlatform.KW, MusicPlatform.TX) },
            includeOriginalPlatform = false,
            supportedQualities = { platform ->
                when (platform) {
                    MusicPlatform.KW -> setOf(AudioQuality.STANDARD_128K, AudioQuality.HIGH_320K)
                    MusicPlatform.TX -> setOf(AudioQuality.STANDARD_128K, AudioQuality.FLAC)
                    else -> null
                }
            }
        ) { _, platform ->
            searchedInStrictPhase += platform
            if (platform == MusicPlatform.TX) {
                CandidateSearchResult.Found(listOf(txCandidate))
            } else {
                CandidateSearchResult.Found(emptyList())
            }
        }

        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.platform == MusicPlatform.TX && quality == AudioQuality.FLAC) {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/tx.flac", AudioQuality.FLAC, MusicPlatform.TX))
                } else {
                    AppResult.Failure(AppError.ScriptExecutionFailed("无 FLAC"))
                }
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(
                fallbackProvider = provider,
                durationProber = AudioDurationProber { _, _ -> wyTrack.durationMs }
            ),
            policy = PlaybackPolicyConfig(pluginSettings = settings)
        )

        controller.setPreferredQuality(AudioQuality.FLAC)
        controller.playTrack(wyTrack)
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(listOf(MusicPlatform.TX), searchedInStrictPhase, "不支持 FLAC 的 KW 在一阶段应被前置裁剪")
    }

    @Test
    fun `L2时长未知兜底放行不触发异源回写且实测确认后才记忆`() = runTest {
        val engine = SimpleFakeEngine(durationOverride = { 0L })
        val settings = MutableStateFlow(
            com.xmusic.core.model.PlaybackPreferences(
                autoSwitchSource = true,
                autoSwitchSourceMode = com.xmusic.core.model.AutoSwitchSourceMode.PLAYABLE_FIRST
            )
        )
        val kwCandidate = wyTrack.copy(id = "kw_unverified", songMid = "u1", platform = MusicPlatform.KW)
        val remembered = mutableListOf<Track>()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                if (track.platform == MusicPlatform.WY) {
                    AppResult.Failure(AppError.ScriptExecutionFailed("无版权"))
                } else {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/kw_u1.mp3", quality, MusicPlatform.KW))
                }
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(
                fallbackProvider = TrackSourceFallbackProvider { listOf(kwCandidate) },
                durationProber = object : AudioDurationProber {
                    override suspend fun probeDurationMs(url: String, headers: Map<String, String>) = null
                    override suspend fun probeStream(
                        url: String,
                        headers: Map<String, String>,
                        quality: AudioQuality,
                        nominalDurationMs: Long
                    ) = StreamProbeResult.Unknown
                },
                onSwitchSourceSucceeded = { _, replacement, _ -> remembered += replacement }
            ),
            policy = PlaybackPolicyConfig(pluginSettings = settings)
        )

        controller.playTrack(wyTrack)
        advanceTimeBy(8_000L)
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertTrue(remembered.isEmpty(), "L2 未验证时长兜底起播时不得提前回写优选异源")

        // 模拟播放器引擎回调真实时长合格后才记忆
        engine.emitState(
            PlayerEngineState(
                status = PlaybackStatus.PLAYING,
                positionMs = 1_000L,
                durationMs = wyTrack.durationMs,
                mediaId = kwCandidate.id
            )
        )
        runCurrent()

        assertEquals(listOf(kwCandidate.id), remembered.map { it.id })
    }

    @Test
    fun `原平台健康且非重试态下缓存候选全失效时首轮即自动降级全网补搜且在途不抢跑`() = runTest {
        val staleKw = wyTrack.copy(id = "kw_stale_no_retry", songMid = "s1", platform = MusicPlatform.KW)
        val freshTx = wyTrack.copy(id = "tx_fresh_no_retry", songMid = "f1", platform = MusicPlatform.TX)
        var networkSearchCount = 0
        val provider = PlatformSearches.withResult(
            supportedPlatforms = { setOf(MusicPlatform.WY, MusicPlatform.KW, MusicPlatform.TX) },
            includeOriginalPlatform = false,
            cachedLookup = { _, _ ->
                delay(50L)
                listOf(staleKw)
            }
        ) { _, platform ->
            networkSearchCount++
            if (platform == MusicPlatform.TX) CandidateSearchResult.Found(listOf(freshTx))
            else CandidateSearchResult.Found(emptyList())
        }

        val resolver = TrackResolver(
            urls = PlayUrlResolver { track, quality ->
                if (track.platform == MusicPlatform.WY) {
                    delay(100L)
                    AppResult.Failure(AppError.ScriptExecutionFailed("原平台失败"))
                } else if (track.id == freshTx.id) {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/tx_f1.mp3", quality, MusicPlatform.TX))
                } else {
                    AppResult.Failure(AppError.ScriptExecutionFailed("缓存候选已失效"))
                }
            },
            cache = null,
            prober = AudioDurationProber { _, _ -> wyTrack.durationMs },
            provider = provider,
            scores = PlatformPriorityTracker(),
            autoSwitchMode = { com.xmusic.core.model.AutoSwitchSourceMode.PLAYABLE_FIRST }
        )

        val res = resolver.resolve(wyTrack, AudioQuality.HIGH_320K, auto = true)
        assertTrue(res is Resolution.Ready)
        assertEquals(freshTx.id, res.track.id)
        assertTrue(networkSearchCount > 0)
    }

    @Test
    fun `手动换源走L2未验证起播路径在实测时长合格后以手动标记回写`() = runTest {
        val engine = SimpleFakeEngine(durationOverride = { 0L })
        val manualKw = wyTrack.copy(id = "kw_manual_l2", songMid = "m1", platform = MusicPlatform.KW)
        val remembered = mutableListOf<Pair<Track, Boolean>>()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(
                durationProber = object : AudioDurationProber {
                    override suspend fun probeDurationMs(url: String, headers: Map<String, String>) = null
                    override suspend fun probeStream(
                        url: String,
                        headers: Map<String, String>,
                        quality: AudioQuality,
                        nominalDurationMs: Long
                    ) = StreamProbeResult.Unknown
                },
                onSwitchSourceSucceeded = { _, replacement, isManual ->
                    remembered += replacement to isManual
                }
            )
        )

        controller.switchTrackSource(replacement = manualKw, targetTrack = wyTrack)
        advanceTimeBy(1_000L)
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertTrue(remembered.isEmpty(), "L2 未验证时长起播时不提前回写")

        engine.emitState(
            PlayerEngineState(
                status = PlaybackStatus.PLAYING,
                positionMs = 1_500L,
                durationMs = wyTrack.durationMs,
                mediaId = manualKw.id
            )
        )
        runCurrent()

        assertEquals(listOf(manualKw.id to true), remembered.map { it.first.id to it.second })
    }

    @Test
    fun `聚合模式下主源失败后应直接并发两路异平台且总在途不超过三路，遇冷却自动退避为一`() = runTest {
        var active = 0
        var maxActive = 0
        var txFinished = false
        var kgStartedAfterTxFinished = false
        val kwTrack = wyTrack.copy(id = "kw_1", platform = MusicPlatform.KW)
        val txTrack = wyTrack.copy(id = "tx_1", platform = MusicPlatform.TX)
        val kgTrack = wyTrack.copy(id = "kg_1", platform = MusicPlatform.KG)
        val mgTrack = wyTrack.copy(id = "mg_1", platform = MusicPlatform.MG)
        val provider = TrackSourceFallbackProvider { _ ->
            listOf(kwTrack, txTrack, kgTrack, mgTrack)
        }

        val resolver = TrackResolver(
            urls = PlayUrlResolver { track, quality ->
                active++
                if (active > maxActive) maxActive = active
                if (track.platform == MusicPlatform.KG) {
                    kgStartedAfterTxFinished = txFinished
                }
                try {
                    when (track.platform) {
                        MusicPlatform.WY -> {
                            delay(50L)
                            AppResult.Failure(AppError.ScriptExecutionFailed("原源失败"))
                        }
                        MusicPlatform.KW -> {
                            delay(100L)
                            AppResult.Failure(AppError.ScriptExecutionFailed("所有可用线路均在冷却中"))
                        }
                        MusicPlatform.TX -> {
                            delay(300L)
                            txFinished = true
                            AppResult.Failure(AppError.ScriptExecutionFailed("tx 失败"))
                        }
                        MusicPlatform.KG -> {
                            delay(500L)
                            AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/kg.mp3", quality, MusicPlatform.KG))
                        }
                        else -> AppResult.Failure(AppError.ScriptExecutionFailed("其余失败"))
                    }
                } finally {
                    active--
                }
            },
            cache = null,
            prober = AudioDurationProber { _, _ -> wyTrack.durationMs },
            provider = provider,
            scores = PlatformPriorityTracker(),
            isAggregateScript = { true }
        )

        val res = resolver.resolve(wyTrack, AudioQuality.HIGH_320K, auto = true)
        assertTrue(res is Resolution.Ready)
        assertEquals(MusicPlatform.KG, res.track.platform)
        assertEquals(2, maxActive, "主源失败后直接 2 路异平台并发且不超 3 路")
        assertTrue(kgStartedAfterTxFinished, "触发 COOLDOWN 后应退避回 1 路串行，等 TX 结束后再启动 KG")
    }

    @Test
    fun `聚合模式下已有L2未验证兜底时备选保持单路串行不并发两路`() = runTest {
        var active = 0
        var maxAltActive = 0
        val kwTrack = wyTrack.copy(id = "kw_l2", platform = MusicPlatform.KW)
        val txTrack = wyTrack.copy(id = "tx_l2", platform = MusicPlatform.TX)
        val provider = TrackSourceFallbackProvider { _ -> listOf(kwTrack, txTrack) }

        val resolver = TrackResolver(
            urls = PlayUrlResolver { track, quality ->
                if (track.platform != MusicPlatform.WY) {
                    active++
                    if (active > maxAltActive) maxAltActive = active
                }
                try {
                    delay(150L)
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", quality, track.platform))
                } finally {
                    if (track.platform != MusicPlatform.WY) active--
                }
            },
            cache = null,
            prober = object : AudioDurationProber {
                override suspend fun probeDurationMs(url: String, headers: Map<String, String>) = null
                override suspend fun probeStream(
                    url: String,
                    headers: Map<String, String>,
                    quality: AudioQuality,
                    nominalDurationMs: Long
                ): StreamProbeResult = if ("wy" in url) {
                    StreamProbeResult.Unknown
                } else {
                    StreamProbeResult.Duration(wyTrack.durationMs)
                }
            },
            provider = provider,
            scores = PlatformPriorityTracker(),
            isAggregateScript = { true }
        )

        val res = resolver.resolve(wyTrack, AudioQuality.HIGH_320K, auto = true)
        assertTrue(res is Resolution.Ready)
        assertEquals(1, maxAltActive, "已有 L2 兜底时备选应保持单路串行")
    }

    @Test
    fun `聚合模式跑满五路备选且队列仍有未消费候选时仍应触发16秒提前收尾`() = runTest {
        val kw1 = wyTrack.copy(id = "kw_a", platform = MusicPlatform.KW)
        val kw2 = wyTrack.copy(id = "kw_b", platform = MusicPlatform.KW)
        val tx1 = wyTrack.copy(id = "tx_a", platform = MusicPlatform.TX)
        val kg1 = wyTrack.copy(id = "kg_a", platform = MusicPlatform.KG)
        val mg1 = wyTrack.copy(id = "mg_a", platform = MusicPlatform.MG)
        val extra1 = wyTrack.copy(id = "wy_extra1", platform = MusicPlatform.WY)
        val extra2 = wyTrack.copy(id = "wy_extra2", platform = MusicPlatform.WY)
        val provider = TrackSourceFallbackProvider { _ ->
            listOf(kw1, kw2, tx1, kg1, mg1, extra1, extra2)
        }

        val resolver = TrackResolver(
            urls = PlayUrlResolver { track, _ ->
                when (track.id) {
                    wyTrack.id -> AppResult.Failure(AppError.ScriptExecutionFailed("原源失败"))
                    kw1.id, kw2.id -> AppResult.Failure(AppError.ScriptExecutionFailed("无链接", routesExhausted = true))
                    tx1.id -> {
                        delay(13_000L) // 触发 12s 单路超时
                        AppResult.Failure(AppError.Timeout("tx 超时"))
                    }
                    kg1.id -> AppResult.Failure(AppError.ScriptExecutionFailed("kg 失败"))
                    mg1.id -> {
                        delay(15_000L) // 超过 9s 阻塞并持续到 16s review 后
                        AppResult.Failure(AppError.Timeout("mg 超时"))
                    }
                    else -> AppResult.Failure(AppError.ScriptExecutionFailed("多余候选"))
                }
            },
            cache = null,
            prober = AudioDurationProber { _, _ -> wyTrack.durationMs },
            provider = provider,
            scores = PlatformPriorityTracker(),
            isAggregateScript = { true }
        )

        val res = resolver.resolve(wyTrack, AudioQuality.HIGH_320K, auto = true)
        assertTrue(res is Resolution.Failed)
        val failed = res as Resolution.Failed
        assertTrue(failed.exhaustedAggregateRace)
        assertTrue(testScheduler.currentTime < 22_500L, "跑满 5 备选即使 pendingCandidates 非空也应在 16s 审查后提前收尾，实际耗时=${testScheduler.currentTime}ms")
    }
}
