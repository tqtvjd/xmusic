package com.xmusic.feature.mine

import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.model.favoriteTrackKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FavoriteTrackEditTest {
    private val tracks = listOf("甲", "乙", "丙").map {
        Track(id = it, songMid = it, name = it, artist = "歌手", platform = MusicPlatform.WY)
    }

    @Test
    fun `排序草稿保护首尾边界且移回原位后不能保存`() {
        val initial = FavoriteTrackEdit.Order("default", tracks)
        assertFalse(initial.changed)
        assertEquals(initial, initial.move(0, -1))
        assertEquals(initial, initial.move(2, 3))
        val moved = initial.move(1, 0)
        assertTrue(moved.changed)
        assertEquals(listOf("乙", "甲", "丙"), moved.draft.map { it.name })
        assertEquals(listOf("甲", "乙", "丙"), initial.draft.map { it.name })
        assertFalse(moved.move(0, 1).changed)
    }

    @Test
    fun `单选后全选可取消全选且保留最初的单选草稿`() {
        val keys = tracks.map(Track::favoriteTrackKey).toSet()
        val one = FavoriteTrackEdit.Selection("default").select(keys.first(), true)
        val all = one.selectAll(keys)
        assertEquals(keys, all.keys)
        assertTrue(all.selectAll(keys).keys.isEmpty())
        assertEquals(setOf(keys.first()), one.keys)
        assertTrue(one.select(keys.first(), false).keys.isEmpty())
    }
}
