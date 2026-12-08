package com.xmusic.core.script

import kotlin.test.Test
import kotlin.test.assertEquals

class LxScriptMetaParserTest {

    @Test
    fun `解析完整 LX 脚本头部元信息`() {
        val script = """
            /*!
             * @name 模拟测试音源
             * @description 仅供离线单元测试使用的 Mock 脚本
             * @version 2.1.0
             * @author XMusic
             * @homepage https://example.com
             */
            const { EVENT_NAMES } = globalThis.lx;
        """.trimIndent()

        val meta = LxScriptMetaParser.parse(script, scriptId = "mock-1")

        assertEquals("mock-1", meta.id)
        assertEquals("模拟测试音源", meta.name)
        assertEquals("仅供离线单元测试使用的 Mock 脚本", meta.description)
        assertEquals("2.1.0", meta.version)
        assertEquals("XMusic", meta.author)
        assertEquals("https://example.com", meta.homepage)
    }

    @Test
    fun `缺少头部注释时使用默认名称回退`() {
        val script = "globalThis.lx.send('inited', { sources: {} });"

        val meta = LxScriptMetaParser.parse(script, scriptId = "raw-1", defaultName = "默认脚本")

        assertEquals("raw-1", meta.id)
        assertEquals("默认脚本", meta.name)
        assertEquals("", meta.version)
        assertEquals(script, meta.rawScript)
    }

    @Test
    fun `兼容 CRLF 换行并提取部分字段`() {
        val script = "/**\r\n * @name 换行测试源\r\n * @version 1.0.0\r\n */\r\nconsole.log('ok');"

        val meta = LxScriptMetaParser.parse(script)

        assertEquals("换行测试源", meta.name)
        assertEquals("1.0.0", meta.version)
        assertEquals("", meta.author)
    }
}
