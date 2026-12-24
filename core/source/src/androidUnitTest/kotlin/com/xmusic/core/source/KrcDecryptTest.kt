package com.xmusic.core.source

import com.xmusic.core.model.AppResult
import com.xmusic.core.source.kg.KgResponseParser
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class KrcDecryptTest {

    @OptIn(ExperimentalEncodingApi::class)
    @Test
    fun 酷狗KRC端到端XOR与Zlib解密解压解析通过() {
        val plainKrc = """
            [ti:测试曲]
            [1200,2600]<0,600,0>风吹<600,900,0>过夏天
            [4500,2200]<0,500,0>留下<500,700,0>温柔
        """.trimIndent()

        val compressed = deflateZlib(plainKrc.encodeToByteArray())
        val xorKey = byteArrayOf(
            64, 71, 97, 119, 94, 50, 116, 71,
            81, 54, 49, 45, -50, -46, 110, 105
        )
        val encrypted = ByteArray(4 + compressed.size)
        encrypted[0] = 'k'.code.toByte()
        encrypted[1] = 'r'.code.toByte()
        encrypted[2] = 'c'.code.toByte()
        encrypted[3] = '1'.code.toByte()
        for (i in compressed.indices) {
            encrypted[i + 4] = (compressed[i].toInt() xor xorKey[i % xorKey.size].toInt()).toByte()
        }

        val b64 = Base64.encode(encrypted)
        val result = KgResponseParser.parseKrcDownloadResponse("""{"content":"$b64"}""")
        assertTrue(result is AppResult.Success)
        val data = result.data
        assertNotNull(data)
        assertTrue(data.isWordByWord)
        assertEquals(2, data.lines.size)
        assertEquals("风吹过夏天", data.lines[0].text)
        assertEquals(1800L, data.lines[0].words[1].startMs)
    }

    private fun deflateZlib(input: ByteArray): ByteArray {
        val deflater = Deflater()
        return try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream()
            val buf = ByteArray(1024)
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }
}
