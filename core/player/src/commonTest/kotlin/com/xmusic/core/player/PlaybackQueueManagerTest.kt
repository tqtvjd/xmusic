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

    @Test
    fun `随机模式按洗牌序列双向循环且单轮不重复`() {
        val manager = PlaybackQueueManager(Random(123))
        val tracks = (1..5).map { track(it.toString()) }
        manager.setQueue(tracks, startIndex = 2)
        manager.setPlaybackMode(PlaybackMode.SHUFFLE)

        // 刚切到随机模式时，上一首与下一首均立即可用
        assertTrue(manager.hasPlayedPrevious)
        val firstPrev = manager.previousIndex()
        assertNotEquals(2, firstPrev)

        // 沿洗牌序列前进一轮，应不重不漏覆盖全部 5 首歌并循环回到起点
        val forward = mutableListOf(manager.currentIndex)
        repeat(tracks.size - 1) {
            val next = manager.nextIndex(fromAutoEnd = false)!!
            manager.selectIndex(next)
            forward += next
        }
        assertEquals(tracks.indices.toSet(), forward.toSet())
        assertEquals(forward.first(), manager.nextIndex(fromAutoEnd = false))

        // 反向按上一首回退，应与前进路径严格互逆
        val backward = mutableListOf(manager.currentIndex)
        repeat(tracks.size - 1) {
            assertTrue(manager.selectPrevious())
            backward += manager.currentIndex
        }
        assertEquals(forward.reversed(), backward)

        // 从起点再点上一首，循环回到洗牌序列末尾
        assertTrue(manager.selectPrevious())
        assertEquals(forward.last(), manager.currentIndex)
    }

    @Test
    fun `随机模式下插队与删除维护洗牌序列`() {
        val manager = PlaybackQueueManager(Random(99))
        manager.setQueue(listOf(track("1"), track("2"), track("3")), startIndex = 0)
        manager.setPlaybackMode(PlaybackMode.SHUFFLE)

        // 插队新曲应紧跟当前曲目作为随机模式的下一首
        assertTrue(manager.insertNext(track("4")))
        val nextAfterInsert = manager.nextIndex(fromAutoEnd = false)
        assertEquals("kw_4", manager.queue[nextAfterInsert!!].id)

        // 单曲插入并选中后，点上一首应能回到刚才那首
        val beforeSelectId = manager.currentTrack?.id
        manager.insertAndSelect(track("5"))
        assertEquals("kw_5", manager.currentTrack?.id)
        assertTrue(manager.selectPrevious())
        assertEquals(beforeSelectId, manager.currentTrack?.id)

        // 删除当前下一首后，洗牌序列自动跳过已删项
        val plannedNext = manager.nextIndex(fromAutoEnd = false)!!
        val removedId = manager.queue[plannedNext].id
        manager.removeAt(plannedNext)
        val nextAfterRemove = manager.nextIndex(fromAutoEnd = false)!!
        assertNotEquals(removedId, manager.queue[nextAfterRemove].id)
    }

    @Test
    fun `切换为随机模式保留当前队列已听历史在洗牌前半段`() {
        val manager = PlaybackQueueManager(Random(7))
        val tracks = (1..5).map { track(it.toString()) }
        manager.setQueue(tracks, startIndex = 0)
        manager.setPlaybackMode(PlaybackMode.REPEAT_ALL)

        // 列表循环下依次听过 0 -> 1 -> 2
        manager.markPlaying()
        manager.selectIndex(1)
        manager.markPlaying()
        manager.selectIndex(2)
        manager.markPlaying()

        // 切换到随机模式：前半段应保留 [0, 1, 2]，后半段为未听过的 {3, 4} 洗牌
        manager.setPlaybackMode(PlaybackMode.SHUFFLE)
        assertTrue(manager.selectPrevious())
        assertEquals(1, manager.currentIndex)
        assertTrue(manager.selectPrevious())
        assertEquals(0, manager.currentIndex)

        // 再前进回到 2，接下来的两首应是未听过的 3 和 4
        manager.selectIndex(2)
        val next1 = manager.nextIndex(fromAutoEnd = false)!!
        manager.selectIndex(next1)
        val next2 = manager.nextIndex(fromAutoEnd = false)!!
        assertEquals(setOf(3, 4), setOf(next1, next2))

        // 通过快照恢复后，仍保留已听历史
        val restored = PlaybackQueueManager(Random(7))
        restored.setPlaybackMode(PlaybackMode.SHUFFLE)
        restored.setQueue(tracks, startIndex = 2, restoredIds = manager.entryIds, played = manager.playedIds)
        assertTrue(restored.selectPrevious())
        assertEquals(1, restored.currentIndex)
        assertTrue(restored.selectPrevious())
        assertEquals(0, restored.currentIndex)
    }

    @Test
    fun `回退后起播不破坏历史顺序且再次切换模式仍可正确回退`() {
        val manager = PlaybackQueueManager(Random(11))
        val tracks = (1..5).map { track(it.toString()) }
        manager.setQueue(tracks, startIndex = 0)
        manager.setPlaybackMode(PlaybackMode.REPEAT_ALL)

        // 依次听过 0 -> 1 -> 2
        manager.markPlaying()
        manager.selectIndex(1)
        manager.markPlaying()
        manager.selectIndex(2)
        manager.markPlaying()

        // 切随机模式并回退到 1，且 1 正常起播（触发 markPlaying）
        manager.setPlaybackMode(PlaybackMode.SHUFFLE)
        assertTrue(manager.selectPrevious())
        assertEquals(1, manager.currentIndex)
        manager.markPlaying()

        // 再来回切换播放模式（SHUFFLE -> ORDER -> SHUFFLE），在 1 点上一首仍应回到 0，绝不能跳回 2
        manager.setPlaybackMode(PlaybackMode.ORDER)
        manager.setPlaybackMode(PlaybackMode.SHUFFLE)
        assertTrue(manager.selectPrevious())
        assertEquals(0, manager.currentIndex)
        manager.markPlaying()
    }

    @Test
    fun `从随机模式切到列表循环或顺序模式后上一首仍按真实播放历史回退`() {
        val manager = PlaybackQueueManager(Random(19))
        val tracks = (1..5).map { track(it.toString()) }
        manager.setQueue(tracks, startIndex = 0)
        manager.setPlaybackMode(PlaybackMode.SHUFFLE)

        // 随机模式下实际听了 0 -> 3 -> 1
        manager.markPlaying()
        manager.selectIndex(3)
        manager.markPlaying()
        manager.selectIndex(1)
        manager.markPlaying()

        // 切到列表循环，点上一首应回到刚才听的 3，而不是机械的 index-1(0)
        manager.setPlaybackMode(PlaybackMode.REPEAT_ALL)
        assertTrue(manager.selectPrevious())
        assertEquals(3, manager.currentIndex)
        manager.markPlaying()

        // 切到顺序播放再点上一首，继续沿历史回到 0
        manager.setPlaybackMode(PlaybackMode.ORDER)
        assertTrue(manager.selectPrevious())
        assertEquals(0, manager.currentIndex)
        manager.markPlaying()

        // 退到历史起点且 index=0 时，顺序播放下不可再回退
        kotlin.test.assertFalse(manager.hasPlayedPrevious)
    }

    @Test
    fun `顺序模式停在第0首但存在历史路径时上一首按钮可用并可回退`() {
        val manager = PlaybackQueueManager(Random(23))
        val tracks = (1..4).map { track(it.toString()) }
        manager.setQueue(tracks, startIndex = 3)
        manager.setPlaybackMode(PlaybackMode.SHUFFLE)

        // 从第 3 首起播后切到第 0 首起播
        manager.markPlaying()
        manager.selectIndex(0)
        manager.markPlaying()

        // 切到顺序模式：虽然 currentIndex == 0，但历史上一首是 3，按钮应启用且可回退
        manager.setPlaybackMode(PlaybackMode.ORDER)
        assertTrue(manager.hasPlayedPrevious)
        val actions = playbackActions(
            size = manager.queue.size,
            index = manager.currentIndex,
            mode = manager.playbackMode,
            status = com.xmusic.core.model.PlaybackStatus.PLAYING,
            hasHistoryPrevious = manager.hasPlayedPrevious
        )
        assertTrue(actions.previous)
        assertTrue(manager.selectPrevious())
        assertEquals(3, manager.currentIndex)
    }

    @Test
    fun `历史中间分叉播放新曲目时截断旧前进分支并保持新历史回退`() {
        val manager = PlaybackQueueManager(Random(31))
        val tracks = (1..5).map { track(it.toString()) }
        manager.setQueue(tracks, startIndex = 0)

        // 听了 0 -> 1 -> 2，回退到 1
        manager.markPlaying()
        manager.selectIndex(1)
        manager.markPlaying()
        manager.selectIndex(2)
        manager.markPlaying()
        assertTrue(manager.selectPrevious())
        assertEquals(1, manager.currentIndex)
        manager.markPlaying()

        // 从 1 跳播新曲 4，历史变为 [0, 1, 4]
        manager.selectIndex(4)
        manager.markPlaying()
        manager.setPlaybackMode(PlaybackMode.SHUFFLE)

        assertTrue(manager.selectPrevious())
        assertEquals(1, manager.currentIndex)
        manager.markPlaying()
        assertTrue(manager.selectPrevious())
        assertEquals(0, manager.currentIndex)
    }

    @Test
    fun `退到历史起点后继续按模式循环点上一首不会乒乓死循环`() {
        val manager = PlaybackQueueManager(Random(37))
        val tracks = (1..5).map { track(it.toString()) }
        manager.setQueue(tracks, startIndex = 0)
        manager.setPlaybackMode(PlaybackMode.REPEAT_ALL)

        // 从 0 起播后连续点上一首且每次都起播，应顺滑循环 0 -> 4 -> 3 -> 2 -> 1 -> 0，绝不 0 <-> 4 乒乓
        manager.markPlaying()
        val visited = mutableListOf(manager.currentIndex)
        repeat(5) {
            assertTrue(manager.selectPrevious())
            manager.markPlaying()
            visited += manager.currentIndex
        }
        assertEquals(listOf(0, 4, 3, 2, 1, 0), visited)
    }
}
