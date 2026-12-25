package com.xmusic.feature.player

import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.player.LYRIC_OFFSET_LIMIT_MS
import com.xmusic.core.player.LYRIC_OFFSET_STEP_MS
import com.xmusic.core.player.LyricOffsetStorage
import com.xmusic.core.player.LyricOffsetStore
import com.xmusic.core.player.LyricTimeline
import com.xmusic.core.player.findActiveLyricIndex
import com.xmusic.core.player.formatLyricOffset
import com.xmusic.core.player.lyricHighlightPin
import com.xmusic.core.player.lyricOffsetKey
import com.xmusic.core.player.normalizeLyricOffset
import com.xmusic.core.source.LrcParser
import com.xmusic.core.source.metadataCacheKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LyricOffsetTest {

    private class InMemoryLyricOffsetStorage(
        initial: Map<String, Long> = emptyMap()
    ) : LyricOffsetStorage {
        var saved: Map<String, Long> = initial
        var saveCalls = 0
        override fun load(): Map<String, Long> = saved
        override fun save(offsets: Map<String, Long>) {
            saved = offsets
            saveCalls++
        }
    }

    private fun track(
        id: String = "1",
        platform: MusicPlatform = MusicPlatform.KW
    ): Track = Track(
        id = id,
        songMid = "mid_$id",
        name = "测试歌",
        artist = "歌手",
        platform = platform
    )

    @Test
    fun `偏移按0_5秒步进吸附`() {
        assertEquals(0L, normalizeLyricOffset(0L))
        assertEquals(0L, normalizeLyricOffset(249L))
        assertEquals(500L, normalizeLyricOffset(250L))
        assertEquals(1_000L, normalizeLyricOffset(760L))
        assertEquals(-500L, normalizeLyricOffset(-260L))
        assertEquals(-1_000L, normalizeLyricOffset(-760L))
    }

    @Test
    fun `正负舍入对称且半值远离0`() {
        assertEquals(500L, normalizeLyricOffset(250L))
        assertEquals(-500L, normalizeLyricOffset(-250L))
        assertEquals(1_000L, normalizeLyricOffset(750L))
        assertEquals(-1_000L, normalizeLyricOffset(-750L))
        assertEquals(0L, normalizeLyricOffset(-249L))
    }

    @Test
    fun `偏移钳制在正负10秒内`() {
        assertEquals(LYRIC_OFFSET_LIMIT_MS, normalizeLyricOffset(10_500L))
        assertEquals(LYRIC_OFFSET_LIMIT_MS, normalizeLyricOffset(60_000L))
        assertEquals(-LYRIC_OFFSET_LIMIT_MS, normalizeLyricOffset(-10_500L))
        assertEquals(-LYRIC_OFFSET_LIMIT_MS, normalizeLyricOffset(-99_999L))
    }

    @Test
    fun `偏移文本正负语义清晰`() {
        assertEquals("0.0 s", formatLyricOffset(0L))
        assertEquals("+0.5 s", formatLyricOffset(500L))
        assertEquals("+10.0 s", formatLyricOffset(10_000L))
        assertEquals("−0.5 s", formatLyricOffset(-500L))
        assertEquals("−1.5 s", formatLyricOffset(-1_500L))
    }

    @Test
    fun `持久化键为平台加曲目标识`() {
        assertEquals("kw:1", track(id = "1", platform = MusicPlatform.KW).lyricOffsetKey())
        assertEquals("tx:1", track(id = "1", platform = MusicPlatform.TX).lyricOffsetKey())
        assertTrue(
            track(id = "1", platform = MusicPlatform.KW).lyricOffsetKey() !=
                track(id = "1", platform = MusicPlatform.TX).lyricOffsetKey()
        )
    }

    @Test
    fun `偏移键与元数据缓存键共用同一份实现`() {
        val kwTrack = track(id = "kw_1", platform = MusicPlatform.KW)
        assertEquals(kwTrack.metadataCacheKey(), kwTrack.lyricOffsetKey())
    }

    @Test
    fun `正偏移表示歌词延后并影响高亮定位`() {
        val lines = listOf(
            LyricLine(1_000L, "第一句"),
            LyricLine(5_000L, "第二句")
        )

        // 无偏移：5.5s 已进入第二句
        assertEquals(1, findActiveLyricIndex(lines, 5_500L))

        // +1s：歌词整体延后，5.5s 时仍应高亮第一句
        assertEquals(0, findActiveLyricIndex(lines, 5_500L, offsetMs = 1_000L))

        // +10s：5.5s 时还没到第一句
        assertEquals(-1, findActiveLyricIndex(lines, 5_500L, offsetMs = 10_000L))
    }

    @Test
    fun `负偏移表示歌词提前`() {
        val lines = listOf(
            LyricLine(1_000L, "第一句"),
            LyricLine(5_000L, "第二句")
        )

        // -1s：4.5s 的播放进度已按 5.5s 定位，进入第二句
        assertEquals(1, findActiveLyricIndex(lines, 4_500L, offsetMs = -1_000L))
    }

    @Test
    fun `显示定位与点击跳转共用同一份偏移换算`() {
        val lines = listOf(
            LyricLine(1_000L, "第一句"),
            LyricLine(5_000L, "第二句")
        )
        val offsetMs = 1_000L
        val timeline = LyricTimeline(offsetMs)

        // 点击第二行：行时间戳 + 偏移
        val seekPosition = timeline.seekPositionMs(lines[1].timeMs)
        assertEquals(6_000L, seekPosition)

        // 跳过去之后，显示定位用 播放进度 − 偏移 又回到该行，两处必须自洽
        assertEquals(5_000L, timeline.lookupPositionMs(seekPosition))
        assertEquals(1, findActiveLyricIndex(lines, seekPosition, offsetMs))
    }

    @Test
    fun `LRC offset标签与用户偏移叠加`() {
        val lyric = LrcParser.parse("[offset:+500]\n[00:01.00]第一句")
        assertEquals(1_500L, lyric.lines.single().timeMs)

        // 解析后的行时间已含 [offset]，用户 +1s 再叠加：总偏移 1.5s
        val userOffsetMs = 1_000L
        val timeline = LyricTimeline(userOffsetMs)
        assertEquals(2_500L, timeline.seekPositionMs(lyric.lines.single().timeMs))
        assertEquals(1_500L, timeline.lookupPositionMs(2_500L))
        assertEquals(0, findActiveLyricIndex(lyric.lines, 2_600L, userOffsetMs))
        assertEquals(-1, findActiveLyricIndex(lyric.lines, 2_000L, userOffsetMs))
    }

    @Test
    fun `按平台与曲目分别保存偏移`() {
        val storage = InMemoryLyricOffsetStorage()
        val store = LyricOffsetStore(storage)
        val kw = track(id = "1", platform = MusicPlatform.KW)
        val tx = track(id = "1", platform = MusicPlatform.TX)

        assertEquals(0L, store.offsetFor(kw))
        assertEquals(500L, store.set(kw, 700L))
        assertEquals(1_000L, store.set(tx, 1_000L))

        assertEquals(500L, store.offsetFor(kw))
        assertEquals(1_000L, store.offsetFor(tx))
        assertEquals(2, store.all().size)
    }

    @Test
    fun `归零会移除记录且不再出现在存储里`() {
        val storage = InMemoryLyricOffsetStorage()
        val store = LyricOffsetStore(storage)
        val kw = track()

        store.set(kw, 1_000L)
        assertEquals(mapOf("kw:1" to 1_000L), storage.saved)

        assertEquals(0L, store.set(kw, 0L))
        assertTrue(storage.saved.isEmpty())
        assertTrue(store.all().isEmpty())
    }

    @Test
    fun `显示定位与点击跳转在0边界上对称钳制`() {
        // 正偏移：显示定位用 播放进度 − 偏移，结果为负时钳到 0
        assertEquals(0L, LyricTimeline(1_500L).lookupPositionMs(500L))
        assertEquals(500L, LyricTimeline(1_500L).lookupPositionMs(2_000L))

        // 负偏移：点击跳转用 行时间 + 偏移，结果同样钳到 0
        assertEquals(0L, LyricTimeline(-1_500L).seekPositionMs(500L))
        assertEquals(1_000L, LyricTimeline(-1_500L).seekPositionMs(2_500L))
    }

    @Test
    fun `正偏移下界钳制后定位与跳转仍自洽`() {
        val lines = listOf(
            LyricLine(1_000L, "第一句"),
            LyricLine(5_000L, "第二句")
        )
        val timeline = LyricTimeline(1_500L)

        // 播放刚起步时定位被钳到 0，早于第一句，不高亮
        assertEquals(-1, findActiveLyricIndex(lines, 500L, 1_500L))

        // 点击第一行跳到 2.5s，再按偏移定位回到第一行
        val seekPosition = timeline.seekPositionMs(lines[0].timeMs)
        assertEquals(2_500L, seekPosition)
        assertEquals(1_000L, timeline.lookupPositionMs(seekPosition))
        assertEquals(0, findActiveLyricIndex(lines, seekPosition, 1_500L))
    }

    @Test
    fun `负方向与正方向同为10秒自由可调`() {
        // 首行落在 0 秒的曲目同样可以提前，不再按首行时间收紧
        assertEquals(-500L, normalizeLyricOffset(-500L))
        assertEquals(-LYRIC_OFFSET_LIMIT_MS, normalizeLyricOffset(-10_000L))
        assertEquals(-LYRIC_OFFSET_LIMIT_MS, normalizeLyricOffset(-10_400L))

        val storage = InMemoryLyricOffsetStorage()
        val store = LyricOffsetStore(storage)
        val kw = track()
        assertEquals(-10_000L, store.set(kw, -20_000L))
        assertEquals(-10_000L, store.offsetFor(kw))
        assertEquals(-4_000L, store.set(kw, -4_000L))
        assertEquals(-LYRIC_OFFSET_LIMIT_MS, store.set(kw, -10_000L))
        assertEquals(LYRIC_OFFSET_LIMIT_MS, store.set(kw, 10_000L))
    }

    @Test
    fun `点击接管区间覆盖到下一行为止`() {
        val lines = listOf(
            LyricLine(1_000L, "第一句"),
            LyricLine(5_000L, "第二句"),
            LyricLine(10_000L, "第三句")
        )

        val pin = lyricHighlightPin(lines, index = 0, offsetMs = 0L)!!
        assertEquals(1_000L, pin.startMs)
        assertEquals(5_000L, pin.endMs)
        assertTrue(pin.holdsAt(1_000L))
        assertTrue(pin.holdsAt(4_999L))
        assertTrue(pin.holdsAt(5_000L))
        // 越过下一行后接管结束，高亮交回播放位置推导
        assertTrue(!pin.holdsAt(5_001L))
        // 回退到被点行之前同样结束接管
        assertTrue(!pin.holdsAt(999L))

        assertEquals(null, lyricHighlightPin(lines, index = 99, offsetMs = 0L))
    }

    @Test
    fun `负偏移被钳到0时接管仍保持刚点的行`() {
        val lines = listOf(
            LyricLine(1_000L, "第一句"),
            LyricLine(5_000L, "第二句")
        )
        val pin = lyricHighlightPin(lines, index = 0, offsetMs = -10_000L)!!

        // 跳转位置钳到 0，接管起点同样是 0，终点按行间隔 4s 计算
        assertEquals(0L, pin.startMs)
        assertEquals(4_000L, pin.endMs)
        assertEquals(0L, LyricTimeline(-10_000L).seekPositionMs(lines[0].timeMs))
        // 按播放位置推导会落到第二句，接管期间仍然高亮刚点的第一句
        assertEquals(1, findActiveLyricIndex(lines, 0L, -10_000L))
        assertTrue(pin.holdsAt(0L))
        assertEquals(0, pin.index)
    }

    @Test
    fun `末行点击接管持续到切歌或再次点击`() {
        val lines = listOf(
            LyricLine(1_000L, "第一句"),
            LyricLine(5_000L, "第二句")
        )
        val pin = lyricHighlightPin(lines, index = 1, offsetMs = 0L)!!
        assertEquals(5_000L, pin.startMs)
        assertEquals(Long.MAX_VALUE, pin.endMs)
        assertTrue(pin.holdsAt(600_000L))
    }

    @Test
    fun `偏移记录超过容量上限时淘汰最久未更新的曲目`() {
        val storage = InMemoryLyricOffsetStorage()
        val store = LyricOffsetStore(storage)
        repeat(LyricOffsetStore.MAX_ENTRIES) { index ->
            store.set("kw:$index", 500L)
        }
        assertEquals(LyricOffsetStore.MAX_ENTRIES, store.all().size)
        assertEquals(500L, store.offsetFor(track(id = "0")))

        store.set("kw:new", 500L)
        assertEquals(LyricOffsetStore.MAX_ENTRIES, store.all().size)
        assertEquals(0L, store.offsetFor(track(id = "0")))
        assertTrue(store.all().containsKey("kw:new"))
        assertEquals(500L, store.offsetFor(track(id = "1")))
    }

    @Test
    fun `步进后取值未变化时短路不重复写盘`() {
        val storage = InMemoryLyricOffsetStorage()
        val store = LyricOffsetStore(storage)
        val kw = track()

        store.set(kw, 1_000L)
        assertEquals(1, storage.saveCalls)

        // 900ms 归一后仍是 1.0s，不应再写盘
        assertEquals(1_000L, store.set(kw, 900L))
        assertEquals(1, storage.saveCalls)

        // 本来就没有记录、目标依旧是 0 时同样不写盘
        val emptyStorage = InMemoryLyricOffsetStorage()
        assertEquals(0L, LyricOffsetStore(emptyStorage).set(kw, 0L))
        assertEquals(0, emptyStorage.saveCalls)
    }

    @Test
    fun `配置后台作用域后写盘切到该作用域`() = runTest {
        val storage = InMemoryLyricOffsetStorage()
        val store = LyricOffsetStore(storage, persistScope = this)
        val kw = track()

        assertEquals(500L, store.set(kw, 500L))
        // 调用线程上只更新内存，序列化与写盘交给后台作用域
        assertEquals(0, storage.saveCalls)
        assertEquals(500L, store.offsetFor(kw))

        // 连续步进只落盘最新一次的全量快照，不会被旧快照后写覆盖
        assertEquals(1_000L, store.set(kw, 1_000L))

        advanceUntilIdle()
        assertEquals(mapOf("kw:1" to 1_000L), storage.saved)
        assertEquals(1, storage.saveCalls)
    }

    @Test
    fun `冷启动后从存储读回偏移`() {
        val storage = InMemoryLyricOffsetStorage()
        val first = LyricOffsetStore(storage)
        val kw = track()
        first.set(kw, -1_500L)
        assertEquals(-1_500L, storage.saved["kw:1"])

        val restarted = LyricOffsetStore(storage)
        assertEquals(-1_500L, restarted.offsetFor(kw))
    }

    @Test
    fun `读取损坏或越界数据时安全归一`() {
        val storage = InMemoryLyricOffsetStorage(
            mapOf(
                "kw:1" to 12_345L,
                "kw:2" to 0L,
                "tx:3" to -18_000L
            )
        )
        val store = LyricOffsetStore(storage)

        assertEquals(LYRIC_OFFSET_LIMIT_MS, store.offsetFor(track(id = "1")))
        assertEquals(0L, store.offsetFor(track(id = "2")))
        assertEquals(-LYRIC_OFFSET_LIMIT_MS, store.offsetFor(track(id = "3", platform = MusicPlatform.TX)))
        assertEquals(2, store.all().size)
    }

    @Test
    fun `非逐字活跃期混合调度休眠兼顾最高倍速与临近切行提前唤醒`() {
        // 无下一行（唱完末句）→ 250ms 低频兜底
        assertEquals(250L, computeIdleSleepMs(nextEventMs = null, lookupMs = 10_000L))
        // 临近切行（<= 36ms）→ 立即返回 0ms 切回满帧采样
        assertEquals(0L, computeIdleSleepMs(nextEventMs = 10_030L, lookupMs = 10_000L))
        assertEquals(0L, computeIdleSleepMs(nextEventMs = 9_990L, lookupMs = 10_000L))
        // 距离下一行 236ms → (236 - 36) / 2 = 100ms（即使 2.0x 倍速也不会睡过切行点）
        assertEquals(100L, computeIdleSleepMs(nextEventMs = 10_236L, lookupMs = 10_000L))
        // 长间奏 10s → 钳制到 250ms 上限，保证响应倍速变化与外部 seek
        assertEquals(250L, computeIdleSleepMs(nextEventMs = 20_000L, lookupMs = 10_000L))
    }
}
