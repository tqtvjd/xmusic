package com.xmusic.feature.discover

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LeaderboardItem
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.SongListDetail
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.SongListSort
import com.xmusic.core.model.SongListTag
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverViewModelsTest {
    @Test
    fun detailDescriptionHeightFollowsProgress() {
        // 两行收起、八行展开，反向或中断时同一进度对应同一高度。
        assertEquals(34, detailDescHeight(34, 136, 0f))
        assertEquals(85, detailDescHeight(34, 136, .5f))
        assertEquals(136, detailDescHeight(34, 136, 1f))
        assertEquals(17, detailDescHeight(34, 17, 0f))
        assertEquals(1024, detailDescHeight(34, 1024, 1f))
    }


    private class FakeRepo : MusicSourceRepository {
        var boardFailure = false
        var boardEmpty = false
        val boardRequests = mutableListOf<Pair<MusicPlatform, String>>()
        var songListFailure = false
        var songListEmpty = false
        var detailFailure = false
        var detailEmpty = false
        val songListRequests = mutableListOf<Triple<MusicPlatform, String?, String?>>()
        val detailRequests = mutableListOf<Pair<MusicPlatform, String>>()
        override fun supportedSearchPlatforms() = listOf(MusicPlatform.WY, MusicPlatform.KW, MusicPlatform.KG)
        override suspend fun search(platform: MusicPlatform, keyword: String, page: Int, limit: Int) =
            AppResult.Success(SearchResult(emptyList(), 0, page, limit, false))

        override suspend fun getLyric(track: Track) = AppResult.Success(LyricData(""))
        override suspend fun resolvePlayUrl(track: Track, preferredQuality: AudioQuality, allowFallback: Boolean) =
            AppResult.Failure(AppError.UnsupportedAction("unused"))

        override suspend fun getSongLists(
            platform: MusicPlatform,
            sort: SongListSort,
            page: Int,
            limit: Int,
            sortId: String?,
            tagId: String?
        ): AppResult<SongListPage> {
            songListRequests += Triple(platform, sortId, tagId)
            if (songListFailure) return AppResult.Failure(AppError.Network("歌单请求失败"))
            if (songListEmpty) return AppResult.Success(SongListPage(emptyList(), 0, page, limit, false))
            return AppResult.Success(
                SongListPage(
                    items = listOf(
                        SongListItem(
                            id = "${platform.id}_${sort.id}_$page",
                            name = "${platform.displayName}-${sort.displayName}-$page",
                            platform = platform
                        )
                    ),
                    total = 60,
                    page = page,
                    pageSize = limit,
                    hasMore = page == 1
                )
            )
        }

        override suspend fun getSongListDetail(
            platform: MusicPlatform,
            listId: String,
            page: Int,
            limit: Int
        ): AppResult<SongListDetail> {
            detailRequests += platform to listId
            if (detailFailure) return AppResult.Failure(AppError.Network("歌单曲目请求失败"))
            val info = SongListItem(listId, "测试歌单", platform = platform)
            if (detailEmpty) return AppResult.Success(SongListDetail(info, emptyList(), 0, page, limit, false))
            val tracks = listOf(Track("${platform.id}_1", "1", "歌1", "歌手", platform = platform))
            return AppResult.Success(SongListDetail(info, tracks, 1, page, limit, false))
        }

        override fun getLeaderboards(platform: MusicPlatform): List<LeaderboardItem> {
            return listOf(
                LeaderboardItem("${platform.id}_hot", "hot", "热歌榜", platform),
                LeaderboardItem("${platform.id}_new", "new", "新歌榜", platform)
            )
        }

        override suspend fun getLeaderboardTracks(
            platform: MusicPlatform,
            bangId: String,
            page: Int,
            limit: Int
        ): AppResult<SearchResult> {
            boardRequests += platform to bangId
            if (boardFailure) return AppResult.Failure(AppError.Network("模拟榜单网络失败"))
            if (boardEmpty) return AppResult.Success(SearchResult(emptyList(), 0, page, limit, false))
            if (platform == MusicPlatform.KG) {
                val track = Track("kg_$page", "$page", "第${page}页", "歌手", platform = platform)
                return AppResult.Success(SearchResult(listOf(track), 205, page, limit, page < 3))
            }
            val tracks = listOf(Track("${platform.id}_$bangId", bangId, "榜单歌-$bangId", "歌手", platform = platform))
            return AppResult.Success(SearchResult(tracks, 1, page, limit, false))
        }
    }

    @Test
    fun `酷狗排行榜取完所有页并按榜单顺序播放`() = runTest {
        val player = FakePlayerController()
        val viewModel = LeaderboardViewModel(FakeRepo(), player, this, initialPlatform = MusicPlatform.KG)

        viewModel.ensureLoaded()
        runCurrent()
        viewModel.playAll()

        assertEquals(listOf("kg_1", "kg_2", "kg_3"), viewModel.state.value.tracks.map { it.id })
        assertEquals(viewModel.state.value.tracks, player.lastQueue)
    }

    private class FakePlayerController : AudioPlayerController {
        override val state: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState())
        var lastQueue: List<Track> = emptyList()
        override fun playTrack(track: Track, queue: List<Track>) {
            lastQueue = queue
        }
        override fun playQueue(queue: List<Track>, startIndex: Int) {
            lastQueue = queue
        }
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

    @Test
    fun `歌单加载排序切换分页与详情播放全部`() = runTest {
        val player = FakePlayerController()
        val vm = SongListViewModel(FakeRepo(), player, backgroundScope)

        vm.ensureLoaded()
        runCurrent()
        assertEquals(1, vm.state.value.items.size)
        assertTrue(vm.state.value.hasMore)

        vm.loadMore()
        runCurrent()
        assertEquals(2, vm.state.value.items.size)

        vm.selectSort(SongListSort.NEW)
        runCurrent()
        assertEquals("wy_new_1", vm.state.value.items.first().id)

        vm.openDetail(vm.state.value.items.first())
        runCurrent()
        assertEquals(1, vm.detailState.value.tracks.size)

        vm.playAllDetailTracks()
        assertEquals(1, player.lastQueue.size)
    }

    @Test
    fun `广场重试保留平台排序与标签且不展示其他筛选的旧歌单`() = runTest {
        val repo = FakeRepo()
        val vm = SongListViewModel(repo, FakePlayerController(), backgroundScope)
        vm.ensureLoaded()
        runCurrent()
        assertTrue(vm.state.value.items.isNotEmpty())

        repo.songListFailure = true
        vm.selectPlatform(MusicPlatform.KW)
        vm.selectSort(SongListSort.NEW)
        vm.selectTag(SongListTag("cantonese", "粤语"))
        assertTrue(vm.state.value.isLoading)
        assertTrue(vm.state.value.items.isEmpty())
        runCurrent()
        assertEquals("歌单请求失败", vm.state.value.errorMessage)
        val selection = Triple(MusicPlatform.KW, "new", "cantonese")
        assertEquals(selection, repo.songListRequests.last())

        repo.songListFailure = false
        repo.songListEmpty = true
        vm.refresh()
        assertTrue(vm.state.value.isLoading)
        runCurrent()
        assertEquals(listOf(selection, selection), repo.songListRequests.takeLast(2))
        assertNull(vm.state.value.errorMessage)
        assertTrue(vm.state.value.items.isEmpty())
    }

    @Test
    fun `歌单详情重试沿用当前歌单的标识与来源平台`() = runTest {
        val repo = FakeRepo().apply { detailFailure = true }
        val vm = SongListViewModel(repo, FakePlayerController(), backgroundScope)
        val playlist = SongListItem("my-list", "测试歌单", platform = MusicPlatform.KW)
        vm.openDetail(playlist)
        runCurrent()
        assertEquals("歌单曲目请求失败", vm.detailState.value.errorMessage)

        repo.detailFailure = false
        repo.detailEmpty = true
        vm.retryDetail()
        assertTrue(vm.detailState.value.isLoading)
        assertEquals(playlist, vm.detailState.value.songList)
        runCurrent()
        assertEquals(List(2) { MusicPlatform.KW to "my-list" }, repo.detailRequests)
        assertNull(vm.detailState.value.errorMessage)
        assertTrue(vm.detailState.value.tracks.isEmpty())
    }

    @Test
    fun `排行榜初始化与切榜加载`() = runTest {
        val player = FakePlayerController()
        val vm = LeaderboardViewModel(FakeRepo(), player, backgroundScope)

        vm.ensureLoaded()
        runCurrent()
        assertEquals("hot", vm.state.value.selectedBoardId)
        assertEquals("榜单歌-hot", vm.state.value.tracks.first().name)

        vm.selectBoard("new")
        runCurrent()
        assertEquals("榜单歌-new", vm.state.value.tracks.first().name)

        vm.playAll()
        assertEquals(1, player.lastQueue.size)
    }

    @Test
    fun `榜单失败重试保留已选平台和榜单并正确显示空结果`() = runTest {
        val repo = FakeRepo()
        val vm = LeaderboardViewModel(repo, FakePlayerController(), backgroundScope)
        vm.selectPlatform(MusicPlatform.KW)
        runCurrent()
        repo.boardFailure = true
        vm.selectBoard("new")
        assertTrue(vm.state.value.isLoading)
        runCurrent()
        assertEquals("模拟榜单网络失败", vm.state.value.errorMessage)
        vm.ensureLoaded()
        runCurrent()
        assertEquals("new", vm.state.value.selectedBoardId)

        repo.boardFailure = false
        repo.boardEmpty = true
        vm.refresh()
        assertTrue(vm.state.value.isLoading)
        runCurrent()
        assertEquals(listOf(MusicPlatform.KW to "hot", MusicPlatform.KW to "new", MusicPlatform.KW to "new"), repo.boardRequests)
        assertNull(vm.state.value.errorMessage)
        assertTrue(vm.state.value.tracks.isEmpty())
    }

    @Test
    fun `播放量格式化`() {
        assertEquals("", formatPlayCount(0))
        assertEquals("950", formatPlayCount(950))
        assertEquals("12.5万", formatPlayCount(125_000))
        assertEquals("1.2亿", formatPlayCount(120_000_000))
    }

    @Test
    fun `歌单简介支持 br 换行与多空行压缩`() {
        assertEquals("", formatSongListDescription("   "))
        assertEquals(
            "第一行\n第二行\n第三行\n\n第四行",
            formatSongListDescription("  第一行<br>第二行<BR/>第三行<br /><br><br>第四行  ")
        )
        assertEquals(
            "A\nB",
            formatSongListDescription("A\r\nB")
        )
    }

    @Test
    fun `歌单分类优先读取本地缓存并在后台静默更新`() = runTest {
        val cachedItem = SongListItem(id = "cached_1", name = "缓存歌单", platform = MusicPlatform.WY)
        val fakeStorage = object : SongListCacheStorage {
            val map = mutableMapOf("wy_hot_" to listOf(cachedItem))
            override fun load(key: String): List<SongListItem> = map[key].orEmpty()
            override fun save(key: String, items: List<SongListItem>) {
                map[key] = items
            }
        }
        val vm = SongListViewModel(
            sourceRepository = FakeRepo(),
            playerController = FakePlayerController(),
            scope = backgroundScope,
            cacheStorage = fakeStorage
        )

        vm.ensureLoaded()
        // 协程尚未推进完成前，应已优先展示缓存数据
        assertEquals("cached_1", vm.state.value.items.first().id)

        runCurrent()
        // 网络返回新数据后，更新列表并回写持久化缓存
        assertEquals("wy_hot_1", vm.state.value.items.first().id)
        assertEquals("wy_hot_1", fakeStorage.load("wy_hot_").first().id)
    }

    @Test
    fun `排行榜按平台与榜单分类隔离缓存并后台更新`() = runTest {
        val wyHotCached = Track("wy_cached", "cached", "网易缓存歌", "歌手", platform = MusicPlatform.WY)
        val kwHotCached = Track("kw_cached", "cached", "酷我缓存歌", "歌手", platform = MusicPlatform.KW)
        val fakeStorage = object : LeaderboardCacheStorage {
            val map = mutableMapOf(
                "wy_hot" to listOf(wyHotCached),
                DiscoverCachePolicy.leaderboardKey(MusicPlatform.KW, "hot") to listOf(kwHotCached)
            )
            override fun load(key: String): List<Track> = map[key].orEmpty()
            override fun save(key: String, tracks: List<Track>) {
                map[key] = tracks
            }
        }
        val vm = LeaderboardViewModel(
            sourceRepository = FakeRepo(),
            playerController = FakePlayerController(),
            scope = backgroundScope,
            cacheStorage = fakeStorage
        )

        vm.ensureLoaded()
        // 协程推进前，立即展示 wy_hot 缓存
        assertEquals("wy_cached", vm.state.value.tracks.first().id)

        runCurrent()
        assertEquals("榜单歌-hot", vm.state.value.tracks.first().name)
        assertEquals("榜单歌-hot", fakeStorage.load("wy_hot").first().name)

        // 切换到小蜗，读取该平台独立的榜单缓存。
        vm.selectPlatform(MusicPlatform.KW)
        assertEquals("kw_cached", vm.state.value.tracks.first().id)

        runCurrent()
        assertEquals("榜单歌-hot", vm.state.value.tracks.first().name)
        assertEquals("榜单歌-hot", fakeStorage.load(DiscoverCachePolicy.leaderboardKey(MusicPlatform.KW, "hot")).first().name)
    }
}
