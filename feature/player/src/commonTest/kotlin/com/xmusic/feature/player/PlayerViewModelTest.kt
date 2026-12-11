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
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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

    private class FakeSourceRepo(
        private val lyricProvider: suspend (Track) -> AppResult<LyricData> = {
            AppResult.Success(
                LyricData(
                    rawLrc = "",
                    lines = listOf(
                        LyricLine(1_000L, "第一句"),
                        LyricLine(5_000L, "第二句"),
                        LyricLine(10_000L, "第三句")
                    )
                )
            )
        },
        private val coverProvider: suspend (Track) -> AppResult<String> = {
            AppResult.Failure(AppError.UnsupportedAction("unused"))
        },
        private val cachedLyric: LyricData? = null,
        private val cachedCover: String? = null
    ) : MusicSourceRepository {
        var lyricCalls = 0
        var coverCalls = 0

        override fun supportedSearchPlatforms() = listOf(MusicPlatform.KW)
        override suspend fun search(platform: MusicPlatform, keyword: String, page: Int, limit: Int) =
            AppResult.Success(SearchResult(emptyList(), 0, page, limit, false))

        override fun getCachedLyric(track: Track): LyricData? = cachedLyric

        override fun getCachedCover(track: Track): String? = cachedCover

        override suspend fun getLyric(track: Track): AppResult<LyricData> {
            lyricCalls++
            return lyricProvider(track)
        }

        override suspend fun getCover(track: Track): AppResult<String> {
            coverCalls++
            return coverProvider(track)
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
    fun `重复播放错误会续时且成功播放会清除错误条`() = runTest {
        val controller = FakePlayerController()
        val viewModel = PlayerViewModel(controller, FakeSourceRepo(), backgroundScope)
        val track = Track("kw_1", "1", "测试歌", "歌手", platform = MusicPlatform.KW)
        val failure = PlaybackState(
            currentTrack = track,
            status = PlaybackStatus.ERROR,
            error = AppError.ScriptInitFailed("音源初始化失败"),
            errorRevision = 1
        )

        controller.mutableState.value = failure
        runCurrent()
        assertEquals(false, viewModel.state.value.playbackNotice?.repeatError)
        advanceTimeBy(3_500)

        controller.mutableState.value = failure.copy(status = PlaybackStatus.LOADING, error = null)
        runCurrent()
        assertEquals(1L, viewModel.state.value.playbackNotice?.revision)
        controller.mutableState.value = failure.copy(errorRevision = 2)
        runCurrent()
        assertEquals(true, viewModel.state.value.playbackNotice?.repeatError)

        advanceTimeBy(3_999)
        assertEquals(2L, viewModel.state.value.playbackNotice?.revision)
        advanceTimeBy(1)
        runCurrent()
        assertNull(viewModel.state.value.playbackNotice)

        controller.mutableState.value = failure.copy(errorRevision = 3)
        runCurrent()
        assertEquals(false, viewModel.state.value.playbackNotice?.repeatError)
        controller.mutableState.value = failure.copy(status = PlaybackStatus.PLAYING, error = null, errorRevision = 3)
        runCurrent()
        assertNull(viewModel.state.value.playbackNotice)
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

    @Test
    fun `歌词命中缓存时直接展示且不再请求平台`() = runTest {
        val controller = FakePlayerController()
        val repo = FakeSourceRepo(
            cachedLyric = LyricData(rawLrc = "cached", lines = listOf(LyricLine(1_000L, "缓存歌词")))
        )
        val vm = PlayerViewModel(controller, repo, backgroundScope)
        val track = Track("kw_1", "1", "测试歌", "歌手", platform = MusicPlatform.KW)

        controller.mutableState.value = PlaybackState(
            currentTrack = track,
            status = PlaybackStatus.PLAYING
        )
        runCurrent()

        assertEquals(listOf("缓存歌词"), vm.state.value.lyricLines.map { it.text })
        assertEquals(false, vm.state.value.isLyricLoading)
        assertEquals(0, repo.lyricCalls)
    }

    @Test
    fun `封面命中缓存时直接回填且不再请求平台`() = runTest {
        val controller = FakePlayerController()
        val repo = FakeSourceRepo(cachedCover = "https://cached.jpg")
        val vm = PlayerViewModel(controller, repo, backgroundScope)
        val track = Track("kw_1", "1", "测试歌", "歌手", platform = MusicPlatform.KW)

        controller.mutableState.value = PlaybackState(
            currentTrack = track,
            status = PlaybackStatus.PLAYING
        )
        runCurrent()

        assertEquals("https://cached.jpg", vm.state.value.playback.currentTrack?.coverUrl)
        assertEquals(0, repo.coverCalls)
    }

    @Test
    fun `未导入音源时错误提示指向音源导入`() {
        val message = formatFriendlyError(
            AppError.ScriptInitFailed("尚未加载并初始化音源脚本")
        )
        assertEquals("请先在「设置 - 自定义音源」中导入音源。", message)
    }

    @Test
    fun `已导入但初始化失败时保留初始化失败提示`() {
        val message = formatFriendlyError(
            AppError.ScriptInitFailed("音源初始化失败: unexpected token")
        )
        assertEquals("音源初始化失败，请检查脚本后重试。", message)
    }
}
