package com.xmusic.core.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException

private const val MAX_AUDIO_TAIL_BYTES = 64 * 1024L

/** 解码器可能在最后一帧结束时停止读取，文件末尾仍有标签或填充数据。 */
@OptIn(UnstableApi::class)
internal class TailCompletingDataSource(
    private val source: DataSource,
    private val canFinish: (String, Long) -> Boolean
) : DataSource by source {
    private var request: DataSpec? = null
    private var remaining = 0L

    override fun open(dataSpec: DataSpec): Long {
        request = null
        val size = source.open(dataSpec)
        // 限定长度的区间请求末端不一定是文件末尾。
        if (size > 0 && dataSpec.length == C.LENGTH_UNSET.toLong()) {
            request = dataSpec
            remaining = size
        }
        return size
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val spec = request ?: return source.read(buffer, offset, length)
        request = null
        val count = source.read(buffer, offset, length)
        if (count >= 0) {
            remaining -= count
            request = spec
        }
        return count
    }

    override fun close() {
        val spec = request
        request = null
        try {
            val key = spec?.key ?: return
            if (remaining in 1..MAX_AUDIO_TAIL_BYTES && canFinish(key, spec.position)) {
                readAudioTail(source, remaining)
            }
        } finally {
            source.close()
        }
    }
}

/** 沿用当前缓存流，缺失的字节必须实际写入。补读失败时保留片段。 */
@OptIn(UnstableApi::class)
internal fun readAudioTail(source: DataReader, remaining: Long) {
    if (remaining !in 1..MAX_AUDIO_TAIL_BYTES) return
    var left = remaining.toInt()
    val buffer = ByteArray(minOf(left, 8192))
    try {
        while (left > 0 && !Thread.currentThread().isInterrupted) {
            val read = source.read(buffer, 0, minOf(left, buffer.size))
            if (read <= 0) break
            left -= read
        }
    } catch (_: IOException) {
        // 音频已解码结束，附加数据读取失败不应触发播放重试。
    }
}

private const val CACHED_AUDIO_SCHEME = "xmusic-cache"
private const val CACHED_AUDIO_AUTHORITY = "audio"

internal fun cachedAudioUri(key: String): Uri = Uri.Builder()
    .scheme(CACHED_AUDIO_SCHEME)
    .authority(CACHED_AUDIO_AUTHORITY)
    .appendPath(key)
    .build()

internal fun isCachedAudioUri(uri: Uri): Boolean = uri.scheme == CACHED_AUDIO_SCHEME

internal fun cachedAudioKey(uri: Uri): String? =
    uri.takeIf { isCachedAudioUri(it) && it.authority == CACHED_AUDIO_AUTHORITY }
        ?.pathSegments?.singleOrNull()

internal class AudioCacheReadException(cause: IOException? = null) :
    IOException("无法读取完整的本地音频缓存", cause)

/** 根据媒体请求选择常规流式数据源或没有网络上游的缓存数据源。 */
@OptIn(UnstableApi::class)
internal class AudioPlaybackDataSource(
    private val streamingFactory: DataSource.Factory,
    private val cacheOnlyFactory: DataSource.Factory,
    private val isFullyCached: (String) -> Boolean,
    private val upstreamFactory: DataSource.Factory
) : DataSource {
    private val listeners = mutableListOf<TransferListener>()
    private var current: DataSource? = null
    private var cacheOnly = false

    override fun addTransferListener(transferListener: TransferListener) {
        listeners.add(transferListener)
        current?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        cacheOnly = isCachedAudioUri(dataSpec.uri)
        val request = if (cacheOnly) {
            val key = cachedAudioKey(dataSpec.uri) ?: throw AudioCacheReadException()
            if (!isFullyCached(key)) throw AudioCacheReadException()
            dataSpec.buildUpon().setKey(key).build()
        } else {
            dataSpec
        }
        // 已验证的完整缓存只从专用 URI 读取。线上回退不可再命中同键的未知或拒绝资源。
        val source = when {
            cacheOnly -> cacheOnlyFactory
            dataSpec.key?.let(isFullyCached) == true -> upstreamFactory
            else -> streamingFactory
        }.createDataSource()
        current = source
        listeners.forEach(source::addTransferListener)
        return readFromSource { source.open(request) }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        readFromSource { checkNotNull(current).read(buffer, offset, length) }

    override fun getUri(): Uri? = current?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = current?.responseHeaders.orEmpty()

    override fun close() {
        val source = current
        current = null
        source?.close()
    }

    private inline fun <T> readFromSource(read: () -> T): T {
        try {
            return read()
        } catch (error: IOException) {
            if (cacheOnly) throw AudioCacheReadException(error)
            throw error
        }
    }
}
