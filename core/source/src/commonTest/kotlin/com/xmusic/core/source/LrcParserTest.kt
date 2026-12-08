package com.xmusic.core.source

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LrcParserTest {

    @Test
    fun `解析标准 LRC 并按时间升序排列`() {
        val raw = """
            [ti:测试歌曲]
            [ar:测试歌手]
            [00:12.50]第二句歌词
            [00:01.200]第一句歌词
            [01:05]无毫秒歌词
        """.trimIndent()

        val result = LrcParser.parse(raw)

        assertEquals(3, result.lines.size)
        assertEquals(1_200L, result.lines[0].timeMs)
        assertEquals("第一句歌词", result.lines[0].text)
        assertEquals(12_500L, result.lines[1].timeMs)
        assertEquals("第二句歌词", result.lines[1].text)
        assertEquals(65_000L, result.lines[2].timeMs)
        assertEquals("无毫秒歌词", result.lines[2].text)
    }

    @Test
    fun `展开单行多时间戳并跳过空行与非法行`() {
        val raw = """
            [00:10.00][01:20.50]副歌重复句
            [00:30.00]
            这是一行没有时间标签的脏数据
            [bad:tag]异常标签
        """.trimIndent()

        val result = LrcParser.parse(raw)

        assertEquals(2, result.lines.size)
        assertEquals(10_000L, result.lines[0].timeMs)
        assertEquals("副歌重复句", result.lines[0].text)
        assertEquals(80_500L, result.lines[1].timeMs)
        assertEquals("副歌重复句", result.lines[1].text)
    }

    @Test
    fun `支持 offset 偏移且最小时间钳制为 0`() {
        val raw = """
            [offset:-2000]
            [00:01.00]开场
            [00:05.00]正文
        """.trimIndent()

        val result = LrcParser.parse(raw)

        assertEquals(2, result.lines.size)
        assertEquals(0L, result.lines[0].timeMs)
        assertEquals(3_000L, result.lines[1].timeMs)
    }

    @Test
    fun `合并原文与翻译歌词`() {
        val raw = """
            [00:05.00]Hello world
            [00:10.00]Music player
        """.trimIndent()
        val trans = """
            [00:05.02]你好世界
            [00:20.00]未匹配行
        """.trimIndent()

        val result = LrcParser.parse(raw, rawTranslationLrc = trans)

        assertEquals(2, result.lines.size)
        assertEquals("你好世界", result.lines[0].translation)
        assertNull(result.lines[1].translation)
    }

    @Test
    fun `空文本返回空歌词列表`() {
        val result = LrcParser.parse("   ")
        assertTrue(result.lines.isEmpty())
    }
}
