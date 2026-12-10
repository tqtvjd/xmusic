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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultAudioPlayerControllerTest {

    private class FakeAudioPlayerEngine : AudioPlayerEngine {
        private val _engineState = MutableStateFlow(PlayerEngineState())
        override val engineState: StateFlow<PlayerEngineState> = _engineState.asStateFlow()

        private var onEnded: (() -> Unit)? = null
        val preparedTracks = mutableListOf<Pair<Track, ResolvedMusicUrl>>()
        val preparedStartPositions = mutableListOf<Long>()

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
            preparedStartPositions.add(startPositionMs)
            _engineState.value = PlayerEngineState(
                status = if (playWhenReady) PlaybackStatus.PLAYING else PlaybackStatus.PAUSED,
                positionMs = startPositionMs,
                durationMs = track.durationMs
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

        override fun stop() {
            _engineState.value = PlayerEngineState(status = PlaybackStatus.IDLE)
        }

        override fun release() = Unit

        override fun setOnTrackEndedListener(listener: () -> Unit) {
            onEnded = listener
        }

        fun simulateTrackEnded() {
            _engineState.value = _engineState.value.copy(status = PlaybackStatus.ENDED)
            onEnded?.invoke()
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
        resolver: PlayUrlResolver
    ): DefaultAudioPlayerController {
        return DefaultAudioPlayerController(
            urlResolver = resolver,
            engine = engine,
            scope = backgroundScope,
            onSaveSnapshot = onSaveSnapshot
        )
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
    fun `播放失败自动切下一首且预加载顺延到可用曲目`() = runTest {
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

        // t1 解析失败，自动切到 t2 并播放；同时后台预加载顺延跳过失败的 t3，成功预加载 t4
        assertEquals(t2, controller.state.value.currentTrack)
        assertEquals(PlaybackStatus.PLAYING, controller.state.value.status)
        assertEquals(listOf("1", "2", "3", "4"), resolvedCalls)
    }
}
