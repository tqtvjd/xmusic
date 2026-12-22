package com.xmusic.app.widget

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.xmusic.core.model.CrashReporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 桌面小组件封面加载协作者：复用全局 Coil 内存/磁盘缓存、防过期 URL 串台，并输出居中正方形位图。
 */
internal class WidgetArtworkLoader(
    private val context: Context,
    private val scope: CoroutineScope,
    private val crashReporter: CrashReporter,
    private val onLoaded: () -> Unit
) {
    private var currentUrl: String? = null
    private var failedUrl: String? = null
    private var failedAtElapsedMs: Long = 0L
    private var loadJob: Job? = null

    var bitmap: Bitmap? = null
        private set

    fun request(url: String?) {
        if (url == currentUrl) return
        if (url != null && url == failedUrl &&
            SystemClock.elapsedRealtime() - failedAtElapsedMs < FAILURE_RETRY_COOLDOWN_MS
        ) {
            return
        }
        loadJob?.cancel()
        loadJob = null
        bitmap = null
        currentUrl = url
        if (url == null) return
        loadJob = scope.launch {
            val loaded = try {
                withContext(Dispatchers.IO) {
                    val request = ImageRequest.Builder(context)
                        .data(url)
                        .size(WIDGET_ARTWORK_SIZE_PX)
                        .allowHardware(false)
                        .build()
                    val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
                    result?.image?.toBitmap()?.toCenterCroppedSquare()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.w("PlaybackWidget", "加载小组件封面失败", e)
                crashReporter.recordBreadcrumb("PlaybackWidget", "加载小组件封面失败: ${e::class.java.simpleName}")
                null
            }
            if (currentUrl != url) return@launch
            if (loaded != null) {
                failedUrl = null
                bitmap = loaded
                onLoaded()
            } else {
                // 加载失败复位 currentUrl 并记录短冷却，既支持网络恢复后重试，又避免高频重绘刷请求。
                currentUrl = null
                failedUrl = url
                failedAtElapsedMs = SystemClock.elapsedRealtime()
            }
        }
    }

    fun clear() {
        loadJob?.cancel()
        loadJob = null
        currentUrl = null
        failedUrl = null
        failedAtElapsedMs = 0L
        bitmap = null
    }

    private fun Bitmap.toCenterCroppedSquare(): Bitmap {
        if (width <= 0 || height <= 0 || width == height) return this
        val side = minOf(width, height)
        val left = (width - side) / 2
        val top = (height - side) / 2
        return Bitmap.createBitmap(this, left, top, side, side)
    }

    private companion object {
        const val WIDGET_ARTWORK_SIZE_PX = 312
        const val FAILURE_RETRY_COOLDOWN_MS = 5_000L
    }
}
