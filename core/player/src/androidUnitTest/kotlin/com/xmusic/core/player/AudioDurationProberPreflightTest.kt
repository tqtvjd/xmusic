package com.xmusic.core.player

import com.xmusic.core.model.AudioQuality
import java.io.ByteArrayInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class AudioDurationProberPreflightTest {

    @Test
    fun `应正确解析206与200响应的总字节数`() {
        assertEquals(
            481_234L,
            AndroidAudioDurationProber.parseTotalBytesFromHeaders(
                statusCode = 206,
                contentRange = "bytes 0-0/481234",
                contentLengthHeader = "1"
            )
        )
        assertEquals(
            4_200_000L,
            AndroidAudioDurationProber.parseTotalBytesFromHeaders(
                statusCode = 200,
                contentRange = null,
                contentLengthHeader = "4200000"
            )
        )
        assertNull(
            AndroidAudioDurationProber.parseTotalBytesFromHeaders(
                statusCode = 206,
                contentRange = "bytes 0-0/*",
                contentLengthHeader = "1"
            )
        )
    }

    @Test
    fun `极速预检应拦截403和404与HTML错误页`() {
        assertIs<StreamProbeResult.Invalid>(
            AndroidAudioDurationProber.evaluatePreflightResponse(
                statusCode = 403,
                contentType = "audio/mpeg",
                totalBytes = 4_000_000L,
                quality = AudioQuality.STANDARD_128K,
                nominalDurationMs = 240_000L
            )
        )
        assertIs<StreamProbeResult.Invalid>(
            AndroidAudioDurationProber.evaluatePreflightResponse(
                statusCode = 200,
                contentType = "text/html; charset=utf-8",
                totalBytes = 2_000_000L,
                quality = AudioQuality.STANDARD_128K,
                nominalDurationMs = 240_000L
            )
        )
    }

    @Test
    fun `极速预检应秒杀低于保守字节下界的30秒试听且不误杀完整歌与短曲`() {
        // 4 分钟曲目的 128k 30秒试听（~480KB < 520KB）应直接判 SuspectedTrial
        assertIs<StreamProbeResult.SuspectedTrial>(
            AndroidAudioDurationProber.evaluatePreflightResponse(
                statusCode = 206,
                contentType = "audio/mpeg",
                totalBytes = 480_000L,
                quality = AudioQuality.STANDARD_128K,
                nominalDurationMs = 240_000L
            )
        )
        // 4 分钟曲目的 320k 完整歌（或被降级为 128k 的 3.8MB 完整歌）远超 1.2MB 下界，必须放行进入第 2 段
        assertNull(
            AndroidAudioDurationProber.evaluatePreflightResponse(
                statusCode = 206,
                contentType = "audio/mpeg",
                totalBytes = 3_800_000L,
                quality = AudioQuality.HIGH_320K,
                nominalDurationMs = 240_000L
            )
        )
        // 脚本声明 FLAC 但实际下发 128k 2 分钟完整版 MP3（~1.9MB，Content-Type 为 audio/mpeg）绝不得误杀
        assertNull(
            AndroidAudioDurationProber.evaluatePreflightResponse(
                statusCode = 206,
                contentType = "audio/mpeg",
                totalBytes = 1_900_000L,
                quality = AudioQuality.FLAC,
                nominalDurationMs = 120_000L
            )
        )
        // Content-Type 明确为 audio/flac 且体积 < 1.8MB 的试听切片应被秒杀
        assertIs<StreamProbeResult.SuspectedTrial>(
            AndroidAudioDurationProber.evaluatePreflightResponse(
                statusCode = 206,
                contentType = "audio/flac",
                totalBytes = 1_500_000L,
                quality = AudioQuality.FLAC,
                nominalDurationMs = 240_000L
            )
        )
        // 原曲本身只有 45 秒的短曲（<= 60s）不触发体积下界拦截
        assertNull(
            AndroidAudioDurationProber.evaluatePreflightResponse(
                statusCode = 206,
                contentType = "audio/mpeg",
                totalBytes = 480_000L,
                quality = AudioQuality.STANDARD_128K,
                nominalDurationMs = 45_000L
            )
        )
    }

    @Test
    fun `预检读取应严格截断在64KiB上限内绝不消费完整流`() {
        val fullStream = ByteArray(256 * 1024) { 0x41 }
        val (bytes, readLen) = AndroidAudioDurationProber.readPreflightBytes(ByteArrayInputStream(fullStream))
        assertEquals(65_536, readLen)
        assertEquals(65_536, bytes.size)
    }
}
