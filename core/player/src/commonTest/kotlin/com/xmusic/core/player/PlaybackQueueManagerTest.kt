package com.xmusic.core.player

import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackMode
import com.xmusic.core.model.Track
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlaybackQueueManagerTest {

    private fun track(id: String) = Track(
        id = "kw_$id",
        songMid = id,
        name = "歌曲 $id",
        artist = "歌手 $id",
        platform = MusicPlatform.KW
    )

    @Test
    fun `队列增删与当前索引维护正确`() {
        val manager = PlaybackQueueManager()
        val t1 = track("1")
        val t2 = track("2")
        val t3 = track("3")

        manager.setQueue(listOf(t1, t2, t3), startIndex = 1)
        assertEquals(t2, manager.currentTrack)
        assertEquals(1, manager.currentIndex)

        // 删除当前之前的歌曲，currentIndex 向前移动
        manager.removeAt(0)
        assertEquals(0, manager.currentIndex)
        assertEquals(t2, manager.currentTrack)

        // 添加到队尾，currentIndex 不变
        manager.addToQueue(t1)
        assertEquals(3, manager.queue.size)
        assertEquals(0, manager.currentIndex)

        // 删除末尾之外的当前歌曲，保持在有效范围
        manager.removeAt(0)
        assertEquals(0, manager.currentIndex)
        assertEquals(t3, manager.currentTrack)

        // 清空队列
        manager.clear()
        assertTrue(manager.queue.isEmpty())
        assertEquals(-1, manager.currentIndex)
        assertNull(manager.currentTrack)
    }

    @Test
    fun `四种播放模式的上下曲切歌规则`() {
        val manager = PlaybackQueueManager(Random(42))
        manager.setQueue(listOf(track("1"), track("2"), track("3")), startIndex = 2)

        // 列表循环：最后一首的下一首回到 0
        manager.setPlaybackMode(PlaybackMode.REPEAT_ALL)
        assertEquals(0, manager.nextIndex(fromAutoEnd = true))
        assertEquals(1, manager.previousIndex())

        // 顺序播放：最后一首播完返回 null，但上一首为 1
        manager.setPlaybackMode(PlaybackMode.ORDER)
        assertNull(manager.nextIndex(fromAutoEnd = true))
        assertEquals(1, manager.previousIndex())

        // 单曲循环：自动播完留在当前，手动切歌跳到下一首
        manager.setPlaybackMode(PlaybackMode.REPEAT_ONE)
        assertEquals(2, manager.nextIndex(fromAutoEnd = true))
        assertEquals(0, manager.nextIndex(fromAutoEnd = false))

        // 随机播放：多首歌曲时不返回当前索引
        manager.setPlaybackMode(PlaybackMode.SHUFFLE)
        val shuffledNext = manager.nextIndex(fromAutoEnd = true)
        assertNotEquals(2, shuffledNext)
    }

    @Test
    fun `队列快照序列化与恢复`() {
        val manager = PlaybackQueueManager()
        manager.setQueue(listOf(track("1"), track("2")), startIndex = 1)
        manager.setPlaybackMode(PlaybackMode.SHUFFLE)

        val rawJson = Json.encodeToString(manager.toSnapshot())
        val restoredSnapshot = Json.decodeFromString<QueueSnapshot>(rawJson)

        val newManager = PlaybackQueueManager()
        newManager.restoreSnapshot(restoredSnapshot)

        assertEquals(2, newManager.queue.size)
        assertEquals(1, newManager.currentIndex)
        assertEquals(PlaybackMode.SHUFFLE, newManager.playbackMode)
    }

    @Test
    fun `下一首播放插队与去重位置正确`() {
        val manager = PlaybackQueueManager()
        // 空队列直接入队
        assertTrue(manager.insertNext(track("1")))
        assertEquals(listOf("kw_1"), manager.queue.map { it.id })
        assertEquals(0, manager.currentIndex)

        // 正在播放曲目不重复插队
        kotlin.test.assertFalse(manager.insertNext(track("1")))

        manager.setQueue(listOf(track("1"), track("2"), track("3")), startIndex = 1)
        // 新曲目插到当前曲目下一位
        assertTrue(manager.insertNext(track("4")))
        assertEquals(listOf("kw_1", "kw_2", "kw_4", "kw_3"), manager.queue.map { it.id })
        assertEquals(1, manager.currentIndex)

        // 已在当前曲目之前的曲目插队时，currentIndex 同步左移并保持当前曲目不变
        assertTrue(manager.insertNext(track("1")))
        assertEquals(listOf("kw_2", "kw_1", "kw_4", "kw_3"), manager.queue.map { it.id })
        assertEquals(0, manager.currentIndex)
        assertEquals("kw_2", manager.currentTrack?.id)
    }

    @Test
    fun `单曲插入并选中保留原队列且不重复`() {
        val manager = PlaybackQueueManager()
        // 空队列直接入队并选中
        manager.insertAndSelect(track("1"))
        assertEquals(listOf("kw_1"), manager.queue.map { it.id })
        assertEquals(0, manager.currentIndex)

        manager.setQueue(listOf(track("1"), track("2"), track("3")), startIndex = 0)
        // 新曲目插到当前曲目下一位并立即选中，原队列完整保留
        manager.insertAndSelect(track("4"))
        assertEquals(listOf("kw_1", "kw_4", "kw_2", "kw_3"), manager.queue.map { it.id })
        assertEquals(1, manager.currentIndex)
        assertEquals("kw_4", manager.currentTrack?.id)

        // 已在队列中的曲目直接定位并更新元数据，不改变原有顺序也不重复添加
        val updatedThree = track("3").copy(name = "更新后的3")
        manager.insertAndSelect(updatedThree)
        assertEquals(listOf("kw_1", "kw_4", "kw_2", "kw_3"), manager.queue.map { it.id })
        assertEquals(3, manager.currentIndex)
        assertEquals("更新后的3", manager.currentTrack?.name)
    }
}
