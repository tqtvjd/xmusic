package com.xmusic.core.player

import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.NoOpAppLogger
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

private const val JVM_PROBER_TAG = "AudioDurationProber"
internal const val DEFAULT_PREFLIGHT_TIMEOUT_MS = 2_000L
private const val PREFLIGHT_CONNECT_TIMEOUT_MS = 1_500
private const val PREFLIGHT_READ_TIMEOUT_MS = 1_500
private const val MAX_PREFLIGHT_REDIRECTS = 3
internal const val PREFLIGHT_RANGE_BYTES = 65_536
private const val MIN_INCREMENTAL_PARSE_BYTES = 42
private const val TRIAL_SIZE_CHECK_MIN_NOMINAL_MS = 60_000L
private const val DEFAULT_PROBER_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

/**
 * 跨 Android 与桌面 JVM 共享的轻量 HTTP 音频直链探测器：
 * 1. 第 1 段（HTTP `Range: bytes=0-65535` 预检）：毫秒级识别 403/404/5xx、HTML/JSON 错误页、30 秒试听小文件，
 *    并通过 [AudioStreamHeaderParser] 直接从流头解析 FLAC/MP3 时长，命中即跳过重型原生探测；
 * 2. 第 2 段（可选 [fallbackDurationProbe]）：未在流头命中时由平台侧注入兜底探测器（如 Android `MediaMetadataRetriever`）。
 */
open class JvmHttpAudioDurationProber(
    private val logger: AppLogger = NoOpAppLogger,
    private val preflightTimeoutMs: Long = DEFAULT_PREFLIGHT_TIMEOUT_MS,
    private val fallbackDurationProbe: (suspend (url: String, headers: Map<String, String>) -> Long?)? = null
) : AudioDurationProber {

    override suspend fun probeStream(
        url: String,
        headers: Map<String, String>,
        quality: AudioQuality,
        nominalDurationMs: Long
    ): StreamProbeResult {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return StreamProbeResult.Invalid("无效的音频直链")
        }

        val preflight = withTimeoutOrNull(preflightTimeoutMs) {
            runPreflightCheck(trimmed, headers, quality, nominalDurationMs)
        }
        if (preflight != null) {
            return preflight
        }

        val duration = probeDurationMs(trimmed, headers)
        return if (duration != null && duration > 0L) {
            StreamProbeResult.Duration(duration)
        } else {
            StreamProbeResult.Unknown
        }
    }

    override suspend fun probeDurationMs(url: String, headers: Map<String, String>): Long? {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        return fallbackDurationProbe?.invoke(trimmed, headers)
    }

    private suspend fun runPreflightCheck(
        url: String,
        headers: Map<String, String>,
        quality: AudioQuality,
        nominalDurationMs: Long
    ): StreamProbeResult? = suspendCancellableCoroutine { cont ->
        val activeConnection = AtomicReference<HttpURLConnection?>(null)
        val future = runCatching {
            preflightExecutor.submit {
                if (!cont.isActive || Thread.currentThread().isInterrupted) return@submit
                val startNs = System.nanoTime()
                val verdict = try {
                    executePreflightWithRedirects(
                        initialUrl = url,
                        headers = headers,
                        quality = quality,
                        nominalDurationMs = nominalDurationMs,
                        activeConnection = activeConnection,
                        startNs = startNs
                    )
                } catch (e: Throwable) {
                    val costMs = (System.nanoTime() - startNs) / 1_000_000L
                    logger.d(JVM_PROBER_TAG, "极速预检异常(${costMs}ms): ${e::class.simpleName ?: "Throwable"}")
                    null
                } finally {
                    runCatching { activeConnection.getAndSet(null)?.disconnect() }
                }
                if (cont.isActive) {
                    cont.resume(verdict)
                }
            }
        }.getOrNull()

        if (future == null) {
            if (cont.isActive) cont.resume(null)
            return@suspendCancellableCoroutine
        }

        cont.invokeOnCancellation {
            runCatching { activeConnection.getAndSet(null)?.disconnect() }
            future.cancel(true)
            preflightExecutor.purge()
        }
    }

    private fun executePreflightWithRedirects(
        initialUrl: String,
        headers: Map<String, String>,
        quality: AudioQuality,
        nominalDurationMs: Long,
        activeConnection: AtomicReference<HttpURLConnection?>,
        startNs: Long
    ): StreamProbeResult? {
        var currentUrl = initialUrl
        for (hop in 0..MAX_PREFLIGHT_REDIRECTS) {
            if (Thread.currentThread().isInterrupted) return null
            val connection = (URL(currentUrl).openConnection() as? HttpURLConnection) ?: return null
            activeConnection.set(connection)
            try {
                connection.requestMethod = "GET"
                // 手动跟随重定向以支持国内音乐 CDN 常见的 http -> https 跨协议 302 跳转。
                connection.instanceFollowRedirects = false
                connection.connectTimeout = PREFLIGHT_CONNECT_TIMEOUT_MS
                connection.readTimeout = PREFLIGHT_READ_TIMEOUT_MS
                var hasUserAgent = false
                headers.forEach { (key, value) ->
                    if (!key.equals("Range", ignoreCase = true)) {
                        if (key.equals("User-Agent", ignoreCase = true) && value.isNotBlank()) {
                            hasUserAgent = true
                        }
                        connection.setRequestProperty(key, value)
                    }
                }
                if (!hasUserAgent) {
                    connection.setRequestProperty("User-Agent", DEFAULT_PROBER_USER_AGENT)
                }
                connection.setRequestProperty("Range", "bytes=0-${PREFLIGHT_RANGE_BYTES - 1}")

                val statusCode = connection.responseCode
                if (statusCode in REDIRECT_STATUS_CODES && hop < MAX_PREFLIGHT_REDIRECTS) {
                    val location = connection.getHeaderField("Location")?.trim().orEmpty()
                    if (location.isEmpty()) return null
                    val nextUrl = URL(URL(currentUrl), location).toString()
                    if (!nextUrl.startsWith("http://", ignoreCase = true) &&
                        !nextUrl.startsWith("https://", ignoreCase = true)
                    ) {
                        return null
                    }
                    currentUrl = nextUrl
                    continue
                }

                val contentType = connection.contentType.orEmpty()
                val totalBytes = parseTotalBytesFromHeaders(
                    statusCode = statusCode,
                    contentRange = connection.getHeaderField("Content-Range"),
                    contentLengthHeader = connection.getHeaderField("Content-Length")
                )
                val costMs = (System.nanoTime() - startNs) / 1_000_000L
                val basicVerdict = evaluatePreflightResponse(
                    statusCode = statusCode,
                    contentType = contentType,
                    totalBytes = totalBytes,
                    quality = quality,
                    nominalDurationMs = nominalDurationMs
                )
                if (basicVerdict != null) {
                    logger.w(JVM_PROBER_TAG, "极速预检拦截(${costMs}ms): HTTP $statusCode, bytes=${totalBytes ?: -1}, verdict=$basicVerdict")
                    return basicVerdict
                }
                if (statusCode in 200..299) {
                    val (parsed, readLen) = runCatching {
                        val input = connection.inputStream
                        val result = readAndParseHeaderIncrementally(
                            input = input,
                            totalBytes = totalBytes,
                            onEarlyStop = { runCatching { connection.disconnect() } },
                            disconnectBeforeClose = statusCode == 200
                        )
                        runCatching { input.close() }
                        result
                    }.getOrNull() ?: return null
                    when (parsed) {
                        is AudioStreamHeaderParser.Result.InvalidText -> {
                            logger.w(JVM_PROBER_TAG, "极速预检拦截文本伪装(${costMs}ms): ${parsed.reason}")
                            return StreamProbeResult.Invalid(parsed.reason)
                        }
                        is AudioStreamHeaderParser.Result.Duration -> {
                            val headerCostMs = (System.nanoTime() - startNs) / 1_000_000L
                            logger.d(JVM_PROBER_TAG, "轻量头直通(${headerCostMs}ms): duration=${parsed.durationMs}ms, readBytes=$readLen")
                            return StreamProbeResult.Duration(parsed.durationMs, fromHeader = true)
                        }
                        AudioStreamHeaderParser.Result.Unknown -> Unit
                    }
                }
                logger.d(JVM_PROBER_TAG, "极速预检通过(${costMs}ms): HTTP $statusCode, bytes=${totalBytes ?: -1}")
                return null
            } finally {
                activeConnection.compareAndSet(connection, null)
                runCatching { connection.disconnect() }
            }
        }
        return null
    }

    internal companion object {
        private val preflightThreadCounter = AtomicInteger(1)
        private val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)
        private val FLAC_CONTENT_TYPES = setOf("audio/flac", "audio/x-flac")

        // 独立轻量预检池：支持协程超时取消时立即 disconnect 打断阻塞 socket。
        private val preflightExecutor = ThreadPoolExecutor(
            4, 4, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(8),
            ThreadFactory { runnable ->
                Thread(runnable, "xmusic-preflight-probe-${preflightThreadCounter.getAndIncrement()}").apply {
                    isDaemon = true
                }
            }
        )

        private fun readAndParseHeaderIncrementally(
            input: InputStream,
            totalBytes: Long?,
            onEarlyStop: () -> Unit,
            disconnectBeforeClose: Boolean
        ): Pair<AudioStreamHeaderParser.Result, Int> {
            val buffer = ByteArray(PREFLIGHT_RANGE_BYTES)
            var offset = 0
            var parsed: AudioStreamHeaderParser.Result = AudioStreamHeaderParser.Result.Unknown
            try {
                while (offset < PREFLIGHT_RANGE_BYTES && !Thread.currentThread().isInterrupted) {
                    val read = input.read(buffer, offset, PREFLIGHT_RANGE_BYTES - offset)
                    if (read <= 0) break
                    offset += read
                    if (offset >= MIN_INCREMENTAL_PARSE_BYTES) {
                        val candidate = AudioStreamHeaderParser.parseHeader(buffer, offset, totalBytes)
                        if (candidate !is AudioStreamHeaderParser.Result.Unknown) {
                            parsed = candidate
                            break
                        }
                    }
                }
            } catch (_: Throwable) {
                // 若已读到部分字节后发生读超时/断流，仍尝试解析已到达的流头。
            }
            if (parsed is AudioStreamHeaderParser.Result.Unknown && offset > 0) {
                parsed = AudioStreamHeaderParser.parseHeader(buffer, offset, totalBytes)
            }
            if (disconnectBeforeClose || offset >= PREFLIGHT_RANGE_BYTES || parsed !is AudioStreamHeaderParser.Result.Unknown) {
                onEarlyStop()
            }
            return parsed to offset
        }

        internal fun readPreflightBytes(input: InputStream, maxBytes: Int = PREFLIGHT_RANGE_BYTES): Pair<ByteArray, Int> {
            val buffer = ByteArray(maxBytes)
            var offset = 0
            while (offset < maxBytes && !Thread.currentThread().isInterrupted) {
                val read = input.read(buffer, offset, maxBytes - offset)
                if (read <= 0) break
                offset += read
            }
            return buffer to offset
        }

        internal fun parseTotalBytesFromHeaders(
            statusCode: Int,
            contentRange: String?,
            contentLengthHeader: String?
        ): Long? {
            if (statusCode == 206 && !contentRange.isNullOrBlank()) {
                val totalPart = contentRange.substringAfter('/', missingDelimiterValue = "").trim()
                val parsed = totalPart.toLongOrNull()
                if (parsed != null && parsed > 0L) return parsed
            }
            if (statusCode == 200 && !contentLengthHeader.isNullOrBlank()) {
                val parsed = contentLengthHeader.trim().toLongOrNull()
                if (parsed != null && parsed > 0L) return parsed
            }
            return null
        }

        /**
         * 跨音质保守试听字节下界：
         * 仅在 Content-Type 明确为 FLAC 时采用无损下界，其余统一采用 500KB 绝对安全下界，
         * 防止第三方脚本“声明 FLAC 实际下发 128k 完整版”被误杀。
         */
        internal fun minFullTrackBytesForResponse(quality: AudioQuality, normalizedContentType: String): Long {
            if ((quality == AudioQuality.FLAC || quality == AudioQuality.FLAC_24BIT) &&
                normalizedContentType in FLAC_CONTENT_TYPES
            ) {
                return 1_800_000L
            }
            return 500_000L
        }

        /**
         * 评估极速预检响应：仅在确定失效或低于保守试听字节下界时拦截，其余返回 null 交第 2 段精确探测。
         */
        internal fun evaluatePreflightResponse(
            statusCode: Int,
            contentType: String,
            totalBytes: Long?,
            quality: AudioQuality,
            nominalDurationMs: Long
        ): StreamProbeResult? {
            if (statusCode in setOf(401, 403, 404, 410) || statusCode in 500..599) {
                return StreamProbeResult.Invalid("音频直链不可用 (HTTP $statusCode)")
            }
            if (statusCode in 200..299) {
                val lowerType = contentType.substringBefore(';').trim().lowercase()
                if (lowerType in NON_AUDIO_CONTENT_TYPES) {
                    return StreamProbeResult.Invalid("音频直链返回非音频内容 ($lowerType)")
                }
                if (totalBytes != null &&
                    totalBytes > 0L &&
                    nominalDurationMs > TRIAL_SIZE_CHECK_MIN_NOMINAL_MS &&
                    totalBytes < minFullTrackBytesForResponse(quality, lowerType)
                ) {
                    return StreamProbeResult.SuspectedTrial(totalBytes)
                }
            }
            return null
        }

        private val NON_AUDIO_CONTENT_TYPES = setOf(
            "text/html",
            "application/json",
            "text/plain",
            "application/xml",
            "text/xml"
        )
    }
}
