package com.xmusic.core.player

import com.sun.net.httpserver.HttpServer
import com.xmusic.core.model.AudioQuality
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class JvmHttpAudioDurationProberTest {

    @Test
    fun `本地回环206_FLAC流头应直通返回精确时长`() = runBlocking<Unit> {
        val flacHeader = buildFlacHeaderBytes(sampleRate = 44_100, totalSamples = 44_100L * 210L)
        val totalLength = 25_000_000L
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/song.flac") { ex ->
            ex.responseHeaders.add("Content-Type", "audio/flac")
            ex.responseHeaders.add("Content-Range", "bytes 0-${flacHeader.size - 1}/$totalLength")
            ex.sendResponseHeaders(206, flacHeader.size.toLong())
            ex.responseBody.use { it.write(flacHeader) }
        }
        server.start()
        try {
            val prober = JvmHttpAudioDurationProber()
            val result = prober.probeStream(
                url = "http://127.0.0.1:${server.address.port}/song.flac",
                headers = emptyMap(),
                quality = AudioQuality.FLAC,
                nominalDurationMs = 210_000L
            )
            val duration = assertIs<StreamProbeResult.Duration>(result)
            assertTrue(duration.fromHeader)
            assertEquals(210_000L, duration.durationMs)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `本地回环302重定向后HTML伪装页应被拦截`() = runBlocking<Unit> {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/redirect") { ex ->
            ex.responseHeaders.add("Location", "/fake.mp3")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        server.createContext("/fake.mp3") { ex ->
            val body = "<!doctype html><html><body>blocked</body></html>".encodeToByteArray()
            ex.responseHeaders.add("Content-Type", "audio/mpeg")
            ex.responseHeaders.add("Content-Range", "bytes 0-${body.size - 1}/1200000")
            ex.sendResponseHeaders(206, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val prober = JvmHttpAudioDurationProber()
            val result = prober.probeStream(
                url = "http://127.0.0.1:${server.address.port}/redirect",
                headers = emptyMap(),
                quality = AudioQuality.HIGH_320K,
                nominalDurationMs = 180_000L
            )
            assertIs<StreamProbeResult.Invalid>(result)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `本地回环30秒试听小文件应被识别为SuspectedTrial`() = runBlocking<Unit> {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/trial.mp3") { ex ->
            val payload = ByteArray(1024)
            ex.responseHeaders.add("Content-Type", "audio/mpeg")
            ex.responseHeaders.add("Content-Range", "bytes 0-1023/480000")
            ex.sendResponseHeaders(206, payload.size.toLong())
            ex.responseBody.use { it.write(payload) }
        }
        server.start()
        try {
            val prober = JvmHttpAudioDurationProber()
            val result = prober.probeStream(
                url = "http://127.0.0.1:${server.address.port}/trial.mp3",
                headers = emptyMap(),
                quality = AudioQuality.STANDARD_128K,
                nominalDurationMs = 240_000L
            )
            val trial = assertIs<StreamProbeResult.SuspectedTrial>(result)
            assertEquals(480_000L, trial.contentBytes)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `无兜底探测器且流头未知时应返回Unknown`() = runBlocking<Unit> {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/unknown.ogg") { ex ->
            val body = byteArrayOf(0x4f, 0x67, 0x67, 0x53, 0x00, 0x02) + ByteArray(64)
            ex.responseHeaders.add("Content-Type", "audio/ogg")
            ex.responseHeaders.add("Content-Range", "bytes 0-${body.size - 1}/3500000")
            ex.sendResponseHeaders(206, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val prober = JvmHttpAudioDurationProber(fallbackDurationProbe = null)
            val result = prober.probeStream(
                url = "http://127.0.0.1:${server.address.port}/unknown.ogg",
                headers = emptyMap(),
                quality = AudioQuality.HIGH_320K,
                nominalDurationMs = 200_000L
            )
            assertEquals(StreamProbeResult.Unknown, result)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `慢响应预检超时应及时打断并返回Unknown而不卡死线程池`() = runBlocking<Unit> {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/slow.mp3") { ex ->
            Thread.sleep(2_000L)
            val body = ByteArray(16)
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val prober = JvmHttpAudioDurationProber(preflightTimeoutMs = 200L)
            val result = prober.probeStream(
                url = "http://127.0.0.1:${server.address.port}/slow.mp3",
                headers = emptyMap(),
                quality = AudioQuality.STANDARD_128K,
                nominalDurationMs = 180_000L
            )
            assertEquals(StreamProbeResult.Unknown, result)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `慢流发送FLAC头后挂起应增量早停直通且默认补充非Java_UA`() = runBlocking<Unit> {
        val flacHeader = buildFlacHeaderBytes(sampleRate = 44_100, totalSamples = 44_100L * 195L)
        var capturedUserAgent: String? = null
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/slow-tail.flac") { ex ->
            capturedUserAgent = ex.requestHeaders.getFirst("User-Agent")
            ex.responseHeaders.add("Content-Type", "audio/flac")
            ex.responseHeaders.add("Content-Range", "bytes 0-65535/24000000")
            ex.sendResponseHeaders(206, 0L)
            ex.responseBody.run {
                write(flacHeader)
                flush()
                // 发送完 FLAC 头后模拟 CDN 后续卡顿 3 秒，验证客户端早停断开而不死等
                runCatching { Thread.sleep(3_000L) }
                runCatching { close() }
            }
        }
        server.start()
        try {
            val prober = JvmHttpAudioDurationProber(preflightTimeoutMs = 2_000L)
            val startNs = System.nanoTime()
            val result = prober.probeStream(
                url = "http://127.0.0.1:${server.address.port}/slow-tail.flac",
                headers = emptyMap(),
                quality = AudioQuality.FLAC,
                nominalDurationMs = 195_000L
            )
            val costMs = (System.nanoTime() - startNs) / 1_000_000L
            val duration = assertIs<StreamProbeResult.Duration>(result)
            assertTrue(duration.fromHeader)
            assertEquals(195_000L, duration.durationMs)
            assertTrue(costMs < 1_000L, "增量早停应在 1s 内完成，实际 ${costMs}ms")
            assertTrue(!capturedUserAgent.isNullOrBlank() && !capturedUserAgent.startsWith("Java/"))
        } finally {
            server.stop(0)
        }
    }

    private fun buildFlacHeaderBytes(sampleRate: Int, totalSamples: Long): ByteArray {
        val out = ByteArray(42)
        out[0] = 'f'.code.toByte()
        out[1] = 'L'.code.toByte()
        out[2] = 'a'.code.toByte()
        out[3] = 'C'.code.toByte()
        out[4] = 0x80.toByte() // last metadata block + type 0 (STREAMINFO)
        out[5] = 0x00
        out[6] = 0x00
        out[7] = 34 // length 34
        // STREAMINFO starts at index 8; sampleRate (20 bits) + channels (3 bits) + bps (5 bits) + totalSamples (36 bits)
        // offset 8 + 10 = 18 .. 25
        out[18] = ((sampleRate ushr 12) and 0xFF).toByte()
        out[19] = ((sampleRate ushr 4) and 0xFF).toByte()
        out[20] = (((sampleRate and 0x0F) shl 4) or 0x02).toByte()
        out[21] = (0xF0 or ((totalSamples ushr 32) and 0x0F).toInt()).toByte()
        out[22] = ((totalSamples ushr 24) and 0xFF).toByte()
        out[23] = ((totalSamples ushr 16) and 0xFF).toByte()
        out[24] = ((totalSamples ushr 8) and 0xFF).toByte()
        out[25] = (totalSamples and 0xFF).toByte()
        return out
    }
}
