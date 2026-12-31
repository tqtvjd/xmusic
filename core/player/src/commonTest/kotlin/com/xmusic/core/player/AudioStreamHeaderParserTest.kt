package com.xmusic.core.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class AudioStreamHeaderParserTest {

    @Test
    fun `应拦截 HTML 与 JSON 错误页`() {
        val html = "  \n<html><body>403 Forbidden</body></html>".encodeToByteArray()
        assertIs<AudioStreamHeaderParser.Result.InvalidText>(
            AudioStreamHeaderParser.parseHeader(html, html.size, html.size.toLong())
        )
        val json = """{"code":403,"msg":"denied"}""".encodeToByteArray()
        assertIs<AudioStreamHeaderParser.Result.InvalidText>(
            AudioStreamHeaderParser.parseHeader(json, json.size, json.size.toLong())
        )
    }

    @Test
    fun `应从 FLAC STREAMINFO 精确计算时长`() {
        // 44100 Hz, 4_410_000 samples => 100_000 ms
        val bytes = ByteArray(42)
        bytes[0] = 'f'.code.toByte()
        bytes[1] = 'L'.code.toByte()
        bytes[2] = 'a'.code.toByte()
        bytes[3] = 'C'.code.toByte()
        bytes[4] = 0x00 // STREAMINFO
        bytes[7] = 34
        // sampleRate = 44100 = 0x0AC44 -> b18=0x0A, b19=0xC4, b20高4位=0x40
        bytes[18] = 0x0A
        bytes[19] = 0xC4.toByte()
        bytes[20] = 0x40
        // totalSamples = 4_410_000 = 0x0000_0000_0043_4A90 -> b23=0x43, b24=0x4A, b25=0x90
        bytes[23] = 0x43
        bytes[24] = 0x4A
        bytes[25] = 0x90.toByte()

        val result = AudioStreamHeaderParser.parseHeader(bytes, bytes.size, 20_000_000L)
        val dur = assertIs<AudioStreamHeaderParser.Result.Duration>(result)
        assertEquals(100_000L, dur.durationMs)
    }

    @Test
    fun `应支持跳过 ID3v2 并从 Xing 头精确计算 VBR MP3 时长`() {
        val bytes = ByteArray(512)
        // ID3v2 header: 10 bytes + 20 bytes payload
        bytes[0] = 'I'.code.toByte()
        bytes[1] = 'D'.code.toByte()
        bytes[2] = '3'.code.toByte()
        bytes[9] = 20
        // MPEG1 Layer3, 128kbps, 44100Hz, Stereo -> FF FB 90 00
        val f = 30
        bytes[f] = 0xFF.toByte()
        bytes[f + 1] = 0xFB.toByte()
        bytes[f + 2] = 0x90.toByte()
        bytes[f + 3] = 0x00
        // Xing at f + 4 + 32 = f + 36
        val xing = f + 36
        bytes[xing] = 'X'.code.toByte()
        bytes[xing + 1] = 'i'.code.toByte()
        bytes[xing + 2] = 'n'.code.toByte()
        bytes[xing + 3] = 'g'.code.toByte()
        bytes[xing + 7] = 0x01 // frames flag
        // totalFrames = 4000 => 4000 * 1152 * 1000 / 44100 = 104489 ms
        bytes[xing + 10] = 0x0F
        bytes[xing + 11] = 0xA0.toByte()

        val result = AudioStreamHeaderParser.parseHeader(bytes, bytes.size, 2_000_000L)
        val dur = assertIs<AudioStreamHeaderParser.Result.Duration>(result)
        assertEquals(104_489L, dur.durationMs)
    }

    @Test
    fun `无 VBR 头但连续三帧码率一致应按强 CBR 估算时长，码率不一致则回退 Unknown`() {
        // MPEG1 L3 128kbps 44100Hz, padding=0 => frameSize = 417 bytes
        val frameSize = 417
        val cbr = ByteArray(frameSize * 3 + 16)
        for (idx in 0 until 3) {
            val pos = idx * frameSize
            cbr[pos] = 0xFF.toByte()
            cbr[pos + 1] = 0xFB.toByte()
            cbr[pos + 2] = 0x90.toByte()
            cbr[pos + 3] = 0x00
        }
        val cbrRes = AudioStreamHeaderParser.parseHeader(cbr, cbr.size, 3_200_000L)
        val cbrDur = assertIs<AudioStreamHeaderParser.Result.Duration>(cbrRes)
        assertEquals(200_000L, cbrDur.durationMs)

        // 第 2 帧改成 192kbps（0xB0），应拒绝按 CBR 估算并回退 Unknown
        cbr[frameSize + 2] = 0xB0.toByte()
        assertIs<AudioStreamHeaderParser.Result.Unknown>(
            AudioStreamHeaderParser.parseHeader(cbr, cbr.size, 3_200_000L)
        )
    }

    @Test
    fun `ID3v2 封面超过缓冲上限应安全回退 Unknown`() {
        val bytes = ByteArray(128)
        bytes[0] = 'I'.code.toByte()
        bytes[1] = 'D'.code.toByte()
        bytes[2] = '3'.code.toByte()
        // synchsafe size = 128 KiB -> b7 = 0x08
        bytes[7] = 0x08
        assertIs<AudioStreamHeaderParser.Result.Unknown>(
            AudioStreamHeaderParser.parseHeader(bytes, bytes.size, 5_000_000L)
        )
    }

    @Test
    fun `MP3前存在伪同步字节时应跳过伪帧并解析后续真帧`() {
        val frameSize = 417
        val prefixBytes = 12
        val bytes = ByteArray(prefixBytes + frameSize * 3 + 16)
        // 偏移 2 处放一个伪同步帧（192kbps，后面不会匹配 192kbps）
        bytes[2] = 0xFF.toByte()
        bytes[3] = 0xFB.toByte()
        bytes[4] = 0xB0.toByte()
        bytes[5] = 0x00
        // 偏移 12 开始放 3 个真实一致的 128kbps CBR 帧
        for (idx in 0 until 3) {
            val pos = prefixBytes + idx * frameSize
            bytes[pos] = 0xFF.toByte()
            bytes[pos + 1] = 0xFB.toByte()
            bytes[pos + 2] = 0x90.toByte()
            bytes[pos + 3] = 0x00
        }
        val res = AudioStreamHeaderParser.parseHeader(bytes, bytes.size, 3_200_000L + prefixBytes)
        val dur = assertIs<AudioStreamHeaderParser.Result.Duration>(res)
        assertEquals(200_000L, dur.durationMs)
    }

    @Test
    fun `M4A和OGG等非MP3容器魔数与无冒号花括号二进制不应误判`() {
        val m4a = ByteArray(64).apply {
            this[4] = 'f'.code.toByte()
            this[5] = 't'.code.toByte()
            this[6] = 'y'.code.toByte()
            this[7] = 'p'.code.toByte()
            // 在偏移 16 放伪造 MP3 帧也不应被扫描
            this[16] = 0xFF.toByte()
            this[17] = 0xFB.toByte()
            this[18] = 0x90.toByte()
        }
        assertIs<AudioStreamHeaderParser.Result.Unknown>(
            AudioStreamHeaderParser.parseHeader(m4a, m4a.size, 5_000_000L)
        )

        val ogg = "OggS\u0000\u0002".encodeToByteArray() + ByteArray(64)
        assertIs<AudioStreamHeaderParser.Result.Unknown>(
            AudioStreamHeaderParser.parseHeader(ogg, ogg.size, 5_000_000L)
        )

        val notJson = """{"not_a_json_error_no_colon"}""".encodeToByteArray()
        assertIs<AudioStreamHeaderParser.Result.Unknown>(
            AudioStreamHeaderParser.parseHeader(notJson, notJson.size, 5_000_000L)
        )
    }
}
