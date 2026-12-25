package com.xmusic.core.source

import com.xmusic.core.model.AppResult
import com.xmusic.core.source.wy.WyResponseParser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class KaraokeLyricParserTest {

    @Test
    fun parseYrcExtractsWordTimingsAndMergesTranslationAndRomaji() {
        val yrc = """
            {"t":0,"c":[{"tx":"作词: 测试"}]}
            [12340,2600](12340,500,0)你(12840,600,0)好(13440,700,0)世(14140,800,0)界
            [16000,1500](16000,750,0)星(16750,750,0)光
        """.trimIndent()
        val trans = "[00:12.40]Hello World\n[00:16.05]Starlight"
        val romaji = "[00:12.35]ni hao shi jie\n[00:16.00]xing guang"

        val parsed = KaraokeLyricParser.parseYrc(yrc, trans, romaji)
        assertNotNull(parsed)
        assertTrue(parsed.isWordByWord)
        assertEquals(2, parsed.lines.size)

        val first = parsed.lines[0]
        assertEquals(12_340L, first.timeMs)
        assertEquals(14_940L, first.endTimeMs)
        assertEquals("你好世界", first.text)
        assertEquals("Hello World", first.translation)
        assertEquals("ni hao shi jie", first.romaji)
        assertEquals(4, first.words.size)
        assertEquals("世", first.words[2].text)
        assertEquals(13_440L, first.words[2].startMs)
        assertEquals(700L, first.words[2].durationMs)
    }

    @Test
    fun parseQrcTextExtractsWordsCorrectly() {
        val qrc = "[5000,2000]春(5000,500)风(5500,500)十(6000,500)里(6500,500)"
        val parsed = KaraokeLyricParser.parseQrcText(qrc)
        assertNotNull(parsed)
        assertTrue(parsed.isWordByWord)
        assertEquals("春风十里", parsed.lines.single().text)
        assertEquals(4, parsed.lines.single().words.size)
    }

    @Test
    fun enhancedLrcExtractsInlineWordTimestampsAndRomaji() {
        val raw = "[00:10.00]<00:10.00>梦<00:10.50>想<00:11.20>启航"
        val romaji = "[00:10.02]meng xiang qi hang"
        val parsed = LrcParser.parse(rawLrc = raw, rawRomajiLrc = romaji)
        assertTrue(parsed.isWordByWord)
        val line = parsed.lines.single()
        assertEquals("梦想启航", line.text)
        assertEquals("meng xiang qi hang", line.romaji)
        assertEquals(3, line.words.size)
        assertEquals(500L, line.words[0].durationMs)
        assertEquals(700L, line.words[1].durationMs)
    }

    @Test
    fun wyResponseParserPrefersYrcAndFallsBackToLrc() {
        val withYrc = """
            {
              "yrc": {"lyric": "[1000,1000](1000,500,0)微(1500,500,0)风"},
              "ytlrc": {"lyric": "[00:01.00]Breeze"},
              "yromalrc": {"lyric": "[00:01.00]wei feng"},
              "lrc": {"lyric": "[00:01.00]微风"}
            }
        """.trimIndent()
        val resYrc = WyResponseParser.parseLyricResponse(withYrc) as AppResult.Success
        assertTrue(resYrc.data.isWordByWord)
        assertEquals("Breeze", resYrc.data.lines.single().translation)
        assertEquals("wei feng", resYrc.data.lines.single().romaji)

        val lrcOnly = """
            {
              "lrc": {"lyric": "[00:02.00]普通歌词"},
              "romalrc": {"lyric": "[00:02.00]pu tong ge ci"}
            }
        """.trimIndent()
        val resLrc = WyResponseParser.parseLyricResponse(lrcOnly) as AppResult.Success
        assertFalse(resLrc.data.isWordByWord)
        assertEquals("pu tong ge ci", resLrc.data.lines.single().romaji)
    }

    @Test
    fun parseYrcAndQrcPreserveParenthesesAndKeepWordsAlignedWithTrimmedText() {
        val yrc = "[1000,2000](1000,400,0) Hello (1400,600,0)(Live) "
        val parsedYrc = KaraokeLyricParser.parseYrc(yrc)
        assertNotNull(parsedYrc)
        val yrcLine = parsedYrc.lines.single()
        assertEquals("Hello (Live)", yrcLine.text)
        assertEquals(yrcLine.text, yrcLine.words.joinToString("") { it.text })

        val qrc = "[2000,1500] Oh (baby) (2000,700)yeah (2700,800)"
        val parsedQrc = KaraokeLyricParser.parseQrcText(qrc)
        assertNotNull(parsedQrc)
        val qrcLine = parsedQrc.lines.single()
        assertEquals("Oh (baby) yeah", qrcLine.text)
        assertEquals(qrcLine.text, qrcLine.words.joinToString("") { it.text })
    }

    @Test
    fun parseKrcYrcAndQrcApplyHeaderOffsetTag() {
        val krc = """
            [offset:-500]
            [1000,2000]<0,500,0>你<500,600,0>好
        """.trimIndent()
        val parsedKrc = KaraokeLyricParser.parseKrc(krc)
        assertNotNull(parsedKrc)
        val krcLine = parsedKrc.lines.single()
        assertEquals(500L, krcLine.timeMs)
        assertEquals(2_500L, krcLine.endTimeMs)
        assertEquals(500L, krcLine.words[0].startMs)
        assertEquals(1_000L, krcLine.words[1].startMs)

        val yrc = """
            [offset:+300]
            [2000,1500](2000,500,0)星(2500,500,0)光
        """.trimIndent()
        val parsedYrc = KaraokeLyricParser.parseYrc(yrc)
        assertNotNull(parsedYrc)
        val yrcLine = parsedYrc.lines.single()
        assertEquals(2_300L, yrcLine.timeMs)
        assertEquals(3_800L, yrcLine.endTimeMs)
        assertEquals(2_300L, yrcLine.words[0].startMs)
        assertEquals(2_800L, yrcLine.words[1].startMs)

        val qrc = """
            [offset:-400]
            [1000,1000]风(1000,400)铃(1400,600)
        """.trimIndent()
        val parsedQrc = KaraokeLyricParser.parseQrcText(qrc)
        assertNotNull(parsedQrc)
        val qrcLine = parsedQrc.lines.single()
        assertEquals(600L, qrcLine.timeMs)
        assertEquals(1_600L, qrcLine.endTimeMs)
        assertEquals(600L, qrcLine.words[0].startMs)
        assertEquals(1_000L, qrcLine.words[1].startMs)
    }

    @Test
    fun parseNegativeOffsetClampsWordDurationAndPreservesUnshiftedAuxTracks() {
        val krc = """
            [offset:-500]
            [200,900]<0,500,0>早<500,400,0>安
        """.trimIndent()
        val parsedKrc = KaraokeLyricParser.parseKrc(krc)
        assertNotNull(parsedKrc)
        val krcLine = parsedKrc.lines.single()
        assertEquals(0L, krcLine.timeMs)
        assertEquals(600L, krcLine.endTimeMs)
        // 首词原为 [200, 700)，前移 500ms 后截断为 [0, 200)，与次词起点 200ms 严丝合缝不重叠
        assertEquals(0L, krcLine.words[0].startMs)
        assertEquals(200L, krcLine.words[0].durationMs)
        assertEquals(200L, krcLine.words[1].startMs)
        assertEquals(400L, krcLine.words[1].durationMs)

        // 主 YRC 带 [offset:-500] 而译文轨道不带 [offset:] 时，译文仍应成功合并且最终时间戳已前移
        val yrc = """
            [offset:-500]
            [12000,2000](12000,1000,0)星(13000,1000,0)光
        """.trimIndent()
        val trans = "[00:12.00]Starlight"
        val parsedYrc = KaraokeLyricParser.parseYrc(yrc, rawTranslation = trans)
        assertNotNull(parsedYrc)
        val yrcLine = parsedYrc.lines.single()
        assertEquals(11_500L, yrcLine.timeMs)
        assertEquals("Starlight", yrcLine.translation)
    }
}
