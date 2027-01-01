package com.xmusic.feature.discover

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LeaderboardItem
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackState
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
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 发现页首屏缓存生命周期回归：新鲜命中、过期单次刷新、失败保留、条件隔离、
 * 容量淘汰、坏记录恢复与手动刷新。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverCacheLifecycleTest {
    @Test
    fun 重复歌单缓存保留首项和时间但仍拒绝损坏或串平台数据() {
        val storage = FakeSongListStorage()
        val first = SongListItem(id = "1", name = "首项", platform = MusicPlatform.KW)
        val second = first.copy(id = "2", name = "次项")
        storage.saveEntry("列表", listOf(first, first.copy(name = "重复"), second), 123L)
        assertEquals(DiscoverCacheEntry(listOf(first, second), 123L), storage.loadLists("列表", MusicPlatform.KW))
        for (invalid in listOf(first.copy(platform = MusicPlatform.WY), first.copy(name = " "), first.copy(id = ""))) {
            storage.saveEntry("列表", listOf(first, invalid), 123L)
            assertEquals(null, storage.loadLists("列表", MusicPlatform.KW))
        }
    }

    private class FakeSongListStorage : SongListCacheStorage {
        val entries = mutableMapOf<String, DiscoverCacheEntry<SongListItem>>()
        val corruptKeys = mutableSetOf<String>()

        override fun loadEntry(key: String): DiscoverCacheEntry<SongListItem>? {
            if (key in corruptKeys) {
                corruptKeys.remove(key)
                entries.remove(key)
                return null
            }
            return entries[key]
        }

        override fun saveEntry(key: String, items: List<SongListItem>, savedAtEpochMs: Long) {
            entries[key] = DiscoverCacheEntry(items, savedAtEpochMs)
        }
    }

    private class FakeLeaderboardStorage : LeaderboardCacheStorage {
        val entries = mutableMapOf<String, DiscoverCacheEntry<Track>>()
        val corruptKeys = mutableSetOf<String>()

        override fun loadEntry(key: String): DiscoverCacheEntry<Track>? {
            if (key in corruptKeys) {
                corruptKeys.remove(key)
                entries.remove(key)
                return null
            }
            return entries[key]
        }

        override fun saveEntry(key: String, tracks: List<Track>, savedAtEpochMs: Long) {
            entries[key] = DiscoverCacheEntry(tracks, savedAtEpochMs)
        }
    }

    private class FakeRepo : MusicSourceRepository {
        val songListRequests = mutableListOf<Triple<MusicPlatform, String?, String?>>()
        val boardRequests = mutableListOf<Pair<MusicPlatform, String>>()
        var songListFailure = false
        var boardFailure = false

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
            songListRequests += Triple(platform, sortId, tagId)
            if (songListFailure) return AppResult.Failure(AppError.Network("歌单请求失败"))
            return AppResult.Success(
                SongListPage(
                    items = listOf(
                        SongListItem(
                            id = "${platform.id}_${sortId}_net",
                            name = "网络歌单",
                            platform = platform
                        )
                    ),
                    total = 30,
                    page = page,
                    pageSize = limit,
                    hasMore = false
                )
            )
        }

        override fun getLeaderboards(platform: MusicPlatform): List<LeaderboardItem> = listOf(
            LeaderboardItem("${platform.id}_hot", "hot", "热歌榜", platform),
            LeaderboardItem("${platform.id}_new", "new", "新歌榜", platform)
        )

        override suspend fun getLeaderboardTracks(
            platform: MusicPlatform,
            bangId: String,
            page: Int,
            limit: Int
        ): AppResult<SearchResult> {
            boardRequests += platform to bangId
            if (boardFailure) return AppResult.Failure(AppError.Network("榜单请求失败"))
            val track = Track(
                id = "${platform.id}_${bangId}_net",
                songMid = "${bangId}_net",
                name = "网络榜单曲",
                artist = "歌手",
                platform = platform
            )
            return AppResult.Success(SearchResult(listOf(track), 1, page, limit, false))
        }
    }

    private class FakePlayerController : AudioPlayerController {
        override val state: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState())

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

    private var nowMs = 1_000_000L
    private val clock: () -> Long = { nowMs }

    private fun songListItem(id: String, platform: MusicPlatform = MusicPlatform.WY) =
        SongListItem(id = id, name = "歌单-$id", platform = platform)

    private fun trackItem(id: String, platform: MusicPlatform = MusicPlatform.WY) =
        Track(id = id, songMid = id.substringAfter('_'), name = "歌曲-$id", artist = "歌手", platform = platform)

    @Test
    fun `新鲜歌单缓存命中不发起网络请求`() = runTest {
        val repo = FakeRepo()
        val storage = FakeSongListStorage()
        storage.entries["wy_hot_"] = DiscoverCacheEntry(
            items = listOf(songListItem("cached")),
            savedAtEpochMs = nowMs - 10 * 60 * 1000L
        )
        val vm = SongListViewModel(
            sourceRepository = repo,
            playerController = FakePlayerController(),
            scope = backgroundScope,
            cacheStorage = storage,
            clock = clock
        )

        vm.ensureLoaded()
        assertEquals("cached", vm.state.value.items.first().id)
        assertFalse(vm.state.value.isLoading)
        assertTrue(vm.state.value.hasLoadedOnce)

        runCurrent()
        assertTrue(repo.songListRequests.isEmpty())
    }

    @Test
    fun `过期歌单缓存先展示旧值且同键只刷新一次`() = runTest {
        val repo = FakeRepo()
        val storage = FakeSongListStorage()
        storage.entries["wy_hot_"] = DiscoverCacheEntry(
            items = listOf(songListItem("cached")),
            savedAtEpochMs = nowMs - DiscoverCachePolicy.SONG_LIST_FRESHNESS_MS - 1L
        )
        val vm = SongListViewModel(repo, FakePlayerController(), backgroundScope, cacheStorage = storage, clock = clock)

        vm.ensureLoaded()
        assertEquals("cached", vm.state.value.items.first().id)
        assertTrue(vm.state.value.isLoading)

        // 同键在途刷新期间再次触发（含手动刷新）不重复请求。
        vm.refresh()
        vm.refresh()
        runCurrent()
        assertEquals(1, repo.songListRequests.size)
        assertEquals("wy_hot_net", vm.state.value.items.first().id)
        assertFalse(vm.state.value.isLoading)
    }

    @Test
    fun `刷新失败仅保留本次条件的旧数据`() = runTest {
        val repo = FakeRepo().apply { songListFailure = true }
        val storage = FakeSongListStorage()
        storage.entries["wy_hot_"] = DiscoverCacheEntry(
            items = listOf(songListItem("wy_old")),
            savedAtEpochMs = nowMs - DiscoverCachePolicy.SONG_LIST_FRESHNESS_MS - 1L
        )
        storage.entries["kw_hot_"] = DiscoverCacheEntry(
            items = listOf(songListItem("kw_old", MusicPlatform.KW)),
            savedAtEpochMs = nowMs - DiscoverCachePolicy.SONG_LIST_FRESHNESS_MS - 1L
        )
        val vm = SongListViewModel(repo, FakePlayerController(), backgroundScope, cacheStorage = storage, clock = clock)

        vm.ensureLoaded()
        runCurrent()
        assertEquals(listOf("wy_old"), vm.state.value.items.map { it.id })
        assertEquals("歌单请求失败", vm.state.value.errorMessage)

        vm.selectPlatform(MusicPlatform.KW)
        assertEquals(listOf("kw_old"), vm.state.value.items.map { it.id })
        runCurrent()
        assertEquals(listOf("kw_old"), vm.state.value.items.map { it.id })
        assertEquals(
            listOf<Triple<MusicPlatform, String?, String?>>(
                Triple(MusicPlatform.WY, "hot", null),
                Triple(MusicPlatform.KW, "hot", null)
            ),
            repo.songListRequests
        )
        assertEquals(listOf("kw_old"), storage.entries.getValue("kw_hot_").items.map { it.id })
    }

    @Test
    fun `切换平台与标签不串用其他条件的缓存`() = runTest {
        val repo = FakeRepo()
        val storage = FakeSongListStorage()
        storage.entries["wy_hot_"] = DiscoverCacheEntry(
            items = listOf(songListItem("wy_stale")),
            savedAtEpochMs = nowMs - DiscoverCachePolicy.SONG_LIST_FRESHNESS_MS - 1L
        )
        storage.entries["wy_hot_cantonese"] = DiscoverCacheEntry(
            items = listOf(songListItem("wy_cantonese")),
            savedAtEpochMs = nowMs - 5 * 60 * 1000L
        )
        storage.entries["kw_hot_"] = DiscoverCacheEntry(
            items = listOf(songListItem("kw_fresh", MusicPlatform.KW)),
            savedAtEpochMs = nowMs - 5 * 60 * 1000L
        )
        val vm = SongListViewModel(repo, FakePlayerController(), backgroundScope, cacheStorage = storage, clock = clock)

        vm.ensureLoaded()
        assertEquals("wy_stale", vm.state.value.items.first().id)
        runCurrent()

        vm.selectTag(SongListTag("cantonese", "粤语"))
        assertEquals("wy_cantonese", vm.state.value.items.first().id)
        runCurrent()

        vm.selectPlatform(MusicPlatform.KW)
        assertEquals("kw_fresh", vm.state.value.items.first().id)
        runCurrent()

        assertEquals(1, repo.songListRequests.size)
        assertEquals(Triple(MusicPlatform.WY, "hot", null), repo.songListRequests.single())
    }

    @Test
    fun `手动刷新绕过新鲜期强制请求`() = runTest {
        val repo = FakeRepo()
        val storage = FakeSongListStorage()
        storage.entries["wy_hot_"] = DiscoverCacheEntry(
            items = listOf(songListItem("cached")),
            savedAtEpochMs = nowMs - 60 * 1000L
        )
        val vm = SongListViewModel(repo, FakePlayerController(), backgroundScope, cacheStorage = storage, clock = clock)

        vm.ensureLoaded()
        runCurrent()
        assertTrue(repo.songListRequests.isEmpty())

        nowMs += 1_000L
        vm.refresh()
        runCurrent()
        assertEquals(1, repo.songListRequests.size)
        assertEquals("wy_hot_net", vm.state.value.items.first().id)
        assertEquals(nowMs, storage.entries.getValue("wy_hot_").savedAtEpochMs)
    }

    @Test
    fun `损坏记录被丢弃并重新请求回填`() = runTest {
        val repo = FakeRepo()
        val storage = FakeSongListStorage()
        storage.entries["wy_hot_"] = DiscoverCacheEntry(
            items = listOf(songListItem("broken")),
            savedAtEpochMs = nowMs - 60 * 1000L
        )
        storage.corruptKeys += "wy_hot_"

        val vm = SongListViewModel(repo, FakePlayerController(), backgroundScope, cacheStorage = storage, clock = clock)
        vm.ensureLoaded()
        assertTrue(vm.state.value.items.isEmpty())
        runCurrent()

        assertEquals(1, repo.songListRequests.size)
        val refilled = assertNotNull(storage.entries["wy_hot_"])
        assertEquals("wy_hot_net", refilled.items.first().id)
        assertEquals(nowMs, refilled.savedAtEpochMs)

        // 回填后的新鲜缓存不再请求。
        val second = SongListViewModel(repo, FakePlayerController(), backgroundScope, cacheStorage = storage, clock = clock)
        second.ensureLoaded()
        runCurrent()
        assertEquals(1, repo.songListRequests.size)
    }

    @Test
    fun `缓存索引按键数与序列化容量淘汰最久未使用条目`() {
        val index = DiscoverCacheIndex()
        (1..DiscoverCachePolicy.MAX_QUERY_KEYS + 1).forEach { index.onAccess("key$it", 1024L) }
        assertEquals(DiscoverCachePolicy.MAX_QUERY_KEYS, index.snapshot().size)
        assertFalse(index.snapshot().any { it.key == "key1" })

        // 命中会把键移到最近使用端，后续淘汰跳过它。
        index.onAccess("key2", 1024L)
        index.onAccess("key-extra", 1024L)
        assertTrue(index.snapshot().any { it.key == "key2" })
        assertFalse(index.snapshot().any { it.key == "key3" })

        val small = DiscoverCacheIndex(maxBytes = 1024L)
        small.onAccess("a", 700L)
        small.onAccess("b", 700L)
        assertEquals(listOf("b"), small.snapshot().map { it.key })
        assertTrue(small.totalBytes() <= 1024L)

        // 单条超过容量上限时自身被淘汰，不破坏索引。
        small.onAccess("oversized", 4096L)
        assertTrue(small.snapshot().isEmpty())
    }

    @Test
    fun `排行榜新鲜缓存命中不请求且按平台隔离`() = runTest {
        val repo = FakeRepo()
        val storage = FakeLeaderboardStorage()
        storage.entries["wy_hot"] = DiscoverCacheEntry(
            items = listOf(trackItem("wy_cached")),
            savedAtEpochMs = nowMs - 10 * 60 * 1000L
        )
        storage.entries[DiscoverCachePolicy.leaderboardKey(MusicPlatform.KW, "hot")] = DiscoverCacheEntry(
            items = listOf(trackItem("kw_cached", MusicPlatform.KW)),
            savedAtEpochMs = nowMs - 10 * 60 * 1000L
        )
        val vm = LeaderboardViewModel(repo, FakePlayerController(), backgroundScope, cacheStorage = storage, clock = clock)

        vm.ensureLoaded()
        assertEquals("wy_cached", vm.state.value.tracks.first().id)
        runCurrent()

        vm.selectPlatform(MusicPlatform.KW)
        assertEquals("kw_cached", vm.state.value.tracks.first().id)
        runCurrent()
        assertTrue(repo.boardRequests.isEmpty())
    }

    @Test
    fun `榜单缓存规范化旧字段并拒绝串平台记录`() = runTest {
        val repo = FakeRepo()
        val storage = FakeLeaderboardStorage()
        val key = DiscoverCachePolicy.leaderboardKey(MusicPlatform.WY, "hot")
        val raw = trackItem("wy_old").copy(name = "  旧曲名 ", durationMs = -1L)
        storage.entries[key] = DiscoverCacheEntry(listOf(raw), nowMs)
        val cached = LeaderboardViewModel(repo, FakePlayerController(), backgroundScope, cacheStorage = storage, clock = clock)
        cached.ensureLoaded()
        assertEquals(raw.copy(name = "旧曲名", durationMs = 0L), cached.state.value.tracks.single())
        assertTrue(repo.boardRequests.isEmpty())

        storage.entries[key] = DiscoverCacheEntry(listOf(trackItem("kw_other", MusicPlatform.KW)), nowMs)
        val vm = LeaderboardViewModel(repo, FakePlayerController(), backgroundScope, cacheStorage = storage, clock = clock)
        vm.ensureLoaded()
        assertTrue(vm.state.value.tracks.isEmpty())
        runCurrent()
        assertEquals(listOf(MusicPlatform.WY to "hot"), repo.boardRequests)
        assertEquals("wy_hot_net", vm.state.value.tracks.single().id)
    }

    @Test
    fun `小蜗排行榜忽略仍在新鲜期的旧版缓存并重新加载`() = runTest {
        val repo = FakeRepo()
        val storage = FakeLeaderboardStorage()
        storage.entries["kw_hot"] = DiscoverCacheEntry(
            items = listOf(trackItem("kw_legacy", MusicPlatform.KW)),
            savedAtEpochMs = nowMs
        )
        val vm = LeaderboardViewModel(repo, FakePlayerController(), backgroundScope, cacheStorage = storage, clock = clock)
        vm.selectPlatform(MusicPlatform.KW)
        assertTrue(vm.state.value.tracks.isEmpty())
        runCurrent()
        assertEquals(listOf(MusicPlatform.KW to "hot"), repo.boardRequests)
        assertEquals("kw_hot_net", vm.state.value.tracks.single().id)
        val key = DiscoverCachePolicy.leaderboardKey(MusicPlatform.KW, "hot")
        assertEquals(vm.state.value.tracks, storage.entries.getValue(key).items)
    }

    @Test
    fun `排行榜过期缓存先展示旧值且失败保留`() = runTest {
        val repo = FakeRepo()
        val storage = FakeLeaderboardStorage()
        storage.entries["wy_hot"] = DiscoverCacheEntry(
            items = listOf(trackItem("wy_old")),
            savedAtEpochMs = nowMs - DiscoverCachePolicy.LEADERBOARD_FRESHNESS_MS - 1L
        )
        val vm = LeaderboardViewModel(repo, FakePlayerController(), backgroundScope, cacheStorage = storage, clock = clock)

        vm.ensureLoaded()
        assertEquals("wy_old", vm.state.value.tracks.first().id)

        repo.boardFailure = true
        runCurrent()
        assertEquals("wy_old", vm.state.value.tracks.first().id)
        assertEquals("榜单请求失败", vm.state.value.errorMessage)

        repo.boardFailure = false
        vm.refresh()
        runCurrent()
        assertEquals(2, repo.boardRequests.size)
        assertEquals("wy_hot_net", vm.state.value.tracks.first().id)
        assertEquals(nowMs, storage.entries.getValue("wy_hot").savedAtEpochMs)
    }

    @Test
    fun `排行榜已有正常缓存时刷新返回解析失败不覆盖旧缓存`() = runTest {
        val repo = FakeRepo()
        val storage = FakeLeaderboardStorage()
        val cachedTrack = trackItem("wy_cached_1")
        storage.entries["wy_hot"] = DiscoverCacheEntry(
            items = listOf(cachedTrack),
            savedAtEpochMs = nowMs
        )
        val vm = LeaderboardViewModel(repo, FakePlayerController(), backgroundScope, cacheStorage = storage, clock = clock)

        vm.ensureLoaded()
        assertEquals(listOf("wy_cached_1"), vm.state.value.tracks.map { it.id })

        repo.boardFailure = true
        vm.refresh()
        runCurrent()
        assertEquals(listOf("wy_cached_1"), vm.state.value.tracks.map { it.id })
        assertEquals(listOf(cachedTrack), storage.entries.getValue("wy_hot").items)
        assertNotNull(vm.state.value.errorMessage)
    }

    @Test
    fun `歌单列表分页合并遇到重复平台与ID时自动去重并保持顺序`() = runTest {
        val repo = object : MusicSourceRepository by FakeRepo() {
            override suspend fun getSongLists(
                platform: MusicPlatform,
                sort: SongListSort,
                page: Int,
                limit: Int,
                sortId: String?,
                tagId: String?
            ): AppResult<SongListPage> {
                val items = if (page == 1) {
                    listOf(
                        SongListItem(id = "3823475", name = "歌单A", platform = platform),
                        SongListItem(id = "998877", name = "歌单B", platform = platform)
                    )
                } else {
                    listOf(
                        SongListItem(id = "3823475", name = "歌单A重复", platform = platform),
                        SongListItem(id = "556677", name = "歌单C", platform = platform)
                    )
                }
                return AppResult.Success(
                    SongListPage(
                        items = items,
                        total = 60,
                        page = page,
                        pageSize = limit,
                        hasMore = page == 1
                    )
                )
            }
        }
        val storage = FakeSongListStorage()
        val vm = SongListViewModel(
            repo,
            FakePlayerController(),
            backgroundScope,
            initialPlatform = MusicPlatform.WY,
            cacheStorage = storage,
            clock = clock
        )

        vm.ensureLoaded()
        runCurrent()
        assertEquals(listOf("3823475", "998877"), vm.state.value.items.map { it.id })

        vm.loadMore()
        runCurrent()
        assertEquals(listOf("3823475", "998877", "556677"), vm.state.value.items.map { it.id })
        assertEquals("歌单A", vm.state.value.items.first().name)
    }
}
