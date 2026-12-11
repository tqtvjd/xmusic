package com.xmusic.feature.search

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.source.MusicSourceRepository
import com.xmusic.core.source.SearchResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {

    private class FakeRepo : MusicSourceRepository {
        var shouldFail = false
        var returnEmpty = false
        var lastSingleSearch: Pair<MusicPlatform, String>? = null
        override fun supportedSearchPlatforms() = listOf(MusicPlatform.KW, MusicPlatform.WY)

        override suspend fun search(
            platform: MusicPlatform,
            keyword: String,
            page: Int,
            limit: Int
        ): AppResult<SearchResult> {
            lastSingleSearch = platform to keyword
            if (shouldFail) return AppResult.Failure(AppError.Network("模拟网络失败"))
            if (returnEmpty) return AppResult.Success(SearchResult(emptyList(), 0, page, limit, false))
            val track = Track("${platform.id}_$page", "$page", "$keyword-$page", "歌手", platform = platform)
            return AppResult.Success(
                SearchResult(
                    tracks = listOf(track),
                    total = 40,
                    page = page,
                    pageSize = limit,
                    hasMore = page == 1
                )
            )
        }

        override suspend fun searchAll(
            keyword: String,
            page: Int,
            limit: Int
        ): AppResult<SearchResult> {
            if (shouldFail) return AppResult.Failure(AppError.Network("模拟网络失败"))
            val tracks = listOf(
                Track("kw_$page", "$page", "$keyword-$page", "酷我歌手", platform = MusicPlatform.KW),
                Track("wy_$page", "$page", "$keyword-$page", "网易歌手", platform = MusicPlatform.WY)
            )
            return AppResult.Success(
                SearchResult(
                    tracks = tracks,
                    total = 80,
                    page = page,
                    pageSize = limit,
                    hasMore = page == 1
                )
            )
        }

        override suspend fun getLyric(track: Track) = AppResult.Success(LyricData(""))
        override suspend fun resolvePlayUrl(track: Track, preferredQuality: AudioQuality, allowFallback: Boolean) =
            AppResult.Failure(AppError.UnsupportedAction("unused"))
    }

    private class FakePlayerController : AudioPlayerController {
        override val state: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState())
        var lastPlayed: Track? = null
        override fun playTrack(track: Track, queue: List<Track>) {
            lastPlayed = track
        }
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

    private class RecordingSearchHistoryStorage : SearchHistoryStorage {
        var entries: List<SearchHistoryEntry> = emptyList()
        override fun load(): List<SearchHistoryEntry> = entries
        override fun save(entries: List<SearchHistoryEntry>) {
            this.entries = entries
        }
    }

    @Test
    fun `聚合搜索分页沿用已提交条件且切换平台后可重新提交`() = runTest {
        val repo = FakeRepo()
        val player = FakePlayerController()
        val vm = SearchViewModel(repo, player, backgroundScope)

        // 默认选中聚合搜索（selectedPlatform == null）
        assertNull(vm.state.value.selectedPlatform)
        assertTrue(vm.state.value.isAggregateSearch)

        vm.onKeywordChange("晴天")
        vm.search()
        runCurrent()

        assertEquals(2, vm.state.value.tracks.size)
        assertTrue(vm.state.value.hasMore)

        vm.onKeywordChange("未提交草稿")
        vm.onSelectPlatform(MusicPlatform.WY)
        vm.loadMore()
        runCurrent()
        assertEquals(4, vm.state.value.tracks.size)
        assertFalse(vm.state.value.hasMore)
        assertTrue(vm.state.value.tracks.all { it.name.startsWith("晴天-") })

        // 点击歌曲播放
        vm.onTrackClick(vm.state.value.tracks.first())
        assertEquals("kw_1", player.lastPlayed?.id)

        // 提交草稿后才接收新平台的结果。
        vm.search()
        runCurrent()
        assertEquals(MusicPlatform.WY, vm.state.value.selectedPlatform)
        assertFalse(vm.state.value.isAggregateSearch)
        assertEquals(1, vm.state.value.tracks.size)
        assertEquals("wy_1", vm.state.value.tracks.first().id)

        // 切回聚合搜索后显式提交。
        vm.onSelectPlatform(null)
        vm.search()
        runCurrent()
        assertNull(vm.state.value.selectedPlatform)
        assertEquals(2, vm.state.value.tracks.size)
    }

    @Test
    fun `搜索失败展示中文错误提示`() = runTest {
        val repo = FakeRepo().apply { shouldFail = true }
        val vm = SearchViewModel(repo, FakePlayerController(), backgroundScope)

        vm.onKeywordChange("测试")
        vm.search()
        runCurrent()

        assertEquals("模拟网络失败", vm.state.value.errorMessage)
    }

    @Test
    fun `失败后编辑草稿仍按原条件重试并将空结果与错误区分`() = runTest {
        val repo = FakeRepo().apply { shouldFail = true }
        val vm = SearchViewModel(repo, FakePlayerController(), backgroundScope)
        vm.onKeywordChange("  晴天  ")
        vm.onSelectPlatform(MusicPlatform.KW)
        vm.search()
        assertTrue(vm.state.value.isLoading)
        runCurrent()
        assertEquals("模拟网络失败", vm.state.value.errorMessage)

        vm.onKeywordChange("另一个关键词")
        vm.onSelectPlatform(MusicPlatform.WY)
        assertEquals("模拟网络失败", vm.state.value.errorMessage)
        repo.shouldFail = false
        repo.returnEmpty = true
        vm.retrySearch()
        assertTrue(vm.state.value.isLoading)
        assertEquals("晴天", vm.state.value.keyword)
        assertEquals(MusicPlatform.KW, vm.state.value.selectedPlatform)
        runCurrent()
        assertEquals(MusicPlatform.KW to "晴天", repo.lastSingleSearch)
        assertFalse(vm.state.value.isLoading)
        assertNull(vm.state.value.errorMessage)
        assertTrue(vm.state.value.hasSearched)
        assertTrue(vm.state.value.tracks.isEmpty())
    }

    @Test
    fun `提交搜索时记录历史并按关键词与平台去重置顶`() = runTest {
        val storage = RecordingSearchHistoryStorage()
        val vm = SearchViewModel(
            sourceRepository = FakeRepo(),
            playerController = FakePlayerController(),
            scope = backgroundScope,
            historyStore = SearchHistoryStore(storage)
        )

        vm.onKeywordChange("  晴天  ")
        vm.search()
        runCurrent()
        vm.onSelectPlatform(MusicPlatform.WY)
        vm.onKeywordChange("晴天")
        vm.search()
        runCurrent()

        assertEquals(2, storage.entries.size)
        assertEquals(SearchHistoryEntry("晴天", MusicPlatform.WY), storage.entries.first())

        vm.onSelectPlatform(null)
        vm.onKeywordChange(" 晴天 ")
        vm.search()
        runCurrent()

        // 聚合搜索与指定平台视为两条记录，重复提交仅置顶不新增。
        assertEquals(2, storage.entries.size)
        assertEquals(SearchHistoryEntry("晴天", null), storage.entries.first())
    }

    @Test
    fun `空输入或清空草稿提交不写入历史`() = runTest {
        val storage = RecordingSearchHistoryStorage()
        val vm = SearchViewModel(
            sourceRepository = FakeRepo(),
            playerController = FakePlayerController(),
            scope = backgroundScope,
            historyStore = SearchHistoryStore(storage)
        )

        vm.onKeywordChange("   ")
        vm.search()
        runCurrent()
        assertEquals("请输入歌曲、歌手或专辑关键词", vm.state.value.keywordError)
        assertTrue(storage.entries.isEmpty())

        vm.onKeywordChange("晴天")
        vm.search()
        runCurrent()
        assertEquals(1, storage.entries.size)

        // 清空输入后再次提交属于取消，不写入也不覆盖已有历史。
        vm.onKeywordChange("")
        vm.search()
        runCurrent()
        assertEquals(1, storage.entries.size)
        assertEquals("晴天", storage.entries.single().keyword)
    }
}
