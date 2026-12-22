package com.xmusic.feature.search

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.ResolvedMusicUrl
import com.xmusic.core.model.SearchHotKeyword
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.source.MusicSourceRepository
import com.xmusic.core.source.SearchResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceTimeBy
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
        var shouldFailPlaylists = false
        var returnEmpty = false
        var lastSingleSearch: Pair<MusicPlatform, String>? = null
        var songSearchCount = 0
        var playlistSearchCount = 0
        var hotLoadCount = 0
        var suggestCalls = mutableListOf<Pair<MusicPlatform?, String>>()
        override fun supportedSearchPlatforms() = listOf(MusicPlatform.KW, MusicPlatform.WY)

        override suspend fun search(
            platform: MusicPlatform,
            keyword: String,
            page: Int,
            limit: Int
        ): AppResult<SearchResult> {
            songSearchCount++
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
            songSearchCount++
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

        override suspend fun searchSongLists(
            platform: MusicPlatform,
            keyword: String,
            page: Int,
            limit: Int
        ): AppResult<SongListPage> {
            playlistSearchCount++
            if (shouldFail || shouldFailPlaylists) return AppResult.Failure(AppError.Network("歌单搜索失败"))
            if (returnEmpty) return AppResult.Success(SongListPage(emptyList(), 0, page, limit, false))
            val item = SongListItem(
                id = "${platform.id}_pl_$page",
                name = "$keyword-歌单-$page",
                author = "歌单作者",
                playCount = 123_456L,
                trackCount = 30,
                platform = platform
            )
            return AppResult.Success(
                SongListPage(
                    items = listOf(item),
                    total = 40,
                    page = page,
                    pageSize = limit,
                    hasMore = page == 1
                )
            )
        }

        override suspend fun searchSongListsAll(
            keyword: String,
            page: Int,
            limit: Int
        ): AppResult<SongListPage> {
            playlistSearchCount++
            if (shouldFail || shouldFailPlaylists) return AppResult.Failure(AppError.Network("歌单搜索失败"))
            val items = listOf(
                SongListItem(id = "kw_pl_$page", name = "$keyword-酷我歌单-$page", author = "作者A", trackCount = 20, platform = MusicPlatform.KW),
                SongListItem(id = "wy_pl_$page", name = "$keyword-网易歌单-$page", author = "作者B", trackCount = 45, platform = MusicPlatform.WY)
            )
            return AppResult.Success(
                SongListPage(
                    items = items,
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

        override suspend fun getHotSearchKeywords(
            platform: MusicPlatform?,
            forceRefresh: Boolean
        ): AppResult<List<SearchHotKeyword>> {
            hotLoadCount++
            val prefix = platform?.id ?: "all"
            return AppResult.Success(
                listOf(
                    SearchHotKeyword("${prefix}_热词1", "热"),
                    SearchHotKeyword("${prefix}_热词2", "热"),
                    SearchHotKeyword("${prefix}_热词3"),
                    SearchHotKeyword("${prefix}_热词4")
                )
            )
        }

        override suspend fun getSearchSuggestions(
            keyword: String,
            platform: MusicPlatform?
        ): AppResult<List<String>> {
            suggestCalls.add(platform to keyword)
            return AppResult.Success(listOf("$keyword 精选", "$keyword Live"))
        }
    }

    private class FakePlayerController : AudioPlayerController {
        override val state: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState())
        var lastPlayed: Track? = null
        var lastPlayedInQueue: Track? = null
        var lastReplacedQueue: List<Track>? = null
        override fun playTrack(track: Track, queue: List<Track>) {
            lastPlayed = track
            lastReplacedQueue = queue
        }
        override fun playTrackInQueue(track: Track) {
            lastPlayedInQueue = track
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
    fun `仅新提交重置结果列表位置标识，重试和切换分类保留标识`() = runTest {
        val vm = SearchViewModel(FakeRepo(), FakePlayerController(), backgroundScope)
        vm.onKeywordChange("晴天")
        vm.search()
        runCurrent()
        val first = vm.state.value.submissionId
        vm.onSelectCategory(SearchCategory.PLAYLIST)
        runCurrent()
        vm.retrySearch()
        runCurrent()
        vm.onKeywordChange("七里香")
        assertEquals(first, vm.state.value.submissionId)
        vm.search()
        assertEquals(first + 1L, vm.state.value.submissionId)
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
        assertEquals("kw_1", player.lastPlayedInQueue?.id)
        assertNull(player.lastReplacedQueue)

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
        assertEquals("请输入歌曲、歌手、专辑或歌单关键词", vm.state.value.keywordError)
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

    @Test
    fun `切换歌单分类按需加载并支持分页与缓存复用`() = runTest {
        val repo = FakeRepo()
        val vm = SearchViewModel(repo, FakePlayerController(), backgroundScope)

        vm.onKeywordChange("周杰伦")
        vm.search()
        runCurrent()

        assertEquals(SearchCategory.SONG, vm.state.value.selectedCategory)
        assertEquals(1, repo.songSearchCount)
        assertEquals(0, repo.playlistSearchCount)

        // 切换到歌单分类，触发首次懒加载
        vm.onSelectCategory(SearchCategory.PLAYLIST)
        runCurrent()

        assertEquals(SearchCategory.PLAYLIST, vm.state.value.selectedCategory)
        assertEquals(1, repo.playlistSearchCount)
        assertEquals(2, vm.state.value.playlists.size)
        assertTrue(vm.state.value.playlistHasMore)

        // 歌单分类自动分页加载下一页直到末页
        vm.loadMore()
        runCurrent()
        assertEquals(2, repo.playlistSearchCount)
        assertEquals(4, vm.state.value.playlists.size)
        assertFalse(vm.state.value.playlistHasMore)

        // 切回歌曲再切回歌单，均复用已加载缓存不重复请求
        vm.onSelectCategory(SearchCategory.SONG)
        runCurrent()
        vm.onSelectCategory(SearchCategory.PLAYLIST)
        runCurrent()
        assertEquals(1, repo.songSearchCount)
        assertEquals(2, repo.playlistSearchCount)
        assertEquals(4, vm.state.value.playlists.size)
    }

    @Test
    fun `歌单分类加载失败可独立重试不影响歌曲结果`() = runTest {
        val repo = FakeRepo().apply { shouldFailPlaylists = true }
        val vm = SearchViewModel(repo, FakePlayerController(), backgroundScope)

        vm.onKeywordChange("晴天")
        vm.search()
        runCurrent()
        assertEquals(2, vm.state.value.tracks.size)

        vm.onSelectCategory(SearchCategory.PLAYLIST)
        runCurrent()
        assertEquals("歌单搜索失败", vm.state.value.playlistErrorMessage)
        assertEquals(2, vm.state.value.tracks.size)

        repo.shouldFailPlaylists = false
        vm.retrySearch()
        runCurrent()
        assertNull(vm.state.value.playlistErrorMessage)
        assertEquals(2, vm.state.value.playlists.size)
    }

    @Test
    fun `热搜词按平台加载且支持换一批与点选直搜`() = runTest {
        val repo = FakeRepo()
        val vm = SearchViewModel(repo, FakePlayerController(), backgroundScope)

        vm.ensureHotKeywordsLoaded()
        runCurrent()
        assertEquals(listOf("all_热词1", "all_热词2", "all_热词3", "all_热词4"), vm.state.value.hotKeywords.map { it.keyword })
        assertEquals(1, repo.hotLoadCount)

        // 同平台再次 ensure 不重复请求
        vm.ensureHotKeywordsLoaded()
        runCurrent()
        assertEquals(1, repo.hotLoadCount)

        // 强制换一批后顺序轮转
        vm.ensureHotKeywordsLoaded(forceRefresh = true)
        runCurrent()
        assertEquals(2, repo.hotLoadCount)
        assertEquals(listOf("all_热词3", "all_热词4", "all_热词1", "all_热词2"), vm.state.value.hotKeywords.map { it.keyword })

        // 切换平台自动刷新对应平台热搜
        vm.onSelectPlatform(MusicPlatform.WY)
        runCurrent()
        assertEquals(listOf("wy_热词1", "wy_热词2", "wy_热词3", "wy_热词4"), vm.state.value.hotKeywords.map { it.keyword })

        // 点击热搜直接触发搜索并退出待搜态
        vm.onSelectHotKeyword("wy_热词1")
        runCurrent()
        assertFalse(vm.state.value.showHistory)
        assertEquals("wy_热词1", vm.state.value.keyword)
        assertEquals(MusicPlatform.WY to "wy_热词1", repo.lastSingleSearch)
    }

    @Test
    fun `实时联想防抖生效且支持填入编辑与点选直搜`() = runTest {
        val repo = FakeRepo()
        val vm = SearchViewModel(repo, FakePlayerController(), backgroundScope, suggestDebounceMs = 200L)

        // 连续快速输入只触发最后一次联想请求
        vm.onKeywordChange("晴")
        advanceTimeBy(100L)
        vm.onKeywordChange("晴天")
        advanceTimeBy(199L)
        runCurrent()
        assertTrue(repo.suggestCalls.isEmpty())

        advanceTimeBy(1L)
        runCurrent()
        assertEquals(listOf<Pair<MusicPlatform?, String>>(null to "晴天"), repo.suggestCalls)
        assertEquals(listOf("晴天 精选", "晴天 Live"), vm.state.value.suggestions)
        assertFalse(vm.state.value.isSuggestionsLoading)

        // 填入联想词继续编辑，不立即提交搜索
        vm.onFillSuggestion("晴天 精选")
        advanceTimeBy(200L)
        runCurrent()
        assertTrue(vm.state.value.showHistory)
        assertEquals("晴天 精选", vm.state.value.keyword)
        assertEquals(0, repo.songSearchCount)
        assertEquals(listOf("晴天 精选 精选", "晴天 精选 Live"), vm.state.value.suggestions)

        // 点选联想词直接发起搜索
        vm.onSelectSuggestion("晴天 精选 Live")
        runCurrent()
        assertFalse(vm.state.value.showHistory)
        assertEquals("晴天 精选 Live", vm.state.value.keyword)
        assertEquals(1, repo.songSearchCount)
    }

    @Test
    fun `点击搜索结果歌曲仅插入当前队列播放而不替换整份搜索列表`() = runTest {
        val repo = FakeRepo()
        val player = FakePlayerController()
        val vm = SearchViewModel(repo, player, backgroundScope)

        vm.onKeywordChange("稻香")
        vm.search()
        runCurrent()
        val target = vm.state.value.tracks.first()

        vm.onTrackClick(target)
        assertEquals(target, player.lastPlayedInQueue)
        assertNull(player.lastReplacedQueue)
    }
}
