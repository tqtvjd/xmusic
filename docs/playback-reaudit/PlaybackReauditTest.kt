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
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 独立复审用例副本：不并入正式测试集，复制到 core/player/src/commonTest 后单独执行。
 * 命名 R-xx 为回归复核（预期通过），P-xx 为主动构造的反例（暴露问题）。
 */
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
        assertEquals(EnginePlayTarget.Stream::class, (result as Resolution.Ready).target::class)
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
        player.seekTo(42_000L)
        assertEquals(42_000L, player.state.value.positionMs)
        // 模拟引擎切换媒体项回调先于用户定位生效，回调携带 0 位置
        sink.engineState.value = sink.engineState.value.copy(mediaId = b.id, positionMs = 0L)
        sink.transition?.invoke(b.id, false)
        runCurrent()
        assertEquals(42_000L, player.state.value.positionMs)
    }

    @Test
    fun `P02 关闭自动换源后已追加的替代预置不应被自然切入`() = runTest {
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
        // 用户已关闭自动换源，但开关的会话事件尚未处理；引擎此刻自然切入已追加的替代项
        flags.value = flags.value.copy(autoSwitchSource = false)
        sink.engineState.value = sink.engineState.value.copy(mediaId = alternative.id, instance = sink.appendedInstance, positionMs = 0L)
        sink.transition?.invoke(alternative.id, true)
        runCurrent()
        assertFalse(player.state.value.currentTrack?.id == b.id && player.state.value.isSourceSwitched,
            "关闭自动换源后仍消费了替代预置: track=${player.state.value.currentTrack?.id}, switched=${player.state.value.isSourceSwitched}")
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
        // 时长不合格回滚
        val e2 = RecordingEngine()
        val p2 = DefaultAudioPlayerController(PlayUrlResolver(::ok), e2, backgroundScope,
            durationProber = AudioDurationProber { url, _ -> if (url.endsWith("/alt")) 30_000L else 240_000L })
        p2.playTrack(a); runCurrent(); p2.seekTo(42_000); runCurrent()
        p2.switchTrackSource(alternative, a); runCurrent()
        assertEquals(a.id, p2.state.value.currentTrack?.id)
        assertNotNull(p2.state.value.error, "时长不合格回滚后错误提示丢失")
    }

    @Test
    fun `P08 解析总时长超过前台起播时限时重试被中断且无失败提示`() = runTest {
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
}
