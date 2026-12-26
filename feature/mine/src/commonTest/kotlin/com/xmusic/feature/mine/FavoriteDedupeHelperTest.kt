package com.xmusic.feature.mine

import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.model.favoriteTrackKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FavoriteDedupeHelperTest {

    private fun track(
        id: String,
        name: String,
        artist: String = "周杰伦",
        platform: MusicPlatform = MusicPlatform.WY,
        qualities: List<AudioQuality> = listOf(AudioQuality.STANDARD_128K),
        durationMs: Long = 223_000L
    ) = Track(
        id = id,
        songMid = id,
        name = name,
        artist = artist,
        album = "专辑",
        durationMs = durationMs,
        availableQualities = qualities,
        platform = platform
    )

    @Test
    fun 归一化规则去除大小写标点空白与末尾括号版本附注() {
        assertEquals("晴天", normalizeDedupeTitle("  晴天 (Live)  "))
        assertEquals("晴天", normalizeDedupeTitle("晴天（伴奏版）"))
        assertEquals("hello", normalizeDedupeTitle("Hello! "))
        assertEquals("周杰伦", normalizeDedupeArtist("周杰伦"))
        assertEquals("周杰伦梁心颐", normalizeDedupeArtist("周杰伦 / 梁心颐"))
    }

    @Test
    fun 重复扫描聚合跨平台同名同歌手曲目并按音质与分组数推荐保留() {
        val tLow = track("1", "稻香", platform = MusicPlatform.KW, qualities = listOf(AudioQuality.HIGH_320K))
        val tHigh = track("2", "稻香", platform = MusicPlatform.TX, qualities = listOf(AudioQuality.FLAC_24BIT))
        val tLive = track("3", "晴天 (Live)", platform = MusicPlatform.WY, qualities = listOf(AudioQuality.FLAC))
        val tStudio = track("4", "晴天", platform = MusicPlatform.TX, qualities = listOf(AudioQuality.FLAC))
        val unique = track("5", "红豆", artist = "王菲", platform = MusicPlatform.WY)

        val categories = listOf(
            FavoriteCategory("default", "默认收藏", listOf(tLow, tLive, unique), isDefault = true),
            FavoriteCategory("night", "深夜循环", listOf(tHigh, tStudio)),
            FavoriteCategory("work", "专注写码", listOf(tStudio))
        )

        val groups = findDuplicateFavoriteGroups(categories)
        assertEquals(2, groups.size)

        val daoxiang = groups.first { it.displayTitle == "稻香" }
        assertEquals(2, daoxiang.entries.size)
        // 24bit 优先于 320K
        assertEquals(tHigh.favoriteTrackKey(), daoxiang.recommendedKeepKey)

        val qingtian = groups.first { it.displayTitle == "晴天" }
        assertEquals(2, qingtian.entries.size)
        // 同为 FLAC 时，所属分组数更多的 tStudio（2 个分组）优先保留
        assertEquals(tStudio.favoriteTrackKey(), qingtian.recommendedKeepKey)
    }

    @Test
    fun 智能勾选默认选中所有非推荐保留曲目并支持一键清空() {
        val tKeep = track("1", "稻香", platform = MusicPlatform.TX, qualities = listOf(AudioQuality.FLAC_24BIT))
        val tDrop = track("2", "稻香", platform = MusicPlatform.KW, qualities = listOf(AudioQuality.STANDARD_128K))
        val categories = listOf(FavoriteCategory("default", "默认收藏", listOf(tKeep, tDrop), isDefault = true))

        val groups = findDuplicateFavoriteGroups(categories)
        val initial = FavoriteTrackEdit.Dedupe(groups)
        assertTrue(initial.keys.isEmpty())

        val selected = initial.smartSelectOrClear()
        assertEquals(setOf(tDrop.favoriteTrackKey()), selected.keys)

        val cleared = selected.smartSelectOrClear()
        assertTrue(cleared.keys.isEmpty())
    }

    @Test
    fun 快照捕获与还原映射保留跨分组原下标升序() {
        val t1 = track("1", "晴天", platform = MusicPlatform.WY)
        val t2 = track("2", "稻香", platform = MusicPlatform.TX)
        val c1 = FavoriteCategory("default", "默认收藏", listOf(t1, t2), isDefault = true)
        val c2 = FavoriteCategory("night", "深夜循环", listOf(t2, t1))

        val snapshots = captureTrackRemovalSnapshots(listOf(c1, c2), setOf(t1.favoriteTrackKey(), t2.favoriteTrackKey()))
        val restoration = buildRestorationMap(snapshots)

        assertEquals(listOf(0 to t1, 1 to t2), restoration["default"])
        assertEquals(listOf(0 to t2, 1 to t1), restoration["night"])
    }

    @Test
    fun 时长格式化兼容正数与非正数() {
        assertEquals("03:43", formatTrackDuration(223_000L))
        assertEquals("00:05", formatTrackDuration(5_000L))
        assertEquals("", formatTrackDuration(0L))
        assertEquals("", formatTrackDuration(-100L))
    }
}
