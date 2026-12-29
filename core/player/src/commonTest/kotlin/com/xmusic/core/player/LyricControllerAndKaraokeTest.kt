package com.xmusic.core.player

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.DesktopLyricPreferences
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.LyricWord
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.PlaybackClockAnchor
import com.xmusic.core.model.Track
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LyricControllerAndKaraokeTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun sampleTrack(id: String) = Track(
        id = id,
        songMid = id,
        name = "歌曲-$id",
        artist = "歌手",
        album = "专辑",
        platform = MusicPlatform.WY
    )

    @Test
    fun legacyLyricJsonDeserializesWithWordTimingsEmpty() {
        val legacyJson = """
            {"rawLrc":"[00:01.00]旧缓存歌词","lines":[{"timeMs":1000,"text":"旧缓存歌词","translation":"old"}]}
        """.trimIndent()
        val decoded = json.decodeFromString<LyricData>(legacyJson)
        assertFalse(decoded.isWordByWord)
        assertEquals(1, decoded.lines.size)
        assertTrue(decoded.lines[0].words.isEmpty())
        assertEquals(null, decoded.lines[0].endTimeMs)
        assertEquals("old", decoded.lines[0].translation)
    }

    @Test
    fun resolveLineProgressHandlesPlainLrcAndKaraokeWords() {
        val plainLine = LyricLine(timeMs = 1_000L, text = "普通行歌词")
        val karaokeLine = LyricLine(
            timeMs = 5_000L,
            endTimeMs = 8_000L,
            text = "你好世界",
            words = listOf(
                LyricWord(startMs = 5_000L, durationMs = 1_000L, text = "你好"),
                LyricWord(startMs = 6_500L, durationMs = 1_500L, text = "世界")
            )
        )
        val lines = listOf(plainLine, karaokeLine)
        val timeline = LyricTimeline(offsetMs = 0L)

        // 普通 LRC：直接整行高亮
        val plainProgress = timeline.resolveLineProgress(lines, 0, 1_500L)
        assertFalse(plainProgress.isWordByWord)
        assertEquals(1f, plainProgress.lineFraction)
        assertEquals(5f, plainProgress.sungCharCount)

        // 逐字：行起点之前
        val beforeStart = timeline.resolveLineProgress(lines, 1, 4_800L)
        assertTrue(beforeStart.isWordByWord)
        assertEquals(0f, beforeStart.lineFraction)
        assertEquals(0f, beforeStart.sungCharCount)

        // 逐字：第一个词「你好」(5000..6000) 一半处 -> 已唱 1.0 字，占 4 字的 0.25
        val midFirst = timeline.resolveLineProgress(lines, 1, 5_500L)
        assertEquals(0, midFirst.activeWordIndex)
        assertEquals(0.5f, midFirst.activeWordFraction, 0.001f)
        assertEquals(1.0f, midFirst.sungCharCount, 0.001f)
        assertEquals(0.25f, midFirst.lineFraction, 0.001f)

        // 逐字：两词之间停顿间隙 (6000..6500) -> 保持已唱 2.0 字
        val inGap = timeline.resolveLineProgress(lines, 1, 6_200L)
        assertEquals(1, inGap.activeWordIndex)
        assertEquals(0f, inGap.activeWordFraction, 0.001f)
        assertEquals(2.0f, inGap.sungCharCount, 0.001f)
        assertEquals(0.5f, inGap.lineFraction, 0.001f)

        // 逐字：叠加 +500ms 歌词延后偏移，播放 6000ms 等价于歌词时间 5500ms
        val shifted = LyricTimeline(offsetMs = 500L).resolveLineProgress(lines, 1, 6_000L)
        assertEquals(1.0f, shifted.sungCharCount, 0.001f)

        // 逐字：唱完行末
        val finished = timeline.resolveLineProgress(lines, 1, 9_000L)
        assertEquals(1f, finished.lineFraction, 0.001f)
        assertEquals(4f, finished.sungCharCount, 0.001f)
    }

    @Test
    fun playbackClockAnchorInterpolatesWithSpeedAndStopsWhenPaused() {
        val playing = PlaybackClockAnchor(
            positionMs = 10_000L,
            anchoredRealtimeMs = 1_000L,
            speed = 1.5f,
            isPlaying = true
        )
        assertEquals(10_750L, playing.estimatedPositionMs(1_500L))
        assertEquals(10_000L, playing.estimatedPositionMs(900L))

        val paused = playing.copy(isPlaying = false)
        assertEquals(10_000L, paused.estimatedPositionMs(5_000L))
    }

    @Test
    fun lyricControllerMultiConsumerDemandKeepsFetchingInBackgroundWhenDesktopLyricActive() = runTest {
        var fetchCount = 0
        val controller = LyricController(
            lyricProvider = LyricProvider { track, _ ->
                fetchCount++
                AppResult.Success(
                    LyricData(
                        rawLrc = "[00:01.00]${track.name}",
                        lines = listOf(LyricLine(timeMs = 1_000L, text = track.name))
                    )
                )
            },
            scope = this,
            initialDemandActive = false
        )

        val trackA = sampleTrack("a")
        val trackB = sampleTrack("b")

        // 没有任何活跃消费者时，切歌不触发拉词
        controller.onPlaybackChanged(trackA, 0L)
        advanceUntilIdle()
        assertEquals(0, fetchCount)
        assertTrue(controller.state.value.lyricLines.isEmpty())

        // 仅桌面歌词活跃（App 在后台）-> 立即补拉当前歌曲歌词
        controller.setDemandActive(LyricDemandSource.DESKTOP_LYRIC, true)
        advanceUntilIdle()
        assertEquals(1, fetchCount)
        assertEquals("歌曲-a", controller.state.value.lyricLines.first().text)

        // App 回前台又退后台，只要桌面歌词仍活跃，切歌 B 依然正常拉词
        controller.setDemandActive(LyricDemandSource.APP_FOREGROUND, true)
        controller.setDemandActive(LyricDemandSource.APP_FOREGROUND, false)
        controller.onPlaybackChanged(trackB, 1_500L)
        advanceUntilIdle()
        assertEquals(2, fetchCount)
        assertEquals("歌曲-b", controller.state.value.lyricLines.first().text)
        assertEquals(0, controller.state.value.activeLyricIndex)

        // 关闭桌面歌词后所有消费者失活，后台再切回 A 不再拉词
        controller.setDemandActive(LyricDemandSource.DESKTOP_LYRIC, false)
        controller.onPlaybackChanged(trackA, 0L)
        advanceUntilIdle()
        assertEquals(2, fetchCount)
        assertTrue(controller.state.value.lyricLines.isEmpty())
    }

    @Test
    fun desktopLyricPreferencesNormalizesBounds() {
        val normalized = DesktopLyricPreferences(
            yFraction = 5.0f,
            fontSizeSp = 4
        ).normalized()
        assertEquals(DesktopLyricPreferences.MAX_Y_FRACTION, normalized.yFraction)
        assertEquals(DesktopLyricPreferences.MIN_FONT_SIZE_SP, normalized.fontSizeSp)
    }

    @Test
    fun lyricControllerManualLyricSurvivesBackgroundToggleAndClearsOnTrackChange() = runTest {
        var fetchCount = 0
        val controller = LyricController(
            lyricProvider = LyricProvider { track, _ ->
                fetchCount++
                AppResult.Success(
                    LyricData(
                        rawLrc = "[00:01.00]自动-${track.name}",
                        lines = listOf(LyricLine(timeMs = 1_000L, text = "自动-${track.name}"))
                    )
                )
            },
            scope = this,
            initialDemandActive = true
        )

        val trackA = sampleTrack("a")
        val trackB = sampleTrack("b")
        val manualSource = Track(
            id = "kg_manual",
            songMid = "kg_manual",
            name = "手工版本",
            artist = "歌手",
            platform = MusicPlatform.KG
        )
        val manualLyric = LyricData(
            rawLrc = "[00:01.00]手选歌词",
            lines = listOf(LyricLine(timeMs = 1_000L, text = "手选歌词"))
        )

        controller.onPlaybackChanged(trackA, 0L)
        advanceUntilIdle()
        assertEquals(1, fetchCount)

        controller.applyManualLyric(manualSource, manualLyric)
        assertEquals(manualSource, controller.state.value.manualLyricSource)
        assertEquals("手选歌词", controller.state.value.lyricLines.first().text)

        // 退后台再回前台不得覆盖已手选的歌词
        controller.setDemandActive(LyricDemandSource.APP_FOREGROUND, false)
        controller.setDemandActive(LyricDemandSource.APP_FOREGROUND, true)
        advanceUntilIdle()
        assertEquals(1, fetchCount)
        assertEquals("手选歌词", controller.state.value.lyricLines.first().text)

        // 重置手选歌词应恢复自动拉词
        controller.clearManualLyric()
        advanceUntilIdle()
        assertEquals(2, fetchCount)
        assertEquals(null, controller.state.value.manualLyricSource)
        assertEquals("自动-歌曲-a", controller.state.value.lyricLines.first().text)

        // 再次手选后切歌 B，手选状态必须自动清空并拉 B 的歌词
        controller.applyManualLyric(manualSource, manualLyric)
        controller.onPlaybackChanged(trackB, 0L)
        advanceUntilIdle()
        assertEquals(3, fetchCount)
        assertEquals(null, controller.state.value.manualLyricSource)
        assertEquals("自动-歌曲-b", controller.state.value.lyricLines.first().text)
    }
}
