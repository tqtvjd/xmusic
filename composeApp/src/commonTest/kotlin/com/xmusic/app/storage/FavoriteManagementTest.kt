package com.xmusic.app.storage

import com.xmusic.app.PlaybackControls
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.PlaybackSnapshot
import com.xmusic.feature.mine.FavoriteTrackEdit
import com.xmusic.core.model.DisplayPreferences
import com.xmusic.core.model.CoverEffects
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.model.containsDefaultFavorite
import com.xmusic.core.model.favoriteTrackKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FavoriteManagementTest {
    private val first = track("1")
    private val second = track("2")
    private val sameId = track("1", MusicPlatform.WY)

    @Test
    fun `旧收藏迁移后可排序且重新加载保留顺序`() {
        val storage = MemoryStorage(flat = listOf(first, second))
        val viewModel = UserPreferencesViewModel(storage)
        assertEquals(listOf(first, second), viewModel.favoriteCategories.value.single().tracks)
        assertTrue(viewModel.reorderCategoryTracks("default", listOf(second, first)))
        assertEquals(listOf(second, first), storage.flat)
        assertEquals(listOf(second, first), UserPreferencesViewModel(storage).favoriteCategories.value.single().tracks)
    }

    @Test
    fun `批量移除只影响当前分组和选定平台`() {
        val storage = MemoryStorage(categories = listOf(
            FavoriteCategory("default", "默认收藏", listOf(first, sameId, second), isDefault = true),
            FavoriteCategory("custom", "自定义", listOf(first, second))
        ))
        val viewModel = UserPreferencesViewModel(storage)
        assertTrue(viewModel.removeTracksFromCategory("default", setOf(first.favoriteTrackKey(), second.favoriteTrackKey())))
        val result = viewModel.favoriteCategories.value
        assertEquals(listOf(sameId), result.first().tracks)
        assertEquals(listOf(first, second), result.last().tracks)
        assertFalse(result.containsDefaultFavorite(first))
        assertTrue(result.containsDefaultFavorite(sameId))
        assertEquals(result, UserPreferencesViewModel(storage).favoriteCategories.value)
    }

    @Test
    fun `保存旧排序草稿保留新加入的曲目且不会复活已删除曲目`() {
        val storage = MemoryStorage(flat = listOf(first, second, sameId))
        val viewModel = UserPreferencesViewModel(storage)
        val added = track("3")
        val staleOrder = listOf(sameId, second, first)
        assertTrue(viewModel.removeTracksFromCategory("default", setOf(second.favoriteTrackKey())))
        viewModel.toggleFavorite(added)
        val addedIndex = viewModel.favoriteCategories.value.first().tracks.indexOf(added)
        assertTrue(viewModel.reorderCategoryTracks("default", staleOrder))
        val result = viewModel.favoriteCategories.value.first().tracks
        assertEquals(addedIndex, result.indexOf(added))
        assertEquals(listOf(sameId, first), result.filterNot { it == added })
    }

    @Test
    fun `取消草稿及保存失败均保留原顺序`() {
        val initial = listOf(first, second)
        val storage = MemoryStorage(flat = initial)
        val viewModel = UserPreferencesViewModel(storage)
        val original = FavoriteTrackEdit.Order("default", initial)
        val draft = original.move(0, 1)
        assertFalse(original.changed)
        assertTrue(draft.changed)
        assertEquals(initial, viewModel.favoriteCategories.value.single().tracks)
        storage.rejectWrites = true
        assertFalse(viewModel.reorderCategoryTracks(draft.categoryId, draft.draft))
        assertFalse(viewModel.removeTracksFromCategory("default", setOf(first.favoriteTrackKey())))
        assertEquals(initial, viewModel.favoriteCategories.value.single().tracks)
        assertEquals(initial, storage.flat)
    }

    @Test
    fun `未创建播放器时轮换模式不改断点且忽略切歌前的收藏事件`() {
        val source = PlaybackSnapshot(listOf(first, sameId), 1, 38_000)
        val storage = MemoryStorage().apply { snapshot = source }
        val controls = PlaybackControls(storage, UserPreferencesViewModel(storage))
        for (mode in listOf(PlaybackMode.REPEAT_ONE, PlaybackMode.SHUFFLE, PlaybackMode.ORDER, PlaybackMode.REPEAT_ALL)) {
            controls.cycleMode()
            assertEquals(source.copy(playbackMode = mode), storage.snapshot)
        }
        controls.toggleFavorite(first)
        assertTrue(storage.flat.isEmpty())
        controls.toggleFavorite(sameId)
        assertTrue(controls.categories.value.containsDefaultFavorite(sameId))
        assertFalse(controls.categories.value.containsDefaultFavorite(first))
        controls.toggleFavorite(sameId)
        assertTrue(storage.flat.isEmpty())
        assertEquals(null, controls.active)
    }

    @Test
    fun `通知栏快捷切换当前曲目默认收藏状态并返回最新结果`() {
        val emptyStorage = MemoryStorage()
        val emptyControls = PlaybackControls(emptyStorage, UserPreferencesViewModel(emptyStorage))
        assertFalse(emptyControls.isCurrentTrackFavorite())
        assertFalse(emptyControls.toggleCurrentTrackFavorite())

        val storage = MemoryStorage().apply {
            snapshot = PlaybackSnapshot(listOf(first, sameId), 1, 12_000)
        }
        val controls = PlaybackControls(storage, UserPreferencesViewModel(storage))
        assertFalse(controls.isCurrentTrackFavorite())

        assertTrue(controls.toggleCurrentTrackFavorite())
        assertTrue(controls.isCurrentTrackFavorite())
        assertTrue(controls.categories.value.containsDefaultFavorite(sameId))
        assertFalse(controls.categories.value.containsDefaultFavorite(first))

        assertFalse(controls.toggleCurrentTrackFavorite())
        assertFalse(controls.isCurrentTrackFavorite())
        assertFalse(controls.categories.value.containsDefaultFavorite(sameId))
    }

    @Test
    fun `旧显示偏好升级后重建仍能恢复全部封面动效组合`() {
        val storage = MemoryStorage()
        val initial = UserPreferencesViewModel(storage).displayPreferences.value
        val expected = CoverEffects(ring = false, ambient = true, colorful = true)
        assertEquals(expected, DisplayPreferences().coverEffects)
        assertEquals(expected, initial.coverEffects)
        assertEquals(4, initial.playlistColumns)
        for (bits in 0..7) {
            val effects = CoverEffects(
                ring = bits and 1 != 0,
                ambient = bits and 2 != 0,
                colorful = bits and 4 != 0
            )
            val model = UserPreferencesViewModel(storage)
            model.setCoverEffects(effects)
            assertEquals(effects, model.displayPreferences.value.coverEffects)
            assertEquals(initial.copy(coverEffects = effects), UserPreferencesViewModel(storage).displayPreferences.value)
        }
    }

    @Test
    fun `跨分组全部移除与撤销还原保持原有位置与幂等性`() {
        val third = track("3", MusicPlatform.TX)
        val storage = MemoryStorage(categories = listOf(
            FavoriteCategory("default", "默认收藏", listOf(first, sameId, second), isDefault = true),
            FavoriteCategory("custom", "自定义", listOf(second, sameId, third))
        ))
        val viewModel = UserPreferencesViewModel(storage)

        // 模拟跨分组移除 sameId 和 second
        val keysToRemove = setOf(sameId.favoriteTrackKey(), second.favoriteTrackKey())
        assertTrue(viewModel.removeTracksFromAllCategories(keysToRemove))
        assertEquals(listOf(first), viewModel.favoriteCategories.value[0].tracks)
        assertEquals(listOf(third), viewModel.favoriteCategories.value[1].tracks)

        // 撤销还原到原有下标
        val restoration = mapOf(
            "default" to listOf(1 to sameId, 2 to second),
            "custom" to listOf(0 to second, 1 to sameId)
        )
        assertTrue(viewModel.restoreTracksToCategories(restoration))
        assertEquals(listOf(first, sameId, second), viewModel.favoriteCategories.value[0].tracks)
        assertEquals(listOf(second, sameId, third), viewModel.favoriteCategories.value[1].tracks)

        // 重复还原保持幂等，不重复插入（无实际新增返回 false）
        assertFalse(viewModel.restoreTracksToCategories(restoration))
        assertEquals(listOf(first, sameId, second), viewModel.favoriteCategories.value[0].tracks)
        assertEquals(listOf(second, sameId, third), viewModel.favoriteCategories.value[1].tracks)
    }

    private fun track(id: String, platform: MusicPlatform = MusicPlatform.KW) =
        Track(id = id, songMid = id, name = "合成曲目 $id", artist = "本地验收", platform = platform)

    private class MemoryStorage(
        var flat: List<Track> = emptyList(),
        var categories: List<FavoriteCategory> = emptyList()
    ) : UserPreferencesStorage {
        var snapshot: PlaybackSnapshot? = null
        override fun loadPlaybackSnapshot() = snapshot
        override fun savePlaybackSnapshot(snapshot: PlaybackSnapshot) { this.snapshot = snapshot }
        var rejectWrites = false
        private var displayJson = """{"playlistColumns":4}"""
        override fun loadDisplayPreferences() = Json.decodeFromString<DisplayPreferences>(displayJson)
        override fun saveDisplayPreferences(preferences: DisplayPreferences) {
            displayJson = Json.encodeToString(preferences)
        }
        override fun loadFavoriteTracks() = flat
        override fun saveFavoriteTracks(tracks: List<Track>) { flat = tracks }
        override fun loadFavoriteCategories() = categories
        override fun saveFavoriteCategories(categories: List<FavoriteCategory>) { this.categories = categories }
        override fun saveFavoriteCollection(categories: List<FavoriteCategory>, tracks: List<Track>, history: List<Track>?): Boolean =
            if (rejectWrites) false else super.saveFavoriteCollection(categories, tracks, history)
        override fun loadListeningHistory() = emptyList<Track>()
        override fun saveListeningHistory(tracks: List<Track>) = Unit
    }
}
