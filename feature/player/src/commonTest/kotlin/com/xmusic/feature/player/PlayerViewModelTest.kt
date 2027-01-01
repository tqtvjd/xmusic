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
import com.xmusic.core.model.SwitchSourceCandidate
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.player.LYRIC_OFFSET_LIMIT_MS
import com.xmusic.core.player.LYRIC_OFFSET_STEP_MS
import com.xmusic.core.player.LyricOffsetStorage
import com.xmusic.core.player.LyricOffsetStore
import com.xmusic.core.player.findActiveLyricIndex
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
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {

    private class FakePlayerController : AudioPlayerController {
        val mutableState = MutableStateFlow(PlaybackState())
        var lastSeekMs: Long? = null
        var switchRequest: Pair<Track, Track?>? = null
        override fun switchTrackSource(replacement: Track, targetTrack: Track?) {
            switchRequest = replacement to targetTrack
        }
        override val state: StateFlow<PlaybackState> = mutableState.asStateFlow()

        override fun playTrack(track: Track, queue: List<Track>) = Unit
        override fun playQueue(queue: List<Track>, startIndex: Int) = Unit
        override fun togglePlayPause() = Unit
        override fun play() = Unit
        override fun pause() = Unit
        override fun skipToNext() = Unit
        override fun skipToPrevious() = Unit
        override fun seekTo(positionMs: Long) {
            lastSeekMs = positionMs
        }

        override fun setPlaybackMode(mode: PlaybackMode) = Unit
        override fun cyclePlaybackMode() = Unit
        override fun setPreferredQuality(quality: AudioQuality) = Unit
        override fun addToQueue(track: Track) = Unit
        override fun removeFromQueue(index: Int) = Unit
        override fun clearQueue() = Unit
        override fun release() = Unit
    }

    private class InMemoryLyricOffsetStorage(
        var saved: Map<String, Long> = emptyMap()
    ) : LyricOffsetStorage {
        override fun load(): Map<String, Long> = saved
        override fun save(offsets: Map<String, Long>) {
            saved = offsets
        }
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
        private val cachedCover: String? = null,
        private val switchCandidatesProvider: suspend (Track, List<MusicPlatform>?) -> AppResult<List<com.xmusic.core.model.SwitchSourceCandidate>> = { _, _ ->
            AppResult.Success(emptyList())
        }
    ) : MusicSourceRepository {
        var lyricCalls = 0
        var coverCalls = 0
        val requestedSwitchPlatforms = mutableListOf<List<MusicPlatform>?>()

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

        override suspend fun findSwitchSourceCandidates(
            track: Track,
            platforms: List<MusicPlatform>?,
            limitPerPlatform: Int,
            forceRefresh: Boolean
        ): AppResult<List<com.xmusic.core.model.SwitchSourceCandidate>> {
            requestedSwitchPlatforms.add(platforms)
            return switchCandidatesProvider(track, platforms)
        }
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
    fun `封面补全已下沉至播控层时 ViewModel 直接透传状态且不重复请求封面`() = runTest {
        val controller = FakePlayerController()
        val repo = FakeSourceRepo(cachedCover = "https://cached.jpg")
        val vm = PlayerViewModel(controller, repo, backgroundScope)
        val track = Track("kw_1", "1", "测试歌", "歌手", coverUrl = "https://from-controller.jpg", platform = MusicPlatform.KW)

        controller.mutableState.value = PlaybackState(
            currentTrack = track,
            status = PlaybackStatus.PLAYING
        )
        runCurrent()

        assertEquals("https://from-controller.jpg", vm.state.value.playback.currentTrack?.coverUrl)
        assertEquals(0, repo.coverCalls)
    }

    @Test
    fun `切歌后按平台与曲目恢复各自偏移`() = runTest {
        val controller = FakePlayerController()
        val storage = InMemoryLyricOffsetStorage()
        val vm = PlayerViewModel(
            controller,
            FakeSourceRepo(),
            backgroundScope,
            LyricOffsetStore(storage)
        )
        val trackA = Track("kw_1", "1", "第一首", "歌手", platform = MusicPlatform.KW)
        val trackB = Track("kw_2", "2", "第二首", "歌手", platform = MusicPlatform.KW)

        controller.mutableState.value = PlaybackState(
            currentTrack = trackA,
            status = PlaybackStatus.PLAYING,
            positionMs = 5_500L
        )
        runCurrent()
        vm.nudgeLyricOffset(1_000L)
        runCurrent()
        assertEquals(1_000L, vm.state.value.lyricOffsetMs)
        assertEquals(0, vm.state.value.activeLyricIndex)
        assertEquals(mapOf("kw:kw_1" to 1_000L), storage.saved)

        controller.mutableState.value = PlaybackState(
            currentTrack = trackB,
            status = PlaybackStatus.PLAYING,
            positionMs = 5_500L
        )
        runCurrent()
        assertEquals(0L, vm.state.value.lyricOffsetMs)
        assertEquals(1, vm.state.value.activeLyricIndex)

        controller.mutableState.value = PlaybackState(
            currentTrack = trackA,
            status = PlaybackStatus.PLAYING,
            positionMs = 5_500L
        )
        runCurrent()
        assertEquals(1_000L, vm.state.value.lyricOffsetMs)
        assertEquals(0, vm.state.value.activeLyricIndex)
    }

    @Test
    fun `点击歌词按正负偏移跳转`() = runTest {
        val controller = FakePlayerController()
        val vm = PlayerViewModel(controller, FakeSourceRepo(), backgroundScope)
        val track = Track("kw_1", "1", "测试歌", "歌手", platform = MusicPlatform.KW)

        controller.mutableState.value = PlaybackState(
            currentTrack = track,
            status = PlaybackStatus.PLAYING,
            positionMs = 6_000L
        )
        runCurrent()

        vm.seekToLyricLine(1)
        assertEquals(5_000L, controller.lastSeekMs)

        vm.nudgeLyricOffset(2_000L)
        runCurrent()
        vm.seekToLyricLine(1)
        assertEquals(7_000L, controller.lastSeekMs)

        vm.nudgeLyricOffset(-2_500L)
        runCurrent()
        assertEquals(-500L, vm.state.value.lyricOffsetMs)
        vm.seekToLyricLine(1)
        assertEquals(4_500L, controller.lastSeekMs)

        controller.lastSeekMs = null
        vm.seekToLyricLine(99)
        assertNull(controller.lastSeekMs)
    }

    @Test
    fun `偏移重启后恢复且边界钳制与归零生效`() = runTest {
        val controller = FakePlayerController()
        val storage = InMemoryLyricOffsetStorage()
        val track = Track("kw_1", "1", "测试歌", "歌手", platform = MusicPlatform.KW)

        val first = PlayerViewModel(
            controller,
            FakeSourceRepo(),
            backgroundScope,
            LyricOffsetStore(storage)
        )
        controller.mutableState.value = PlaybackState(
            currentTrack = track,
            status = PlaybackStatus.PLAYING
        )
        runCurrent()

        repeat(30) { first.nudgeLyricOffset(LYRIC_OFFSET_STEP_MS) }
        runCurrent()
        assertEquals(LYRIC_OFFSET_LIMIT_MS, first.state.value.lyricOffsetMs)
        assertEquals(LYRIC_OFFSET_LIMIT_MS, storage.saved["kw:kw_1"])

        // 模拟重启：新的 ViewModel 从同一份存储读回偏移
        val restarted = PlayerViewModel(
            controller,
            FakeSourceRepo(),
            backgroundScope,
            LyricOffsetStore(storage)
        )
        runCurrent()
        assertEquals(LYRIC_OFFSET_LIMIT_MS, restarted.state.value.lyricOffsetMs)

        // 负方向与正方向同为 ±10 秒，不再受首行时间限制
        restarted.nudgeLyricOffset(-1_000_000L)
        runCurrent()
        assertEquals(-LYRIC_OFFSET_LIMIT_MS, restarted.state.value.lyricOffsetMs)

        restarted.resetLyricOffset()
        runCurrent()
        assertEquals(0L, restarted.state.value.lyricOffsetMs)
        assertTrue(storage.saved.isEmpty())
    }

    @Test
    fun `首行为0秒时仍可负向提前到10秒`() = runTest {
        val controller = FakePlayerController()
        val repo = FakeSourceRepo(
            lyricProvider = {
                AppResult.Success(
                    LyricData(
                        rawLrc = "",
                        lines = listOf(LyricLine(0L, "前奏"), LyricLine(4_000L, "第一句"))
                    )
                )
            }
        )
        val storage = InMemoryLyricOffsetStorage()
        val vm = PlayerViewModel(controller, repo, backgroundScope, LyricOffsetStore(storage))
        val track = Track("kw_1", "1", "测试歌", "歌手", platform = MusicPlatform.KW)

        controller.mutableState.value = PlaybackState(
            currentTrack = track,
            status = PlaybackStatus.PLAYING
        )
        runCurrent()

        vm.nudgeLyricOffset(-LYRIC_OFFSET_STEP_MS)
        runCurrent()
        assertEquals(-500L, vm.state.value.lyricOffsetMs)
        assertEquals(mapOf("kw:kw_1" to -500L), storage.saved)

        repeat(30) { vm.nudgeLyricOffset(-LYRIC_OFFSET_STEP_MS) }
        runCurrent()
        assertEquals(-LYRIC_OFFSET_LIMIT_MS, vm.state.value.lyricOffsetMs)

        // 正方向不受影响
        vm.nudgeLyricOffset(LYRIC_OFFSET_STEP_MS)
        runCurrent()
        assertEquals(-LYRIC_OFFSET_LIMIT_MS + LYRIC_OFFSET_STEP_MS, vm.state.value.lyricOffsetMs)
    }

    @Test
    fun `负偏移下点击首行高亮首行且越过下一行后交回推导`() = runTest {
        val controller = FakePlayerController()
        val vm = PlayerViewModel(controller, FakeSourceRepo(), backgroundScope)
        val track = Track("kw_1", "1", "测试歌", "歌手", platform = MusicPlatform.KW)

        // 歌词行为 1.0s / 5.0s / 10.0s
        controller.mutableState.value = PlaybackState(
            currentTrack = track,
            status = PlaybackStatus.PLAYING,
            positionMs = 20_000L
        )
        runCurrent()

        vm.nudgeLyricOffset(-LYRIC_OFFSET_LIMIT_MS)
        runCurrent()
        assertEquals(-LYRIC_OFFSET_LIMIT_MS, vm.state.value.lyricOffsetMs)

        // 提前 10 秒时首行显示时刻为负，点击后跳转被钳到 0，但高亮仍是刚点的首行
        vm.seekToLyricLine(0)
        assertEquals(0L, controller.lastSeekMs)
        assertEquals(0, vm.state.value.activeLyricIndex)

        // 播控回传 0 秒：接管区间为 [0, 4s]，首行继续高亮
        controller.mutableState.value = controller.mutableState.value.copy(positionMs = 0L)
        runCurrent()
        assertEquals(0, vm.state.value.activeLyricIndex)

        // 位置走到 4.0s 之后：接管结束，高亮交回按播放位置推导
        controller.mutableState.value = controller.mutableState.value.copy(positionMs = 4_001L)
        runCurrent()
        assertEquals(2, vm.state.value.activeLyricIndex)
        assertEquals(
            2,
            findActiveLyricIndex(vm.state.value.lyricLines, 4_001L, -LYRIC_OFFSET_LIMIT_MS)
        )
    }

    @Test
    fun `点击接管期间调整偏移会结束接管`() = runTest {
        val controller = FakePlayerController()
        val vm = PlayerViewModel(controller, FakeSourceRepo(), backgroundScope)
        val track = Track("kw_1", "1", "测试歌", "歌手", platform = MusicPlatform.KW)

        controller.mutableState.value = PlaybackState(
            currentTrack = track,
            status = PlaybackStatus.PLAYING,
            positionMs = 6_000L
        )
        runCurrent()
        assertEquals(1, vm.state.value.activeLyricIndex)

        // 点击第三行（10s）后跳转并被接管为当前高亮行
        vm.seekToLyricLine(2)
        assertEquals(10_000L, controller.lastSeekMs)
        assertEquals(2, vm.state.value.activeLyricIndex)

        controller.mutableState.value = controller.mutableState.value.copy(positionMs = 10_000L)
        runCurrent()
        assertEquals(2, vm.state.value.activeLyricIndex)

        // 调整偏移后接管结束，高亮立刻回到按播放位置推导
        vm.nudgeLyricOffset(1_500L)
        runCurrent()
        assertEquals(1_500L, vm.state.value.lyricOffsetMs)
        assertEquals(
            findActiveLyricIndex(vm.state.value.lyricLines, 10_000L, 1_500L),
            vm.state.value.activeLyricIndex
        )
        assertEquals(1, vm.state.value.activeLyricIndex)
    }

    @Test
    fun `切歌会清除点击接管`() = runTest {
        val controller = FakePlayerController()
        val vm = PlayerViewModel(controller, FakeSourceRepo(), backgroundScope)
        val trackA = Track("kw_1", "1", "第一首", "歌手", platform = MusicPlatform.KW)
        val trackB = Track("kw_2", "2", "第二首", "歌手", platform = MusicPlatform.KW)

        controller.mutableState.value = PlaybackState(
            currentTrack = trackA,
            status = PlaybackStatus.PLAYING,
            positionMs = 2_000L
        )
        runCurrent()
        vm.seekToLyricLine(2)
        assertEquals(2, vm.state.value.activeLyricIndex)

        controller.mutableState.value = PlaybackState(
            currentTrack = trackB,
            status = PlaybackStatus.PLAYING,
            positionMs = 2_000L
        )
        runCurrent()
        assertEquals(0, vm.state.value.activeLyricIndex)
    }

    @Test
    fun `已存偏移不再按首行时间收敛`() = runTest {
        val controller = FakePlayerController()
        val storage = InMemoryLyricOffsetStorage(mapOf("kw:kw_1" to -3_000L))
        val vm = PlayerViewModel(
            controller,
            FakeSourceRepo(),
            backgroundScope,
            LyricOffsetStore(storage)
        )
        val track = Track("kw_1", "1", "测试歌", "歌手", platform = MusicPlatform.KW)

        controller.mutableState.value = PlaybackState(
            currentTrack = track,
            status = PlaybackStatus.PLAYING
        )
        runCurrent()

        // 首行 1.0s，但负偏移不按首行收敛，读回的 −3.0s 原样生效
        assertEquals(-3_000L, vm.state.value.lyricOffsetMs)
        assertEquals(-3_000L, storage.saved["kw:kw_1"])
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

    @Test
    fun `歌词超时展示友好错误且点击重试可重新加载成功`() = runTest {
        val controller = FakePlayerController()
        var attempt = 0
        val repo = FakeSourceRepo(
            lyricProvider = {
                attempt++
                if (attempt == 1) {
                    AppResult.Failure(AppError.Timeout("网络请求超时（15000ms）"))
                } else {
                    AppResult.Success(
                        LyricData(
                            rawLrc = "[00:01.00]重试成功",
                            lines = listOf(LyricLine(1_000L, "重试成功"))
                        )
                    )
                }
            }
        )
        val vm = PlayerViewModel(controller, repo, backgroundScope)
        val track = Track("kw_1", "1", "测试歌", "歌手", platform = MusicPlatform.KW)

        controller.mutableState.value = PlaybackState(
            currentTrack = track,
            status = PlaybackStatus.PLAYING
        )
        runCurrent()

        assertEquals("网络请求超时，请检查网络连接后重试。", vm.state.value.lyricError)
        assertEquals(0, vm.state.value.lyricLines.size)

        vm.retryLoadLyric()
        runCurrent()

        assertNull(vm.state.value.lyricError)
        assertEquals(1, vm.state.value.lyricLines.size)
        assertEquals("重试成功", vm.state.value.lyricLines.first().text)
        assertEquals(2, repo.lyricCalls)
    }

    @Test
    fun `后台切歌不主动拉取歌词，回前台后按需补拉`() = runTest {
        val controller = FakePlayerController()
        val repo = FakeSourceRepo()
        val vm = PlayerViewModel(controller, repo, backgroundScope)
        val trackA = Track("kw_1", "1", "第一首", "歌手", platform = MusicPlatform.KW)
        val trackB = Track("kw_2", "2", "第二首", "歌手", platform = MusicPlatform.KW)

        controller.mutableState.value = PlaybackState(currentTrack = trackA, status = PlaybackStatus.PLAYING)
        runCurrent()
        assertEquals(1, repo.lyricCalls)
        assertEquals(3, vm.state.value.lyricLines.size)

        // 退后台后切到第二首：清空旧歌词但不触发平台拉词请求
        vm.setLyricDemandActive(false)
        controller.mutableState.value = PlaybackState(currentTrack = trackB, status = PlaybackStatus.PLAYING)
        runCurrent()
        assertEquals(1, repo.lyricCalls)
        assertEquals(0, vm.state.value.lyricLines.size)

        // 回到前台后立即同步进入加载态并按需补拉第二首歌词
        vm.setLyricDemandActive(true)
        assertEquals(true, vm.state.value.isLyricLoading)
        runCurrent()
        assertEquals(2, repo.lyricCalls)
        assertEquals(3, vm.state.value.lyricLines.size)
    }

    @Test
    fun `后台切歌再切回原歌后回前台不会永久空白`() = runTest {
        val controller = FakePlayerController()
        val repo = FakeSourceRepo()
        val vm = PlayerViewModel(controller, repo, backgroundScope)
        val trackA = Track("kw_1", "1", "第一首", "歌手", platform = MusicPlatform.KW)
        val trackB = Track("kw_2", "2", "第二首", "歌手", platform = MusicPlatform.KW)

        controller.mutableState.value = PlaybackState(currentTrack = trackA, status = PlaybackStatus.PLAYING)
        runCurrent()
        assertEquals(1, repo.lyricCalls)
        assertEquals(3, vm.state.value.lyricLines.size)

        // 退后台 -> 切 B -> 再切回 A
        vm.setLyricDemandActive(false)
        controller.mutableState.value = PlaybackState(currentTrack = trackB, status = PlaybackStatus.PLAYING)
        runCurrent()
        controller.mutableState.value = PlaybackState(currentTrack = trackA, status = PlaybackStatus.PLAYING)
        runCurrent()
        assertEquals(1, repo.lyricCalls)
        assertEquals(0, vm.state.value.lyricLines.size)

        // 回到前台必须重新拉取 A 的歌词，不能因旧键残留而卡死在暂无歌词
        vm.setLyricDemandActive(true)
        assertEquals(true, vm.state.value.isLyricLoading)
        runCurrent()
        assertEquals(2, repo.lyricCalls)
        assertEquals(3, vm.state.value.lyricLines.size)
    }

    @Test
    fun `拉词在途中退后台会取消请求且回前台后重新拉取`() = runTest {
        val controller = FakePlayerController()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        var attempts = 0
        val repo = FakeSourceRepo(
            lyricProvider = {
                attempts++
                if (attempts == 1) gate.await()
                AppResult.Success(
                    LyricData(rawLrc = "", lines = listOf(LyricLine(1_000L, "恢复后的歌词")))
                )
            }
        )
        val vm = PlayerViewModel(controller, repo, backgroundScope)
        val trackA = Track("kw_1", "1", "第一首", "歌手", platform = MusicPlatform.KW)

        controller.mutableState.value = PlaybackState(currentTrack = trackA, status = PlaybackStatus.PLAYING)
        runCurrent()
        assertEquals(1, attempts)
        assertEquals(true, vm.state.value.isLyricLoading)

        // 拉词尚未返回时退后台：取消在途请求，停止 loading
        vm.setLyricDemandActive(false)
        assertEquals(false, vm.state.value.isLyricLoading)
        gate.complete(Unit)
        runCurrent()
        assertEquals(0, vm.state.value.lyricLines.size)

        // 回前台后重新发起拉词并展示
        vm.setLyricDemandActive(true)
        assertEquals(true, vm.state.value.isLyricLoading)
        runCurrent()
        assertEquals(2, attempts)
        assertEquals(listOf("恢复后的歌词"), vm.state.value.lyricLines.map { it.text })
    }

    @Test
    fun 换源后弹窗置顶实际音源且切换仍定位原队列曲目() = runTest {
        val original = Track("1", "1", "曲目", "歌手", platform = MusicPlatform.KG)
        val active = original.copy(platform = MusicPlatform.WY)
        val another = original.copy(platform = MusicPlatform.KW)
        val controller = FakePlayerController()
        controller.mutableState.value = PlaybackState(
            currentTrack = original, isSourceSwitched = true, activeSourceTrack = active,
            activeSourcePlatform = active.platform
        )
        val repo = FakeSourceRepo(switchCandidatesProvider = { _, _ ->
            AppResult.Success(listOf(active, active, another).map { SwitchSourceCandidate(it, 100, "最佳匹配") })
        })
        val vm = PlayerViewModel(controller, repo, backgroundScope)
        vm.openSwitchSource(original)
        runCurrent()
        val state = vm.switchSourceState.value
        assertEquals(active, state.activeTrack)
        assertEquals(listOf(original, another), state.otherCandidates().map { it.track })
        assertEquals(listOf(another), state.copy(originalSupported = false).otherCandidates().map { it.track })
        vm.selectSwitchSourceCandidate(another)
        assertEquals(another, controller.switchRequest?.first)
        assertEquals(original, controller.switchRequest?.second)
        vm.openSwitchSource(another)
        runCurrent()
        assertNull(vm.switchSourceState.value.activeTrack)
        vm.openSwitchSource(original)
        controller.mutableState.value = PlaybackState(currentTrack = original)
        runCurrent()
        assertNull(vm.switchSourceState.value.activeTrack)
    }

    @Test
    fun `手动换源按当前脚本支持平台剪枝且无其他支持平台时不发起搜索`() = runTest {
        val controller = FakePlayerController()
        val repo = FakeSourceRepo()
        val kwTrack = Track("kw_1", "1", "晴天", "周杰伦", platform = MusicPlatform.KW)

        val vmWithWyTx = PlayerViewModel(
            playerController = controller,
            sourceRepository = repo,
            scope = backgroundScope,
            supportedSwitchPlatforms = { setOf(MusicPlatform.KW, MusicPlatform.WY, MusicPlatform.TX) }
        )
        vmWithWyTx.openSwitchSource(kwTrack)
        runCurrent()
        assertEquals(1, repo.requestedSwitchPlatforms.size)
        assertEquals(setOf(MusicPlatform.WY, MusicPlatform.TX), repo.requestedSwitchPlatforms.first()?.toSet())

        // 仅支持原曲所在平台 KW 时，不应发起无效跨平台搜索，直接结束 loading 返回空列表
        val repoSingle = FakeSourceRepo()
        val vmOnlyKw = PlayerViewModel(
            playerController = controller,
            sourceRepository = repoSingle,
            scope = backgroundScope,
            supportedSwitchPlatforms = { setOf(MusicPlatform.KW) }
        )
        vmOnlyKw.openSwitchSource(kwTrack)
        runCurrent()
        assertEquals(0, repoSingle.requestedSwitchPlatforms.size)
        assertEquals(false, vmOnlyKw.switchSourceState.value.isLoading)
        assertTrue(vmOnlyKw.switchSourceState.value.candidates.isEmpty())
    }

    @Test
    fun `换源失败回滚恢复播放后后续进度推进不会提前清除错误提示`() = runTest {
        val controller = FakePlayerController()
        val vm = PlayerViewModel(controller, FakeSourceRepo(), backgroundScope)
        val track = Track("kw_1", "1", "测试歌", "歌手", platform = MusicPlatform.KW)
        val rollbackErr = AppError.PlaybackError("换源失败（无版权），已恢复原音源播放")

        controller.mutableState.value = PlaybackState(
            currentTrack = track,
            status = PlaybackStatus.PLAYING,
            positionMs = 10_000L,
            error = rollbackErr,
            errorRevision = 1
        )
        runCurrent()
        assertEquals("换源失败（无版权），已恢复原音源播放", vm.state.value.playbackNotice?.message)

        // 模拟引擎随后推送播放进度心跳（error 仍保留、errorRevision 未变）
        controller.mutableState.value = controller.mutableState.value.copy(positionMs = 10_500L)
        runCurrent()
        assertEquals("换源失败（无版权），已恢复原音源播放", vm.state.value.playbackNotice?.message)
    }
}
