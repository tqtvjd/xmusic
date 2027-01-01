package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackSnapshot
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultAudioPlayerControllerTest {

    private class FakeAudioPlayerEngine : AudioPlayerEngine {
        private val _engineState = MutableStateFlow(PlayerEngineState())
        override val engineState: StateFlow<PlayerEngineState> = _engineState.asStateFlow()

        private var onEnded: (() -> Unit)? = null
        private var onReconnected: (() -> Unit)? = null
        private var onMediaItemChanged: ((String, Boolean) -> Unit)? = null
        val preparedTracks = mutableListOf<Pair<Track, ResolvedMusicUrl>>()
        val preparedCachedTracks = mutableListOf<Pair<Track, AudioQuality>>()
        val preparedStartPositions = mutableListOf<Long>()
        val appendedTracks = mutableListOf<Pair<Track, ResolvedMusicUrl>>()
        val appendedCachedTracks = mutableListOf<Pair<Track, AudioQuality>>()
        val updatedMetadataTracks = mutableListOf<Track>()
        private val playlist = mutableListOf<Track>()
        var playNextInPlaylistCalls = 0

        override fun updateTrackMetadata(track: Track) {
            updatedMetadataTracks.add(track)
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
            preparedTracks.add(track to resolvedUrl)
            reportPrepared(track, startPositionMs, playWhenReady)
        }

        override fun prepareCachedAndPlay(
            track: Track,
            quality: AudioQuality,
            startPositionMs: Long,
            playWhenReady: Boolean
        ): Boolean {
            preparedCachedTracks.add(track to quality)
            reportPrepared(track, startPositionMs, playWhenReady)
            return true
        }

        var reportedDurationOverride: ((Track) -> Long)? = null

        private fun reportPrepared(track: Track, startPositionMs: Long, playWhenReady: Boolean) {
            preparedStartPositions.add(startPositionMs)
            _engineState.value = PlayerEngineState(
                status = if (playWhenReady) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                positionMs = startPositionMs,
                durationMs = reportedDurationOverride?.invoke(track) ?: track.durationMs,
                mediaId = track.id
            )
        }

        override fun play() {
            _engineState.value = _engineState.value.copy(status = PlaybackStatus.PLAYING)
        }

        override fun pause() {
            _engineState.value = _engineState.value.copy(status = PlaybackStatus.PAUSED)
        }

        override fun seekTo(positionMs: Long) {
            _engineState.value = _engineState.value.copy(positionMs = positionMs)
        }

        override fun clearUpcoming() {
            playlist.clear()
            appendedTracks.clear()
        }

        override fun stop() {
            _engineState.value = PlayerEngineState(status = PlaybackStatus.IDLE)
        }

        override fun release() = Unit

        override fun appendToPlaylist(track: Track, resolvedUrl: ResolvedMusicUrl): Boolean {
            appendedTracks.add(track to resolvedUrl)
            playlist.add(track)
            return true
        }

        override fun appendCachedToPlaylist(track: Track, quality: AudioQuality): Boolean {
            appendedCachedTracks.add(track to quality)
            playlist.add(track)
            return true
        }

        override fun playNextInPlaylist(targetMediaId: String): Boolean {
            playNextInPlaylistCalls++
            if (playlist.firstOrNull()?.id != targetMediaId) return false
            val next = playlist.removeFirstOrNull() ?: return false
            reportPrepared(next, 0L, true)
            onMediaItemChanged?.invoke(next.id, false)
            return true
        }

        override fun setOnMediaItemChangedListener(listener: (mediaId: String, naturallyEnded: Boolean) -> Unit) {
            onMediaItemChanged = listener
        }

        fun repeatCurrentCallback(naturallyEnded: Boolean) {
            onMediaItemChanged?.invoke(checkNotNull(_engineState.value.mediaId), naturallyEnded)
        }

        /** 模拟播放器自动播完当前项并切到预置项（与真实引擎一致先同步当前 mediaId 再回调切项）。 */
        fun simulateMediaItemChanged(mediaId: String, positionMs: Long = 0L) {
            playlist.removeAll { it.id == mediaId }
            _engineState.value = _engineState.value.copy(mediaId = mediaId, positionMs = positionMs)
            onMediaItemChanged?.invoke(mediaId, true)
        }

        override fun setOnTrackEndedListener(listener: () -> Unit) {
            onEnded = listener
        }

        override fun setOnSessionReconnectedListener(listener: () -> Unit) {
            onReconnected = listener
        }

        val hasSessionReconnectedListener: Boolean
            get() = onReconnected != null

        fun simulateTrackEnded() {
            _engineState.value = _engineState.value.copy(status = PlaybackStatus.ENDED)
            onEnded?.invoke()
        }

        fun simulateSessionReconnected() {
            onReconnected?.invoke()
        }

        fun simulateSystemResume(track: Track, positionMs: Long) {
            _engineState.value = PlayerEngineState(
                status = PlaybackStatus.PLAYING,
                positionMs = positionMs,
                durationMs = track.durationMs
            )
        }

        fun simulateStartError() {
            _engineState.value = PlayerEngineState(
                status = PlaybackStatus.ERROR,
                error = AppError.ScriptExecutionFailed("合成媒体准备失败")
            )
        }
    }

    private class RecordingRandom(private val delegate: Random = Random(1)) : Random() {
        val events = mutableListOf<String>()
        override fun nextBits(bitCount: Int): Int {
            events += "random"
            return delegate.nextBits(bitCount)
        }
    }

    private class FakeAudioCacheManager(
        private val hasCompleteAudio: suspend (String, String, String) -> Boolean
    ) : AudioCacheManager {
        override suspend fun getCacheSizeBytes() = 0L
        override fun getMaxCacheSizeBytes() = 0L
        override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
        override suspend fun clearCache() = Unit
        override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String) = 200_000L
        override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String) =
            hasCompleteAudio(trackId, platformId, qualityKey)
    }

    @Test
    fun `切到单曲循环会替换已预置的下一首且手动切歌仍然前进`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { song, quality ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}", quality, song.platform))
        }
        val songs = listOf(track("1"), track("2"))
        controller.playQueue(songs)
        runCurrent()
        assertEquals(songs.last(), engine.appendedTracks.single().first)
        controller.cyclePlaybackMode()
        runCurrent()
        assertEquals(PlaybackMode.REPEAT_ONE, controller.captureSnapshot().playbackMode)
        assertEquals(songs.first(), engine.appendedTracks.single().first)
        controller.skipToNext()
        runCurrent()
        assertEquals(songs.last(), controller.state.value.currentTrack)
    }

    @Test
    fun `取消恢复后旧解析不能起播且保留断点供下一次播放`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val pending = CompletableDeferred<Unit>()
        val controller = createController(engine) { song, quality ->
            pending.await()
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}", quality, song.platform))
        }
        controller.restoreSnapshot(PlaybackSnapshot(listOf(track("1")), 0, 38_000), false)
        controller.togglePlayPause()
        runCurrent()
        val old = controller.requestId
        controller.cancelPendingPlayback()
        pending.complete(Unit)
        runCurrent()
        assertTrue(controller.requestId != old)
        assertTrue(engine.preparedTracks.isEmpty())
        assertEquals(PlaybackStatus.PAUSED, controller.state.value.status)
        controller.togglePlayPause()
        runCurrent()
        assertEquals(38_000L, engine.preparedStartPositions.single())
    }

    @Test
    fun `恢复期间删空队列后新加入的曲目不沿用旧断点`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val firstPending = CompletableDeferred<Unit>()
        val secondPending = CompletableDeferred<Unit>()
        val controller = createController(engine) { song, quality ->
            if (song == track("1")) firstPending.await() else secondPending.await()
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}", quality, song.platform))
        }
        controller.restoreSnapshot(PlaybackSnapshot(listOf(track("1")), 0, 38_000), false)
        controller.resumeCurrentTrack()
        runCurrent()
        assertEquals(38_000L, controller.state.value.positionMs)

        controller.removeFromQueue(0)
        controller.addToQueue(track("2"))
        controller.resumeCurrentTrack()
        runCurrent()
        assertEquals(PlaybackStatus.LOADING, controller.state.value.status)
        assertEquals(0L, controller.state.value.positionMs)

        secondPending.complete(Unit)
        runCurrent()
        assertEquals(track("2"), engine.preparedTracks.single().first)
        assertEquals(0L, engine.preparedStartPositions.single())
        assertEquals(0L, controller.state.value.positionMs)
    }

    @Test
    fun `解析挂起超时与异常均结束加载且不切走原曲`() = runTest {
        val engine = FakeAudioPlayerEngine()
        var attempts = 0
        val controller = createController(engine) { _, _ ->
            if (attempts++ == 0) delay(60_000)
            error("模拟解析异常")
        }
        val snapshot = PlaybackSnapshot(listOf(track("1"), track("2")), 1, 38_000)
        controller.restoreSnapshot(snapshot, false)
        controller.togglePlayPause()
        runCurrent()
        advanceTimeBy(25_001)
        runCurrent()
        assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
        controller.togglePlayPause()
        runCurrent()
        assertEquals(4, attempts)
        assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
        assertEquals(snapshot, controller.captureSnapshot())
    }

    @Test
    fun `恢复总时限包含音源初始化且超时会取消尚未完成的解析`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { song, quality ->
            delay(10_000) // 模拟初始化
            delay(20_000) // 模拟直链解析
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}", quality, song.platform))
        }
        val snapshot = PlaybackSnapshot(listOf(track("1")), 0, 38_000)
        controller.restoreSnapshot(snapshot, false)
        val result = async {
            controller.awaitPlaybackStart(controller::togglePlayPause)
        }
        advanceTimeBy(25_001)
        runCurrent()
        assertEquals(false, result.await())
        assertEquals(PlaybackStatus.PAUSED, controller.state.value.status)
        advanceTimeBy(10_000)
        assertTrue(engine.preparedTracks.isEmpty())
        assertEquals(snapshot, controller.captureSnapshot())
    }

    @Test
    fun `旧恢复任务结束时不会取消新曲目的解析`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { song, quality ->
            delay(if (song == track("1")) 30_000 else 10_000)
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}", quality, song.platform))
        }
        controller.restoreSnapshot(PlaybackSnapshot(listOf(track("1"), track("2")), 0, 38_000), false)
        val old = async {
            controller.awaitPlaybackStart(controller::togglePlayPause)
        }
        // 在首路解析截止时间前切换，让旧回执在新任务期间完成。
        advanceTimeBy(14_000)
        controller.skipToNext()
        runCurrent()
        advanceTimeBy(10_001)
        runCurrent()
        assertEquals(false, old.await())
        assertEquals(track("2"), engine.preparedTracks.single().first)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `会话消失时清除旧播放状态并允许重新准备`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { song, quality ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}", quality, song.platform))
        }
        controller.playQueue(listOf(track("1")))
        runCurrent()
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        controller.reconcileSession(PlaybackSessionSnapshot(null, 0, false, false), false)
        assertEquals(PlaybackStatus.PAUSED, controller.state.value.status)
        controller.resumeCurrentTrack()
        runCurrent()
        assertEquals(2, engine.preparedTracks.size)
    }

    @Test
    fun `冷启动接管真实会话的曲目且不重复解析`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { _, _ -> error("不应解析") }
        controller.restoreSnapshot(PlaybackSnapshot(listOf(track("1"), track("2")), 0, 38000L), false)
        controller.reconcileSession(PlaybackSessionSnapshot(track("2").id, 17000, true, false), true)
        assertEquals(1, controller.state.value.currentIndex)
        controller.resumeCurrentTrack()
        runCurrent()
        assertTrue(engine.preparedTracks.isEmpty())
    }

    @Test
    fun 手动点选队列歌单与搜索结果均接管在途预取() = runTest {
        for (entry in listOf("队列", "歌单", "搜索", "下一首", "上一首")) {
            val engine = FakeAudioPlayerEngine()
            val gate = CompletableDeferred<Unit>()
            val first = track("1")
            val next = track("2")
            val updated = next.copy(coverUrl = "https://mock.local/new.jpg")
            val tail = track("3")
            var calls = 0
            val controller = createController(engine) { song, quality ->
                if (song.id == next.id) {
                    calls++
                    gate.await()
                }
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}", quality, song.platform))
            }
            controller.playQueue(if (entry == "上一首") listOf(first, next) else listOf(first, next, tail))
            runCurrent()
            assertEquals(1, calls, entry)
            when (entry) {
                "队列" -> controller.playQueue(controller.state.value.queue, 1)
                "歌单" -> controller.playTrack(updated, listOf(updated, tail))
                "搜索" -> controller.playTrackInQueue(updated)
                "上一首" -> controller.skipToPrevious()
                else -> controller.skipToNext()
            }
            runCurrent()
            assertEquals(1, calls, entry)
            controller.pause()
            runCurrent()
            gate.complete(Unit)
            runCurrent()
            assertEquals(1, calls, entry)
            assertEquals(next.id, engine.preparedTracks.last().first.id)
            assertEquals(PlaybackStatus.PAUSED, controller.state.value.status)
            if (entry == "歌单" || entry == "搜索") {
                assertEquals(updated.coverUrl, engine.preparedTracks.last().first.coverUrl)
            }
            if (entry == "歌单") assertEquals(listOf(updated, tail), controller.state.value.queue)
            controller.release()
            runCurrent()
        }
    }

    @Test
    fun 接管后再次切歌不会被迟到结果抢回播放() = runTest {
        val engine = FakeAudioPlayerEngine()
        val gate = CompletableDeferred<Unit>()
        val songs = listOf(track("1"), track("2"), track("3"))
        var calls = 0
        val controller = createController(engine) { song, quality ->
            if (song == songs[1]) {
                calls++
                gate.await()
            }
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}", quality, song.platform))
        }
        controller.playQueue(songs)
        runCurrent()
        controller.playQueue(controller.state.value.queue, 1)
        runCurrent()
        assertEquals(1, calls)
        controller.playQueue(controller.state.value.queue, 2)
        runCurrent()
        gate.complete(Unit)
        runCurrent()
        assertEquals(songs[2], controller.state.value.currentTrack)
        assertEquals(listOf(songs[0], songs[2]), engine.preparedTracks.map { it.first })
        controller.release()
        runCurrent()
    }

    @Test
    fun 同队列点选就绪项直接切入预置窗口不再装载() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { song, quality ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}", quality, song.platform))
        }
        val songs = listOf(track("1"), track("2"), track("3"))
        controller.playQueue(songs)
        runCurrent()
        controller.playQueue(controller.state.value.queue, 1)
        runCurrent()
        assertEquals(1, engine.playNextInPlaylistCalls)
        assertEquals(1, engine.preparedTracks.size)
        assertEquals(songs[1], controller.state.value.currentTrack)
        assertEquals(1, controller.state.value.currentIndex)
    }

    @Test
    fun 重建队列只复用仍然有效且音频身份一致的预取() = runTest {
        for (scenario in listOf("有效", "换脚本", "换平台", "换音频", "换音质")) {
            val engine = FakeAudioPlayerEngine()
            val original = track("2")
            var generation = 1L
            var calls = 0
            val controller = createController(engine, scriptGeneration = { generation }) { song, quality ->
                if (song.id == original.id) calls++
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}/$calls", quality, song.platform))
            }
            controller.playQueue(listOf(track("1"), original))
            runCurrent()
            assertEquals(1, calls)
            val target = when (scenario) {
                "换平台" -> original.copy(platform = MusicPlatform.WY)
                "换音频" -> original.copy(songMid = "其他版本")
                else -> original
            }
            if (scenario == "换脚本") generation++
            if (scenario == "换音质") controller.setPreferredQuality(AudioQuality.HIGH_320K)
            controller.playQueue(listOf(target, track("3")))
            runCurrent()
            assertEquals(if (scenario == "有效") 1 else 2, calls, scenario)
            assertEquals(target, controller.state.value.currentTrack, scenario)
            controller.release()
            runCurrent()
        }
    }

    private fun track(id: String) = Track(
        id = "kw_$id",
        songMid = id,
        name = "测试歌曲 $id",
        artist = "歌手 $id",
        durationMs = 200_000L,
        platform = MusicPlatform.KW
    )

    private fun TestScope.createController(
        engine: FakeAudioPlayerEngine,
        onSaveSnapshot: ((PlaybackSnapshot) -> Unit)? = null,
        audioCacheManager: AudioCacheManager? = null,
        queueManager: PlaybackQueueManager = PlaybackQueueManager(),
        scriptGeneration: () -> Long? = { null },
        resolver: PlayUrlResolver
    ): DefaultAudioPlayerController {
        return DefaultAudioPlayerController(
            urlResolver = resolver,
            engine = engine,
            scope = backgroundScope,
            queueManager = queueManager,
            audioCacheManager = audioCacheManager,
            onSaveSnapshot = onSaveSnapshot,
            scriptGeneration = scriptGeneration
        )
    }

    @Test
    fun `通知短暂停直接恢复而半小时后首次续播重新解析并保留断点`() = runTest {
        val engine = FakeAudioPlayerEngine()
        var now = 0L
        var calls = 0
        val invalidated = mutableListOf<Track>()
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { song, quality ->
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${++calls}", quality, song.platform))
            },
            engine = engine,
            scope = backgroundScope,
            monotonicTimeMs = { now },
            invalidateUrl = { invalidated.add(it) }
        )
        val song = track("1")
        controller.playQueue(listOf(song))
        runCurrent()
        engine.pause()
        runCurrent()
        now += 60_000
        controller.resumeCurrentTrack()
        runCurrent()
        assertEquals(1, engine.preparedTracks.size)
        assertTrue(invalidated.isEmpty())

        engine.seekTo(38_000)
        engine.pause()
        runCurrent()
        now += 1_800_000
        controller.resumeCurrentTrack()
        runCurrent()
        assertEquals(listOf(song), invalidated)
        assertEquals(2, calls)
        assertEquals(38_000L, engine.preparedStartPositions.last())
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `本地缓存暂停半小时仍直接续播`() = runTest {
        val engine = FakeAudioPlayerEngine()
        var now = 0L
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { _, _ -> error("完整缓存不应请求在线地址") },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = FakeAudioCacheManager { _, _, _ -> true },
            monotonicTimeMs = { now }
        )
        controller.playQueue(listOf(track("1")))
        runCurrent()
        controller.pause()
        runCurrent()
        now += 1_800_000
        controller.resumeCurrentTrack()
        runCurrent()
        assertEquals(1, engine.preparedCachedTracks.size)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `长暂停重新解析失败保留断点并允许再次续播`() = runTest {
        val engine = FakeAudioPlayerEngine()
        var now = 0L
        var fail = false
        val controller = DefaultAudioPlayerController(
            urlResolver = PlayUrlResolver { song, quality ->
                if (fail) AppResult.Failure(AppError.ScriptExecutionFailed("合成解析失败"))
                else AppResult.Success(ResolvedMusicUrl("https://mock.local/1", quality, song.platform))
            },
            engine = engine,
            scope = backgroundScope,
            monotonicTimeMs = { now }
        )
        val song = track("1")
        controller.playQueue(listOf(song))
        runCurrent()
        engine.seekTo(38_000)
        controller.pause()
        runCurrent()
        now += 900_000
        fail = true
        controller.play()
        runCurrent()
        assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
        assertEquals(song, controller.state.value.currentTrack)
        assertEquals(38_000L, controller.state.value.positionMs)
        fail = false
        controller.resumeCurrentTrack()
        runCurrent()
        assertEquals(38_000L, engine.preparedStartPositions.last())
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `点击播放成功解析直链并进入 PLAYING 状态`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { t, q ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${t.songMid}.mp3", q, t.platform))
        }
        val t1 = track("1")

        controller.playTrack(t1)
        runCurrent()

        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(t1, controller.state.value.currentTrack)
        assertEquals(1, engine.preparedTracks.size)

        controller.togglePlayPause()
        runCurrent()
        assertEquals(PlaybackStatus.PAUSED, controller.state.value.status)

        controller.seekTo(45_000L)
        runCurrent()
        assertEquals(45_000L, controller.state.value.positionMs)

        controller.togglePlayPause()
        runCurrent()
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `播放服务重连后重新解析并恢复当前曲目`() = runTest {
        val engine = FakeAudioPlayerEngine()
        var resolveCount = 0
        val controller = createController(engine) { t, q ->
            resolveCount++
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${t.songMid}.mp3", q, t.platform))
        }
        val t1 = track("1")

        controller.playTrack(t1)
        runCurrent()
        assertEquals(1, resolveCount)
        assertTrue(engine.hasSessionReconnectedListener)

        engine.simulateSessionReconnected()
        runCurrent()

        assertEquals(2, resolveCount)
        assertEquals(t1, controller.state.value.currentTrack)
    }

    @Test
    fun `直链解析失败时进入 ERROR 状态并携带错误信息`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { _, _ ->
            AppResult.Failure(AppError.ScriptExecutionFailed("音源解析失败"))
        }

        controller.playTrack(track("1"))
        runCurrent()

        assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
        assertIs<AppError.ScriptExecutionFailed>(controller.state.value.error)
        assertEquals(0, engine.preparedTracks.size)
    }

    @Test
    fun `无可用音源时仅用指定曲目与平台的完整音质缓存续播`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val song = track("1")
        val cache = FakeAudioCacheManager { id, platform, quality ->
            id == song.id && platform == song.platform.id && quality == AudioQuality.FLAC.lxKey
        }
        val controller = createController(engine, audioCacheManager = cache) { _, _ ->
            AppResult.Failure(AppError.ScriptInitFailed("无可用音源"))
        }
        controller.restoreSnapshot(
            PlaybackSnapshot(
                queue = listOf(song),
                currentIndex = 0,
                positionMs = 32_000L,
                playbackMode = PlaybackMode.ORDER
            ),
            autoPlay = true
        )
        runCurrent()

        assertEquals(listOf(song to AudioQuality.FLAC), engine.preparedCachedTracks)
        assertEquals(emptyList(), engine.preparedTracks)
        assertEquals(32_000L, controller.state.value.positionMs)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)

        engine.simulateTrackEnded()
        runCurrent()
        assertEquals(PlaybackStatus.ENDED, controller.state.value.status)
    }

    @Test
    fun `解析失败且所有音质均无完整缓存时保留原错误`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val cache = FakeAudioCacheManager { _, _, _ -> false }
        val error = AppError.Network("本地测试网络不可用")
        val controller = createController(engine, audioCacheManager = cache) { _, _ ->
            AppResult.Failure(error)
        }

        controller.playTrack(track("1"))
        runCurrent()

        assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
        assertEquals(error, controller.state.value.error)
        assertEquals(emptyList(), engine.preparedTracks)
        assertEquals(emptyList(), engine.preparedCachedTracks)
    }

    @Test
    fun `查询缓存期间切歌不会播放旧曲或结束新曲的解析状态`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val first = track("1")
        val second = track("2")
        val pendingCacheQuery = CompletableDeferred<Boolean>()
        val pendingSecondResolve = CompletableDeferred<Unit>()
        val cache = FakeAudioCacheManager { id, _, _ ->
            id == first.id && pendingCacheQuery.await()
        }
        val controller = createController(engine, audioCacheManager = cache) { song, quality ->
            if (song.id == first.id) {
                AppResult.Failure(AppError.Network("本地测试网络不可用"))
            } else {
                pendingSecondResolve.await()
                AppResult.Success(ResolvedMusicUrl("https://mock.local/2.mp3", quality, song.platform))
            }
        }

        controller.playTrack(first)
        runCurrent()
        controller.playTrack(second)
        pendingCacheQuery.complete(true)
        runCurrent()
        engine.pause()
        runCurrent()

        assertEquals(PlaybackStatus.LOADING, controller.state.value.status)
        assertEquals(emptyList(), engine.preparedCachedTracks)

        pendingSecondResolve.complete(Unit)
        runCurrent()
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(second, engine.preparedTracks.single().first)
    }

    @Test
    fun `快速连续切歌时取消旧解析任务避免竞态覆盖`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { t, q ->
            if (t.songMid == "1") delay(500L) else delay(100L)
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${t.songMid}.mp3", q, t.platform))
        }
        val t1 = track("1")
        val t2 = track("2")

        controller.playQueue(listOf(t1, t2), startIndex = 0)
        runCurrent()
        assertEquals(PlaybackStatus.LOADING, controller.state.value.status)

        controller.skipToNext()
        advanceTimeBy(600L)
        runCurrent()

        assertEquals(t2, controller.state.value.currentTrack)
        assertEquals(1, engine.preparedTracks.size)
        assertEquals("2", engine.preparedTracks.first().first.songMid)
    }

    @Test
    fun `自动播完按播放模式流转并在切换音质时重新解析`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { t, q ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${t.songMid}_${q.lxKey}.mp3", q, t.platform))
        }
        val t1 = track("1")
        val t2 = track("2")

        controller.playQueue(listOf(t1, t2), startIndex = 0)
        runCurrent()

        // 列表循环下，第 1 首播完自动切到第 2 首
        engine.simulateTrackEnded()
        runCurrent()
        assertEquals(t2, controller.state.value.currentTrack)

        // 切为单曲循环，播完继续播第 2 首
        controller.setPlaybackMode(PlaybackMode.REPEAT_ONE)
        engine.simulateTrackEnded()
        runCurrent()
        assertEquals(t2, controller.state.value.currentTrack)
        assertEquals(3, engine.preparedTracks.size)

        // 切换音质触发重新解析
        controller.setPreferredQuality(AudioQuality.FLAC)
        runCurrent()
        assertEquals(4, engine.preparedTracks.size)
        assertEquals(AudioQuality.FLAC, engine.preparedTracks.last().second.quality)

        // 切为顺序播放，第 2 首播完停在 ENDED
        controller.setPlaybackMode(PlaybackMode.ORDER)
        engine.simulateTrackEnded()
        runCurrent()
        assertEquals(PlaybackStatus.ENDED, controller.state.value.status)
    }

    @Test
    fun `恢复快照支持暂停态延迟续播与自动播放`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val savedSnapshots = mutableListOf<PlaybackSnapshot>()
        val controller = createController(engine, onSaveSnapshot = { savedSnapshots.add(it) }) { t, q ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${t.songMid}.mp3", q, t.platform))
        }
        val t1 = track("1")
        val t2 = track("2")
        val snapshot = PlaybackSnapshot(
            queue = listOf(t1, t2),
            currentIndex = 1,
            positionMs = 68_000L,
            playbackMode = PlaybackMode.SHUFFLE,
            preferredQuality = AudioQuality.HIGH_320K
        )

        // 1. autoPlay = false：仅恢复状态到 PAUSED，不触发网络解析
        controller.restoreSnapshot(snapshot, autoPlay = false)
        runCurrent()
        assertEquals(t2, controller.state.value.currentTrack)
        assertEquals(68_000L, controller.state.value.positionMs)
        assertEquals(PlaybackStatus.PAUSED, controller.state.value.status)
        assertEquals(PlaybackMode.SHUFFLE, controller.state.value.playbackMode)
        assertEquals(AudioQuality.HIGH_320K, controller.state.value.currentQuality)
        assertEquals(0, engine.preparedTracks.size)

        // 用户点击播放时，携带着 68_000L 断点续播
        controller.togglePlayPause()
        runCurrent()
        assertEquals(1, engine.preparedTracks.size)
        assertEquals(68_000L, engine.preparedStartPositions.single())
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(true, savedSnapshots.isNotEmpty())

        // 2. autoPlay = true：直接解析并从断点位置开始播放
        val engine2 = FakeAudioPlayerEngine()
        val controller2 = createController(engine2) { t, q ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${t.songMid}.mp3", q, t.platform))
        }
        controller2.restoreSnapshot(snapshot, autoPlay = true)
        runCurrent()
        assertEquals(1, engine2.preparedTracks.size)
        assertEquals(68_000L, engine2.preparedStartPositions.single())
        assertEquals(PlaybackStatus.PLAYING, controller2.state.value.status)
    }

    @Test
    fun `接管系统续播后保留断点和完整队列`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { track, quality ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${track.id}.mp3", quality, track.platform))
        }
        val first = track("1")
        val second = track("2")
        val third = track("3")
        val snapshot = PlaybackSnapshot(
            queue = listOf(first, second, third),
            currentIndex = 1,
            positionMs = 68_000L,
            playbackMode = PlaybackMode.ORDER
        )

        controller.adoptResumedSnapshot(snapshot)
        assertEquals(snapshot, controller.captureSnapshot())
        assertEquals(emptyList(), engine.preparedTracks)
        controller.skipToPrevious()
        runCurrent()
        assertEquals(first, controller.state.value.currentTrack)
        controller.skipToNext()
        runCurrent()
        controller.skipToNext()
        runCurrent()
        assertEquals(third, controller.state.value.currentTrack)
        assertEquals(snapshot.queue, controller.state.value.queue)
    }

    @Test
    fun `系统暂停及时保存最新断点并可用于冷恢复`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val saved = mutableListOf<PlaybackSnapshot>()
        val controller = createController(engine, onSaveSnapshot = { saved.add(it) }) { song, quality ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}.mp3", quality, song.platform))
        }
        val first = track("1")
        val second = track("2")
        controller.playQueue(listOf(first, second), startIndex = 1)
        runCurrent()

        engine.seekTo(38_000L)
        runCurrent()
        val savesBeforePause = saved.size
        engine.pause()
        runCurrent()

        assertEquals(PlaybackStatus.PAUSED, controller.state.value.status)
        assertEquals(savesBeforePause + 1, saved.size)
        val snapshot = saved.last()
        assertEquals(listOf(first, second), snapshot.queue)
        assertEquals(1, snapshot.currentIndex)
        assertEquals(38_000L, snapshot.positionMs)

        val coldEngine = FakeAudioPlayerEngine()
        val coldController = createController(coldEngine) { song, quality ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}.mp3", quality, song.platform))
        }
        coldController.restoreSnapshot(snapshot, autoPlay = false)
        runCurrent()
        assertTrue(coldEngine.preparedTracks.isEmpty())
        coldController.togglePlayPause()
        runCurrent()

        assertEquals(second, coldEngine.preparedTracks.single().first)
        assertEquals(38_000L, coldEngine.preparedStartPositions.single())
        assertEquals(PlaybackStatus.PLAYING, coldController.state.value.status)
    }

    @Test
    fun `系统直接恢复媒体项只在开始播放后预置下一首一次`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { song, quality ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}.mp3", quality, song.platform))
        }
        val first = track("1")
        val second = track("2")
        val third = track("3")
        controller.adoptResumedSnapshot(
            PlaybackSnapshot(listOf(first, second, third), currentIndex = 1, positionMs = 38_000L)
        )
        runCurrent()
        assertTrue(engine.appendedTracks.isEmpty())

        engine.simulateSystemResume(second, 38_000L)
        runCurrent()
        engine.seekTo(39_000L)
        runCurrent()

        assertEquals(listOf(third), engine.appendedTracks.map { it.first })
        assertEquals(39_000L, controller.captureSnapshot().positionMs)
        engine.simulateMediaItemChanged(third.id)
        runCurrent()
        assertEquals(third, controller.state.value.currentTrack)
        assertTrue(engine.preparedTracks.isEmpty())
    }

    @Test
    fun `冷恢复解析尚未返回时重复播放切换不发出第二次请求且失败后可重试断点`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val firstResult = CompletableDeferred<Unit>()
        var requests = 0
        val controller = createController(engine) { song, quality ->
            requests++
            if (requests <= 2) {
                firstResult.await()
                AppResult.Failure(AppError.ScriptExecutionFailed("合成解析失败"))
            } else {
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}.mp3", quality, song.platform))
            }
        }
        val song = track("1")
        controller.restoreSnapshot(PlaybackSnapshot(listOf(song), currentIndex = 0, positionMs = 38_000L), autoPlay = false)
        controller.togglePlayPause()
        runCurrent()
        assertEquals(PlaybackStatus.LOADING, controller.state.value.status)
        repeat(3) { controller.togglePlayPause() }
        runCurrent()
        assertEquals(1, requests)
        firstResult.complete(Unit)
        runCurrent()
        assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
        assertEquals(38_000L, controller.state.value.positionMs)

        controller.togglePlayPause()
        runCurrent()
        assertEquals(3, requests)
        assertEquals(38_000L, engine.preparedStartPositions.single())
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `小组件续播解析失败保留完整队列和断点且可以重试`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val queue = listOf(track("1"), track("2"), track("3"))
        val attempts = mutableListOf<String>()
        val snapshots = mutableListOf<PlaybackSnapshot>()
        val controller = createController(engine, onSaveSnapshot = snapshots::add) { song, quality ->
            attempts += song.id
            if (attempts.size <= 2) AppResult.Failure(AppError.ScriptExecutionFailed("合成解析失败"))
            else AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}.mp3", quality, song.platform))
        }
        controller.restoreSnapshot(PlaybackSnapshot(queue, currentIndex = 1, positionMs = 38_000L), autoPlay = false)
        controller.resumeCurrentTrack()
        runCurrent()

        assertEquals(listOf(queue[1].id, queue[1].id), attempts)
        assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
        assertEquals(queue, snapshots.last().queue)
        assertEquals(1, snapshots.last().currentIndex)
        assertEquals(38_000L, snapshots.last().positionMs)

        controller.resumeCurrentTrack()
        runCurrent()
        assertEquals(queue[1].id, engine.preparedTracks.single().first.id)
        assertEquals(38_000L, engine.preparedStartPositions.single())
    }

    @Test
    fun `小组件恢复底层媒体出错时从原断点重试且禁止切歌`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val queue = listOf(track("1"), track("2"), track("3"))
        val controller = createController(engine) { song, quality ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}.mp3", quality, song.platform))
        }
        controller.adoptResumedSnapshot(PlaybackSnapshot(queue, currentIndex = 1, positionMs = 38_000L))
        runCurrent()
        controller.resumeCurrentTrack()
        engine.simulateStartError()
        runCurrent()

        val snapshot = controller.captureSnapshot()
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(1, snapshot.currentIndex)
        assertEquals(38_000L, snapshot.positionMs)
        assertEquals(listOf(queue[1]), engine.preparedTracks.map { it.first })
        assertEquals(listOf(38_000L), engine.preparedStartPositions)
    }

    @Test
    fun `重试返回相同的解析错误时仍产生新的错误版本`() = runTest {
        val error = AppError.ScriptInitFailed("音源初始化失败")
        val controller = createController(FakeAudioPlayerEngine()) { _, _ -> AppResult.Failure(error) }

        controller.playTrack(track("1"))
        runCurrent()
        val firstFailure = controller.state.value
        assertEquals(PlaybackStatus.ERROR, firstFailure.status)
        assertEquals(error, firstFailure.error)

        controller.togglePlayPause()
        runCurrent()
        assertEquals(PlaybackStatus.ERROR, controller.state.value.status)
        assertEquals(error, controller.state.value.error)
        assertEquals(firstFailure.errorRevision + 1, controller.state.value.errorRevision)
    }

    @Test
    fun `预置期间重复报告当前项不能归零也不能触发睡眠或再次预置`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { song, quality ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}", quality, song.platform))
        }
        val songs = listOf(track("1"), track("2"))
        controller.playQueue(songs)
        runCurrent()
        val timer = SleepTimer(controller, backgroundScope)
        timer.setPreset(SleepTimerPreset.END_OF_CURRENT_TRACK)
        for ((index, position) in listOf(116_000L, 118_700L, 121_400L).withIndex()) {
            engine.seekTo(position)
            runCurrent()
            engine.repeatCurrentCallback(naturallyEnded = index != 0)
            assertEquals(position, controller.captureSnapshot().positionMs)
            runCurrent()
            assertTrue(timer.state.value.isActive)
            assertTrue(engine.appendedTracks.isEmpty())
        }
        controller.seekTo(0L)
        runCurrent()
        assertEquals(0L, controller.state.value.positionMs)
        engine.simulateMediaItemChanged(songs.last().id)
        runCurrent()
        assertEquals(songs.first(), controller.state.value.currentTrack)
        assertEquals(PlaybackStatus.ENDED, controller.state.value.status)
    }

    @Test
    fun `单曲循环真正进入同名媒体项时采用引擎位置并继续预置`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { song, quality ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}", quality, song.platform))
        }
        val songs = listOf(track("1"), track("2"))
        controller.playQueue(songs)
        runCurrent()
        controller.cyclePlaybackMode()
        runCurrent()
        engine.seekTo(116_000L)
        runCurrent()
        engine.simulateMediaItemChanged(songs.first().id, 132L)
        assertEquals(132L, controller.captureSnapshot().positionMs)
        runCurrent()
        assertEquals(listOf(songs.first(), songs.first()), engine.appendedTracks.map { it.first })
    }

    @Test
    fun `改模式时引擎已实际切入刚撤销的预置项仍能接管进度`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { song, quality ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}", quality, song.platform))
        }
        val songs = listOf(track("1"), track("2"))
        controller.playQueue(songs)
        runCurrent()
        controller.setPlaybackMode(PlaybackMode.REPEAT_ONE)
        engine.simulateMediaItemChanged(songs.last().id, 280L)
        runCurrent()
        assertEquals(songs.last(), controller.state.value.currentTrack)
        assertEquals(280L, controller.captureSnapshot().positionMs)
        assertEquals(songs.last(), engine.appendedTracks.single().first)
        assertEquals(1, engine.preparedTracks.size)
    }

    @Test
    fun `移除预置项后引擎恰好切入已删除歌曲时按新队列恢复`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { song, quality ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}", quality, song.platform))
        }
        val songs = listOf(track("1"), track("2"), track("3"))
        controller.playQueue(songs)
        runCurrent()
        controller.removeFromQueue(1)
        engine.simulateMediaItemChanged(songs[1].id)
        runCurrent()
        assertEquals(songs.last(), controller.state.value.currentTrack)
        assertEquals(songs.last().id, engine.engineState.value.mediaId)
        assertEquals(listOf(songs.first(), songs.last()), controller.state.value.queue)
    }

    @Test
    fun `引擎实际下一项与业务目标不符时回退重建目标`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { song, quality ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}", quality, song.platform))
        }
        val songs = listOf(track("1"), track("2"), track("3"))
        controller.playQueue(songs)
        runCurrent()
        engine.clearUpcoming()
        engine.appendCachedToPlaylist(songs.last(), controller.state.value.currentQuality)
        controller.skipToNext()
        runCurrent()
        assertEquals(songs[1], controller.state.value.currentTrack)
        assertEquals(songs[1].id, engine.engineState.value.mediaId)
        assertEquals(2, engine.preparedTracks.size)
    }

    @Test
    fun `重试后资源失效重载恢复为允许缓存兜底`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val song = track("1")
        var generation = 1L
        var cacheAvailable = false
        val cache = FakeAudioCacheManager { id, platform, quality ->
            id == song.id && platform == song.platform.id &&
                quality == AudioQuality.FLAC.lxKey && cacheAvailable
        }
        var onlineCalls = 0
        val controller = createController(
            engine,
            audioCacheManager = cache,
            scriptGeneration = { generation }
        ) { _, _ ->
            onlineCalls++
            when (onlineCalls) {
                1 -> AppResult.Failure(AppError.ScriptExecutionFailed("首次解析失败"))
                2 -> {
                    // 重试解析返回时脚本版本已变化，触发不可用重载。
                    cacheAvailable = true
                    generation = 2L
                    AppResult.Success(ResolvedMusicUrl("https://mock.local/1.mp3", AudioQuality.STANDARD_128K, song.platform))
                }
                else -> AppResult.Failure(AppError.ScriptExecutionFailed("不应继续在线解析"))
            }
        }
        controller.playTrack(song)
        runCurrent()

        assertEquals(2, onlineCalls)
        assertEquals(listOf(song to AudioQuality.FLAC), engine.preparedCachedTracks)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `撤销目标删除后先按最新队列重选再询问自然结束监听`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val random = RecordingRandom(Random(7))
        val controller = createController(engine, queueManager = PlaybackQueueManager(random)) { song, quality ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}", quality, song.platform))
        }
        val songs = listOf(track("1"), track("2"), track("3"))
        controller.setPlaybackMode(PlaybackMode.SHUFFLE)
        controller.playQueue(songs)
        runCurrent()
        val planned = engine.appendedTracks.single().first
        controller.removeFromQueue(songs.indexOf(planned))
        runCurrent()
        var listenerCalled = false
        controller.setOnNaturalTrackEndedListener {
            listenerCalled = true
            false
        }
        engine.simulateMediaItemChanged(planned.id)
        runCurrent()

        assertTrue(listenerCalled, "应询问自然结束监听")
        val remaining = songs.filterNot { it.id == planned.id }.map { it.id }.toSet()
        assertTrue(controller.state.value.currentTrack?.id in remaining, "应按最新洗牌队列切到剩余曲目")
        assertNotEquals(planned.id, controller.state.value.currentTrack?.id)
    }

    @Test
    fun `切换为随机模式后立即可用上一首并按洗牌序列往返切换`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine, queueManager = PlaybackQueueManager(Random(7))) { song, quality ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}.mp3", quality, song.platform))
        }
        val songs = listOf(track("1"), track("2"), track("3"), track("4"))
        controller.playQueue(songs, startIndex = 0)
        runCurrent()

        controller.setPlaybackMode(PlaybackMode.SHUFFLE)
        runCurrent()

        // 刚切换到随机模式即开放上一首，不再变灰禁用
        assertTrue(controller.state.value.actions().previous)
        assertTrue(controller.state.value.hasPlayedPrevious)

        // 刚切入随机模式直接点上一首，应循环切到洗牌序列末尾
        controller.skipToPrevious()
        runCurrent()
        val prevTrack = controller.state.value.currentTrack
        assertNotEquals(songs[0], prevTrack)

        // 再点下一首应严格回到起点
        controller.skipToNext()
        runCurrent()
        assertEquals(songs[0], controller.state.value.currentTrack)
    }

    @Test
    fun `顺序播放多首后切到随机模式点上一首回到刚听过的曲目`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine, queueManager = PlaybackQueueManager(Random(11))) { song, quality ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}.mp3", quality, song.platform))
        }
        val songs = (1..5).map { track(it.toString()) }
        controller.setPlaybackMode(PlaybackMode.REPEAT_ALL)
        controller.playQueue(songs, startIndex = 0)
        runCurrent()

        // 列表循环下依次听过 1 -> 2 -> 3
        controller.skipToNext()
        runCurrent()
        assertEquals(songs[1], controller.state.value.currentTrack)
        controller.skipToNext()
        runCurrent()
        assertEquals(songs[2], controller.state.value.currentTrack)

        // 切到随机模式后，点上一首应依次回到 2 -> 1，不丢失切换前历史
        controller.setPlaybackMode(PlaybackMode.SHUFFLE)
        runCurrent()
        controller.skipToPrevious()
        runCurrent()
        assertEquals(songs[1], controller.state.value.currentTrack)
        controller.skipToPrevious()
        runCurrent()
        assertEquals(songs[0], controller.state.value.currentTrack)

        // 再顺着前进回到 3，下一首应从未听过的 4 / 5 中选取
        controller.skipToNext()
        runCurrent()
        assertEquals(songs[1], controller.state.value.currentTrack)
        controller.skipToNext()
        runCurrent()
        assertEquals(songs[2], controller.state.value.currentTrack)
        controller.skipToNext()
        runCurrent()
        assertTrue(controller.state.value.currentTrack in setOf(songs[3], songs[4]))
    }

    @Test
    fun `预置下一首后自动切歌不重建媒体项`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { t, q ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${t.songMid}.mp3", q, t.platform))
        }
        val t1 = track("1")
        val t2 = track("2")

        controller.playQueue(listOf(t1, t2), startIndex = 0)
        runCurrent()
        assertEquals(listOf(t2), engine.appendedTracks.map { it.first })
        assertEquals(1, engine.preparedTracks.size)

        // 播放器自动播完第 1 首并切到已预置的第 2 首
        engine.simulateMediaItemChanged(t2.id)
        runCurrent()

        assertEquals(t2, controller.state.value.currentTrack)
        assertEquals(1, controller.state.value.currentIndex)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(1, engine.preparedTracks.size)
    }

    @Test
    fun `睡眠定时只在自然结束时暂停预置切歌`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { t, q ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${t.songMid}.mp3", q, t.platform))
        }
        val timer = SleepTimer(controller, backgroundScope)
        val first = track("1")
        val second = track("2")
        val third = track("3")
        controller.playQueue(listOf(first, second, third))
        runCurrent()
        timer.setPreset(SleepTimerPreset.END_OF_CURRENT_TRACK)

        controller.skipToNext()
        runCurrent()
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertTrue(timer.state.value.isActive)

        engine.simulateTrackEnded()
        runCurrent()
        assertEquals(second, controller.state.value.currentTrack)
        assertEquals(PlaybackStatus.ENDED, controller.state.value.status)
        assertEquals(null, timer.state.value.preset)
        assertEquals(2, engine.preparedTracks.size)
    }

    @Test
    fun `自然结束触发睡眠暂停后不重新解析续播曲目`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { t, q ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${t.songMid}.mp3", q, t.platform))
        }
        val timer = SleepTimer(controller, backgroundScope)
        val song = track("1")
        controller.playQueue(listOf(song))
        runCurrent()
        timer.setPreset(SleepTimerPreset.END_OF_CURRENT_TRACK)
        engine.simulateTrackEnded()
        runCurrent()

        assertEquals(listOf(song), engine.preparedTracks.map { it.first })
        assertEquals(null, timer.state.value.preset)
    }

    @Test
    fun `直链在暂停之后返回时仅准备歌曲`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val unblock = CompletableDeferred<Unit>()
        val controller = createController(engine) { t, q ->
            unblock.await()
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${t.songMid}.mp3", q, t.platform))
        }
        val song = track("1")
        controller.playQueue(listOf(song))
        runCurrent()
        controller.pause()
        unblock.complete(Unit)
        runCurrent()

        assertEquals(song, controller.state.value.currentTrack)
        assertEquals(PlaybackStatus.PAUSED, controller.state.value.status)
    }

    @Test
    fun `切换到下一首时优先复用预置项而不重建媒体项`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { t, q ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${t.songMid}.mp3", q, t.platform))
        }
        val t1 = track("1")
        val t2 = track("2")

        controller.playQueue(listOf(t1, t2), startIndex = 0)
        runCurrent()

        controller.skipToNext()
        runCurrent()

        assertEquals(1, engine.playNextInPlaylistCalls)
        assertEquals(1, engine.preparedTracks.size)
        assertEquals(t2, controller.state.value.currentTrack)
        assertEquals(1, controller.state.value.currentIndex)
    }

    @Test
    fun `播放失败自动切下一首且预加载不能跳过尚未前台尝试的歌曲`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val resolvedCalls = mutableListOf<String>()
        val controller = createController(engine) { t, q ->
            resolvedCalls.add(t.songMid)
            when (t.songMid) {
                "1", "3" -> AppResult.Failure(AppError.ScriptExecutionFailed("解析失败"))
                else -> AppResult.Success(ResolvedMusicUrl("https://mock.local/${t.songMid}.mp3", q, t.platform))
            }
        }
        val t1 = track("1")
        val t2 = track("2")
        val t3 = track("3")
        val t4 = track("4")

        controller.playQueue(listOf(t1, t2, t3, t4), startIndex = 0)
        runCurrent()

        // t1 解析失败，自动切到 t2 并播放；同时后台预加载仅尝试 t3
        assertEquals(t2, controller.state.value.currentTrack)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(listOf("1", "1", "2", "3"), resolvedCalls)
    }

    @Test
    fun `开启智能跳过且实际时长相差超过30秒时自动跳到下一首`() = runTest {
        val engine = FakeAudioPlayerEngine().apply {
            // t1 标称 240s，实际仅返回 30s 试听；t2 标称 200s，实际 198s 正常
            reportedDurationOverride = { song -> if (song.id == "kw_1") 30_000L else song.durationMs - 2_000L }
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = { t, q ->
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${t.songMid}.mp3", q, t.platform))
            },
            engine = engine,
            scope = backgroundScope,
            isSmartSkipEnabled = { true }
        )
        val t1 = track("1").copy(durationMs = 240_000L)
        val t2 = track("2").copy(durationMs = 200_000L)

        controller.playQueue(listOf(t1, t2), startIndex = 0)
        runCurrent()

        assertEquals(t2, controller.state.value.currentTrack)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
    }

    @Test
    fun `关闭智能跳过或全队列时长均不符时不会死循环跳过`() = runTest {
        val engine = FakeAudioPlayerEngine().apply {
            reportedDurationOverride = { 30_000L }
        }
        var smartSkip = false
        val controller = DefaultAudioPlayerController(
            urlResolver = { t, q ->
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${t.songMid}.mp3", q, t.platform))
            },
            engine = engine,
            scope = backgroundScope,
            isSmartSkipEnabled = { smartSkip }
        )
        val t1 = track("1").copy(durationMs = 240_000L)
        val t2 = track("2").copy(durationMs = 240_000L)

        // 关闭开关时停留在第一首
        controller.playQueue(listOf(t1, t2), startIndex = 0)
        runCurrent()
        assertEquals(t1, controller.state.value.currentTrack)

        // 清空队列后开启开关且两首都不符时，最多跳过一次停在 t2，不死循环
        controller.clearQueue()
        runCurrent()
        smartSkip = true
        controller.playQueue(listOf(t1, t2), startIndex = 0)
        runCurrent()
        assertEquals(t2, controller.state.value.currentTrack)
    }

    @Test
    fun `单曲插队播放保留原有队列且重复曲目直接定位`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = createController(engine) { song, quality ->
            AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}.mp3", quality, song.platform))
        }
        val t1 = track("1")
        val t2 = track("2")
        val t3 = track("3")
        val searchTrack = track("99")

        controller.playQueue(listOf(t1, t2, t3), startIndex = 0)
        runCurrent()
        assertEquals(t1, controller.state.value.currentTrack)

        // 搜索点击新曲目：插到当前曲目下一位并立即播放，原有队列不丢失
        controller.playTrackInQueue(searchTrack)
        runCurrent()
        assertEquals(listOf(t1, searchTrack, t2, t3), controller.state.value.queue)
        assertEquals(1, controller.state.value.currentIndex)
        assertEquals(searchTrack, controller.state.value.currentTrack)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)

        // 搜索点击已在队列中的曲目：直接切换到已有位置并播放，不重复入队
        controller.playTrackInQueue(t3)
        runCurrent()
        assertEquals(listOf(t1, searchTrack, t2, t3), controller.state.value.queue)
        assertEquals(3, controller.state.value.currentIndex)
        assertEquals(t3, controller.state.value.currentTrack)
    }

    @Test
    fun `播控层切歌自动补全封面并同步状态队列与引擎元数据且切歌取消旧请求`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val slowFirst = CompletableDeferred<AppResult<String>>()
        val requestedIds = mutableListOf<String>()
        val controller = DefaultAudioPlayerController(
            urlResolver = { song, quality ->
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}.mp3", quality, song.platform))
            },
            engine = engine,
            scope = backgroundScope,
            coverProvider = TrackCoverProvider { song, onStale ->
                requestedIds.add(song.id)
                when (song.id) {
                    "kw_1" -> {
                        onStale("https://stale-1.jpg")
                        slowFirst.await()
                    }
                    else -> AppResult.Success("https://fresh-2.jpg")
                }
            }
        )
        val t1 = track("1").copy(coverUrl = null)
        val t2 = track("2").copy(coverUrl = null)

        controller.playQueue(listOf(t1, t2), startIndex = 0)
        runCurrent()

        // 过期缓存先展示并同步到队列和引擎元数据
        assertEquals("https://stale-1.jpg", controller.state.value.currentTrack?.coverUrl)
        assertEquals("https://stale-1.jpg", controller.state.value.queue[0].coverUrl)
        assertEquals(true, controller.state.value.currentTrack?.coverResolvedByRepository)
        assertEquals("https://stale-1.jpg", engine.updatedMetadataTracks.lastOrNull()?.coverUrl)

        // 切到下一首：取消第一首在途封面请求，自动补全第二首封面
        controller.skipToNext()
        runCurrent()
        slowFirst.complete(AppResult.Success("https://late-1.jpg"))
        runCurrent()

        assertEquals(listOf("kw_1", "kw_2"), requestedIds)
        assertEquals("https://fresh-2.jpg", controller.state.value.currentTrack?.coverUrl)
        assertEquals("https://fresh-2.jpg", controller.state.value.queue[1].coverUrl)
        assertEquals("https://fresh-2.jpg", engine.updatedMetadataTracks.lastOrNull()?.coverUrl)
    }

    @Test
    fun `快照冷恢复时播控层自动补全缺失封面`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val controller = DefaultAudioPlayerController(
            urlResolver = { song, quality ->
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}.mp3", quality, song.platform))
            },
            engine = engine,
            scope = backgroundScope,
            coverProvider = TrackCoverProvider { _, _ -> AppResult.Success("https://restored-cover.jpg") }
        )
        val restored = track("1").copy(coverUrl = null)

        controller.restoreSnapshot(
            PlaybackSnapshot(queue = listOf(restored), currentIndex = 0, positionMs = 12_000L),
            autoPlay = false
        )
        runCurrent()

        assertEquals("https://restored-cover.jpg", controller.state.value.currentTrack?.coverUrl)
        assertEquals("https://restored-cover.jpg", controller.state.value.queue[0].coverUrl)
        assertEquals("https://restored-cover.jpg", engine.updatedMetadataTracks.lastOrNull()?.coverUrl)
    }

    @Test
    fun `播放中检测到试听片段时立即淘汰对应缓存分片并失效直链`() = runTest {
        val engine = FakeAudioPlayerEngine().apply {
            reportedDurationOverride = { song -> if (song.id == "kw_1") 30_000L else song.durationMs }
        }
        val evictedKeys = mutableListOf<Triple<String, String, String>>()
        val invalidatedTracks = mutableListOf<Track>()
        val cache = object : AudioCacheManager {
            override suspend fun getCacheSizeBytes(): Long = 0L
            override fun getMaxCacheSizeBytes(): Long = 0L
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
            override suspend fun clearCache() = Unit
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean = false
            override suspend fun evictTrackCache(trackId: String, platformId: String, qualityKey: String) {
                evictedKeys.add(Triple(trackId, platformId, qualityKey))
            }
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = { song, quality ->
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}.mp3", quality, song.platform))
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = cache,
            invalidateUrl = { invalidatedTracks.add(it) },
            isSmartSkipEnabled = { true }
        )
        val t1 = track("1").copy(durationMs = 240_000L)
        val t2 = track("2").copy(durationMs = 200_000L)

        controller.playQueue(listOf(t1, t2), startIndex = 0)
        runCurrent()

        assertEquals(t2, controller.state.value.currentTrack)
        assertTrue(invalidatedTracks.any { it.id == "kw_1" && it.platform == MusicPlatform.KW })
        assertTrue(evictedKeys.contains(Triple("kw_1", "kw", AudioQuality.STANDARD_128K.lxKey)))
    }

    @Test
    fun `清空音频缓存后自动作废已预取的本地缓存计划并重新预取线上资源`() = runTest {
        val engine = FakeAudioPlayerEngine()
        var cachedSecond = true
        val clearFlow = MutableSharedFlow<Long>(extraBufferCapacity = 1)
        val cache = object : AudioCacheManager {
            override val clearEvents: Flow<Long> = clearFlow
            override suspend fun getCacheSizeBytes(): Long = 0L
            override fun getMaxCacheSizeBytes(): Long = 0L
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
            override suspend fun clearCache() {
                cachedSecond = false
                clearFlow.tryEmit(1L)
            }
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean =
                cachedSecond && trackId == "kw_2"
            override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String): Long? =
                if (cachedSecond && trackId == "kw_2") 200_000L else null
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = { song, quality ->
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}.mp3", quality, song.platform))
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = cache
        )
        val t1 = track("1").copy(durationMs = 200_000L)
        val t2 = track("2").copy(durationMs = 200_000L)

        controller.playQueue(listOf(t1, t2), startIndex = 0)
        runCurrent()
        // 首次预取命中 t2 的本地缓存
        assertEquals(listOf(t2), engine.appendedCachedTracks.map { it.first })
        assertTrue(engine.appendedTracks.isEmpty())

        // 用户清空缓存后，播控层作废旧缓存预取计划并自动改为线上预取 t2
        cache.clearCache()
        runCurrent()
        assertEquals(listOf(t2), engine.appendedTracks.map { it.first })
    }

    @Test
    fun `单曲循环命中缓存播放后清空缓存不再复用已删缓存分片`() = runTest {
        val engine = FakeAudioPlayerEngine()
        var hasCached = true
        val clearFlow = MutableSharedFlow<Long>(extraBufferCapacity = 1)
        val cache = object : AudioCacheManager {
            override val clearEvents: Flow<Long> = clearFlow
            override suspend fun getCacheSizeBytes(): Long = 0L
            override fun getMaxCacheSizeBytes(): Long = 0L
            override suspend fun updateMaxCacheSizeBytes(maxBytes: Long) = Unit
            override suspend fun clearCache() {
                hasCached = false
                clearFlow.tryEmit(1L)
            }
            override suspend fun isTrackFullyCached(trackId: String, platformId: String, qualityKey: String): Boolean = hasCached
            override suspend fun cachedDurationMs(trackId: String, platformId: String, qualityKey: String): Long? =
                if (hasCached) 200_000L else null
        }
        val controller = DefaultAudioPlayerController(
            urlResolver = { song, quality ->
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}.mp3", quality, song.platform))
            },
            engine = engine,
            scope = backgroundScope,
            audioCacheManager = cache
        )
        val song = track("1").copy(durationMs = 200_000L)
        controller.setPlaybackMode(PlaybackMode.REPEAT_ONE)
        controller.playQueue(listOf(song), startIndex = 0)
        runCurrent()
        assertEquals(1, engine.preparedCachedTracks.size)
        assertTrue(engine.preparedTracks.isEmpty())

        // 清空缓存后自然播完单曲循环：必须走线上解析，不能再次投递已被删除的 Cached 目标
        cache.clearCache()
        runCurrent()
        engine.simulateTrackEnded()
        runCurrent()
        assertEquals(1, engine.preparedCachedTracks.size)
        assertEquals(listOf(song), engine.preparedTracks.map { it.first })
    }

    @Test
    fun `同曲目首次封面补全失败后再次播放允许重试补全`() = runTest {
        val engine = FakeAudioPlayerEngine()
        var attempts = 0
        val controller = DefaultAudioPlayerController(
            urlResolver = { song, quality ->
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}.mp3", quality, song.platform))
            },
            engine = engine,
            scope = backgroundScope,
            coverProvider = TrackCoverProvider { _, _ ->
                attempts++
                if (attempts == 1) AppResult.Failure(AppError.Network("离线"))
                else AppResult.Success("https://recovered-cover.jpg")
            }
        )
        val song = track("1").copy(coverUrl = null)
        controller.restoreSnapshot(
            PlaybackSnapshot(queue = listOf(song), currentIndex = 0),
            autoPlay = false
        )
        runCurrent()
        assertEquals(1, attempts)
        assertEquals(null, controller.state.value.currentTrack?.coverUrl)

        // 恢复网络后起播同一首曲目，应重试并补全封面
        controller.resumeCurrentTrack()
        runCurrent()
        assertEquals(2, attempts)
        assertEquals("https://recovered-cover.jpg", controller.state.value.currentTrack?.coverUrl)
    }

    @Test
    fun `原曲无封面时自动换源命中带封面候选会回填播放页曲目封面`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val original = track("1").copy(coverUrl = null, platform = MusicPlatform.KW)
        val switched = track("tx_1").copy(coverUrl = "https://tx-cover.jpg", platform = MusicPlatform.TX)
        val controller = DefaultAudioPlayerController(
            urlResolver = { song, quality ->
                if (song.platform == MusicPlatform.KW) {
                    AppResult.Failure(AppError.PlaybackError("原平台无资源"))
                } else {
                    AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}.mp3", quality, song.platform))
                }
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(
                fallbackProvider = PlatformSearches.withResult { _, platform ->
                    if (platform == MusicPlatform.TX) CandidateSearchResult.Found(listOf(switched))
                    else CandidateSearchResult.Ignored
                }
            ),
            policy = PlaybackPolicyConfig(isAutoSwitchSourceEnabled = { true })
        )

        controller.playQueue(listOf(original), startIndex = 0)
        runCurrent()

        assertEquals(true, controller.state.value.isSourceSwitched)
        assertEquals("https://tx-cover.jpg", controller.state.value.currentTrack?.coverUrl)
        assertEquals(true, controller.state.value.currentTrack?.coverResolvedByRepository)
    }

    @Test
    fun `音频解析途中封面已补全时交付引擎保留最新封面不覆盖回空白`() = runTest {
        val engine = FakeAudioPlayerEngine()
        val urlGate = CompletableDeferred<Unit>()
        val original = track("1").copy(coverUrl = null, platform = MusicPlatform.KW)
        val controller = DefaultAudioPlayerController(
            urlResolver = { song, quality ->
                urlGate.await()
                AppResult.Success(ResolvedMusicUrl("https://mock.local/${song.id}.mp3", quality, song.platform))
            },
            engine = engine,
            scope = backgroundScope,
            collaborators = PlaybackCollaborators(
                coverProvider = TrackCoverProvider { _, _ -> AppResult.Success("https://enriched-first.jpg") }
            )
        )

        controller.playQueue(listOf(original), startIndex = 0)
        runCurrent()
        // 封面在音频解析完成前已经补全
        assertEquals("https://enriched-first.jpg", controller.state.value.currentTrack?.coverUrl)

        // 随后音频解析完成并交付引擎，引擎收到的曲目必须保留已补全封面，不能被旧闭包覆盖回 null
        urlGate.complete(Unit)
        runCurrent()
        assertEquals("https://enriched-first.jpg", engine.preparedTracks.lastOrNull()?.first?.coverUrl)
    }
}
