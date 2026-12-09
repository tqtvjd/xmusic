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
        override fun supportedSearchPlatforms() = listOf(MusicPlatform.WY, MusicPlatform.KW)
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
            val tracks = listOf(Track("${platform.id}_$bangId", "1", "榜单歌-$bangId", "歌手", platform = platform))
            return AppResult.Success(SearchResult(tracks, 1, page, limit, false))
        }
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
}
