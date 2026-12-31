package com.xmusic.feature.discover

import com.xmusic.core.model.AlbumDetail
import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.ArtistAlbumItem
import com.xmusic.core.model.ArtistDetail
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.model.TrackMetadataKeys
import com.xmusic.core.source.MusicSourceRepository
import com.xmusic.core.source.SearchResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ArtistAlbumDetailViewModelTest {

    private class FakeDetailRepo : MusicSourceRepository {
        var failNextArtist = false
        override fun supportedSearchPlatforms() = listOf(MusicPlatform.WY)
        override suspend fun search(platform: MusicPlatform, keyword: String, page: Int, limit: Int) =
            AppResult.Success(SearchResult(emptyList(), 0, page, limit, false))

        override suspend fun getLyric(track: Track) = AppResult.Success(LyricData(""))
        override suspend fun resolvePlayUrl(track: Track, preferredQuality: AudioQuality, allowFallback: Boolean) =
            AppResult.Failure(AppError.UnsupportedAction("unused"))

        override suspend fun getArtistDetail(
            platform: MusicPlatform,
            artistId: String?,
            artistName: String
        ): AppResult<ArtistDetail> {
            if (failNextArtist) {
                return AppResult.Failure(AppError.Network("网络异常"))
            }
            return AppResult.Success(
                ArtistDetail(
                    id = artistId ?: "ar_1",
                    name = artistName,
                    platform = platform,
                    hotTracks = listOf(
                        Track(
                            id = "wy_1",
                            songMid = "1",
                            name = "晴天",
                            artist = artistName,
                            album = "叶惠美",
                            platform = platform
                        )
                    ),
                    albums = listOf(
                        ArtistAlbumItem(
                            id = "al_1",
                            name = "叶惠美",
                            artist = artistName,
                            platform = platform
                        )
                    )
                )
            )
        }

        override suspend fun getAlbumDetail(
            platform: MusicPlatform,
            albumId: String?,
            albumName: String,
            artistName: String
        ): AppResult<AlbumDetail> {
            return AppResult.Success(
                AlbumDetail(
                    id = albumId ?: "al_1",
                    name = albumName,
                    artist = artistName,
                    artistIds = listOf("ar_1"),
                    platform = platform,
                    tracks = listOf(
                        Track(
                            id = "wy_1",
                            songMid = "1",
                            name = "晴天",
                            artist = artistName,
                            album = albumName,
                            platform = platform
                        )
                    )
                )
            )
        }
    }

    @Test
    fun `专辑收起搜索保留筛选 再次展开可清空`() = runTest {
        val vm = ArtistAlbumDetailViewModel(FakeDetailRepo(), backgroundScope)
        vm.openAlbum(MusicPlatform.WY, "al_1", "叶惠美", "周杰伦", pushToBackStack = false)
        runCurrent()
        vm.setAlbumSearchOpen(true)
        vm.updateAlbumSearchQuery("晴天")
        assertTrue(vm.handleBack())
        assertFalse(vm.uiState.value.albumState.searchOpen)
        assertEquals("晴天", vm.uiState.value.albumState.searchQuery)
        vm.setAlbumSearchOpen(true)
        vm.updateAlbumSearchQuery("")
        assertTrue(vm.uiState.value.albumState.searchOpen)
        assertEquals("", vm.uiState.value.albumState.searchQuery)
    }

    @Test
    fun `单歌手直接打开详情 多歌手弹出选择弹窗`() = runTest {
        val repo = FakeDetailRepo()
        val vm = ArtistAlbumDetailViewModel(repo, backgroundScope)

        val singleTrack = Track(
            id = "wy_1",
            songMid = "1",
            name = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            platform = MusicPlatform.WY,
            extra = mapOf(TrackMetadataKeys.ARTIST_IDS to "6452")
        )
        vm.openArtistFromTrack(singleTrack)
        runCurrent()

        assertEquals(DetailPageType.ARTIST, vm.uiState.value.activePage)
        assertNull(vm.uiState.value.pendingArtistPickerTrack)
        assertEquals("周杰伦", vm.uiState.value.artistState.detail?.name)

        val multiTrack = Track(
            id = "wy_2",
            songMid = "2",
            name = "珊瑚海",
            artist = "周杰伦 / 梁心颐",
            album = "十一月的萧邦",
            platform = MusicPlatform.WY,
            extra = mapOf(TrackMetadataKeys.ARTIST_IDS to "6452,7219")
        )
        vm.openArtistFromTrack(multiTrack)
        assertNotNull(vm.uiState.value.pendingArtistPickerTrack)
        assertEquals(2, vm.uiState.value.pendingArtistRefs.size)

        vm.selectArtistFromPicker(vm.uiState.value.pendingArtistRefs[1])
        runCurrent()
        assertNull(vm.uiState.value.pendingArtistPickerTrack)
        assertEquals("梁心颐", vm.uiState.value.artistState.detail?.name)
    }

    @Test
    fun `歌手与专辑互跳压栈与返回逐层回退`() = runTest {
        val repo = FakeDetailRepo()
        val vm = ArtistAlbumDetailViewModel(repo, backgroundScope)

        vm.openArtist(MusicPlatform.WY, "6452", "周杰伦", pushToBackStack = false)
        runCurrent()
        assertEquals(DetailPageType.ARTIST, vm.uiState.value.activePage)
        assertFalse(vm.uiState.value.canPopBack)

        vm.openAlbum(MusicPlatform.WY, "al_1", "叶惠美", "周杰伦", pushToBackStack = true)
        runCurrent()
        assertEquals(DetailPageType.ALBUM, vm.uiState.value.activePage)
        assertTrue(vm.uiState.value.canPopBack)

        assertTrue(vm.handleBack())
        assertEquals(DetailPageType.ARTIST, vm.uiState.value.activePage)
        assertFalse(vm.uiState.value.canPopBack)

        assertTrue(vm.handleBack())
        assertNull(vm.uiState.value.activePage)
        assertFalse(vm.handleBack())
    }

    @Test
    fun `Tab切换重置搜索 失败后支持重试恢复`() = runTest {
        val repo = FakeDetailRepo()
        repo.failNextArtist = true
        val vm = ArtistAlbumDetailViewModel(repo, backgroundScope)

        vm.openArtist(MusicPlatform.WY, "6452", "周杰伦")
        runCurrent()
        assertEquals("网络异常", vm.uiState.value.artistState.errorMessage)

        repo.failNextArtist = false
        vm.retry()
        runCurrent()
        assertNull(vm.uiState.value.artistState.errorMessage)
        assertNotNull(vm.uiState.value.artistState.detail)

        vm.setArtistSearchOpen(true)
        vm.updateArtistSearchQuery("晴天")
        assertTrue(vm.handleBack())
        assertFalse(vm.uiState.value.artistState.searchOpen)
        assertEquals("晴天", vm.uiState.value.artistState.searchQuery)
        assertEquals(DetailPageType.ARTIST, vm.uiState.value.activePage)

        vm.setArtistSearchOpen(true)
        vm.updateArtistSearchQuery("晴天")
        vm.switchArtistTab(ArtistDetailTab.ALBUMS)
        assertEquals(ArtistDetailTab.ALBUMS, vm.uiState.value.artistState.selectedTab)
        assertFalse(vm.uiState.value.artistState.searchOpen)
        assertEquals("", vm.uiState.value.artistState.searchQuery)
    }

    @Test
    fun `详情页内跳转保留返回栈 且多歌手专辑点击歌手弹出选择器`() = runTest {
        val repo = FakeDetailRepo()
        val vm = ArtistAlbumDetailViewModel(repo, backgroundScope)

        vm.openAlbum(MusicPlatform.WY, "al_1", "依然范特西", "周杰伦 / 费玉清", pushToBackStack = false)
        runCurrent()
        assertEquals(DetailPageType.ALBUM, vm.uiState.value.activePage)

        vm.openArtistFromCurrentAlbum()
        assertNotNull(vm.uiState.value.pendingArtistPickerTrack)
        assertEquals(2, vm.uiState.value.pendingArtistRefs.size)

        vm.selectArtistFromPicker(vm.uiState.value.pendingArtistRefs[1])
        runCurrent()
        assertEquals(DetailPageType.ARTIST, vm.uiState.value.activePage)
        assertEquals("费玉清", vm.uiState.value.artistState.detail?.name)
        assertTrue(vm.uiState.value.canPopBack)

        assertTrue(vm.handleBack())
        assertEquals(DetailPageType.ALBUM, vm.uiState.value.activePage)
        assertFalse(vm.uiState.value.canPopBack)
    }

    @Test
    fun `循环互跳复用原歌手和搜索状态且不重复入栈`() = runTest {
        val vm = ArtistAlbumDetailViewModel(FakeDetailRepo(), backgroundScope)
        vm.openArtist(MusicPlatform.WY, "1", "甲")
        runCurrent()
        vm.setArtistSearchOpen(true)
        vm.updateArtistSearchQuery("原搜索")
        vm.openAlbum(MusicPlatform.WY, "1", "乙", "甲", true)
        vm.openAlbum(MusicPlatform.WY, "1", "乙", "甲", true)
        assertEquals(2, vm.routes.size)
        vm.openArtist(MusicPlatform.WY, "1", "甲", true)
        assertEquals(1, vm.routes.size)
        assertEquals("原搜索", vm.uiState.value.artistState.searchQuery)
        assertTrue(vm.handleBack())
        assertFalse(vm.uiState.value.artistState.searchOpen)
        assertTrue(vm.handleBack())
        assertNull(vm.uiState.value.activePage)
    }

    @Test
    fun `连续打开不同详情最多四页且保留入口`() = runTest {
        val vm = ArtistAlbumDetailViewModel(FakeDetailRepo(), backgroundScope)
        repeat(10) { vm.openArtist(MusicPlatform.WY, "$it", "歌手", true) }
        assertEquals(4, vm.routes.size)
        repeat(3) { vm.handleBack() }
        assertEquals("0", vm.uiState.value.artistState.artistId)
    }

    @Test
    fun `按名称打开后用接口补全的编号回跳仍复用原页面`() = runTest {
        val vm = ArtistAlbumDetailViewModel(FakeDetailRepo(), backgroundScope)
        vm.openArtist(MusicPlatform.WY, null, "甲")
        runCurrent()
        val original = vm.routes
        vm.switchArtistTab(ArtistDetailTab.ALBUMS)
        vm.openAlbum(MusicPlatform.WY, "al_1", "乙", "甲", true)
        runCurrent()
        vm.openArtistFromCurrentAlbum()
        assertEquals(original, vm.routes)
        assertEquals(ArtistDetailTab.ALBUMS, vm.uiState.value.artistState.selectedTab)
        vm.openArtist(MusicPlatform.TX, "ar_1", "甲", true)
        assertEquals(2, vm.routes.size)
    }

    @Test
    fun `缺少歌手编号时按平台与名称复用但不合并明确不同的编号`() = runTest {
        val vm = ArtistAlbumDetailViewModel(FakeDetailRepo(), backgroundScope)
        vm.openArtist(MusicPlatform.MG, "1", "甲")
        vm.switchArtistTab(ArtistDetailTab.ALBUMS)
        vm.openAlbum(MusicPlatform.MG, "2", "乙", "甲", true)
        vm.openArtist(MusicPlatform.MG, null, "甲", true)
        assertEquals(1, vm.routes.size)
        assertEquals(ArtistDetailTab.ALBUMS, vm.uiState.value.artistState.selectedTab)
        vm.openArtist(MusicPlatform.MG, "3", "甲", true)
        assertEquals(2, vm.routes.size)
    }
}
