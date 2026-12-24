package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.AutoSwitchSourceMode
import com.xmusic.core.model.MobileNetworkQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.NetworkAvailability
import com.xmusic.core.model.NetworkStatus
import com.xmusic.core.model.NetworkTransport
import com.xmusic.core.model.PlaybackPreferences
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class NetworkAwarePlaybackTest {

    private val trackA = Track(
        id = "track-a",
        songMid = "mid-a",
        name = "晴天",
        artist = "周杰伦",
        platform = MusicPlatform.TX,
        durationMs = 240_000L
    )
    private val trackB = Track(
        id = "track-b",
        songMid = "mid-b",
        name = "七里香",
        artist = "周杰伦",
        platform = MusicPlatform.TX,
        durationMs = 250_000L
    )

    private class TestEngine : AudioPlayerEngine {
        private val _engineState = MutableStateFlow(PlayerEngineState())
        override val engineState: StateFlow<PlayerEngineState> = _engineState.asStateFlow()

        val prepared = mutableListOf<Pair<Track, Long>>()
        val preparedCached = mutableListOf<Pair<Track, AudioQuality>>()
        val appended = mutableListOf<Track>()

        fun emitState(state: PlayerEngineState) {
            _engineState.value = state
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
            prepared += track to startPositionMs
            _engineState.value = PlayerEngineState(
                status = if (playWhenReady) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                positionMs = startPositionMs,
                durationMs = track.durationMs,
                mediaId = track.id
            )
        }

        override fun prepareCachedAndPlay(
            track: Track,
            quality: AudioQuality,
            startPositionMs: Long,
            playWhenReady: Boolean
        ): Boolean {
            preparedCached += track to quality
            _engineState.value = PlayerEngineState(
                status = if (playWhenReady) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                positionMs = startPositionMs,
                durationMs = track.durationMs,
                mediaId = track.id
            )
            return true
        }

        override fun appendToPlaylist(track: Track, resolvedUrl: ResolvedMusicUrl): Boolean {
            appended += track
            return true
        }

        override fun play() {}
        override fun pause() {
            _engineState.value = _engineState.value.copy(status = PlaybackStatus.PAUSED)
        }
        override fun seekTo(positionMs: Long) {}
        override fun stop() {
            _engineState.value = _engineState.value.copy(status = PlaybackStatus.IDLE)
        }
        override fun release() {}
        override fun setOnTrackEndedListener(listener: () -> Unit) {}
    }

    private class FakeCacheManager(
        private val cachedKeys: Set<Triple<String, String, String>> = emptySet(),
        private val durationMs: Long = 240_000L
    ) : AudioCacheManager {
        override val clearEvents: Flow<Long> = emptyFlow()

        override suspend fun getCacheSizeBytes(): Long = 0L
        override fun getMaxCacheSizeBytes(): Long = 0L
        override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) {}
        override suspend fun clearCache() {}
        override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean =
            Triple(trackId, platformId, qualityKey) in cachedKeys
        override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String): Long? =
            if (Triple(trackId, platformId, qualityKey) in cachedKeys) durationMs else null
        override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) {}
    }

    @Test
    fun `断网播放未缓存曲目应直接短路不发起换源也不扣平台健康分且不自动跳曲`() = runTest {
        val networkFlow = MutableStateFlow(NetworkStatus.OFFLINE)
        val engine = TestEngine()
        val tracker = PlatformPriorityTracker()
        var resolveCalls = 0
        var fallbackCalls = 0

        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { _, _ ->
                resolveCalls++
                AppResult.Failure(AppError.Network("网络不可用"))
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(
                platformPriorityTracker = tracker,
                fallbackProvider = TrackSourceFallbackProvider { _ ->
                    fallbackCalls++
                    listOf(trackA.copy(id = "wy-a", platform = MusicPlatform.WY))
                },
                networkStatus = networkFlow
            ),
            policy = PlaybackPolicyConfig(isAutoSwitchSourceEnabled = { true })
        )

        controller.playQueue(listOf(trackA, trackB), startIndex = 0)
        runCurrent()

        assertEquals(0, resolveCalls, "断网未命中缓存时不应调用脚本解析")
        assertEquals(0, fallbackCalls, "断网时不应触发跨平台换源搜源")
        assertEquals(0, tracker.scoreOf(MusicPlatform.TX), "断网不应扣减平台健康分")
        assertEquals(0, controller.state.value.currentIndex, "断网不应自动跳过当前曲目")
        assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
        assertTrue(controller.state.value.error?.message?.contains("无网络连接") == true)
    }

    @Test
    fun `音质优先模式下断网仍可回退播放本地已缓存的低档音质`() = runTest {
        val networkFlow = MutableStateFlow(NetworkStatus.OFFLINE)
        val engine = TestEngine()
        val prefs = MutableStateFlow(
            PlaybackPreferences(autoSwitchSourceMode = AutoSwitchSourceMode.QUALITY_FIRST)
        )
        val cache = FakeCacheManager(
            cachedKeys = setOf(Triple(trackA.id, trackA.platform.id, AudioQuality.STANDARD_128K.lxKey))
        )

        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { _, _ ->
                AppResult.Failure(AppError.Network("离线不可调用"))
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(
                audioCacheManager = cache,
                networkStatus = networkFlow
            ),
            policy = PlaybackPolicyConfig(pluginSettings = prefs)
        )

        controller.setPreferredQuality(AudioQuality.FLAC)
        controller.playTrack(trackA)
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(1, engine.preparedCached.size)
        assertEquals(AudioQuality.STANDARD_128K, engine.preparedCached.single().second)
    }

    @Test
    fun `已连接但未验证状态不硬拦截有效请求，需认证失败时细化错误文案且不扣分`() = runTest {
        // 场景 A：NO_INTERNET 不硬拦截（保护 VPN / 定制 ROM）
        val noInternet = NetworkStatus(NetworkAvailability.NO_INTERNET, NetworkTransport.WIFI)
        val networkFlowA = MutableStateFlow(noInternet)
        val engineA = TestEngine()
        val controllerA = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, q ->
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/a.mp3", q, track.platform))
            },
            engine = engineA,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(networkStatus = networkFlowA)
        )
        controllerA.playTrack(trackA)
        runCurrent()
        assertEquals(PlaybackStatus.PLAYING, controllerA.state.value.status)

        // 场景 B：CAPTIVE_PORTAL 下真实超时失败 -> 细化提示为认证引导、免扣分、不跳曲
        val portal = NetworkStatus(NetworkAvailability.CAPTIVE_PORTAL, NetworkTransport.WIFI)
        val networkFlowB = MutableStateFlow(portal)
        val engineB = TestEngine()
        val trackerB = PlatformPriorityTracker()
        val controllerB = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { _, _ ->
                AppResult.Failure(AppError.Timeout("请求超时"))
            },
            engine = engineB,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(
                platformPriorityTracker = trackerB,
                fallbackProvider = TrackSourceFallbackProvider { _ ->
                    listOf(trackA.copy(id = "wy-a", platform = MusicPlatform.WY))
                },
                networkStatus = networkFlowB
            ),
            policy = PlaybackPolicyConfig(isAutoSwitchSourceEnabled = { true })
        )
        controllerB.playQueue(listOf(trackA, trackB), startIndex = 0)
        runCurrent()

        assertEquals(PlaybackStatus.ERROR, controllerB.state.value.status)
        assertEquals(0, controllerB.state.value.currentIndex)
        assertEquals(0, trackerB.scoreOf(MusicPlatform.TX))
        assertTrue(controllerB.state.value.error?.message?.contains("登录认证") == true)
    }

    @Test
    fun `断网失败后恢复联网应防抖自动续播，防抖期内再次掉线则取消`() = runTest {
        val networkFlow = MutableStateFlow(NetworkStatus.OFFLINE)
        val engine = TestEngine()
        var resolveCalls = 0
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, q ->
                resolveCalls++
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/a.mp3", q, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(networkStatus = networkFlow),
            policy = PlaybackPolicyConfig(networkAutoResumeDelayMs = 1_500L)
        )

        controller.playTrack(trackA)
        runCurrent()
        assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
        assertEquals(0, resolveCalls)

        // 恢复在线但 800ms 后又掉线：不应触发续播
        networkFlow.value = NetworkStatus.UNKNOWN_ONLINE
        advanceTimeBy(800L)
        runCurrent()
        assertEquals(0, resolveCalls)
        networkFlow.value = NetworkStatus.OFFLINE
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(0, resolveCalls)

        // 再次稳定恢复在线：1500ms 后自动续播成功
        networkFlow.value = NetworkStatus.UNKNOWN_ONLINE
        advanceTimeBy(1_400L)
        runCurrent()
        assertEquals(0, resolveCalls)
        advanceTimeBy(200L)
        runCurrent()
        assertEquals(1, resolveCalls)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `断网失败后用户主动暂停或超过5分钟时间窗再联网均不应自动起播`() = runTest {
        // 场景 A：用户主动暂停
        val netA = MutableStateFlow(NetworkStatus.OFFLINE)
        var callsA = 0
        val ctrlA = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, q ->
                callsA++
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/a.mp3", q, track.platform))
            },
            engine = TestEngine(),
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(networkStatus = netA),
            policy = PlaybackPolicyConfig(networkAutoResumeDelayMs = 500L)
        )
        ctrlA.playTrack(trackA)
        runCurrent()
        ctrlA.pause()
        netA.value = NetworkStatus.UNKNOWN_ONLINE
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(0, callsA, "用户主动暂停后联网不应擅自起播")

        // 场景 B：超过 5 分钟时间窗
        var fakeClockMs = 1_000L
        val netB = MutableStateFlow(NetworkStatus.OFFLINE)
        var callsB = 0
        val ctrlB = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, q ->
                callsB++
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/a.mp3", q, track.platform))
            },
            engine = TestEngine(),
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(networkStatus = netB),
            policy = PlaybackPolicyConfig(
                networkAutoResumeDelayMs = 500L,
                networkAutoResumeWindowMs = 5 * 60_000L,
                monotonicTimeMs = { fakeClockMs }
            )
        )
        ctrlB.playTrack(trackA)
        runCurrent()
        fakeClockMs += 6 * 60_000L
        netB.value = NetworkStatus.UNKNOWN_ONLINE
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(0, callsB, "超过 5 分钟时间窗后不应自动起播")
    }

    @Test
    fun `播放途中突然断网报错应保留断点不盲跳并在恢复联网后从原断点续播`() = runTest {
        val networkFlow = MutableStateFlow(NetworkStatus.UNKNOWN_ONLINE)
        val engine = TestEngine()
        var trackAResolveCalls = 0
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, q ->
                if (track.id == trackA.id) trackAResolveCalls++
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", q, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(networkStatus = networkFlow),
            policy = PlaybackPolicyConfig(
                prefetchDelayMs = 60_000L,
                networkAutoResumeDelayMs = 1_000L
            )
        )

        controller.playQueue(listOf(trackA, trackB), startIndex = 0)
        runCurrent()
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(1, trackAResolveCalls)

        // 播到 45 秒时断网且底层引擎抛出流中断错误
        networkFlow.value = NetworkStatus.OFFLINE
        runCurrent()
        engine.emitState(
            PlayerEngineState(
                status = PlaybackStatus.ERROR,
                positionMs = 45_000L,
                durationMs = trackA.durationMs,
                mediaId = trackA.id,
                error = AppError.Network("流读取中断")
            )
        )
        runCurrent()

        assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
        assertEquals(0, controller.state.value.currentIndex, "播放中断网不应自动跳歌")
        assertEquals(45_000L, controller.state.value.positionMs, "应保留中断前的播放断点")
        assertEquals(1, trackAResolveCalls, "断网时不应立即发起无效重试")

        // 恢复联网 -> 从 45 秒断点自动续播
        networkFlow.value = NetworkStatus.UNKNOWN_ONLINE
        advanceTimeBy(1_100L)
        runCurrent()

        assertEquals(2, trackAResolveCalls)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        val lastPrepared = engine.prepared.lastOrNull()
        assertNotNull(lastPrepared)
        assertEquals(45_000L, lastPrepared.second)
    }

    @Test
    fun `离线播缓存时跳过下一首网络预取，恢复联网后自动补预取`() = runTest {
        val networkFlow = MutableStateFlow(NetworkStatus.OFFLINE)
        val engine = TestEngine()
        val cache = FakeCacheManager(
            cachedKeys = setOf(Triple(trackA.id, trackA.platform.id, AudioQuality.STANDARD_128K.lxKey))
        )
        var resolveCalls = 0
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, q ->
                resolveCalls++
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", q, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(
                audioCacheManager = cache,
                networkStatus = networkFlow
            ),
            policy = PlaybackPolicyConfig(prefetchDelayMs = 100L)
        )

        controller.playQueue(listOf(trackA, trackB), startIndex = 0)
        advanceTimeBy(500L)
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(0, resolveCalls, "离线时不应发起下一首网络预取")
        assertTrue(engine.appended.isEmpty())

        // 恢复联网 -> 自动补预取下一首 trackB
        networkFlow.value = NetworkStatus.UNKNOWN_ONLINE
        advanceTimeBy(300L)
        runCurrent()

        assertEquals(1, resolveCalls)
        assertEquals(listOf(trackB.id), engine.appended.map { it.id })
    }

    @Test
    fun `防抖窗口内提前发生网络报错后收到断网确认，恢复联网仍应自动续播且保留play断点`() = runTest {
        var fakeClockMs = 1_000L
        val networkFlow = MutableStateFlow(NetworkStatus.UNKNOWN_ONLINE)
        val engine = TestEngine()
        var trackAResolveCalls = 0
        var failNetwork = false
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, q ->
                if (track.id == trackA.id) trackAResolveCalls++
                if (failNetwork) AppResult.Failure(AppError.Network("DNS 解析失败"))
                else AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", q, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(networkStatus = networkFlow),
            policy = PlaybackPolicyConfig(
                prefetchDelayMs = 60_000L,
                networkAutoResumeDelayMs = 800L,
                monotonicTimeMs = { fakeClockMs }
            )
        )

        controller.playTrack(trackA)
        runCurrent()
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)

        // 模拟 800ms 防抖窗口内：networkFlow 仍是 ONLINE，但引擎和重试均已因断网报错
        failNetwork = true
        engine.emitState(
            PlayerEngineState(
                status = PlaybackStatus.ERROR,
                positionMs = 33_000L,
                durationMs = trackA.durationMs,
                mediaId = trackA.id,
                error = AppError.Network("连接重置")
            )
        )
        runCurrent()
        assertEquals(PlaybackStatus.ERROR, controller.state.value.status)

        // 800ms 后防抖确认断网 -> 自动升级为待续播
        fakeClockMs += 800L
        networkFlow.value = NetworkStatus.OFFLINE
        runCurrent()
        assertTrue(controller.state.value.error?.message?.contains("网络连接已断开") == true)

        // 恢复联网 -> 自动从 33 秒断点续播
        failNetwork = false
        fakeClockMs += 1_000L
        networkFlow.value = NetworkStatus.UNKNOWN_ONLINE
        advanceTimeBy(900L)
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(33_000L, engine.prepared.last().second)
    }

    @Test
    fun `播放途中明确断网失败后手动调用play应从原断点恢复而非从零重播`() = runTest {
        val networkFlow = MutableStateFlow(NetworkStatus.UNKNOWN_ONLINE)
        val engine = TestEngine()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, q ->
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", q, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(networkStatus = networkFlow),
            policy = PlaybackPolicyConfig(prefetchDelayMs = 60_000L)
        )

        controller.playTrack(trackA)
        runCurrent()

        networkFlow.value = NetworkStatus.OFFLINE
        runCurrent()
        engine.emitState(
            PlayerEngineState(
                status = PlaybackStatus.ERROR,
                positionMs = 52_000L,
                durationMs = trackA.durationMs,
                mediaId = trackA.id,
                error = AppError.Network("流中断")
            )
        )
        runCurrent()

        // 恢复联网前先手动点 play() 不应该丢断点，恢复联网后点 play() 应从 52 秒续播
        networkFlow.value = NetworkStatus.UNKNOWN_ONLINE
        controller.play()
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(52_000L, engine.prepared.last().second)
    }

    @Test
    fun `需认证Wi-Fi超时失败后不再执行无效二次在线重试`() = runTest {
        val portal = NetworkStatus(NetworkAvailability.CAPTIVE_PORTAL, NetworkTransport.WIFI)
        val networkFlow = MutableStateFlow(portal)
        var resolveCalls = 0
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { _, _ ->
                resolveCalls++
                AppResult.Failure(AppError.Timeout("连接超时"))
            },
            engine = TestEngine(),
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(networkStatus = networkFlow)
        )

        controller.playTrack(trackA)
        runCurrent()

        assertEquals(1, resolveCalls, "需认证网络超时失败后不应白白二次重试")
        assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
        assertTrue(controller.state.value.error?.message?.contains("登录认证") == true)
    }

    @Test
    fun `弱网跳过预取后在退出弱网时自动补预取下一首`() = runTest {
        val weakOnline = NetworkStatus(
            availability = NetworkAvailability.ONLINE,
            transport = NetworkTransport.CELLULAR,
            isMetered = true,
            isWeakNetwork = true
        )
        val networkFlow = MutableStateFlow(weakOnline)
        val engine = TestEngine()
        var resolveCalls = 0
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, q ->
                resolveCalls++
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}.mp3", q, track.platform))
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(networkStatus = networkFlow),
            policy = PlaybackPolicyConfig(prefetchDelayMs = 100L)
        )

        controller.playQueue(listOf(trackA, trackB), startIndex = 0)
        advanceTimeBy(300L)
        runCurrent()
        assertEquals(1, resolveCalls, "弱网下仅解析当前曲目，跳过下一首预取")
        assertTrue(engine.appended.isEmpty())

        // 退出弱网 -> 自动补预取 trackB
        networkFlow.value = weakOnline.copy(isWeakNetwork = false)
        advanceTimeBy(300L)
        runCurrent()

        assertEquals(2, resolveCalls)
        assertEquals(listOf(trackB.id), engine.appended.map { it.id })
    }

    private class QualityScenario(scope: kotlinx.coroutines.CoroutineScope) {
        val wifi = NetworkStatus(availability = NetworkAvailability.ONLINE, transport = NetworkTransport.WIFI)
        val cellular = wifi.copy(transport = NetworkTransport.CELLULAR, isMetered = true)
        val network = MutableStateFlow(wifi)
        val engine = TestEngine()
        val requests = mutableListOf<AudioQuality>()
        var beforeResolve: suspend (AudioQuality) -> Unit = {}
        var rejectStandard = false
        var returnedQuality: AudioQuality? = null
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, quality ->
                requests += quality
                beforeResolve(quality)
                if (rejectStandard && quality == AudioQuality.STANDARD_128K) {
                    return@PlayUrlResolver AppResult.Failure(AppError.PlaybackError("标准档不可用"))
                }
                AppResult.Success(ResolvedMusicUrl("https://example.com/${track.id}", returnedQuality ?: quality, track.platform))
            },
            engine = engine,
            scope = scope,
            collaborators = PlaybackCollaborators(networkStatus = network),
            policy = PlaybackPolicyConfig(
                pluginSettings = MutableStateFlow(
                    PlaybackPreferences(mobileNetworkQuality = MobileNetworkQuality.STANDARD_128K)
                ),
                prefetchDelayMs = 0L
            )
        )
    }

    @Test
    fun `系统续播按计费蜂窝网请求并回填实际音质而快照保留偏好`() = runTest {
        with(QualityScenario(backgroundScope)) {
            network.value = cellular
            controller.setPreferredQuality(AudioQuality.FLAC)
            controller.playTrack(trackA)
            runCurrent()
            controller.restoreSnapshot(controller.captureSnapshot(), autoPlay = false)
            runCurrent()
            requests.clear()
            val request = assertNotNull(controller.resolveSystemResume())
            assertEquals(listOf(AudioQuality.STANDARD_128K), requests)
            assertTrue(request.accept())
            assertEquals(AudioQuality.STANDARD_128K, controller.state.value.activeQuality)
            assertEquals(AudioQuality.FLAC, controller.captureSnapshot().preferredQuality)
        }
    }

    @Test
    fun `系统续播等待接管时切换到计费蜂窝网应拒绝旧流`() = runTest {
        with(QualityScenario(backgroundScope)) {
            controller.setPreferredQuality(AudioQuality.FLAC)
            controller.playTrack(trackA)
            runCurrent()
            val request = assertNotNull(controller.resolveSystemResume())
            network.value = cellular
            assertEquals(false, request.accept())
        }
    }

    @Test
    fun `降级后同曲网络重试保持临时档位且切歌再返回恢复偏好`() = runTest {
        with(QualityScenario(backgroundScope)) {
            network.value = wifi.copy(isWeakNetwork = true)
            controller.setPreferredQuality(AudioQuality.FLAC)
            controller.playQueue(listOf(trackA, trackB))
            runCurrent()
            controller.downgradeCurrentTrackQuality()
            runCurrent()
            engine.emitState(PlayerEngineState(
                status = PlaybackStatus.ERROR, mediaId = trackA.id, error = AppError.Network("中断")
            ))
            runCurrent()
            assertEquals(listOf(AudioQuality.FLAC, AudioQuality.STANDARD_128K, AudioQuality.STANDARD_128K), requests)
            assertTrue(controller.state.value.isWeakQualityDowngraded)
            controller.skipToNext()
            runCurrent()
            controller.skipToPrevious()
            runCurrent()
            assertEquals(trackA.id, controller.state.value.currentTrack?.id)
            assertEquals(AudioQuality.FLAC, controller.state.value.activeQuality)
            assertEquals(false, controller.state.value.isWeakQualityDowngraded)
        }
    }

    @Test
    fun `降级后续播拒绝解析器擅自返回的无损流`() = runTest {
        with(QualityScenario(backgroundScope)) {
            network.value = wifi.copy(isWeakNetwork = true)
            controller.setPreferredQuality(AudioQuality.FLAC)
            controller.playTrack(trackA)
            runCurrent()
            controller.downgradeCurrentTrackQuality()
            runCurrent()
            assertTrue(controller.state.value.isWeakQualityDowngraded)
            returnedQuality = AudioQuality.FLAC
            assertEquals(null, controller.resolveSystemResume())
            assertEquals(AudioQuality.STANDARD_128K, requests.last())
            assertEquals(AudioQuality.STANDARD_128K, controller.state.value.activeQuality)
        }
    }

    @Test
    fun `装载过程中从无线网切至计费蜂窝网不交付旧音质`() = runTest {
        with(QualityScenario(backgroundScope)) {
            val pending = kotlinx.coroutines.CompletableDeferred<Unit>()
            beforeResolve = { if (it == AudioQuality.FLAC) pending.await() }
            controller.setPreferredQuality(AudioQuality.FLAC)
            controller.playTrack(trackA)
            runCurrent()
            assertEquals(listOf(AudioQuality.FLAC), requests)
            network.value = cellular
            runCurrent()
            pending.complete(Unit)
            runCurrent()
            assertEquals(listOf(AudioQuality.FLAC, AudioQuality.STANDARD_128K), requests)
            assertEquals(1, engine.prepared.size)
            assertEquals(AudioQuality.STANDARD_128K, controller.state.value.activeQuality)
        }
    }

    @Test
    fun `临时降到高品后系统续播取移动档和临时档中较低者`() = runTest {
        with(QualityScenario(backgroundScope)) {
            network.value = wifi.copy(isWeakNetwork = true)
            rejectStandard = true
            controller.setPreferredQuality(AudioQuality.FLAC)
            controller.playTrack(trackA)
            runCurrent()
            controller.downgradeCurrentTrackQuality()
            runCurrent()
            assertEquals(AudioQuality.HIGH_320K, controller.state.value.activeQuality)
            rejectStandard = false
            network.value = cellular
            runCurrent()
            val request = assertNotNull(controller.resolveSystemResume())
            assertEquals(AudioQuality.STANDARD_128K, requests.last())
            assertTrue(request.accept())
            assertEquals(AudioQuality.STANDARD_128K, controller.state.value.activeQuality)
        }
    }

    @Test
    fun `切入弱蜂窝网撤销旧预取并在恢复时只补一次`() = runTest {
        with(QualityScenario(backgroundScope)) {
            controller.setPreferredQuality(AudioQuality.FLAC)
            controller.playQueue(listOf(trackA, trackB))
            runCurrent()
            network.value = cellular.copy(isWeakNetwork = true)
            runCurrent()
            assertEquals(listOf(AudioQuality.FLAC, AudioQuality.FLAC), requests)
            network.value = cellular
            runCurrent()
            assertEquals(listOf(AudioQuality.FLAC, AudioQuality.FLAC, AudioQuality.STANDARD_128K), requests)
        }
    }

    @Test
    fun `监听启动后修改偏好再切计费蜂窝网应替换旧预取`() = runTest {
        with(QualityScenario(backgroundScope)) {
            runCurrent()
            controller.setPreferredQuality(AudioQuality.FLAC)
            controller.playQueue(listOf(trackA, trackB))
            runCurrent()
            assertEquals(listOf(AudioQuality.FLAC, AudioQuality.FLAC), requests)
            network.value = cellular
            runCurrent()
            assertEquals(listOf(AudioQuality.FLAC, AudioQuality.FLAC, AudioQuality.STANDARD_128K), requests)
            assertEquals(listOf(trackB, trackB), engine.appended)
        }
    }

    @Test
    fun `移动网络音质策略仅在计费蜂窝网生效且不篡改默认偏好音质`() = runTest {
        val cellular = NetworkStatus(
            availability = NetworkAvailability.ONLINE,
            transport = NetworkTransport.CELLULAR,
            isMetered = true
        )
        val wifi = NetworkStatus(
            availability = NetworkAvailability.ONLINE,
            transport = NetworkTransport.WIFI,
            isMetered = false
        )
        val networkFlow = MutableStateFlow(cellular)
        val prefs = MutableStateFlow(
            PlaybackPreferences(mobileNetworkQuality = MobileNetworkQuality.STANDARD_128K)
        )
        val requestedQualities = mutableListOf<AudioQuality>()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, q ->
                requestedQualities += q
                AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}_${q.lxKey}.mp3", q, track.platform))
            },
            engine = TestEngine(),
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(networkStatus = networkFlow),
            policy = PlaybackPolicyConfig(pluginSettings = prefs, prefetchDelayMs = 60_000L)
        )

        controller.setPreferredQuality(AudioQuality.FLAC)
        controller.playTrack(trackA)
        runCurrent()

        assertEquals(listOf(AudioQuality.STANDARD_128K), requestedQualities)
        assertEquals(AudioQuality.FLAC, controller.state.value.currentQuality, "偏好音质不应被移动网络限制篡改")
        assertEquals(AudioQuality.STANDARD_128K, controller.state.value.activeQuality)

        // 切回 Wi-Fi 后播放 trackB -> 恢复使用偏好无损 FLAC
        networkFlow.value = wifi
        controller.playTrack(trackB)
        runCurrent()

        assertEquals(listOf(AudioQuality.STANDARD_128K, AudioQuality.FLAC), requestedQualities)
        assertEquals(AudioQuality.FLAC, controller.state.value.activeQuality)
    }

    @Test
    fun `弱网一键降低音质在无128k时自动落到320k且不影响默认偏好`() = runTest {
        val weakWifi = NetworkStatus(
            availability = NetworkAvailability.ONLINE,
            transport = NetworkTransport.WIFI,
            isWeakNetwork = true
        )
        val networkFlow = MutableStateFlow(weakWifi)
        val engine = TestEngine()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, q ->
                when (q) {
                    AudioQuality.STANDARD_128K -> AppResult.Failure(AppError.PlaybackError("无 128k 资源"))
                    else -> AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}_${q.lxKey}.mp3", q, track.platform))
                }
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(networkStatus = networkFlow),
            policy = PlaybackPolicyConfig(prefetchDelayMs = 60_000L)
        )

        controller.setPreferredQuality(AudioQuality.FLAC)
        controller.playTrack(trackA)
        runCurrent()
        assertEquals(AudioQuality.FLAC, controller.state.value.activeQuality)

        // 模拟播到 25 秒时用户点击「降低音质」
        engine.emitState(
            PlayerEngineState(
                status = PlaybackStatus.PLAYING,
                positionMs = 25_000L,
                durationMs = trackA.durationMs,
                mediaId = trackA.id
            )
        )
        runCurrent()

        controller.downgradeCurrentTrackQuality()
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(AudioQuality.FLAC, controller.state.value.currentQuality, "默认偏好音质保持 FLAC 不变")
        assertEquals(AudioQuality.HIGH_320K, controller.state.value.activeQuality, "无 128k 时应自动落到 320k")
        assertTrue(controller.state.value.isWeakQualityDowngraded)
        assertEquals(25_000L, engine.prepared.last().second, "降级后应从当前断点无缝续播")
        assertTrue(controller.state.value.sourceSwitchNotice?.contains("高品 320k") == true)

        // 手动重新选择偏好音质 FLAC 应解除临时降级并恢复 FLAC
        controller.setPreferredQuality(AudioQuality.FLAC)
        runCurrent()
        assertEquals(AudioQuality.FLAC, controller.state.value.activeQuality)
        assertEquals(false, controller.state.value.isWeakQualityDowngraded)
    }

    @Test
    fun `弱网一键降低音质全部更低档位不可用时应无损回滚保持原音质继续播放`() = runTest {
        val weakWifi = NetworkStatus(
            availability = NetworkAvailability.ONLINE,
            transport = NetworkTransport.WIFI,
            isWeakNetwork = true
        )
        val networkFlow = MutableStateFlow(weakWifi)
        val engine = TestEngine()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { track, q ->
                if (q == AudioQuality.FLAC) {
                    AppResult.Success(ResolvedMusicUrl("https://cdn.example.com/${track.id}_flac.flac", q, track.platform))
                } else {
                    AppResult.Failure(AppError.PlaybackError("低音质不可用"))
                }
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(networkStatus = networkFlow),
            policy = PlaybackPolicyConfig(prefetchDelayMs = 60_000L)
        )

        controller.setPreferredQuality(AudioQuality.FLAC)
        controller.playTrack(trackA)
        runCurrent()

        controller.downgradeCurrentTrackQuality()
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status, "无更低音质时应回滚继续播放原音频")
        assertEquals(AudioQuality.FLAC, controller.state.value.activeQuality)
        assertEquals(null, controller.state.value.error, "无损回滚不应残留红底错误条")
        assertTrue(controller.state.value.sourceSwitchNotice?.contains("暂无可用的更低音质") == true)
    }
}
