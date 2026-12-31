package com.xmusic.core.player

import android.media.MediaMetadataRetriever
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.NoOpAppLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InputStream
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

private const val PROBER_TAG = "AudioDurationProber"
private const val DURATION_PROBE_TIMEOUT_MS = 3_500L

/**
 * Android 端两段式轻量音频直链探测器：
 * 1. 第 1 段复用跨平台共享的 [JvmHttpAudioDurationProber]（HTTP 64 KiB `Range` 预检 + `AudioStreamHeaderParser`）；
 * 2. 第 2 段注入 Android 原生 [MediaMetadataRetriever] 精确测时长（独立 4 线程有界守护池，单次超时 3.5s）。
 */
class AndroidAudioDurationProber(
    private val logger: AppLogger = NoOpAppLogger,
    private val timeoutMs: Long = DURATION_PROBE_TIMEOUT_MS,
    preflightTimeoutMs: Long = DEFAULT_PREFLIGHT_TIMEOUT_MS
) : AudioDurationProber {

    private val delegate = JvmHttpAudioDurationProber(
        logger = logger,
        preflightTimeoutMs = preflightTimeoutMs,
        fallbackDurationProbe = ::probeDurationWithMediaMetadataRetriever
    )

    override suspend fun probeStream(
        url: String,
        headers: Map<String, String>,
        quality: AudioQuality,
        nominalDurationMs: Long
    ): StreamProbeResult = delegate.probeStream(url, headers, quality, nominalDurationMs)

    override suspend fun probeDurationMs(url: String, headers: Map<String, String>): Long? =
        delegate.probeDurationMs(url, headers)

    private suspend fun probeDurationWithMediaMetadataRetriever(
        url: String,
        headers: Map<String, String>
    ): Long? {
        val startNs = System.nanoTime()
        val deferred = CompletableDeferred<Long?>()
        val future = runCatching {
            probeExecutor.submit {
                if (deferred.isCancelled || Thread.currentThread().isInterrupted) {
                    return@submit
                }
                val retriever = MediaMetadataRetriever()
                val duration = try {
                    retriever.setDataSource(url, headers)
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()
                        ?.takeIf { it > 0L }
                } catch (_: Throwable) {
                    null
                } finally {
                    runCatching { retriever.release() }
                }
                deferred.complete(duration)
            }
        }.getOrNull() ?: return null

        val result = try {
            withTimeoutOrNull(timeoutMs) { deferred.await() }
        } finally {
            if (!deferred.isCompleted) {
                future.cancel(true)
                probeExecutor.purge()
            }
        }
        val costMs = (System.nanoTime() - startNs) / 1_000_000L
        if (result == null && !deferred.isCompleted) {
            logger.w(PROBER_TAG, "时长探测超时(${costMs}ms > ${timeoutMs}ms)，交由解析器补查或停留")
        } else {
            logger.d(PROBER_TAG, "时长探测完成: ${result ?: -1}ms (${costMs}ms)")
        }
        return result
    }

    internal companion object {
        private val threadCounter = AtomicInteger(1)

        // 原生探测可能不响应中断。扩至 4 线程并限制队列，避免两个慢链堵死其余候选探测。
        private val probeExecutor = ThreadPoolExecutor(
            4, 4, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(8),
            ThreadFactory { runnable ->
                Thread(runnable, "xmusic-duration-probe-${threadCounter.getAndIncrement()}").apply {
                    isDaemon = true
                }
            }
        )

        internal fun readPreflightBytes(input: InputStream, maxBytes: Int = PREFLIGHT_RANGE_BYTES): Pair<ByteArray, Int> =
            JvmHttpAudioDurationProber.readPreflightBytes(input, maxBytes)

        internal fun parseTotalBytesFromHeaders(
            statusCode: Int,
            contentRange: String?,
            contentLengthHeader: String?
        ): Long? = JvmHttpAudioDurationProber.parseTotalBytesFromHeaders(
            statusCode = statusCode,
            contentRange = contentRange,
            contentLengthHeader = contentLengthHeader
        )

        internal fun evaluatePreflightResponse(
            statusCode: Int,
            contentType: String,
            totalBytes: Long?,
            quality: AudioQuality,
            nominalDurationMs: Long
        ): StreamProbeResult? = JvmHttpAudioDurationProber.evaluatePreflightResponse(
            statusCode = statusCode,
            contentType = contentType,
            totalBytes = totalBytes,
            quality = quality,
            nominalDurationMs = nominalDurationMs
        )
    }
}
