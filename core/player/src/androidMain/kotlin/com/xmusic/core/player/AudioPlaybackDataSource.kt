package com.xmusic.core.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException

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
