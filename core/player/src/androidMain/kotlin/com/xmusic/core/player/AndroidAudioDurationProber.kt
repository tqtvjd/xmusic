package com.xmusic.core.player

import android.media.MediaMetadataRetriever
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.NoOpAppLogger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.ThreadFactory
import java.util.concurrent.atomic.AtomicInteger

private const val PROBER_TAG = "AudioDurationProber"
private const val DURATION_PROBE_TIMEOUT_MS = 3_500L

/**
 * Android 端基于 [MediaMetadataRetriever] 的非阻塞超时轻量音频时长探测器：
 * 仅读取音频文件头与索引（几十 KB），提交至独立有界守护线程池，
 * 超过 3.5 秒协程立即返回 null 绝不卡住起播，后台原生调用返回后自动释放句柄。
 */
class AndroidAudioDurationProber(
    private val logger: AppLogger = NoOpAppLogger,
    private val timeoutMs: Long = DURATION_PROBE_TIMEOUT_MS
) : AudioDurationProber {

    override suspend fun probeDurationMs(url: String, headers: Map<String, String>): Long? {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        val startNs = System.nanoTime()
        val deferred = CompletableDeferred<Long?>()
        val future = runCatching {
            probeExecutor.submit {
                if (deferred.isCancelled || Thread.currentThread().isInterrupted) {
                    return@submit
                }
                val retriever = MediaMetadataRetriever()
                val duration = try {
                    retriever.setDataSource(trimmed, headers)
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

    private companion object {
        private val threadCounter = AtomicInteger(1)
        // 原生探测可能不响应中断。限制排队数量，饱和时沿用未知时长回退。
        private val probeExecutor = ThreadPoolExecutor(
            2, 2, 0L, TimeUnit.MILLISECONDS, ArrayBlockingQueue(4),
            ThreadFactory { runnable ->
                Thread(runnable, "xmusic-duration-probe-${threadCounter.getAndIncrement()}").apply {
                    isDaemon = true
                }
            }
        )
    }
}
