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
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverViewModelsTest {

    private class FakeRepo : MusicSourceRepository {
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
            val info = SongListItem(listId, "测试歌单", platform = platform)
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
            if (platform == MusicPlatform.KG) {
                val track = Track("kg_$page", "$page", "第${page}页", "歌手", platform = platform)
                return AppResult.Success(SearchResult(listOf(track), 205, page, limit, page < 3))
            }
            val tracks = listOf(Track("${platform.id}_$bangId", "1", "榜单歌-$bangId", "歌手", platform = platform))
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
    fun `播放量格式化`() {
        assertEquals("", formatPlayCount(0))
        assertEquals("950", formatPlayCount(950))
        assertEquals("12.5万", formatPlayCount(125_000))
        assertEquals("1.2亿", formatPlayCount(120_000_000))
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
        val wyHotCached = Track("wy_cached", "1", "网易缓存歌", "歌手", platform = MusicPlatform.WY)
        val kwHotCached = Track("kw_cached", "1", "酷我缓存歌", "歌手", platform = MusicPlatform.KW)
        val fakeStorage = object : LeaderboardCacheStorage {
            val map = mutableMapOf(
                "wy_hot" to listOf(wyHotCached),
                "kw_hot" to listOf(kwHotCached)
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

        // 切换平台到酷我，读取独立 key "kw_hot" 缓存，互不串扰
        vm.selectPlatform(MusicPlatform.KW)
        assertEquals("kw_cached", vm.state.value.tracks.first().id)

        runCurrent()
        assertEquals("榜单歌-hot", vm.state.value.tracks.first().name)
        assertEquals("榜单歌-hot", fakeStorage.load("kw_hot").first().name)
    }
}
