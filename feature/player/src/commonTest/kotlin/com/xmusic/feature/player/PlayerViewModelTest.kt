package com.xmusic.feature.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.source.MusicSourceRepository
import com.xmusic.core.source.SearchResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {

    private class FakePlayerController : AudioPlayerController {
        val mutableState = MutableStateFlow(PlaybackState())
        override val state: StateFlow<PlaybackState> = mutableState.asStateFlow()

        override fun playTrack(track: Track, queue: List<Track>) = Unit
        override fun playQueue(queue: List<Track>, startIndex: Int) = Unit
        override fun togglePlayPause() = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun skipToNext() = Unit
        override fun skipToPrevious() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun setPlaybackMode(mode: PlaybackMode) = Unit
        override fun cyclePlaybackMode() = Unit
        override fun setPreferredQuality(quality: AudioQuality) = Unit
        override fun addToQueue(track: Track) = Unit
        override fun removeFromQueue(index: Int) = Unit
        override fun clearQueue() = Unit
        override fun release() = Unit
    }

    private class FakeSourceRepo : MusicSourceRepository {
        override fun supportedSearchPlatforms() = listOf(MusicPlatform.KW)
        override suspend fun search(platform: MusicPlatform, keyword: String, page: Int, limit: Int) =
            AppResult.Success(SearchResult(emptyList(), 0, page, limit, false))

        override suspend fun getLyric(track: Track): AppResult<LyricData> {
            return AppResult.Success(
                LyricData(
                    rawLrc = "",
                    lines = listOf(
                        LyricLine(1_000L, "第一句"),
                        LyricLine(5_000L, "第二句"),
                        LyricLine(10_000L, "第三句")
                    )
                )
            )
        }

        override suspend fun resolvePlayUrl(track: Track, preferredQuality: AudioQuality, allowFallback: Boolean) =
            AppResult.Failure(AppError.UnsupportedAction("unused"))
    }

    @Test
    fun `二分查找当前高亮歌词索引边界准确`() {
        val lines = listOf(
            LyricLine(1_000L, "A"),
            LyricLine(5_000L, "B"),
            LyricLine(10_000L, "C")
        )
        assertEquals(-1, findActiveLyricIndex(lines, 500L))
        assertEquals(0, findActiveLyricIndex(lines, 1_000L))
        assertEquals(0, findActiveLyricIndex(lines, 4_999L))
        assertEquals(1, findActiveLyricIndex(lines, 5_000L))
        assertEquals(2, findActiveLyricIndex(lines, 25_000L))
    }

    @Test
    fun `切歌自动加载歌词并随进度更新高亮行`() = runTest {
        val controller = FakePlayerController()
        val vm = PlayerViewModel(controller, FakeSourceRepo(), backgroundScope)
        val track = Track("kw_1", "1", "测试歌", "歌手", platform = MusicPlatform.KW)

        controller.mutableState.value = PlaybackState(
            currentTrack = track,
            status = PlaybackStatus.PLAYING,
            positionMs = 6_000L
        )
        runCurrent()

        assertEquals(3, vm.state.value.lyricLines.size)
        assertEquals(1, vm.state.value.activeLyricIndex)

        controller.mutableState.value = controller.mutableState.value.copy(positionMs = 11_000L)
        runCurrent()
        assertEquals(2, vm.state.value.activeLyricIndex)
    }
}
