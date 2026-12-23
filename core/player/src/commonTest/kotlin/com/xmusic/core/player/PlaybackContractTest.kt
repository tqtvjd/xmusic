package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 记录引擎实际收到的命令，避免只断言界面的乐观状态。 */
internal class RecordingEngine(private val actualDuration: Long? = null) : AudioPlayerEngine {
    override val engineState = MutableStateFlow(PlayerEngineState())
    val actions = mutableListOf<String>()
    val appended = mutableListOf<Track>()
    val targets = mutableListOf<PlaybackTarget>()
    var next: (() -> Unit)? = null
    override fun showTarget(target: PlaybackTarget?) {
        if (target != null) targets.add(target)
    }

    override fun setOnTransportActionsListener(onNext: () -> Unit, onPrevious: () -> Unit, onStop: () -> Unit) {
        next = onNext
    }

    private var instance = 0L
    var quality: AudioQuality? = null
    var onPrepare: (() -> Unit)? = null
    var transition: ((String, Boolean) -> Unit)? = null
    var ended: (() -> Unit)? = null

    override fun prepareAndPlay(track: Track, resolvedUrl: ResolvedMusicUrl) =
        prepareAndPlay(track, resolvedUrl, 0L, true)

    override fun prepareAndPlay(track: Track, resolvedUrl: ResolvedMusicUrl, startPositionMs: Long, playWhenReady: Boolean) {
        actions += "装载 ${track.id} $startPositionMs $playWhenReady"
        quality = resolvedUrl.quality
        engineState.value = PlayerEngineState(
            status = if (playWhenReady) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
            mediaId = track.id, instance = ++instance, positionMs = startPositionMs, durationMs = actualDuration ?: track.durationMs
        )
        onPrepare?.invoke()
    }

    override fun appendToPlaylist(track: Track, resolvedUrl: ResolvedMusicUrl): Boolean {
        appended += track
        return true
    }

    override fun play() {
        actions += "播放"
        engineState.value = engineState.value.copy(status = PlaybackStatus.PLAYING)
    }

    override fun pause() {
        actions += "暂停"
        engineState.value = engineState.value.copy(status = PlaybackStatus.PAUSED)
    }

    override fun seekTo(positionMs: Long) {
        engineState.value = engineState.value.copy(positionMs = positionMs, seekRevision = engineState.value.seekRevision + 1)
    }

    override fun stop() { engineState.value = PlayerEngineState() }
    override fun setOnTrackEndedListener(listener: () -> Unit) { ended = listener }
    override fun setOnMediaItemChangedListener(listener: (String, Boolean) -> Unit) { transition = listener }
    override fun release() = Unit
}

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackContractTest {
    private val a = Track(id = "a", songMid = "a", name = "甲", artist = "歌手", durationMs = 240_000, platform = MusicPlatform.KW)
    private val b = a.copy(id = "b", songMid = "b", name = "乙")
    private val alternative = a.copy(id = "alt", platform = MusicPlatform.WY)
    private fun ok(track: Track, quality: AudioQuality) =
        AppResult.Success(ResolvedMusicUrl("https://mock.local/${track.id}", quality, track.platform))

    @Test
    fun `连续两次下一首只装载最终条目`() = runTest {
        val engine = RecordingEngine()
        val player = DefaultAudioPlayerController(PlayUrlResolver { t, q -> delay(200); ok(t, q) }, engine, backgroundScope)
        player.playQueue(listOf(a, b, a.copy(id = "c")))
        runCurrent()
        player.skipToNext()
        assertEquals("b", player.state.value.currentTrack?.id)
        player.skipToNext()
        assertEquals("c", player.state.value.currentTrack?.id)
        advanceTimeBy(201)
        assertEquals(listOf("装载 c 0 true"), engine.actions)
    }

    @Test
    fun `P1 解析期间定位以最后一次为准`() = runTest {
        val engine = RecordingEngine()
        val player = DefaultAudioPlayerController(PlayUrlResolver { t, q -> delay(500); ok(t, q) }, engine, backgroundScope)
        player.playTrack(a)
        runCurrent()
        player.seekTo(10_000)
        player.seekTo(42_000)
        advanceTimeBy(501)
        assertEquals(42_000L, engine.engineState.value.positionMs)
    }

    @Test
    fun `P1 解析期间改音质后只交付新音质`() = runTest {
        val engine = RecordingEngine()
        val player = DefaultAudioPlayerController(PlayUrlResolver { t, q -> delay(500); ok(t, q) }, engine, backgroundScope)
        player.playTrack(a)
        runCurrent()
        player.setPreferredQuality(AudioQuality.FLAC)
        advanceTimeBy(1001)
        assertEquals(AudioQuality.FLAC, engine.quality)
        assertEquals(1, engine.actions.count { it.startsWith("装载") })
    }

    private fun kotlinx.coroutines.test.TestScope.trialPlayer(engine: RecordingEngine, smart: Boolean) =
        DefaultAudioPlayerController(
            PlayUrlResolver(::ok), engine, backgroundScope,
            isAutoSwitchSourceEnabled = { true }, isSmartSkipEnabled = { smart },
            fallbackProvider = TrackSourceFallbackProvider { delay(500); emptyList() }
        )

    @Test
    fun `P1 换源期间明确暂停后不能误续播`() = runTest {
        val engine = RecordingEngine(30_000)
        val player = trialPlayer(engine, false)
        player.playTrack(a)
        runCurrent()
        assertTrue("暂停" in engine.actions)
        player.pause()
        advanceTimeBy(60_000)
        assertFalse("播放" in engine.actions)
        assertFalse(engine.actions.drop(1).any { it.endsWith("true") })
    }

    @Test
    fun `P2 暂停续播后仍然只预置一次`() = runTest {
        val engine = RecordingEngine()
        val player = DefaultAudioPlayerController(PlayUrlResolver(::ok), engine, backgroundScope, prefetchDelayMs = 2500)
        player.playQueue(listOf(a, b))
        runCurrent()
        player.pause()
        runCurrent()
        player.resumeCurrentTrack()
        advanceTimeBy(3000)
        assertEquals(listOf(b), engine.appended)
    }

    @Test
    fun `P2 循环预置替代源不能改写正在播放的条目`() = runTest {
        var generation = 1L
        val engine = RecordingEngine()
        var count = 0
        val player = DefaultAudioPlayerController(
            PlayUrlResolver { t, q ->
                if (t.id == a.id && ++count > 1) AppResult.Failure(AppError.PlaybackError("模拟失效")) else ok(t, q)
            }, engine, backgroundScope, isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(alternative) }, prefetchDelayMs = 2500,
            scriptGeneration = { generation }
        )
        player.setPlaybackMode(PlaybackMode.REPEAT_ONE)
        player.playQueue(listOf(a, b))
        runCurrent()
        // 脚本切换使首播资源失效，循环预置必须重新查询并走替代源。
        generation++
        advanceTimeBy(3000)
        assertEquals(alternative.id, engine.appended.single().id)
        assertEquals(a.id, player.state.value.currentTrack?.id)
        assertEquals(a.id, player.captureSnapshot().queue.first().id)
    }

    @Test
    fun `P3 单路取消必须结束等待`() = runTest {
        val engine = RecordingEngine()
        val player = DefaultAudioPlayerController(
            PlayUrlResolver { _, _ -> throw CancellationException("单个请求取消") },
            engine, backgroundScope, isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { emptyList() }
        )
        player.playTrack(a)
        advanceTimeBy(60_000)
        assertEquals(PlaybackStatus.ERROR, player.state.value.status)
    }

    @Test
    fun `P4 时长异常无下一首时退出等待`() = runTest {
        val engine = RecordingEngine(30_000)
        val player = trialPlayer(engine, true)
        player.playTrack(a)
        advanceTimeBy(60_000)
        assertEquals(PlaybackStatus.ERROR, player.state.value.status)
    }

    @Test
    fun `同步回调不能在上一条命令中间切换曲目`() {
        val session = PlaybackCoordinator()
        val events = mutableListOf<String>()
        session.dispatch {
            events += "选择"
            session.dispatch { events += "引擎确认" }
            events += "提交"
        }
        assertEquals(listOf("选择", "提交", "引擎确认"), events)
        session.close()
        assertFalse(session.insert { true })
    }

    @Test
    fun `空队列没有提交播放时不能提前报告成功`() = runTest {
        val player = DefaultAudioPlayerController(PlayUrlResolver(::ok), RecordingEngine(), backgroundScope)
        assertFalse(player.awaitPlaybackStart { player.resumeCurrentTrack() })
        player.restoreSnapshot(com.xmusic.core.model.PlaybackSnapshot(listOf(a), 0, 12_000L), false)
        assertEquals(a.id, player.captureSnapshot().queue.single().id)
        assertTrue(player.awaitPlaybackStart { player.resumeCurrentTrack() })
    }

    @Test
    fun `四种模式首中尾与播完停止共二十四种下一项计划`() = runTest {
        val songs = listOf(a, b, a.copy(id = "c"))
        for (mode in PlaybackMode.entries) for (i in songs.indices) for (stop in listOf(true, false)) {
            val engine = RecordingEngine()
            val player = DefaultAudioPlayerController(PlayUrlResolver(::ok), engine, backgroundScope)
            val timer = SleepTimer(player, backgroundScope)
            player.setPlaybackMode(mode)
            player.playQueue(songs, i)
            if (stop) timer.setPreset(SleepTimerPreset.END_OF_CURRENT_TRACK)
            runCurrent()
            val next = when (mode) {
                PlaybackMode.ORDER -> songs.getOrNull(i + 1)
                PlaybackMode.REPEAT_ONE -> songs[i]
                PlaybackMode.REPEAT_ALL -> songs[(i + 1) % 3]
                PlaybackMode.SHUFFLE -> if (stop) null else engine.appended.single().also { assertTrue(it != songs[i]) }
            }
            assertEquals(if (stop) emptyList() else listOfNotNull(next), engine.appended)
            engine.ended?.invoke()
            runCurrent()
            assertEquals(if (stop) songs[i] else next ?: songs[i], player.state.value.currentTrack)
            player.release()
        }
    }


    @Test
    fun `时长差以毫秒双向判定且未知时长不重复阻塞直接进入L2兜底`() = runTest {
        for (diff in listOf(-30_000L, -29_999L, 29_999L, 30_000L)) {
            var probes = 0
            val resolver = TrackResolver(PlayUrlResolver(::ok), null, AudioDurationProber { _, _ ->
                probes++
                a.durationMs + diff
            }, null, PlatformPriorityTracker())
            val result = resolver.resolve(a, AudioQuality.STANDARD_128K, false)
            assertEquals(1, probes)
            assertEquals(kotlin.math.abs(diff) < 30_000L, result is Resolution.Ready)
        }
        var unknownProbes = 0
        val unknownResolver = TrackResolver(PlayUrlResolver(::ok), null, AudioDurationProber { _, _ ->
            unknownProbes++
            null
        }, null, PlatformPriorityTracker())
        val unknownResult = unknownResolver.resolve(a, AudioQuality.STANDARD_128K, false)
        assertEquals(1, unknownProbes, "在线探测超时/未知不应重复探测拖慢起播")
        assertTrue(unknownResult is Resolution.Ready && !unknownResult.durationVerified)
    }

    @Test
    fun `手动换源失败重试后保留旧音频且暂停换源不自动播放`() = runTest {
        val engine = RecordingEngine()
        var attempts = 0
        val player = DefaultAudioPlayerController(PlayUrlResolver { t, q ->
            if (t == alternative && ++attempts < 3) AppResult.Failure(AppError.PlaybackError("请求失败")) else ok(t, q)
        }, engine, backgroundScope)
        player.playTrack(a)
        runCurrent()
        player.seekTo(42_000)
        player.pause()
        runCurrent()
        player.switchTrackSource(alternative, a)
        runCurrent()
        assertEquals(2, attempts)
        assertEquals(a, player.state.value.currentTrack)
        assertEquals(1, engine.actions.count { it.startsWith("装载") })
        player.switchTrackSource(alternative, a)
        runCurrent()
        assertEquals("装载 alt 42000 false", engine.actions.last())
        assertEquals(PlaybackStatus.PAUSED, player.state.value.status)
    }


    @Test
    fun `四种插件组合时长不合格不能绕开智能跳过开关`() = runTest {
        for (auto in listOf(true, false)) for (smart in listOf(true, false)) {
            val engine = RecordingEngine()
            val player = DefaultAudioPlayerController(PlayUrlResolver(::ok), engine, backgroundScope,
                isAutoSwitchSourceEnabled = { auto }, isSmartSkipEnabled = { smart },
                fallbackProvider = TrackSourceFallbackProvider { if (it == a) listOf(alternative) else emptyList() },
                durationProber = AudioDurationProber { url, _ -> if (url.endsWith("/a")) 30_000 else 240_000 },
                prefetchDelayMs = 5000)
            player.playQueue(listOf(a, b))
            runCurrent()
            assertEquals(if (!auto && !smart) PlaybackStatus.ERROR else PlaybackStatus.PLAYING, player.state.value.status)
            assertEquals(if (!auto && smart) b else a, player.state.value.currentTrack)
            assertEquals(if (auto) "alt" else if (smart) "b" else null, engine.engineState.value.mediaId)
            player.release()
        }
    }

    @Test
    fun `关闭再打开自动换源取消旧候选且不打断原来源`() = runTest {
        val settings = MutableStateFlow(com.xmusic.core.model.PlaybackPreferences(autoSwitchSource = true))
        var cancelled = false
        val engine = RecordingEngine()
        val scores = PlatformPriorityTracker()
        val player = DefaultAudioPlayerController(PlayUrlResolver { track, quality ->
            if (track == alternative) {
                try { delay(400) } finally { cancelled = true }
            } else delay(3_000)
            ok(track, quality)
        }, engine, backgroundScope, platformPriorityTracker = scores,
            isAutoSwitchSourceEnabled = { settings.value.autoSwitchSource }, pluginSettings = settings,
            fallbackProvider = TrackSourceFallbackProvider { listOf(alternative) })
        player.playTrack(a)
        advanceTimeBy(2_600)
        runCurrent()
        settings.value = settings.value.copy(autoSwitchSource = false)
        runCurrent()
        assertTrue(cancelled)
        settings.value = settings.value.copy(autoSwitchSource = true)
        advanceTimeBy(500)
        runCurrent()
        assertEquals(listOf("装载 a 0 true"), engine.actions)
        assertEquals(0, scores.scoreOf(alternative.platform))
        assertEquals(0, scores.scoreOf(a.platform))
    }

    @Test
    fun `普通失败每条只尝试两次且随机播放不重复访问失败条目`() = runTest {
        val attempts = mutableListOf<String>()
        val player = DefaultAudioPlayerController(PlayUrlResolver { track, _ ->
            attempts += track.id
            AppResult.Failure(AppError.PlaybackError("资源失效"))
        }, RecordingEngine(), backgroundScope)
        player.setPlaybackMode(PlaybackMode.SHUFFLE)
        player.playQueue(listOf(a, b, alternative))
        runCurrent()
        assertEquals(mapOf("a" to 2, "b" to 2, "alt" to 2), attempts.groupingBy { it }.eachCount())
        assertEquals(PlaybackStatus.ERROR, player.state.value.status)
    }


    @Test
    fun `通知切歌先投影目标且前台接管正在查询的资源`() = runTest {
        val engine = RecordingEngine()
        var calls = 0
        val player = DefaultAudioPlayerController(PlayUrlResolver { track, q ->
            if (track == b) {
                calls++
                delay(1000)
            }
            ok(track, q)
        }, engine, backgroundScope)
        player.setPlaybackMode(PlaybackMode.ORDER)
        player.playQueue(listOf(a, b))
        runCurrent()
        advanceTimeBy(400)
        engine.next?.invoke()
        assertEquals(b, engine.targets.last().track)
        assertEquals(PlaybackStatus.LOADING, player.state.value.status)
        assertEquals(1, engine.actions.count { it.startsWith("装载") })
        advanceTimeBy(601)
        assertEquals(1, calls)
        assertTrue(engine.appended.isEmpty())
        assertEquals("装载 b 0 true", engine.actions.last())
    }

    @Test
    fun `系统恢复交给平台起播且应用不重复装载`() = runTest {
        val engine = RecordingEngine()
        var calls = 0
        val player = DefaultAudioPlayerController(PlayUrlResolver { t, q ->
            calls++
            ok(t, q)
        }, engine, backgroundScope)
        player.restoreSnapshot(com.xmusic.core.model.PlaybackSnapshot(listOf(a), 0, 68_000L), false)
        val request = player.resolveSystemResume()
        assertEquals(68_000L, request?.positionMs)
        assertEquals(a, request?.track)
        assertEquals(1, calls)
        assertTrue(engine.actions.isEmpty())
    }

    @Test
    fun `冷恢复被桌面切歌抢占后旧回执不能替换新歌`() = runTest {
        val engine = RecordingEngine()
        val player = DefaultAudioPlayerController(PlayUrlResolver { t, q ->
            if (t == a) delay(500)
            ok(t, q)
        }, engine, backgroundScope)
        player.restoreSnapshot(com.xmusic.core.model.PlaybackSnapshot(listOf(a, b), 0, 12_000L, PlaybackMode.ORDER), false)
        val pending = async { player.resolveSystemResume() }
        runCurrent()
        assertTrue(player.awaitPlaybackStart { player.skipToNext() })
        assertEquals(null, pending.await())
        assertEquals(b, player.state.value.currentTrack)
        assertEquals(listOf("装载 b 0 true"), engine.actions)
    }

    @Test
    fun `最先返回的合格平台不等慢平台且不扣被取消平台的分`() = runTest {
        val scores = PlatformPriorityTracker()
        var cancelled = 0
        val resolver = TrackResolver(PlayUrlResolver { t, q ->
            if (t == a) delay(4000)
            ok(t, q)
        }, null, AudioDurationProber { _, _ -> 240_000 }, PlatformSearches { _, platform ->
            if (platform == alternative.platform) listOf(alternative)
            else try { delay(3000); emptyList() } finally { cancelled++ }
        }, scores)
        val result = async { resolver.resolve(a, AudioQuality.STANDARD_128K, true) }
        advanceTimeBy(2_600)
        runCurrent()
        assertTrue(result.isCompleted)
        assertEquals(alternative, (result.await() as Resolution.Ready).track)
        assertTrue(cancelled > 0)
        assertEquals(0, scores.scoreOf(a.platform))
        assertEquals(1, scores.scoreOf(alternative.platform))
    }

}
