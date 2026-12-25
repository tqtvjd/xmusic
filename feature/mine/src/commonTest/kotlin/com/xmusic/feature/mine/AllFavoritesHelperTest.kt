package com.xmusic.feature.mine

import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.Track
import com.xmusic.core.model.favoriteTrackKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AllFavoritesHelperTest {

    private fun track(
        id: String,
        name: String,
        artist: String = "周杰伦",
        album: String = "专辑",
        platform: MusicPlatform = MusicPlatform.WY
    ) = Track(
        id = id,
        songMid = id,
        name = name,
        artist = artist,
        album = album,
        durationMs = 200_000L,
        platform = platform
    )

    private val t1 = track("1", "晴天", "周杰伦", "叶惠美")
    private val t2 = track("2", "兰亭序", "周杰伦", "魔杰座")
    private val t3 = track("3", "稻香", "周杰伦", "魔杰座")
    private val t4 = track("4", "红豆", "王菲", "唱游")

    private val defaultCat = FavoriteCategory(
        id = FavoriteCategory.DEFAULT_ID,
        name = FavoriteCategory.DEFAULT_NAME,
        tracks = listOf(t1, t2),
        isDefault = true
    )
    private val nightCat = FavoriteCategory(
        id = "cat_night",
        name = "深夜循环",
        tracks = listOf(t2, t3)
    )
    private val workCat = FavoriteCategory(
        id = "cat_work",
        name = "专注写码",
        tracks = listOf(t2, t4)
    )
    private val categories = listOf(defaultCat, nightCat, workCat)

    @Test
    fun 全部收藏按平台与曲目ID去重并保序合并所属分组() {
        val entries = buildAllFavoriteEntries(categories)
        assertEquals(listOf("1", "2", "3", "4"), entries.map { it.track.id })
        assertEquals(listOf("默认收藏"), entries[0].categoryNames)
        assertEquals(listOf("默认收藏", "深夜循环", "专注写码"), entries[1].categoryNames)
        assertEquals(listOf("深夜循环"), entries[2].categoryNames)
        assertEquals(listOf("专注写码"), entries[3].categoryNames)
    }

    @Test
    fun 分组归属标签单分组显名称多分组显首个加数量() {
        val badges = buildTrackGroupBadgeMap(categories)
        assertEquals("默认收藏", badges[t1.favoriteTrackKey()])
        assertEquals("默认收藏 等3个", badges[t2.favoriteTrackKey()])
        assertEquals("深夜循环", badges[t3.favoriteTrackKey()])
    }

    @Test
    fun 跨分组搜索统计准确区分其他分组额外命中与全量命中() {
        assertEquals(1, countMatchesInAllCategories(categories, "稻香"))
        assertEquals(1, countExtraMatchesInOtherCategories(categories, defaultCat, "稻香"))
        // 周杰伦在默认收藏已有 t1, t2，其他分组额外独有 t3（稻香）1 首
        assertEquals(1, countExtraMatchesInOtherCategories(categories, defaultCat, "周杰伦"))
        assertEquals(0, countExtraMatchesInOtherCategories(categories, defaultCat, "   "))
        assertEquals(0, countMatchesInAllCategories(categories, "不存在的关键词"))
    }

    @Test
    fun 收藏歌单本地过滤支持歌单名与作者不区分大小写() {
        val songLists = listOf(
            SongListItem(id = "p1", name = "深夜单曲循环", platform = MusicPlatform.WY, author = "云音乐官方"),
            SongListItem(id = "p2", name = "City Pop 漫游", platform = MusicPlatform.TX, author = "复古电台")
        )
        assertEquals(listOf("p1"), filterSongListsLocally(songLists, "深夜").map { it.id })
        assertEquals(listOf("p2"), filterSongListsLocally(songLists, "city pop").map { it.id })
        assertEquals(listOf("p2"), filterSongListsLocally(songLists, "复古").map { it.id })
        assertEquals(2, filterSongListsLocally(songLists, "").size)
    }

    @Test
    fun 收藏分组弹窗多选初始化与勾选移除行为正确() {
        // 已收藏在 3 个分组的 t2 应完整回显
        assertEquals(
            setOf(FavoriteCategory.DEFAULT_ID, "cat_night", "cat_work"),
            initialFavoriteCategorySelection(t2, categories)
        )
        // 未收藏歌曲默认预选默认收藏
        val unfav = track("99", "未收藏曲目")
        assertEquals(
            setOf(FavoriteCategory.DEFAULT_ID),
            initialFavoriteCategorySelection(unfav, categories)
        )
        // 取消勾选支持从对应分组移除，直至全部移除为空集合
        val afterRemoveOne = toggleFavoriteCategorySelection(
            setOf(FavoriteCategory.DEFAULT_ID, "cat_night"),
            "cat_night"
        )
        assertEquals(setOf(FavoriteCategory.DEFAULT_ID), afterRemoveOne)
        val afterRemoveAll = toggleFavoriteCategorySelection(afterRemoveOne, FavoriteCategory.DEFAULT_ID)
        assertTrue(afterRemoveAll.isEmpty())
    }
}
