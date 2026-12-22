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

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackAuditTest {
    private val a = Track(id = "a", songMid = "a", name = "甲", artist = "歌手", durationMs = 240_000, platform = MusicPlatform.KW)
    private val b = a.copy(id = "b", songMid = "b", name = "乙")
    private val alternative = a.copy(id = "alt", platform = MusicPlatform.WY)
    private fun ok(track: Track, quality: AudioQuality) =
        AppResult.Success(ResolvedMusicUrl("https://mock.local/${track.id}", quality, track.platform))

    private val c = a.copy(id = "c", name = "丙")
    private fun fail() = AppResult.Failure(AppError.PlaybackError("单曲无效"))

    @Test fun `时长不符重试遇到普通失败不能绕过关闭的智能跳过`() = runTest {
        var n=0
        val p = DefaultAudioPlayerController(PlayUrlResolver {t,q -> if(t==a && ++n==2) fail() else ok(t,q)},
            RecordingEngine(),backgroundScope,durationProber=AudioDurationProber {url,_-> if(url.endsWith("/a")) 30000L else 240000L })
        p.setPlaybackMode(PlaybackMode.ORDER); p.playQueue(listOf(a,b)); runCurrent()
        assertEquals(a.id,p.state.value.currentTrack?.id)
        assertEquals(PlaybackStatus.ERROR,p.state.value.status)
    }

    @Test fun `手动换源后保留原条目`() = runTest {
        val p=DefaultAudioPlayerController(PlayUrlResolver(::ok),RecordingEngine(),backgroundScope)
        p.playTrack(a);runCurrent();p.switchTrackSource(alternative,a);runCurrent()
        assertEquals(a.id,p.captureSnapshot().queue.first().id)
    }

    @Test fun `手动来源解码失败不能被第三平台抢占`() = runTest {
        val e=RecordingEngine()
        val other=a.copy(id="other",platform=MusicPlatform.TX)
        val p=DefaultAudioPlayerController(PlayUrlResolver {t,q -> if(t.id==alternative.id && e.actions.any {it.startsWith("装载 alt")}) fail() else ok(t,q)},
            e,backgroundScope,isAutoSwitchSourceEnabled={true},
            fallbackProvider=TrackSourceFallbackProvider { if(it.id==alternative.id) listOf(other) else emptyList() })
        p.playTrack(a);runCurrent();p.switchTrackSource(alternative,a);runCurrent()
        e.engineState.value=e.engineState.value.copy(status=PlaybackStatus.ERROR,error=AppError.PlaybackError("解码失败"))
        runCurrent()
        assertFalse(e.actions.any {it.startsWith("装载 other")},e.actions.toString())
    }

    @Test fun `不能覆盖目标位置的快来源应让位给完整来源`() = runTest {
        val e=RecordingEngine()
        val p=DefaultAudioPlayerController(PlayUrlResolver {t,q-> if(t==alternative) delay(100);ok(t,q)},
            e,backgroundScope,isAutoSwitchSourceEnabled={true},fallbackProvider=TrackSourceFallbackProvider {listOf(alternative)},
            durationProber=AudioDurationProber{url,_->if(url.endsWith("/a")) 220000 else 240000})
        p.restoreSnapshot(com.xmusic.core.model.PlaybackSnapshot(listOf(a),0,230000L),true)
        advanceTimeBy(2000)
        assertEquals("装载 alt 230000 true",e.actions.lastOrNull())
    }

    @Test fun `用户点暂停后手动换源不能恢复播放`() = runTest {
        val e=RecordingEngine()
        val p=DefaultAudioPlayerController(PlayUrlResolver(::ok),e,backgroundScope)
        p.playTrack(a);runCurrent();p.pause();p.switchTrackSource(alternative,a);runCurrent()
        assertEquals("装载 alt 0 false",e.actions.last())
    }

    @Test fun `实际时长从正常变为试听仍应触发保护`() = runTest {
        val e=RecordingEngine()
        val p=DefaultAudioPlayerController(PlayUrlResolver(::ok),e,backgroundScope)
        p.playTrack(a);runCurrent()
        e.engineState.value=e.engineState.value.copy(durationMs=30000);runCurrent()
        assertTrue(e.actions.contains("暂停"),e.actions.toString())
    }

    @Test fun `候选提供方异常不影响已开始的原平台`() = runTest {
        val p=DefaultAudioPlayerController(PlayUrlResolver(::ok),RecordingEngine(),backgroundScope,
            isAutoSwitchSourceEnabled={true},fallbackProvider=TrackSourceFallbackProvider {error("模拟候选异常")})
        p.playTrack(a);runCurrent()
        assertEquals(PlaybackStatus.PLAYING,p.state.value.status)
    }

    @Test fun `网络全局失败不能遍历队列`() = runTest {
        val p=DefaultAudioPlayerController(PlayUrlResolver {_,_->AppResult.Failure(AppError.Network("无网络"))},RecordingEngine(),backgroundScope)
        p.playQueue(listOf(a,b,c));runCurrent()
        assertEquals(a.id,p.state.value.currentTrack?.id)
        assertEquals(PlaybackStatus.ERROR,p.state.value.status)
    }

    @Test fun `未知时长初查和补查耗尽分支预算时应作为L2兜底放行播放`() = runTest {
        val e=RecordingEngine()
        val p=DefaultAudioPlayerController(PlayUrlResolver(::ok),e,backgroundScope,
            isAutoSwitchSourceEnabled={true},fallbackProvider=TrackSourceFallbackProvider {emptyList()},
            durationProber=AudioDurationProber {url,_->if(url.endsWith("/a")) { delay(3500);null } else 240000 })
        p.setPlaybackMode(PlaybackMode.ORDER);p.playQueue(listOf(a,b));advanceTimeBy(20000)
        assertEquals(a.id,p.state.value.currentTrack?.id)
        assertEquals(PlaybackStatus.PLAYING,p.state.value.status)
    }

    @Test fun `无可用音源不能扣分也不能切走`() = runTest {
        val scores=PlatformPriorityTracker()
        val p=DefaultAudioPlayerController(PlayUrlResolver {_,_->AppResult.Failure(AppError.ScriptInitFailed("没有音源"))},
            RecordingEngine(),backgroundScope,platformPriorityTracker=scores,isAutoSwitchSourceEnabled={true},
            fallbackProvider=TrackSourceFallbackProvider {emptyList()})
        p.playQueue(listOf(a,b));runCurrent()
        assertEquals(0,scores.scoreOf(a.platform))
        assertEquals(a.id,p.state.value.currentTrack?.id)
        assertEquals(PlaybackStatus.ERROR,p.state.value.status)
    }

    @Test fun `无候选时原来源熔断不能导致零请求失败`() = runTest {
        val scores=PlatformPriorityTracker()
        repeat(2) { scores.recordFailure(a.platform) }
        var calls=0
        val p=DefaultAudioPlayerController(PlayUrlResolver {t,q->calls++;ok(t,q)},RecordingEngine(),backgroundScope,
            platformPriorityTracker=scores,isAutoSwitchSourceEnabled={true},fallbackProvider=TrackSourceFallbackProvider {emptyList()})
        p.playTrack(a);runCurrent()
        assertTrue(calls>0,"请求次数="+calls+"，状态="+p.state.value.status)
    }

    @Test fun `预置切歌回调迟到连续两次下一首`() = runTest {
        val e = object : AudioPlayerEngine by RecordingEngine() {
            override fun playNextInPlaylist(targetMediaId: String) = true
        }
        val p = DefaultAudioPlayerController(PlayUrlResolver(::ok), e, backgroundScope)
        p.playQueue(listOf(a,b,c)); runCurrent()
        p.skipToNext(); p.skipToNext()
        assertEquals(c.id,p.state.value.currentTrack?.id)
    }

    @Test fun `冷恢复期间明确暂停`() = runTest {
        val p = DefaultAudioPlayerController(PlayUrlResolver {t,q-> delay(100); ok(t,q)}, RecordingEngine(), backgroundScope)
        p.restoreSnapshot(com.xmusic.core.model.PlaybackSnapshot(listOf(a),0,25000L),false)
        val r = async { p.resolveSystemResume() }; runCurrent(); p.pause()
        assertEquals(null, r.await()?.track?.id)
    }

    @Test fun `晚到自然结束不得推进两次`() = runTest {
        val e=RecordingEngine()
        val p=DefaultAudioPlayerController(PlayUrlResolver(::ok),e,backgroundScope)
        p.playQueue(listOf(a,b,c));runCurrent()
        e.engineState.value=e.engineState.value.copy(mediaId=b.id)
        e.transition?.invoke(b.id,true);runCurrent()
        e.ended?.invoke();runCurrent()
        assertEquals(b.id,p.state.value.currentTrack?.id)
    }

    @Test fun `重复队列条目之间切歌不应卡在加载`() = runTest {
        val e=RecordingEngine()
        val p=DefaultAudioPlayerController(PlayUrlResolver(::ok),e,backgroundScope)
        p.playQueue(listOf(a,a));runCurrent()
        p.skipToNext();runCurrent()
        assertEquals(PlaybackStatus.PLAYING,p.state.value.status)
    }

    @Test fun `系统恢复不能和前台重复解析`() = runTest {
        var n=0
        val p=DefaultAudioPlayerController(PlayUrlResolver {t,q-> n++;delay(500);ok(t,q)},RecordingEngine(),backgroundScope)
        p.restoreSnapshot(com.xmusic.core.model.PlaybackSnapshot(listOf(a),0,25000L),false)
        val r=async{p.resolveSystemResume()};runCurrent();p.resumeCurrentTrack();runCurrent();r.await()
        assertEquals(1,n)
    }

    @Test fun `顺序首曲上一首不重播`() = runTest {
        val e=RecordingEngine()
        val p=DefaultAudioPlayerController(PlayUrlResolver(::ok),e,backgroundScope)
        p.setPlaybackMode(PlaybackMode.ORDER);p.playQueue(listOf(a,b));runCurrent()
        p.seekTo(41000L);runCurrent();p.skipToPrevious();runCurrent()
        assertEquals(41000L,p.state.value.positionMs)
    }

    @Test fun `播放恢复回执不应把请求被覆盖当作已经播放`() = runTest {
        val p=DefaultAudioPlayerController(PlayUrlResolver {t,q-> delay(500);ok(t,q)},RecordingEngine(),backgroundScope)
        p.restoreSnapshot(com.xmusic.core.model.PlaybackSnapshot(listOf(a,b),0,25000L),false)
        val old=async{p.awaitPlaybackStart {p.resumeCurrentTrack()}};runCurrent();p.skipToNext();runCurrent()
        assertFalse(old.await())
    }

    @Test fun `同一曲目切音质后旧装载的迟到进度不能覆盖新定位`() = runTest {
        val e=RecordingEngine()
        val p=DefaultAudioPlayerController(PlayUrlResolver(::ok),e,backgroundScope)
        p.playTrack(a);runCurrent();p.seekTo(115000);runCurrent()
        val old=e.engineState.value
        p.setPreferredQuality(AudioQuality.FLAC);runCurrent()
        p.seekTo(42000);runCurrent();e.engineState.value=old;runCurrent()
        assertEquals(42000L,p.state.value.positionMs)
    }

    @Test fun `迟到的系统恢复结果不应计分`() = runTest {
        val scores=PlatformPriorityTracker()
        val p=DefaultAudioPlayerController(PlayUrlResolver {t,q->delay(300);ok(t,q)},RecordingEngine(),backgroundScope,
            isAutoSwitchSourceEnabled={true},fallbackProvider=TrackSourceFallbackProvider {emptyList()},platformPriorityTracker=scores)
        p.restoreSnapshot(com.xmusic.core.model.PlaybackSnapshot(listOf(a),0,25000L),false)
        val r=async{p.resolveSystemResume()};runCurrent();p.clearQueue();r.await()
        assertEquals(0,scores.scoreOf(a.platform))
    }

    @Test fun `准备同曲快照时暂停后可重新起播`() = runTest {
        val e=RecordingEngine()
        val p=DefaultAudioPlayerController(PlayUrlResolver(::ok),e,backgroundScope)
        p.playTrack(a);runCurrent();p.pause();runCurrent();p.resumeCurrentTrack();runCurrent()
        assertEquals(PlaybackStatus.PLAYING,p.state.value.status)
    }

    @Test fun `预置自然切入后正在播放时手动上一首从历史返回`() = runTest {
        val e=RecordingEngine()
        val p=DefaultAudioPlayerController(PlayUrlResolver(::ok),e,backgroundScope)
        p.setPlaybackMode(PlaybackMode.SHUFFLE);p.playQueue(listOf(a,b));runCurrent()
        val planned=e.appended.first()
        e.engineState.value=e.engineState.value.copy(mediaId=planned.id)
        e.transition?.invoke(planned.id,true);runCurrent();p.skipToPrevious();runCurrent()
        assertEquals(a.id,p.state.value.currentTrack?.id)
    }

    @Test fun `随机模式手动上一首命中失败条目后仍自动跳过恢复播放`() = runTest {
        val e=RecordingEngine()
        val p=DefaultAudioPlayerController(PlayUrlResolver {t,q->if(t==b) fail() else ok(t,q)},e,backgroundScope)
        p.setPlaybackMode(PlaybackMode.SHUFFLE);p.playQueue(listOf(a,b));runCurrent()
        p.skipToNext();runCurrent();assertEquals(a.id,p.state.value.currentTrack?.id)
        p.skipToPrevious();runCurrent()
        assertEquals(a.id,p.state.value.currentTrack?.id,"失败曲目应被自动跳过并恢复播放有效曲目")
        assertEquals(PlaybackStatus.PLAYING,p.state.value.status)
    }

    @Test fun `未决查找时启用自动换源`() = runTest {
        val flags=MutableStateFlow(com.xmusic.core.model.PlaybackPreferences(autoSwitchSource=false))
        val e=RecordingEngine()
        val p=DefaultAudioPlayerController(PlayUrlResolver {t,q-> if(t==a) delay(4000);ok(t,q)},e,backgroundScope,
            pluginSettings=flags,isAutoSwitchSourceEnabled={flags.value.autoSwitchSource},fallbackProvider=TrackSourceFallbackProvider {listOf(alternative)})
        p.playTrack(a);runCurrent();flags.value=flags.value.copy(autoSwitchSource=true);advanceTimeBy(500)
        assertEquals(alternative.id,e.engineState.value.mediaId)
    }

    @Test fun `引擎追加失败也必须在关闭插件时撤销替代资源`() = runTest {
        val flags=MutableStateFlow(com.xmusic.core.model.PlaybackPreferences(autoSwitchSource=true))
        val raw=RecordingEngine()
        val e=object:AudioPlayerEngine by raw{
            override fun appendToPlaylist(track:Track,resolvedUrl:ResolvedMusicUrl)=false
        }
        val p=DefaultAudioPlayerController(PlayUrlResolver {t,q-> if(t==b) fail() else ok(t,q)},e,backgroundScope,
            pluginSettings=flags,isAutoSwitchSourceEnabled={flags.value.autoSwitchSource},
            fallbackProvider=TrackSourceFallbackProvider {if(it==b) listOf(alternative.copy(name=b.name)) else emptyList()})
        p.setPlaybackMode(PlaybackMode.ORDER);p.playQueue(listOf(a,b));runCurrent()
        flags.value=flags.value.copy(autoSwitchSource=false);runCurrent()
        p.skipToNext();runCurrent()
        assertFalse(raw.actions.any {it.startsWith("装载 alt")},raw.actions.toString())
    }

    @Test fun `单曲循环只有一首也复用已查到的资源`() = runTest {
        var calls=0
        val e=RecordingEngine()
        val p=DefaultAudioPlayerController(PlayUrlResolver {t,q->calls++;ok(t,q)},e,backgroundScope)
        p.setPlaybackMode(PlaybackMode.REPEAT_ONE);p.playTrack(a);runCurrent();e.ended?.invoke();runCurrent()
        assertEquals(1,calls)
    }

    @Test fun `自动换源关闭再开启且无调度间隔也应作废旧候选`() = runTest {
        val flags=MutableStateFlow(com.xmusic.core.model.PlaybackPreferences(autoSwitchSource=true))
        val e=RecordingEngine()
        val p=DefaultAudioPlayerController(PlayUrlResolver {t,q-> delay(if(t==a) 4000 else 300);ok(t,q)},e,backgroundScope,
            pluginSettings=flags,isAutoSwitchSourceEnabled={flags.value.autoSwitchSource},
            fallbackProvider=TrackSourceFallbackProvider {listOf(alternative)})
        p.playTrack(a);advanceTimeBy(2500);runCurrent()
        flags.value=flags.value.copy(autoSwitchSource=false);flags.value=flags.value.copy(autoSwitchSource=true)
        advanceTimeBy(500)
        assertFalse(e.actions.any {it.startsWith("装载 alt")},e.actions.toString())
    }

    @Test fun `预置确认失败后前台复用原来源不重复计分`() = runTest {
        val scores=PlatformPriorityTracker()
        val e=object:AudioPlayerEngine by RecordingEngine(){
            override fun appendToPlaylist(track:Track,resolvedUrl:ResolvedMusicUrl)=false
        }
        val p=DefaultAudioPlayerController(PlayUrlResolver(::ok),e,backgroundScope,platformPriorityTracker=scores,
            isAutoSwitchSourceEnabled={true},fallbackProvider=TrackSourceFallbackProvider {emptyList()})
        p.setPlaybackMode(PlaybackMode.ORDER);p.playQueue(listOf(a,b));runCurrent()
        p.skipToNext();runCurrent();assertEquals(2,scores.scoreOf(a.platform))
    }

    @Test
    fun `预置定位缺失回调时接管原目标并保留暂停意图`() = runTest {
        val sink = RecordingEngine()
        val engine = object : AudioPlayerEngine by sink {
            override fun playNextInPlaylist(targetMediaId: String) = true
        }
        val player = DefaultAudioPlayerController(PlayUrlResolver(::ok), engine, backgroundScope)
        player.playQueue(listOf(a, b))
        runCurrent()
        player.skipToNext()
        player.pause()
        advanceTimeBy(1_501L)
        runCurrent()
        assertEquals(b, player.state.value.currentTrack)
        assertEquals(PlaybackStatus.PAUSED, player.state.value.status)
        assertTrue("装载 b 0 false" in sink.actions)
    }

    @Test
    fun `恢复链接已返回但系统未装载时暂停撤回交付权`() = runTest {
        val player = DefaultAudioPlayerController(PlayUrlResolver(::ok), RecordingEngine(), backgroundScope)
        player.restoreSnapshot(com.xmusic.core.model.PlaybackSnapshot(listOf(a), 0, 25_000L), false)
        val pending = requireNotNull(player.resolveSystemResume())
        assertFalse(player.ownsResource(a.id))
        player.pause()
        assertFalse(pending.accept())
        assertEquals(PlaybackStatus.PAUSED, player.state.value.status)
        assertEquals(25_000L, player.state.value.positionMs)
    }

    @Test
    fun `交付超时允许重试且只有最新系统请求可确认一次`() = runTest {
        val player = DefaultAudioPlayerController(PlayUrlResolver(::ok), RecordingEngine(), backgroundScope)
        player.restoreSnapshot(com.xmusic.core.model.PlaybackSnapshot(listOf(a), 0, 25_000L), false)
        val stale = requireNotNull(player.resolveSystemResume())
        advanceTimeBy(PLAYBACK_START_TIMEOUT_MS + 1)
        assertEquals(PlaybackStatus.PAUSED, player.state.value.status)
        val fresh = requireNotNull(player.resolveSystemResume())
        assertFalse(stale.accept())
        assertTrue(fresh.accept())
        assertFalse(fresh.accept())
        assertTrue(player.ownsResource(a.id))
    }

    @Test
    fun `自然结束保留末尾且冷恢复和主动重播都从零开始`() = runTest {
        val engine = RecordingEngine()
        val player = DefaultAudioPlayerController(PlayUrlResolver(::ok), engine, backgroundScope)
        player.setPlaybackMode(PlaybackMode.ORDER)
        player.playTrack(a)
        runCurrent()
        engine.ended?.invoke()
        engine.pause()
        runCurrent()
        val end = player.captureSnapshot()
        assertTrue(end.ended)
        assertEquals(a.durationMs, end.positionMs)
        player.restoreSnapshot(end, false)
        val request = requireNotNull(player.resolveSystemResume())
        assertEquals(0L, request.positionMs)
        request.reject()
        assertEquals(end, player.captureSnapshot())
        player.resumeCurrentTrack()
        runCurrent()
        assertEquals(0L, player.state.value.positionMs)
        assertEquals(PlaybackStatus.PLAYING, player.state.value.status)
    }

    @Test
    fun `撤销多个预置后睡眠停止仍能拦住第一项且不误判同曲通知`() = runTest {
        val sink = RecordingEngine()
        val engine = object : AudioPlayerEngine by sink {
            override val appendedInstance get() = 2L + sink.appended.size
        }
        val player = DefaultAudioPlayerController(PlayUrlResolver(::ok), engine, backgroundScope)
        player.setPlaybackMode(PlaybackMode.REPEAT_ONE)
        player.playQueue(listOf(a, b))
        runCurrent()
        player.setPlaybackMode(PlaybackMode.REPEAT_ALL)
        runCurrent()
        player.setStopAfterCurrent(true)
        sink.transition?.invoke(a.id, true)
        assertEquals(PlaybackStatus.PLAYING, player.state.value.status)
        sink.engineState.value = sink.engineState.value.copy(instance = 3L, positionMs = 0L)
        sink.transition?.invoke(a.id, true)
        runCurrent()
        assertEquals(PlaybackStatus.ENDED, player.state.value.status)
        assertEquals(a.durationMs, player.state.value.positionMs)
    }

    @Test
    fun `脚本版本变化后迟到的系统链接不能交付`() = runTest {
        var generation = 1L
        val player = DefaultAudioPlayerController(PlayUrlResolver(::ok), RecordingEngine(), backgroundScope,
            scriptGeneration = { generation })
        player.restoreSnapshot(com.xmusic.core.model.PlaybackSnapshot(listOf(a), 0, 35_000L), false)
        val old = requireNotNull(player.resolveSystemResume())
        generation++
        assertFalse(old.accept())
        assertFalse(player.ownsResource(a.id))
        assertEquals(35_000L, player.state.value.positionMs)
    }

    @Test
    fun `缓存探测未返回也要在预算内回退且保留文件`() = runTest {
        val cache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes() = 0L
            override fun getMaxCacheSizeBytes() = 0L
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
            override suspend fun clearCache() = Unit
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String) = true
            override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String): Long {
                delay(60_000L)
                return 240_000L
            }
            override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) {
                throw AssertionError("未知时长不得删除缓存")
            }
        }
        val sink = RecordingEngine()
        val player = DefaultAudioPlayerController(PlayUrlResolver(::ok), sink, backgroundScope, audioCacheManager = cache)
        player.playTrack(a)
        advanceTimeBy(2_001L)
        assertEquals(PlaybackStatus.PLAYING, player.state.value.status)
        assertEquals(listOf("装载 a 0 true"), sink.actions)
    }
}
