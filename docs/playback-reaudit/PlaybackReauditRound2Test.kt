package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 第二轮独立复审用例。使用真实控制器、真实队列、真实解析器和真实恢复策略，
 * 仅在引擎、网络与时长探测边界使用可控替身。运行方式见同目录 README。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackReauditRound2Test {
    private val a = Track(id = "a", songMid = "a", name = "甲", artist = "歌手", durationMs = 240_000, platform = MusicPlatform.KW)
    private val b = a.copy(id = "b", songMid = "b", name = "乙")
    private val c = a.copy(id = "c", songMid = "c", name = "丙")
    private val alt = a.copy(id = "alt", platform = MusicPlatform.WY)
    private val other = a.copy(id = "other", platform = MusicPlatform.TX)
    private fun ok(t: Track, q: AudioQuality) = AppResult.Success(ResolvedMusicUrl("https://mock.local/${t.id}", q, t.platform))
    private fun fail() = AppResult.Failure(AppError.PlaybackError("单曲无效"))

    /** 记录装载与追加的音质，并可延迟确认预置窗口切入。 */
    private class Engine : AudioPlayerEngine by RecordingEngine() {
        val raw = RecordingEngine()
        val loads = mutableListOf<String>()
        val appends = mutableListOf<String>()
        var enterPreloaded = true
        override val engineState get() = raw.engineState
        override val appendedInstance get() = appends.size.toLong() + 1L
        override fun prepareAndPlay(track: Track, resolvedUrl: ResolvedMusicUrl, startPositionMs: Long, playWhenReady: Boolean) {
            loads += "${track.id}:${resolvedUrl.quality.lxKey}:$startPositionMs:$playWhenReady"
            raw.prepareAndPlay(track, resolvedUrl, startPositionMs, playWhenReady)
        }
        override fun appendToPlaylist(track: Track, resolvedUrl: ResolvedMusicUrl): Boolean {
            appends += "${track.id}:${resolvedUrl.quality.lxKey}"
            return true
        }
        override fun playNextInPlaylist(targetMediaId: String) = enterPreloaded
        override fun play() = raw.play()
        override fun pause() = raw.pause()
        override fun seekTo(positionMs: Long) = raw.seekTo(positionMs)
        override fun stop() = raw.stop()
        override fun release() = Unit
        override fun showTarget(target: PlaybackTarget?) = raw.showTarget(target)
        override fun setOnTrackEndedListener(listener: () -> Unit) = raw.setOnTrackEndedListener(listener)
        override fun setOnMediaItemChangedListener(listener: (String, Boolean) -> Unit) = raw.setOnMediaItemChangedListener(listener)
        override fun setOnTransportActionsListener(onNext: () -> Unit, onPrevious: () -> Unit, onStop: () -> Unit) =
            raw.setOnTransportActionsListener(onNext, onPrevious, onStop)

        /** 模拟引擎已经进入指定窗口。 */
        fun enter(id: String, instance: Long, status: PlaybackStatus = PlaybackStatus.PLAYING) {
            raw.engineState.value = PlayerEngineState(status = status, positionMs = 0L, durationMs = 240_000, mediaId = id, instance = instance)
        }
    }

    // ---------------- N01 预置切入的事件顺序 ----------------

    @Test
    fun `N01 引擎先报告下一项状态后报告切项时按预置接管且不重复装载`() = runTest {
        val e = Engine()
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope)
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b, c)); runCurrent()
        assertEquals(listOf("b:128k"), e.appends)
        val window = e.appendedInstance
        p.skipToNext(); runCurrent()
        assertEquals(PlaybackStatus.LOADING, p.state.value.status)
        assertEquals(b.id, p.state.value.currentTrack?.id)
        e.enter(b.id, window); runCurrent()
        e.raw.transition?.invoke(b.id, false); runCurrent()
        assertEquals(PlaybackStatus.PLAYING, p.state.value.status)
        assertEquals(b.id, p.state.value.currentTrack?.id)
        assertEquals(listOf("a:128k:0:true"), e.loads, "预置项切入不应重新装载")
        advanceTimeBy(100); runCurrent()
        assertEquals(listOf("b:128k", "c:128k"), e.appends)
    }

    @Test
    fun `N02 切项通知先于引擎状态时最终仍收敛到目标且不卡在加载`() = runTest {
        val e = Engine()
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope)
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b, c)); runCurrent()
        val window = e.appendedInstance
        p.skipToNext(); runCurrent()
        e.raw.transition?.invoke(b.id, false); runCurrent()
        e.enter(b.id, window); runCurrent()
        assertEquals(PlaybackStatus.LOADING, p.state.value.status)
        advanceTimeBy(3_000); runCurrent()
        assertEquals(PlaybackStatus.PLAYING, p.state.value.status)
        assertEquals(b.id, p.state.value.currentTrack?.id)
        assertEquals(1, e.loads.count { it.startsWith("b:") }, "失联重建只装载一次，实际 ${e.loads}")
    }

    @Test
    fun `N03 预置等待期间暂停后切入不得自动恢复播放`() = runTest {
        val e = Engine()
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope)
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b)); runCurrent()
        val window = e.appendedInstance
        p.skipToNext(); runCurrent()
        p.pause(); runCurrent()
        e.enter(b.id, window); runCurrent()
        e.raw.transition?.invoke(b.id, false); runCurrent()
        advanceTimeBy(3_000); runCurrent()
        assertEquals(PlaybackStatus.PAUSED, p.state.value.status)
        assertEquals(b.id, p.state.value.currentTrack?.id)
    }

    // ---------------- N04 已预置后修改音质 ----------------

    @Test
    fun `N04 预置等待期间切换音质后切入的音频必须是最新音质`() = runTest {
        val e = Engine()
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope)
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b, c)); runCurrent()
        assertEquals(listOf("b:128k"), e.appends)
        val window = e.appendedInstance
        p.skipToNext(); runCurrent()
        p.setPreferredQuality(AudioQuality.HIGH_320K); runCurrent()
        e.enter(b.id, window); runCurrent()
        e.raw.transition?.invoke(b.id, false); runCurrent()
        advanceTimeBy(3_000); runCurrent()
        assertEquals(PlaybackStatus.PLAYING, p.state.value.status)
        assertEquals(AudioQuality.HIGH_320K, p.state.value.currentQuality)
        assertTrue(e.loads.any { it.startsWith("b:320k") },
            "界面显示最新音质，但引擎仍在播放旧音质预置项；装载记录=${e.loads} 追加记录=${e.appends}")
    }

    // ---------------- N05 定位与候选时长 ----------------

    @Test
    fun `N05 候选到达前把位置拖到候选时长之外时停留并保留位置`() = runTest {
        val e = Engine()
        var calls = 0
        val trace = mutableListOf<String>()
        var controller: DefaultAudioPlayerController? = null
        val p = DefaultAudioPlayerController(PlayUrlResolver { t, q ->
            calls++; trace += "${t.id}@${controller?.state?.value?.positionMs}"
            if (t == alt) { delay(100); ok(t, q) } else delay(20_000).let { ok(t, q) }
        },
            e, backgroundScope,
            durationProber = AudioDurationProber { url, _ -> trace += "probe:${url.substringAfterLast('/')}"; if (url.endsWith("/alt")) 220_000L else 240_000L },
            isAutoSwitchSourceEnabled = { true },
            fallbackProvider = TrackSourceFallbackProvider { if (it == a) listOf(alt) else emptyList() })
        controller = p
        p.playQueue(listOf(a, b)); runCurrent()
        p.seekTo(230_000); runCurrent()
        advanceTimeBy(60_000); runCurrent()
        println("[N05] status=${p.state.value.status} position=${p.state.value.positionMs} loads=${e.loads} calls=$calls error=${p.state.value.error} trace=$trace")
        assertEquals(PlaybackStatus.ERROR, p.state.value.status, "装载记录=${e.loads} trace=$trace")
        assertEquals(230_000L, p.state.value.positionMs, "停留时必须保留用户最新断点")
        assertEquals(0, p.state.value.currentIndex)
        assertTrue(e.loads.isEmpty(), "无法覆盖断点的候选不得交付，实际 ${e.loads}")
        assertTrue(calls <= 6, "请求次数应受控，实际 $calls")
    }

    @Test
    fun `N06 加载中把位置拖到整曲末尾不得永久卡在加载`() = runTest {
        val e = Engine()
        val p = DefaultAudioPlayerController(PlayUrlResolver { t, q -> delay(100); ok(t, q) }, e, backgroundScope)
        p.playQueue(listOf(a, b)); runCurrent()
        p.seekTo(240_000); runCurrent()
        advanceTimeBy(60_000); runCurrent()
        assertTrue(p.state.value.status != PlaybackStatus.LOADING, "加载态未退出：${p.state.value}")
        println("[N06] 末尾定位结果 status=${p.state.value.status} error=${p.state.value.error} position=${p.state.value.positionMs} loads=${e.loads}")
    }

    // ---------------- N07 随机模式与自然结束 ----------------

    @Test
    fun `N07 随机模式手动下一首必须复用预先确定的条目`() = runTest {
        val e = Engine()
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope,
            queueManager = PlaybackQueueManager(Random(7)), isAutoSwitchSourceEnabled = { false })
        val queue = listOf(a, b, c, a.copy(id = "d", songMid = "d"), a.copy(id = "e", songMid = "e"))
        p.setPlaybackMode(PlaybackMode.SHUFFLE)
        p.playQueue(queue); runCurrent()
        val planned = e.appends.single().substringBefore(':')
        val window = e.appendedInstance
        p.skipToNext(); runCurrent()
        assertEquals(planned, p.state.value.currentTrack?.id, "手动下一首应与预置目标一致")
        e.enter(planned, window); runCurrent()
        e.raw.transition?.invoke(planned, false); runCurrent()
        assertEquals(PlaybackStatus.PLAYING, p.state.value.status)
        assertEquals(planned, p.state.value.currentTrack?.id)
        assertTrue(e.loads.none { it.startsWith("$planned:") }, "应直接切入预置项而不重复装载：${e.loads}")
    }

    @Test
    fun `N08 同一自然结束重复通知最多推进一次`() = runTest {
        val e = Engine()
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope, isAutoSwitchSourceEnabled = { false })
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a)); runCurrent()
        e.raw.engineState.value = e.raw.engineState.value.copy(status = PlaybackStatus.ENDED, positionMs = 240_000)
        e.raw.ended?.invoke(); runCurrent()
        assertEquals(PlaybackStatus.ENDED, p.state.value.status)
        assertEquals(a.id, p.state.value.currentTrack?.id)
        // 第二次迟到的结束通知不得再切到下一首
        e.raw.ended?.invoke(); runCurrent()
        assertEquals(PlaybackStatus.ENDED, p.state.value.status)
        assertEquals(a.id, p.state.value.currentTrack?.id)
        assertEquals(1, e.loads.size)
    }

    @Test
    fun `N09 播完即停开启后即使引擎已切入预置项也必须停在原曲末尾`() = runTest {
        val e = Engine()
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope, isAutoSwitchSourceEnabled = { false })
        p.setPlaybackMode(PlaybackMode.REPEAT_ALL)
        p.playQueue(listOf(a, b)); runCurrent()
        val window = e.appendedInstance
        p.setStopAfterCurrent(true); runCurrent()
        e.enter(b.id, window); runCurrent()
        e.raw.transition?.invoke(b.id, true); runCurrent()
        advanceTimeBy(3_000); runCurrent()
        assertEquals(PlaybackStatus.ENDED, p.state.value.status)
        assertEquals(a.id, p.state.value.currentTrack?.id)
        assertEquals(240_000L, p.state.value.positionMs)
    }

    // ---------------- N10 系统恢复期间的并发操作 ----------------

    @Test
    fun `N11 系统恢复期间清空队列后不得交付媒体项也不得继续装载`() = runTest {
        val e = Engine()
        val p = DefaultAudioPlayerController(PlayUrlResolver { t, q -> delay(1_000); ok(t, q) }, e, backgroundScope)
        p.playQueue(listOf(a, b)); runCurrent(); advanceTimeBy(2_000); runCurrent()
        val request = async { p.resolveSystemResume() }
        runCurrent()
        assertEquals(PlaybackStatus.LOADING, p.state.value.status)
        p.clearQueue(); runCurrent()
        assertNull(request.await())
        assertEquals(PlaybackStatus.IDLE, p.state.value.status)
        assertNull(p.state.value.currentTrack)
        advanceTimeBy(5_000); runCurrent()
        assertEquals(1, e.loads.size, e.loads.toString())
    }

    @Test
    fun `N12 系统恢复期间切歌后旧恢复请求不得交付`() = runTest {
        val e = Engine()
        val p = DefaultAudioPlayerController(PlayUrlResolver { t, q -> delay(1_000); ok(t, q) }, e, backgroundScope)
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b, c)); runCurrent()
        val request = async { p.resolveSystemResume() }
        runCurrent()
        p.skipToNext(); runCurrent()
        assertNull(request.await())
        advanceTimeBy(5_000); runCurrent()
        assertEquals(PlaybackStatus.PLAYING, p.state.value.status)
        assertEquals(b.id, p.state.value.currentTrack?.id)
    }

    // ---------------- N13 全局故障与队列遍历 ----------------

    @Test
    fun `N13 未导入音源时停下且不遍历队列`() = runTest {
        val e = Engine()
        var calls = 0
        val p = DefaultAudioPlayerController(PlayUrlResolver { _, _ ->
            calls++; AppResult.Failure(AppError.ScriptInitFailed("音源尚未就绪"))
        }, e, backgroundScope, isSmartSkipEnabled = { true })
        p.setPlaybackMode(PlaybackMode.REPEAT_ALL)
        p.playQueue(listOf(a, b, c)); runCurrent(); advanceTimeBy(5_000); runCurrent()
        assertEquals(PlaybackStatus.ERROR, p.state.value.status)
        assertEquals(0, p.state.value.currentIndex)
        assertEquals(2, calls, "首次失败后只重试一次")
    }

    @Test
    fun `N14 所有请求都超时时不应把整张队列逐首跳完`() = runTest {
        val e = Engine()
        var calls = 0
        val p = DefaultAudioPlayerController(PlayUrlResolver { _, _ ->
            calls++; delay(20_000); AppResult.Failure(AppError.Timeout("音源网络请求超时（15000ms）"))
        }, e, backgroundScope, isSmartSkipEnabled = { true }, isAutoSwitchSourceEnabled = { false })
        p.setPlaybackMode(PlaybackMode.REPEAT_ALL)
        val queue = listOf(a, b, c, a.copy(id = "d", songMid = "d"), a.copy(id = "e", songMid = "e"))
        p.playQueue(queue); runCurrent(); advanceTimeBy(400_000); runCurrent()
        println("[N14] 全部超时 calls=$calls index=${p.state.value.currentIndex} status=${p.state.value.status} loads=${e.loads}")
        assertEquals(PlaybackStatus.ERROR, p.state.value.status)
        assertEquals(3, p.state.value.currentIndex, "连续跳过三首后第四首失败应停留")
        assertEquals(8, calls, "全部请求超时属于全局故障，不应逐首遍历队列；实际解析请求 $calls 次")
    }

    // ---------------- N15 队列编辑 ----------------

    @Test
    fun `N15 插队后删除当前曲目应接着播放插队曲目`() = runTest {
        val e = Engine()
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope, isAutoSwitchSourceEnabled = { false })
        val x = a.copy(id = "x", songMid = "x")
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b, c)); runCurrent()
        assertTrue(p.insertNext(x)); runCurrent()
        assertEquals(listOf("a", "x", "b", "c"), p.state.value.queue.map { it.id })
        p.removeFromQueue(0); runCurrent(); advanceTimeBy(1_000); runCurrent()
        assertEquals(listOf("x", "b", "c"), p.state.value.queue.map { it.id })
        assertEquals(x.id, p.state.value.currentTrack?.id)
        assertEquals(PlaybackStatus.PLAYING, p.state.value.status)
    }

    @Test
    fun `N16 重复入队的同一首歌各自保持独立身份`() = runTest {
        val e = Engine()
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope, isAutoSwitchSourceEnabled = { false })
        e.enterPreloaded = false
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b, a, c)); runCurrent()
        val firstEntry = p.captureSnapshot().entryIds
        p.skipToNext(); runCurrent(); p.skipToNext(); runCurrent(); advanceTimeBy(1_000); runCurrent()
        assertEquals(2, p.state.value.currentIndex)
        assertEquals(a.id, p.state.value.currentTrack?.id)
        assertEquals(firstEntry, p.captureSnapshot().entryIds, "切歌不得重新生成条目标识")
    }

    // ---------------- N17 释放后的迟到回调 ----------------

    @Test
    fun `N18 释放后迟到的引擎状态结束与切项回调不得提交业务状态`() = runTest {
        val e = Engine()
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope, isAutoSwitchSourceEnabled = { false })
        p.setPlaybackMode(PlaybackMode.ORDER)
        p.playQueue(listOf(a, b)); runCurrent()
        val window = e.appendedInstance
        p.release(); runCurrent()
        val before = p.state.value
        e.raw.engineState.value = PlayerEngineState(status = PlaybackStatus.ERROR, error = AppError.PlaybackError("迟到错误"), mediaId = "b", instance = window)
        e.raw.ended?.invoke(); e.raw.transition?.invoke(b.id, true)
        runCurrent(); advanceTimeBy(5_000); runCurrent()
        assertEquals(before, p.state.value)
        assertEquals(1, e.loads.size)
    }

    // ---------------- N19 手动换源期间的用户操作 ----------------

    @Test
    fun `N19 手动换源未完成时暂停定位并再次手选时以最后一次选择为准`() = runTest {
        val e = Engine()
        val p = DefaultAudioPlayerController(PlayUrlResolver { t, q -> if (t == alt) { delay(200); ok(t, q) } else ok(t, q) }, e, backgroundScope,
            isAutoSwitchSourceEnabled = { true }, fallbackProvider = TrackSourceFallbackProvider { listOf(other) })
        p.playQueue(listOf(a)); runCurrent()
        p.seekTo(42_000); runCurrent()
        p.switchTrackSource(alt, a); runCurrent()
        p.pause(); runCurrent()
        p.seekTo(90_000); runCurrent()
        p.switchTrackSource(other, a); runCurrent()
        advanceTimeBy(1_000); runCurrent()
        assertEquals(listOf("a:128k:0:true", "other:128k:90000:false"), e.loads, e.loads.toString())
        assertEquals(a.id, p.state.value.currentTrack?.id)
        assertEquals(PlaybackStatus.PAUSED, p.state.value.status)
        assertEquals(90_000L, p.state.value.positionMs)
        assertEquals(1, p.state.value.queue.size)
    }

    // ---------------- N20 缓存与偏好音质 ----------------

    @Test
    fun `N20 仅低音质有完整缓存时记录实际交付的音质`() = runTest {
        val cache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes() = 0L
            override fun getMaxCacheSizeBytes() = 0L
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
            override suspend fun clearCache() = Unit
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String) = qualityKey == "128k"
            override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String) = 240_000L
            override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) = Unit
        }
        val resolver = TrackResolver(PlayUrlResolver(::ok), cache, AudioDurationProber { _, _ -> 240_000L }, null, PlatformPriorityTracker())
        val result = resolver.resolve(a, AudioQuality.FLAC, auto = false)
        println("[N20] 偏好 FLAC、仅 128k 有完整缓存 -> $result")
        assertTrue(result is Resolution.Ready)
    }

    // ---------------- N21 固定随机种子的操作序列压力 ----------------

    @Test
    fun `N21 固定种子随机操作序列下始终满足播放不变量`() = runTest {
        val rnd = Random(20261219)
        val tracks = (0 until 6).map { a.copy(id = "t$it", songMid = "t$it", name = "曲$it") }
        var calls = 0
        val resolver = PlayUrlResolver { t, q ->
            calls++
            delay(rnd.nextLong(30, 300))
            if (t.id == "t3" && rnd.nextInt(3) == 0) fail() else ok(t, q)
        }
        val e = Engine()
        val p = DefaultAudioPlayerController(resolver, e, backgroundScope,
            queueManager = PlaybackQueueManager(rnd), isSmartSkipEnabled = { true }, isAutoSwitchSourceEnabled = { false })
        p.playQueue(tracks)
        val violations = mutableListOf<String>()
        repeat(160) { step ->
            runCurrent()
            if (p.state.value.queue.size < 2) p.playQueue(tracks)
            when (rnd.nextInt(8)) {
                0 -> p.skipToNext()
                1 -> p.skipToPrevious()
                2 -> p.seekTo(rnd.nextLong(0, 240_000))
                3 -> p.pause()
                4 -> p.play()
                5 -> p.setPlaybackMode(PlaybackMode.entries[rnd.nextInt(4)])
                6 -> p.insertNext(tracks[rnd.nextInt(tracks.size)])
                else -> { val q = p.state.value.queue; if (q.isNotEmpty()) p.removeFromQueue(rnd.nextInt(q.size)) }
            }
            runCurrent()
            if (rnd.nextInt(6) == 0 && p.state.value.status == PlaybackStatus.PLAYING) {
                e.raw.engineState.value = e.raw.engineState.value.copy(status = PlaybackStatus.ENDED, positionMs = 240_000)
                e.raw.ended?.invoke()
            }
            runCurrent()
            advanceTimeBy(rnd.nextLong(0, 2_000))
            runCurrent()
            val s = p.state.value
            fun bad(msg: String) { violations += "step=$step $msg state=$s engine=${e.raw.engineState.value}" }
            if (s.queue.isEmpty()) {
                if (s.currentIndex != -1 || s.currentTrack != null) bad("空队列仍有选中条目")
            } else {
                if (s.currentIndex !in s.queue.indices) bad("索引越界")
                else if (s.currentTrack?.id != s.queue[s.currentIndex].id) bad("选中歌曲与索引不一致")
                if (s.currentTrack == null) bad("有队列但没有选中歌曲")
            }
            if (s.status == PlaybackStatus.PLAYING && e.raw.engineState.value.mediaId != s.currentTrack?.id) {
                bad("引擎装载与选中歌曲不一致")
            }
            if (s.status == PlaybackStatus.ENDED && s.positionMs != 240_000L) bad("自然结束未停在末尾")
            if (calls > 2000) bad("请求次数失控")
        }
        advanceTimeBy(180_000); runCurrent()
        val final = p.state.value
        if (final.status == PlaybackStatus.LOADING) violations += "结束后仍停留在加载态 $final"
        assertTrue(violations.isEmpty(), violations.take(6).joinToString("\n"))
        println("[N21] steps=160 calls=$calls final=${final.status} loads=${e.loads.size}")
    }
}
