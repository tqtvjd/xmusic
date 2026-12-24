package com.xmusic.core.source

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** 同一曲目的缓存读取、刷新入队和结果发布有统一的先后顺序。 */
internal class TrackMetadataCache<T : Any>(
    private val freshMs: Long,
    private val maxNegativeEntries: Int,
    private val nowEpochMs: () -> Long,
    private val read: suspend (String, Long) -> TrackMetadataCacheEntry<T>?,
    private val write: suspend (String, TrackMetadataCacheEntry<T>) -> Unit,
    private val hasValue: (T) -> Boolean
) {
    private val mutex = Mutex()
    private val flights = mutableMapOf<String, CompletableDeferred<AppResult<T>>>()
    private val missing = linkedMapOf<String, Pair<Long, AppResult<T>>>()

    /** 清空内存负缓存，用户手动清缓存后立即可重新请求此前缺失/失败的条目。 */
    suspend fun clearMemory() = mutex.withLock {
        missing.clear()
    }

    suspend fun resolve(
        key: String,
        onStale: (T) -> Unit,
        fetch: suspend () -> MetadataFetch<T>
    ): AppResult<T> {
        while (true) {
            val ownFlight = CompletableDeferred<AppResult<T>>()
            val (cached, flight) = mutex.withLock {
                val now = nowEpochMs()
                val entry = read(key, now)?.takeIf { hasValue(it.value) }
                if (entry?.writtenAtEpochMs.isFreshAt(now, freshMs) && entry != null) {
                    return AppResult.Success(entry.value)
                }
                val negative = missing[key]
                if (negative != null && negative.first.isFreshAt(now, NEGATIVE_FRESH_MS)) {
                    return entry?.value?.let { AppResult.Success(it) } ?: negative.second
                }
                missing.remove(key)
                entry?.value to flights.getOrPut(key) { ownFlight }
            }
            if (flight === ownFlight) {
                return refresh(key, cached, ownFlight, onStale, fetch)
            }
            cached?.let(onStale)
            try {
                return flight.await()
            } catch (e: CancellationException) {
                // 领跑调用方取消时，仍在等待的调用方可以接手。
                currentCoroutineContext().ensureActive()
            }
        }
    }

    private suspend fun refresh(
        key: String,
        cached: T?,
        flight: CompletableDeferred<AppResult<T>>,
        onStale: (T) -> Unit,
        fetch: suspend () -> MetadataFetch<T>
    ): AppResult<T> {
        try {
            cached?.let(onStale)
            val (result, confirmedMissing, markStale) = try {
                fetch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                MetadataFetch(AppResult.Failure(AppError.Unknown("获取歌曲元数据失败", e)))
            }
            currentCoroutineContext().ensureActive()
            val resolved = mutex.withLock {
                val value = (result as? AppResult.Success)?.data
                if (value != null && hasValue(value)) {
                    val now = nowEpochMs()
                    val writtenAt = if (markStale) STALE_WRITTEN_AT_EPOCH_MS else now
                    write(key, TrackMetadataCacheEntry(value, writtenAt, now))
                    result
                } else {
                    if (confirmedMissing) {
                        missing[key] = nowEpochMs() to result
                        if (missing.size > maxNegativeEntries) missing.remove(missing.keys.first())
                    }
                    cached?.let { AppResult.Success(it) } ?: result
                }
            }
            flight.complete(resolved)
            return resolved
        } finally {
            withContext(NonCancellable) {
                mutex.withLock {
                    if (flights[key] === flight) flights.remove(key)
                }
                flight.cancel()
            }
        }
    }

    private fun Long?.isFreshAt(now: Long, ttl: Long): Boolean =
        this != null && this >= 0L && this <= now && now - this < ttl
}

internal data class MetadataFetch<T>(
    val result: AppResult<T>,
    val confirmedMissing: Boolean = false,
    /** 为 true 时仍落盘数据供离线兜底，但标记为已过期，便于网络恢复后下次播放时静默升级。 */
    val markStale: Boolean = false
)

private const val NEGATIVE_FRESH_MS = 5 * 60 * 1000L
private const val STALE_WRITTEN_AT_EPOCH_MS = -1L
