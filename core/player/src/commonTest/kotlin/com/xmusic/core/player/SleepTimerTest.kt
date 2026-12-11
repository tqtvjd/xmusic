package com.xmusic.core.player

import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackSnapshot
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class SleepTimerTest {

    private class FakeAudioPlayerController : AudioPlayerController {
        private val _state = MutableStateFlow(PlaybackState())
        override val state: StateFlow<PlaybackState> = _state.asStateFlow()
        private var onNaturalTrackEnded: (() -> Boolean)? = null

        var pauseCalls: Int = 0
            private set

        override fun pause() {
            pauseCalls++
            _state.value = _state.value.copy(status = PlaybackStatus.PAUSED)
        }

        fun emit(playback: PlaybackState) {
            _state.value = playback
        }

        override fun setOnNaturalTrackEndedListener(listener: () -> Boolean) {
            onNaturalTrackEnded = listener
        }

        fun emitNaturalEnd() {
            onNaturalTrackEnded?.invoke()
        }

        override fun playTrack(track: Track, queue: List<Track>) = Unit
        override fun playQueue(queue: List<Track>, startIndex: Int) = Unit
        override fun togglePlayPause() = Unit
        override fun play() = Unit
        override fun skipToNext() = Unit
        override fun skipToPrevious() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun setPlaybackMode(mode: PlaybackMode) = Unit
        override fun cyclePlaybackMode() = Unit
        override fun setPreferredQuality(quality: AudioQuality) = Unit
        override fun addToQueue(track: Track) = Unit
        override fun removeFromQueue(index: Int) = Unit
        override fun clearQueue() = Unit
        override fun updateCurrentTrackMetadata(track: Track) = Unit
        override fun restoreSnapshot(snapshot: PlaybackSnapshot, autoPlay: Boolean) = Unit
        override fun captureSnapshot(): PlaybackSnapshot = PlaybackSnapshot()
        override fun release() = Unit
    }

    private fun track(id: String, durationMs: Long = 200_000L) = Track(
        id = "kw_$id",
        songMid = id,
        name = "测试歌曲 $id",
        artist = "歌手 $id",
        durationMs = durationMs,
        platform = MusicPlatform.KW
    )

    private fun playing(
        track: Track,
        positionMs: Long = 0L,
        status: PlaybackStatus = PlaybackStatus.PLAYING
    ) = PlaybackState(
        currentTrack = track,
        status = status,
        positionMs = positionMs,
        durationMs = track.durationMs
    )

    private fun TestScope.createTimer(
        controller: FakeAudioPlayerController,
        timeSource: TestTimeSource
    ): SleepTimer {
        val timer = SleepTimer(controller = controller, scope = backgroundScope, timeSource = timeSource)
        runCurrent()
        return timer
    }

    /**
     * 同步推进单调时钟与虚拟时间，让倒计时协程重新计算剩余时长。
     */
    private fun TestScope.elapse(timeSource: TestTimeSource, duration: Duration) {
        timeSource += duration
        advanceTimeBy(duration)
        runCurrent()
    }

    @Test
    fun `十五分钟、三十分钟、六十分钟到期各只暂停一次`() = runTest {
        val presets = listOf(
            SleepTimerPreset.MINUTES_15 to 15.minutes,
            SleepTimerPreset.MINUTES_30 to 30.minutes,
            SleepTimerPreset.MINUTES_60 to 60.minutes
        )
        presets.forEach { (preset, duration) ->
            val timeSource = TestTimeSource()
            val controller = FakeAudioPlayerController()
            controller.emit(playing(track("1")))
            val timer = createTimer(controller, timeSource)

            timer.setPreset(preset)
            runCurrent()
            elapse(timeSource, duration - 1.seconds)
            assertEquals(0, controller.pauseCalls, "$preset 未到期不应暂停")
            assertTrue(timer.state.value.isActive)

            elapse(timeSource, 2.seconds)
            assertEquals(1, controller.pauseCalls, "$preset 到期应暂停一次")
            assertNull(timer.state.value.remainingMs)

            elapse(timeSource, 10.minutes)
            assertEquals(1, controller.pauseCalls, "$preset 到期后不得重复暂停")
            assertFalse(timer.state.value.isActive)
        }
    }

    @Test
    fun `取消后到时不再暂停`() = runTest {
        val timeSource = TestTimeSource()
        val controller = FakeAudioPlayerController()
        controller.emit(playing(track("1")))
        val timer = createTimer(controller, timeSource)

        timer.setPreset(SleepTimerPreset.MINUTES_15)
        runCurrent()
        elapse(timeSource, 5.minutes)
        timer.cancel()
        runCurrent()

        assertFalse(timer.state.value.isActive)
        elapse(timeSource, 30.minutes)
        assertEquals(0, controller.pauseCalls)
    }

    @Test
    fun `播放暂停时倒计时仍继续推进`() = runTest {
        val timeSource = TestTimeSource()
        val controller = FakeAudioPlayerController()
        controller.emit(playing(track("1"), positionMs = 30_000L, status = PlaybackStatus.PAUSED))
        val timer = createTimer(controller, timeSource)

        timer.setPreset(SleepTimerPreset.MINUTES_15)
        runCurrent()
        elapse(timeSource, 15.minutes)

        assertEquals(1, controller.pauseCalls)
        assertFalse(timer.state.value.isActive)
    }

    @Test
    fun `取消后重置不再恢复计时`() = runTest {
        val timeSource = TestTimeSource()
        val controller = FakeAudioPlayerController()
        controller.emit(playing(track("1")))
        val timer = createTimer(controller, timeSource)

        timer.setPreset(SleepTimerPreset.MINUTES_15)
        runCurrent()
        timer.cancel()
        runCurrent()

        timer.reset()
        runCurrent()
        elapse(timeSource, 30.minutes)

        assertFalse(timer.state.value.isActive)
        assertEquals(0, controller.pauseCalls)
    }

    @Test
    fun `重置后从当前时刻重新计时`() = runTest {
        val timeSource = TestTimeSource()
        val controller = FakeAudioPlayerController()
        controller.emit(playing(track("1")))
        val timer = createTimer(controller, timeSource)

        timer.setPreset(SleepTimerPreset.MINUTES_15)
        runCurrent()
        elapse(timeSource, 10.minutes)
        timer.reset()
        runCurrent()

        elapse(timeSource, 10.minutes)
        assertEquals(0, controller.pauseCalls, "重置后应从新的起点重新计满 15 分钟")
        elapse(timeSource, 5.minutes)
        assertEquals(1, controller.pauseCalls)
    }

    @Test
    fun `重复设置覆盖旧定时`() = runTest {
        val timeSource = TestTimeSource()
        val controller = FakeAudioPlayerController()
        controller.emit(playing(track("1")))
        val timer = createTimer(controller, timeSource)

        timer.setPreset(SleepTimerPreset.MINUTES_15)
        runCurrent()
        elapse(timeSource, 5.minutes)
        timer.setPreset(SleepTimerPreset.MINUTES_30)
        runCurrent()

        // 距第一次设置已过 19 分钟，旧定时若未失效早已触发。
        elapse(timeSource, 14.minutes)
        assertEquals(0, controller.pauseCalls)
        assertEquals(SleepTimerPreset.MINUTES_30, timer.state.value.preset)

        elapse(timeSource, 16.minutes + 1.seconds)
        assertEquals(1, controller.pauseCalls)
        assertFalse(timer.state.value.isActive)
    }

    @Test
    fun `手动切歌后播完当前曲目跟随新曲目继续等待`() = runTest {
        val timeSource = TestTimeSource()
        val controller = FakeAudioPlayerController()
        val first = track("1")
        val second = track("2")
        controller.emit(playing(first, positionMs = 199_750L))
        val timer = createTimer(controller, timeSource)

        timer.setPreset(SleepTimerPreset.END_OF_CURRENT_TRACK)
        runCurrent()
        assertTrue(timer.state.value.isActive)
        assertEquals(250L, timer.state.value.remainingMs)

        // 用户手动切到第二首：不暂停，继续等待第二首播完。
        controller.emit(playing(second, positionMs = 0L))
        runCurrent()
        assertEquals(0, controller.pauseCalls)
        assertTrue(timer.state.value.isActive)
        assertEquals(200_000L, timer.state.value.remainingMs)

        // 第二首自然播完，播放器自动续播第三首。
        controller.emit(playing(second, positionMs = 199_500L))
        runCurrent()
        assertEquals(0, controller.pauseCalls)
        controller.emit(playing(track("3"), positionMs = 0L))
        controller.emitNaturalEnd()
        runCurrent()

        assertEquals(1, controller.pauseCalls)
        assertFalse(timer.state.value.isActive)
    }

    @Test
    fun `当前曲目上报自然结束时立即暂停`() = runTest {
        val timeSource = TestTimeSource()
        val controller = FakeAudioPlayerController()
        val only = track("1")
        controller.emit(playing(only, positionMs = 120_000L))
        val timer = createTimer(controller, timeSource)

        timer.setPreset(SleepTimerPreset.END_OF_CURRENT_TRACK)
        runCurrent()

        controller.emit(playing(only, positionMs = 199_800L))
        runCurrent()
        assertEquals(0, controller.pauseCalls)

        controller.emit(playing(only, positionMs = 200_000L, status = PlaybackStatus.ENDED))
        controller.emitNaturalEnd()
        runCurrent()

        assertEquals(1, controller.pauseCalls)
        assertFalse(timer.state.value.isActive)

        // 到期后不再因后续状态变化重复暂停。
        controller.emit(playing(track("2"), positionMs = 0L))
        runCurrent()
        assertEquals(1, controller.pauseCalls)
    }

    @Test
    fun `单曲循环重播时视为自然结束并暂停`() = runTest {
        val timeSource = TestTimeSource()
        val controller = FakeAudioPlayerController()
        val only = track("1")
        controller.emit(playing(only, positionMs = 100_000L))
        val timer = createTimer(controller, timeSource)

        timer.setPreset(SleepTimerPreset.END_OF_CURRENT_TRACK)
        runCurrent()

        controller.emit(playing(only, positionMs = 199_900L))
        runCurrent()
        assertEquals(0, controller.pauseCalls)

        // 手动拖回开头后仍继续等待自然结束。
        controller.emit(playing(only, positionMs = 0L))
        runCurrent()
        assertEquals(0, controller.pauseCalls)
        assertTrue(timer.state.value.isActive)

        controller.emitNaturalEnd()
        runCurrent()
        assertEquals(1, controller.pauseCalls)
        assertFalse(timer.state.value.isActive)
    }
}
