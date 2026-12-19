package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackSnapshot
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.PlaybackPreferences
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** R6 回归，原始反例保存在复审证据目录。 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackReauditTest {
    private val a = Track(id = "a", songMid = "a", name = "甲", artist = "歌手", durationMs = 240_000, platform = MusicPlatform.KW)
    private val b = a.copy(id = "b", songMid = "b", name = "乙")
    private val c = a.copy(id = "c", songMid = "c", name = "丙")
    private val alternative = a.copy(id = "alt", platform = MusicPlatform.WY)
    private val other = a.copy(id = "other", platform = MusicPlatform.TX)
    private fun ok(track: Track, quality: AudioQuality) =
        AppResult.Success(ResolvedMusicUrl("https://mock.local/${track.id}", quality, track.platform))
    private fun fail() = AppResult.Failure(AppError.PlaybackError("单曲无效"))

    /** 记录追加并模拟引擎窗口实例编号的引擎。 */
    private class WindowEngine : AudioPlayerEngine by RecordingEngine() {
        val raw = RecordingEngine()
        override val engineState get() = raw.engineState
        override val appendedInstance: Long get() = appended.size.toLong() + 1L
        override fun appendToPlaylist(track: Track, resolvedUrl: ResolvedMusicUrl): Boolean {
            appended += track
            return true
        }
        override fun prepareAndPlay(track: Track, resolvedUrl: ResolvedMusicUrl) =
            raw.prepareAndPlay(track, resolvedUrl, 0L, true)
        override fun prepareAndPlay(track: Track, resolvedUrl: ResolvedMusicUrl, startPositionMs: Long, playWhenReady: Boolean) =
            raw.prepareAndPlay(track, resolvedUrl, startPositionMs, playWhenReady)
        override fun play() = raw.play()
        override fun pause() = raw.pause()
        override fun seekTo(positionMs: Long) = raw.seekTo(positionMs)
        override fun stop() = raw.stop()
        override fun setOnTrackEndedListener(listener: () -> Unit) = raw.setOnTrackEndedListener(listener)
        override fun setOnMediaItemChangedListener(listener: (String, Boolean) -> Unit) = raw.setOnMediaItemChangedListener(listener)
        override fun setOnTransportActionsListener(onNext: () -> Unit, onPrevious: () -> Unit, onStop: () -> Unit) =
            raw.setOnTransportActionsListener(onNext, onPrevious, onStop)
        override fun showTarget(target: PlaybackTarget?) = raw.showTarget(target)
        override fun release() = raw.release()
        val appended get() = raw.appended
        val actions get() = raw.actions
        val ended get() = raw.ended
        val transition get() = raw.transition
        val targets get() = raw.targets
    }

    // ---------------- R 组：复核预期通过 ----------------

    @Test
    fun `R01 手动换源解码连续失败后恢复旧音频并保留错误`() = runTest {
        val e = RecordingEngine()
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope)
        p.playTrack(a); runCurrent()
        p.seekTo(42_000); p.pause(); runCurrent()
        p.switchTrackSource(alternative, a); runCurrent()
        assertEquals("装载 alt 42000 false", e.actions.last())
        // 第一次解码失败：按规则重试手选来源一次
        e.engineState.value = e.engineState.value.copy(status = PlaybackStatus.ERROR, error = AppError.PlaybackError("解码失败"))
        runCurrent()
        assertEquals("装载 alt 42000 false", e.actions.last())
        // 第二次解码失败：回滚旧音频，保持暂停意图
        e.engineState.value = e.engineState.value.copy(status = PlaybackStatus.ERROR, error = AppError.PlaybackError("解码失败"))
        runCurrent()
        assertEquals(a.id, p.state.value.currentTrack?.id)
        assertEquals(PlaybackStatus.PAUSED, p.state.value.status)
        assertTrue(e.actions.none { it.startsWith("装载 other") })
    }

    @Test
    fun `R02 手动换源时长不合格重试后回退旧音频`() = runTest {
        val e = RecordingEngine()
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope,
            durationProber = AudioDurationProber { url, _ -> if (url.endsWith("/alt")) 30_000L else 240_000L })
        p.playTrack(a); runCurrent(); p.seekTo(42_000); runCurrent()
        p.switchTrackSource(alternative, a); runCurrent()
        assertEquals(a.id, p.state.value.currentTrack?.id)
        assertEquals(42_000L, e.engineState.value.positionMs)
        assertTrue(e.actions.none { it.startsWith("装载 alt") }, e.actions.toString())
    }

    @Test
    fun `R03 缓存边界 29999 合格 30000 与 30001 不合格并移除重载`() = runTest {
        for ((cached, accepted) in listOf(210_001L to true, 210_000L to false, 269_999L to true, 270_000L to false)) {
            var evicted = 0
            val cache = object : AudioCacheManager {
                override suspend fun getCacheSizeBytes() = 0L
                override fun getMaxCacheSizeBytes() = 0L
                override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
                override suspend fun clearCache() = Unit
                override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String) = true
                override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String) = cached
                override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) { evicted++ }
            }
            val resolver = TrackResolver(PlayUrlResolver(::ok), cache, null, null, PlatformPriorityTracker())
            val result = resolver.resolve(a, AudioQuality.STANDARD_128K, false)
            assertTrue(result is Resolution.Ready, "缓存时长=$cached 结果=$result")
            if (accepted) {
                assertEquals(EnginePlayTarget.Cached(AudioQuality.STANDARD_128K), result.target, "缓存时长=$cached")
                assertEquals(0, evicted)
            } else {
                assertTrue(evicted >= 1, "不合格缓存应移除以便在线重载")
                assertEquals(EnginePlayTarget.Stream::class, result.target::class, "缓存时长=$cached")
            }
        }
    }

    @Test
    fun `R04 缓存时长未知时保留文件并转入在线校验`() = runTest {
        var evicted = 0
        val cache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes() = 0L
            override fun getMaxCacheSizeBytes() = 0L
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
            override suspend fun clearCache() = Unit
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String) = true
            override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String): Long? = null
            override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) { evicted++ }
        }
        val resolver = TrackResolver(PlayUrlResolver(::ok), cache, AudioDurationProber { _, _ -> 240_000L },
            null, PlatformPriorityTracker())
        val result = resolver.resolve(a, AudioQuality.STANDARD_128K, false)
        assertTrue(result is Resolution.Ready)
        assertEquals(0, evicted)
        assertEquals(EnginePlayTarget.Stream::class, result.target::class)
    }

    @Test
    fun `R05 连续二十次下一首最终只装载最后一个目标`() = runTest {
        val queue = (0 until 22).map { a.copy(id = "t$it", songMid = "t$it", name = "曲$it") }
        val e = RecordingEngine()
        val p = DefaultAudioPlayerController(PlayUrlResolver { t, q -> delay(50); ok(t, q) }, e, backgroundScope)
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(queue)
        runCurrent()
        repeat(20) { p.skipToNext() }
        runCurrent()
        assertEquals("t20", p.state.value.currentTrack?.id)
        advanceTimeBy(10_000)
        val loads = e.actions.filter { it.startsWith("装载") }
        assertEquals(listOf("装载 t20 0 true"), loads)
    }

    @Test
    fun `R06 下一首上一首交替快速点击最终与队列选择一致`() = runTest {
        val e = RecordingEngine()
        val p = DefaultAudioPlayerController(PlayUrlResolver { t, q -> delay(100); ok(t, q) }, e, backgroundScope)
        p.setPlaybackMode(PlaybackMode.REPEAT_ALL)
        p.playQueue(listOf(a, b, c))
        runCurrent()
        p.skipToNext(); p.skipToPrevious(); p.skipToNext(); p.skipToPrevious(); p.skipToPrevious()
        runCurrent()
        // A 起始：下一 B，上一 A，下一 B，上一 A，再上一在列表循环回到 C
        assertEquals(c.id, p.state.value.currentTrack?.id)
        advanceTimeBy(1000)
        assertEquals(listOf("装载 c 0 true"), e.actions.filter { it.startsWith("装载") })
    }

    @Test
    fun `R07 预加载失败不打断当前播放也不触发跳过`() = runTest {
        val e = RecordingEngine()
        val p = DefaultAudioPlayerController(PlayUrlResolver { t, q -> if (t == b) fail() else ok(t, q) },
            e, backgroundScope, isAutoSwitchSourceEnabled = { false })
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b, c))
        runCurrent()
        advanceTimeBy(10_000)
        assertEquals(a.id, p.state.value.currentTrack?.id)
        assertEquals(PlaybackStatus.PLAYING, p.state.value.status)
        assertTrue(e.appended.isEmpty())
        assertTrue(e.actions.none { it.startsWith("装载 b") || it.startsWith("装载 c") }, e.actions.toString())
    }

    @Test
    fun `R08 全局断网带候选不遍历队列也不扣分`() = runTest {
        val scores = PlatformPriorityTracker()
        val attempts = mutableListOf<String>()
        val p = DefaultAudioPlayerController(PlayUrlResolver { t, _ ->
            attempts += t.id
            AppResult.Failure(AppError.Network("无网络"))
        }, RecordingEngine(), backgroundScope, platformPriorityTracker = scores,
            isAutoSwitchSourceEnabled = { true }, fallbackProvider = TrackSourceFallbackProvider { listOf(alternative) })
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b, c))
        runCurrent()
        advanceTimeBy(60_000)
        assertEquals(a.id, p.state.value.currentTrack?.id)
        assertEquals(PlaybackStatus.ERROR, p.state.value.status)
        assertEquals(0, scores.scoreOf(a.platform))
        assertEquals(0, scores.scoreOf(alternative.platform))
        assertFalse(attempts.contains("b") || attempts.contains("c"), attempts.toString())
    }

    @Test
    fun `R09 两个插件均缺失时基础点播与手动换源可用`() = runTest {
        val e = RecordingEngine()
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope,
            isAutoSwitchSourceEnabled = { false }, isSmartSkipEnabled = { false },
            fallbackProvider = null, pluginSettings = null)
        p.playQueue(listOf(a, b)); runCurrent()
        assertEquals(PlaybackStatus.PLAYING, p.state.value.status)
        p.switchTrackSource(alternative, a); runCurrent()
        assertEquals("装载 alt 0 true", e.actions.last())
        assertEquals(a, p.state.value.currentTrack)
    }

    @Test
    fun `R10 重复媒体条目多次入队可逐条切换并保持身份`() = runTest {
        val e = WindowEngine()
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope)
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, a, a, b))
        runCurrent()
        assertEquals(0, p.state.value.currentIndex)
        p.skipToNext(); runCurrent()
        assertEquals(1, p.state.value.currentIndex)
        assertEquals(PlaybackStatus.PLAYING, p.state.value.status)
        p.skipToNext(); runCurrent()
        assertEquals(2, p.state.value.currentIndex)
        assertEquals(PlaybackStatus.PLAYING, p.state.value.status)
        p.skipToNext(); runCurrent()
        assertEquals(3, p.state.value.currentIndex)
        assertEquals(b.id, p.state.value.currentTrack?.id)
        assertEquals(PlaybackStatus.PLAYING, p.state.value.status)
    }

    @Test
    fun `R11 删除预加载歌曲撤销预置并重新准备新目标`() = runTest {
        val e = WindowEngine()
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope)
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b, c))
        runCurrent()
        assertEquals(listOf(b), e.appended)
        p.removeFromQueue(1); runCurrent()
        assertEquals(listOf(a, c), p.state.value.queue)
        assertTrue(e.appended.last() == c, e.appended.toString())
        assertEquals(a.id, p.state.value.currentTrack?.id)
    }

    @Test
    fun `R12 释放播放器后迟到的解析结果不能提交`() = runTest {
        val e = RecordingEngine()
        val p = DefaultAudioPlayerController(PlayUrlResolver { t, q -> delay(500); ok(t, q) }, e, backgroundScope)
        p.playTrack(a)
        runCurrent()
        p.release()
        advanceTimeBy(2000)
        assertTrue(e.actions.isEmpty(), e.actions.toString())
    }

    @Test
    fun `R13 预置已追加后关闭自动换源再切下一首不播放替代源`() = runTest {
        val flags = MutableStateFlow(PlaybackPreferences(autoSwitchSource = true))
        val e = WindowEngine()
        val p = DefaultAudioPlayerController(PlayUrlResolver { t, q -> if (t == b) fail() else ok(t, q) }, e, backgroundScope,
            pluginSettings = flags, isAutoSwitchSourceEnabled = { flags.value.autoSwitchSource },
            fallbackProvider = TrackSourceFallbackProvider { if (it == b) listOf(alternative.copy(name = b.name)) else emptyList() })
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b))
        runCurrent()
        assertEquals(alternative.id, e.appended.single().id)
        flags.value = flags.value.copy(autoSwitchSource = false)
        runCurrent()
        p.skipToNext(); runCurrent()
        assertTrue(e.actions.none { it.startsWith("装载 alt") }, e.actions.toString())
    }

    @Test
    fun `R14 同曲切换音质保留手动来源锁定`() = runTest {
        val e = RecordingEngine()
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope,
            isAutoSwitchSourceEnabled = { true }, fallbackProvider = TrackSourceFallbackProvider { listOf(other) })
        p.playTrack(a); runCurrent()
        p.switchTrackSource(alternative, a); runCurrent()
        assertEquals("装载 alt 0 true", e.actions.last())
        p.setPreferredQuality(AudioQuality.FLAC); runCurrent()
        assertEquals("装载 alt 0 true", e.actions.last())
        assertTrue(e.actions.none { it.startsWith("装载 other") })
    }

    @Test
    fun `R15 时长边界 30000 触发保护 29999 不触发`() = runTest {
        for ((actual, protected) in listOf(210_000L to true, 210_001L to false, 270_000L to true, 269_999L to false)) {
            val e = RecordingEngine(actual)
            val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope)
            p.playTrack(a); runCurrent()
            assertEquals(protected, "暂停" in e.actions, "actual=$actual actions=${e.actions}")
        }
    }

    @Test
    fun `R16 自动换源失败重试期间用户切歌旧结果不覆盖新歌`() = runTest {
        val e = RecordingEngine()
        val p = DefaultAudioPlayerController(PlayUrlResolver { t, q ->
            if (t == a) { delay(400); fail() } else { delay(50); ok(t, q) }
        }, e, backgroundScope, isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { if (it == a) listOf(alternative) else emptyList() })
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b)); runCurrent()
        advanceTimeBy(100)
        p.skipToNext(); runCurrent()
        advanceTimeBy(10_000)
        assertEquals(b.id, p.state.value.currentTrack?.id)
        assertEquals(PlaybackStatus.PLAYING, p.state.value.status)
        assertEquals("装载 b 0 true", e.actions.filter { it.startsWith("装载") }.last())
    }

    // ---------------- P 组：主动反例 ----------------

    @Test
    fun `P01 预置切换等待期间的定位不能被迟到切项回调归零`() = runTest {
        val sink = RecordingEngine()
        val engine = object : AudioPlayerEngine by sink {
            override fun playNextInPlaylist(targetMediaId: String) = true
        }
        val player = DefaultAudioPlayerController(PlayUrlResolver(::ok), engine, backgroundScope)
        player.setPlaybackMode(PlaybackMode.ORDER)
        player.playQueue(listOf(a, b))
        runCurrent()
        player.skipToNext()
        assertEquals(PlaybackStatus.LOADING, player.state.value.status)
        player.seekTo(10_000L)
        player.seekTo(42_000L)
        assertEquals(0L, sink.engineState.value.positionMs)
        assertEquals(42_000L, player.state.value.positionMs)
        // 模拟引擎切换媒体项回调先于用户定位生效，回调携带 0 位置
        sink.engineState.value = sink.engineState.value.copy(mediaId = b.id, positionMs = 0L)
        sink.transition?.invoke(b.id, false)
        runCurrent()
        assertEquals(42_000L, player.state.value.positionMs)
        assertEquals(42_000L, sink.engineState.value.positionMs)
    }

    @Test
    fun `P02 关闭自动换源后已追加的替代预置不应被自然切入`() = runTest {
        verifySwitchOrder(true)
    }

    @Test
    fun `P02 引擎先于关闭事件推进则保留已确认的替代音频`() = runTest {
        verifySwitchOrder(false)
    }

    @Test
    fun `P02 已推进到目标窗口但切项通知晚于关闭事件仍保留实际播放`() = runTest {
        verifySwitchOrder(false, delayedCallback = true)
    }

    private suspend fun kotlinx.coroutines.test.TestScope.verifySwitchOrder(closeFirst: Boolean, delayedCallback: Boolean = false) {
        val flags = MutableStateFlow(PlaybackPreferences(autoSwitchSource = true))
        val sink = WindowEngine()
        val engine = object : AudioPlayerEngine by sink {
            override val appendedInstance get() = sink.appendedInstance
        }
        val player = DefaultAudioPlayerController(PlayUrlResolver { t, q -> if (t == b) fail() else ok(t, q) }, engine, backgroundScope,
            pluginSettings = flags, isAutoSwitchSourceEnabled = { flags.value.autoSwitchSource },
            fallbackProvider = TrackSourceFallbackProvider { if (it == b) listOf(alternative.copy(name = b.name)) else emptyList() })
        player.setPlaybackMode(PlaybackMode.ORDER)
        player.playQueue(listOf(a, b))
        runCurrent()
        assertEquals(alternative.id, sink.appended.single().id)
        val window = sink.appendedInstance
        flags.value = flags.value.copy(autoSwitchSource = false)
        if (closeFirst) runCurrent()
        sink.engineState.value = sink.engineState.value.copy(mediaId = alternative.id, instance = window, positionMs = 0L)
        if (delayedCallback) runCurrent()
        sink.transition?.invoke(alternative.id, true)
        runCurrent()
        assertEquals(b.id, player.state.value.currentTrack?.id)
        assertEquals(!closeFirst, player.state.value.isSourceSwitched)
    }

    @Test
    fun `P03 多曲队列单曲循环应复用已校验资源而非再次解析`() = runTest {
        var calls = 0
        val engine = WindowEngine()
        val player = DefaultAudioPlayerController(PlayUrlResolver { t, q -> calls++; ok(t, q) }, engine, backgroundScope)
        player.setPlaybackMode(PlaybackMode.REPEAT_ONE)
        player.playQueue(listOf(a, b))
        runCurrent()
        advanceTimeBy(100)
        assertEquals(1, calls, "首播与预置循环资源共用了 $calls 次解析")
    }

    @Test
    fun `P04 接管已恢复会话后单曲循环自然结束应复用现有资源`() = runTest {
        var calls = 0
        val engine = RecordingEngine()
        val player = DefaultAudioPlayerController(PlayUrlResolver { t, q -> calls++; ok(t, q) }, engine, backgroundScope)
        player.setPlaybackMode(PlaybackMode.REPEAT_ONE)
        player.adoptResumedSnapshot(PlaybackSnapshot(listOf(a), 0, 68_000L, PlaybackMode.REPEAT_ONE))
        engine.engineState.value = PlayerEngineState(
            status = PlaybackStatus.PLAYING, mediaId = a.id, instance = 1L, positionMs = 68_000L, durationMs = a.durationMs
        )
        runCurrent()
        engine.ended?.invoke()
        runCurrent()
        assertEquals(0, calls, "自然结束重新发起了 $calls 次解析")
        assertEquals(0L, engine.engineState.value.positionMs)
        assertEquals("播放", engine.actions.last())
    }

    @Test
    fun `P05 位置超出候选时长时不合格候选平台不应被漏计`() = runTest {
        val scores = PlatformPriorityTracker()
        val resolver = TrackResolver(
            PlayUrlResolver { t, q -> if (t == alternative) ok(t, q) else delay(3000).let { fail() } },
            null,
            AudioDurationProber { url, _ -> if (url.endsWith("/alt")) 220_000L else 240_000L },
            TrackSourceFallbackProvider { listOf(alternative) },
            scores,
            enabled = { true }
        )
        val result = async { resolver.resolve(a, AudioQuality.STANDARD_128K, true, position = { 230_000L }) }
        runCurrent()
        advanceTimeBy(3000)
        result.await()
        assertEquals(-1, scores.scoreOf(alternative.platform), "无法覆盖断点的候选仍应按不合格 -1 计分")
    }

    @Test
    fun `P07 手动换源失败回滚后错误提示不应被引擎回调清空`() = runTest {
        // 解码失败回滚
        val e1 = RecordingEngine()
        val p1 = DefaultAudioPlayerController(PlayUrlResolver(::ok), e1, backgroundScope)
        p1.playTrack(a); runCurrent(); p1.seekTo(42_000); p1.pause(); runCurrent()
        p1.switchTrackSource(alternative, a); runCurrent()
        repeat(2) {
            e1.engineState.value = e1.engineState.value.copy(status = PlaybackStatus.ERROR, error = AppError.PlaybackError("解码失败"))
            runCurrent()
        }
        assertEquals(a.id, p1.state.value.currentTrack?.id)
        assertNotNull(p1.state.value.error, "解码失败回滚后错误提示丢失")
        val revision = p1.state.value.errorRevision
        e1.seekTo(43_000)
        runCurrent()
        assertEquals(revision, p1.state.value.errorRevision)
        assertNotNull(p1.state.value.error)
    }

    @Test
    fun `P07 时长不合格回滚后错误提示保留`() = runTest {
        val e2 = RecordingEngine()
        val p2 = DefaultAudioPlayerController(PlayUrlResolver(::ok), e2, backgroundScope,
            durationProber = AudioDurationProber { url, _ -> if (url.endsWith("/alt")) 30_000L else 240_000L })
        p2.playTrack(a); runCurrent(); p2.seekTo(42_000); runCurrent()
        p2.switchTrackSource(alternative, a); runCurrent()
        assertEquals(a.id, p2.state.value.currentTrack?.id)
        assertNotNull(p2.state.value.error, "时长不合格回滚后错误提示丢失")
    }

    @Test
    fun `P08 起播总时限中断重试后保留失败提示`() = runTest {
        val cache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes() = 0L
            override fun getMaxCacheSizeBytes() = 0L
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
            override suspend fun clearCache() = Unit
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean {
                delay(10_000)
                return false
            }
            override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String): Long? = null
            override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) = Unit
        }
        val e = RecordingEngine()
        val p = DefaultAudioPlayerController(
            PlayUrlResolver { _, _ -> delay(20_000); AppResult.Failure(AppError.PlaybackError("解析过慢")) },
            e, backgroundScope, audioCacheManager = cache, isAutoSwitchSourceEnabled = { false }
        )
        val r = async { p.awaitStartResult { p.playQueue(listOf(a)) } }
        advanceTimeBy(25_100)
        assertEquals(StartResult.FAILED, r.await())
        assertEquals(PlaybackStatus.PAUSED, p.state.value.status)
        assertNotNull(p.state.value.error, "25 秒超时中断仍在进行的重试后应保留失败提示")
    }

    @Test
    fun `R17 系统恢复请求在确认前被新定位撤销`() = runTest {
        val player = DefaultAudioPlayerController(PlayUrlResolver(::ok), RecordingEngine(), backgroundScope)
        player.restoreSnapshot(PlaybackSnapshot(listOf(a), 0, 25_000L), false)
        val request = requireNotNull(player.resolveSystemResume())
        assertEquals(25_000L, request.positionMs)
        player.seekTo(30_000L)
        assertFalse(request.accept(), "位置已变化，旧交付不得生效")
        assertFalse(player.ownsResource(a.id))
    }

    @Test
    fun `R18 加载中暂停后迟到的准备结果保持暂停`() = runTest {
        val e = RecordingEngine()
        val p = DefaultAudioPlayerController(PlayUrlResolver { t, q -> delay(500); ok(t, q) }, e, backgroundScope)
        p.playTrack(a)
        runCurrent()
        p.pause()
        advanceTimeBy(600)
        runCurrent()
        assertEquals("装载 a 0 false", e.actions.last())
        assertTrue(e.actions.none { it.endsWith("true") }, e.actions.toString())
        assertEquals(PlaybackStatus.PAUSED, p.state.value.status)
    }

    @Test
    fun `P06 单曲循环下预加载不应覆盖当前歌曲的已确认进度`() = runTest {
        val engine = WindowEngine()
        val player = DefaultAudioPlayerController(PlayUrlResolver(::ok), engine, backgroundScope)
        player.setPlaybackMode(PlaybackMode.REPEAT_ONE)
        player.playQueue(listOf(a, b))
        runCurrent()
        player.seekTo(90_000L); runCurrent()
        advanceTimeBy(100)
        assertEquals(90_000L, player.state.value.positionMs)
        assertEquals(PlaybackStatus.PLAYING, player.state.value.status)
    }

    @Test
    fun `切项等待中编辑队列和模式后按目标条目定位`() = runTest {
        val raw = RecordingEngine()
        val engine = object : AudioPlayerEngine by raw {
            override fun playNextInPlaylist(targetMediaId: String) = true
        }
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), engine, backgroundScope)
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b))
        runCurrent()
        p.skipToNext()
        p.seekTo(35_000)
        val updated = b.copy(coverUrl = "https://mock.local/b")
        p.updateCurrentTrackMetadata(updated)
        p.insertNext(c)
        p.removeFromQueue(0)
        p.setPlaybackMode(PlaybackMode.REPEAT_ALL)
        raw.engineState.value = raw.engineState.value.copy(mediaId = b.id, instance = 2)
        raw.transition?.invoke(b.id, false)
        runCurrent()
        assertEquals(updated, p.state.value.currentTrack)
        assertEquals(0, p.state.value.currentIndex)
        assertEquals(35_000L, raw.engineState.value.positionMs)
        assertEquals(c.id, raw.appended.last().id)
    }

    @Test
    fun `自动换源后补全封面使用引擎资源身份并保留队列原曲`() = runTest {
        val raw = RecordingEngine()
        var metadata: Track? = null
        val engine = object : AudioPlayerEngine by raw {
            override fun updateTrackMetadata(track: Track) { metadata = track }
        }
        val p = DefaultAudioPlayerController(
            PlayUrlResolver { t, q -> if (t == a) fail() else ok(t, q) }, engine, backgroundScope,
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(alternative) }
        )
        p.playTrack(a)
        runCurrent()
        val updated = a.copy(coverUrl = "https://mock.local/cover")
        p.updateCurrentTrackMetadata(updated)
        assertEquals(alternative.id, metadata?.id)
        assertEquals(updated.coverUrl, metadata?.coverUrl)
        assertEquals(updated, p.captureSnapshot().queue.single())
    }

    @Test
    fun `起播回执被新命令接管不会误报超时或停止新歌`() = runTest {
        val p = DefaultAudioPlayerController(PlayUrlResolver { t, q ->
            if (t == a) delay(30_000)
            ok(t, q)
        }, RecordingEngine(), backgroundScope)
        val receipt = async { p.awaitStartResult { p.playTrack(a) } }
        runCurrent()
        val owner = p.requestId
        p.playTrack(b)
        runCurrent()
        p.onStartTimeout(owner)
        advanceTimeBy(26_000)
        assertEquals(StartResult.SUPERSEDED, receipt.await())
        assertEquals(PlaybackStatus.PLAYING, p.state.value.status)
        assertEquals(b, p.state.value.currentTrack)
        assertEquals(null, p.state.value.error)
    }

    @Test
    fun `取消等待起播不会发布超时提示`() = runTest {
        val p = DefaultAudioPlayerController(PlayUrlResolver { t, q ->
            delay(30_000)
            ok(t, q)
        }, RecordingEngine(), backgroundScope)
        val receipt = async { p.awaitStartResult { p.playTrack(a) } }
        runCurrent()
        receipt.cancel()
        runCurrent()
        assertEquals(PlaybackStatus.PAUSED, p.state.value.status)
        assertEquals(null, p.state.value.error)
    }

    @Test
    fun `切项等待失联重建时仍保留最后定位和暂停`() = runTest {
        val raw = RecordingEngine()
        val engine = object : AudioPlayerEngine by raw {
            override fun playNextInPlaylist(targetMediaId: String) = true
        }
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), engine, backgroundScope)
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b))
        runCurrent()
        p.skipToNext()
        p.seekTo(42_000)
        p.pause()
        advanceTimeBy(1_501)
        runCurrent()
        assertEquals("装载 b 42000 false", raw.actions.last())
        assertEquals(42_000L, p.state.value.positionMs)
        assertEquals(PlaybackStatus.PAUSED, p.state.value.status)
    }

    @Test
    fun `接管后脚本版本变化不能直接循环旧音频`() = runTest {
        var version = 1L
        val engine = RecordingEngine()
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), engine, backgroundScope,
            scriptGeneration = { version })
        p.adoptResumedSnapshot(PlaybackSnapshot(listOf(a), 0, 68_000L, PlaybackMode.REPEAT_ONE))
        engine.engineState.value = PlayerEngineState(status = PlaybackStatus.PLAYING,
            mediaId = a.id, instance = 1L, positionMs = 68_000L, durationMs = a.durationMs)
        runCurrent()
        version++
        engine.ended?.invoke()
        runCurrent()
        assertEquals("装载 a 0 true", engine.actions.last())
    }

    @Test
    fun `插件并发注销和关闭后旧轮次不能留下有效任务`() = runTest {
        val plugin = AutoSwitchPlugin(TrackSourceFallbackProvider { emptyList() }, PlatformPriorityTracker()) { true }
        repeat(20) {
            val round = assertNotNull(plugin.begin())
            val jobs = List(24) { Job() }
            coroutineScope {
                jobs.forEachIndexed { index, job ->
                    launch(Dispatchers.Default) {
                        round.attach(job)
                        if (index % 2 == 0) job.complete()
                    }
                }
                launch(Dispatchers.Default) { plugin.disable() }
            }
            assertFalse(round.valid)
            assertTrue(jobs.none { it.isActive })
            plugin.enable()
        }
    }

    @Test
    fun `断点超过原曲长度不影响平台评分`() = runTest {
        val scores = PlatformPriorityTracker()
        val resolver = TrackResolver(PlayUrlResolver(::ok), null, AudioDurationProber { _, _ -> a.durationMs },
            TrackSourceFallbackProvider { emptyList() }, scores)
        val result = resolver.resolve(a, AudioQuality.STANDARD_128K, true, position = { a.durationMs + 1 })
        assertTrue(result is Resolution.Failed)
        assertEquals(0, scores.scoreOf(a.platform))
    }

    @Test
    fun `整源维护停止当前请求且不重试不扣分不推进队列`() = runTest {
        val calls = mutableListOf<String>()
        val scores = PlatformPriorityTracker()
        val p = DefaultAudioPlayerController(PlayUrlResolver { track, _ ->
            calls += track.id
            if (track == alternative) delay(4_000)
            AppResult.Failure(AppError.ScriptExecutionFailed("Error: 音源正在维护，预计完成时间待定"))
        }, RecordingEngine(), backgroundScope, isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { listOf(alternative) }, platformPriorityTracker = scores)
        p.playQueue(listOf(a, b, c))
        runCurrent()
        assertEquals(PlaybackStatus.ERROR, p.state.value.status)
        advanceTimeBy(60_000)
        assertEquals(a, p.state.value.currentTrack)
        assertEquals(1, calls.count { it == a.id })
        assertTrue(calls.none { it == b.id || it == c.id })
        assertEquals(0, scores.scoreOf(a.platform))
        assertEquals(0, scores.scoreOf(alternative.platform))
    }

    @Test
    fun `单曲维护仍按单曲失败重试一次后推进`() = runTest {
        var attempts = 0
        val p = DefaultAudioPlayerController(PlayUrlResolver { track, quality ->
            if (track == a) {
                attempts++
                AppResult.Failure(AppError.ScriptExecutionFailed("该歌曲正在维护"))
            } else ok(track, quality)
        }, RecordingEngine(), backgroundScope)
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b))
        runCurrent()
        assertEquals(2, attempts)
        assertEquals(b, p.state.value.currentTrack)
    }

    @Test
    fun `请求全部超时连续失败达到上限后停留且不遍历队列`() = runTest {
        var calls = 0
        val p = DefaultAudioPlayerController(PlayUrlResolver { _, _ ->
            calls++
            AppResult.Failure(AppError.Timeout("音源网络请求超时（15000ms）"))
        }, RecordingEngine(), backgroundScope, isSmartSkipEnabled = { true })
        p.setPlaybackMode(PlaybackMode.REPEAT_ALL)
        val queue = listOf(a, b, c, a.copy(id = "d", songMid = "d"), a.copy(id = "e", songMid = "e"))
        p.playQueue(queue)
        runCurrent()
        advanceTimeBy(400_000)
        runCurrent()
        assertEquals(PlaybackStatus.ERROR, p.state.value.status)
        assertEquals(a.copy(id = "d", songMid = "d"), p.state.value.currentTrack)
        assertEquals(8, calls)
    }

    @Test
    fun `预置等待期间切换音质后按新音质重建并忽略旧预置回调`() = runTest {
        val raw = RecordingEngine()
        val loads = mutableListOf<String>()
        val appends = mutableListOf<String>()
        val engine = object : AudioPlayerEngine by raw {
            override val appendedInstance: Long get() = appends.size.toLong()
            override fun appendToPlaylist(track: Track, resolvedUrl: ResolvedMusicUrl): Boolean {
                appends += "${track.id}:${resolvedUrl.quality.lxKey}"
                return true
            }
            override fun prepareAndPlay(
                track: Track, resolvedUrl: ResolvedMusicUrl, startPositionMs: Long, playWhenReady: Boolean
            ) {
                loads += "${track.id}:${resolvedUrl.quality.lxKey}:$startPositionMs:$playWhenReady"
                raw.prepareAndPlay(track, resolvedUrl, startPositionMs, playWhenReady)
            }
            override fun playNextInPlaylist(targetMediaId: String) = true
        }
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), engine, backgroundScope)
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b, c))
        runCurrent()
        assertEquals(listOf("b:128k"), appends)
        val oldWindow = appends.size.toLong()
        p.skipToNext()
        runCurrent()
        assertEquals(PlaybackStatus.LOADING, p.state.value.status)
        p.setPreferredQuality(AudioQuality.HIGH_320K)
        runCurrent()
        assertEquals(PlaybackStatus.PLAYING, p.state.value.status)
        assertEquals(AudioQuality.HIGH_320K, p.state.value.currentQuality)
        assertTrue(loads.any { it.startsWith("b:320k") }, "装载记录=$loads")
        // 旧预置窗口的迟到回调不能覆盖已按新音质重建的目标
        raw.engineState.value = PlayerEngineState(status = PlaybackStatus.PLAYING, mediaId = b.id,
            instance = oldWindow, positionMs = 0L, durationMs = b.durationMs)
        raw.transition?.invoke(b.id, false)
        runCurrent()
        assertEquals(PlaybackStatus.PLAYING, p.state.value.status)
        assertEquals(b.id, p.state.value.currentTrack?.id)
        assertEquals(AudioQuality.HIGH_320K, p.state.value.currentQuality)
    }

    @Test
    fun `成功起播后连续失败计数重新开始`() = runTest {
        val failedTracks = setOf(a, c, a.copy(id = "d", songMid = "d"), a.copy(id = "e", songMid = "e"))
        val healthy = a.copy(id = "f", songMid = "f")
        val calls = mutableListOf<String>()
        val engine = RecordingEngine()
        val p = DefaultAudioPlayerController(PlayUrlResolver { track, quality ->
            calls += track.id
            if (track in failedTracks) AppResult.Failure(AppError.PlaybackError("单曲无效")) else ok(track, quality)
        }, engine, backgroundScope)
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b, c, a.copy(id = "d", songMid = "d"), a.copy(id = "e", songMid = "e"), healthy))
        runCurrent()
        assertEquals(b, p.state.value.currentTrack)
        // b 自然结束后才继续到后面的失败曲目
        engine.engineState.value = engine.engineState.value.copy(status = PlaybackStatus.ENDED)
        engine.ended?.invoke()
        runCurrent()
        advanceTimeBy(5_000)
        runCurrent()
        // b 成功起播后计数清空，c、d、e 三首连续失败仍可全部跳过并起播 healthy
        assertEquals(PlaybackStatus.PLAYING, p.state.value.status)
        assertEquals(healthy, p.state.value.currentTrack)
        assertEquals(5, p.state.value.currentIndex)
        assertTrue(calls.contains(healthy.id), calls.toString())
    }
}
