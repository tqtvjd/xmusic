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
}
