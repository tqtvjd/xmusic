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

        override fun prepareAndPlay(track: Track, resolvedUrl: ResolvedMusicUrl) {
            preparedTracks.add(track to resolvedUrl)
            _engineState.value = PlayerEngineState(
                status = PlaybackStatus.PLAYING,
                positionMs = 0L,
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
        resolver: PlayUrlResolver
    ): DefaultAudioPlayerController {
        return DefaultAudioPlayerController(
            urlResolver = resolver,
            engine = engine,
            scope = backgroundScope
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
}
