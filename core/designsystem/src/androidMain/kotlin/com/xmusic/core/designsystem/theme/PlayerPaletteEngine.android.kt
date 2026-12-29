package com.xmusic.core.designsystem.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.min

private class CachedSample(val sample: CoverSample?)

private val coverSampleCache = LruCache<String, CachedSample>(48)

@Composable
actual fun rememberSampledCover(coverUrl: String?): CoverSample? {
    val context = LocalContext.current
    var sampled by remember {
        mutableStateOf<CoverSample?>(
            coverUrl?.takeIf { !it.startsWith("file:///android_asset/") }?.let { coverSampleCache.get(it)?.sample }
        )
    }

    LaunchedEffect(coverUrl) {
        // 无封面或皮肤内置占位图不参与取色，直接清空采样。
        if (coverUrl.isNullOrBlank() || coverUrl.startsWith("file:///android_asset/")) {
            sampled = null
            return@LaunchedEffect
        }
        coverSampleCache.get(coverUrl)?.let {
            sampled = it.sample
            return@LaunchedEffect
        }
        // 图片加载期间保留上一次采样结果（sampled 不置空），避免切歌瞬间闪回默认底色。
        try {
            val request = ImageRequest.Builder(context)
                .data(coverUrl)
                .size(128, 128)
                .allowHardware(false)
                .build()
            val imageResult = SingletonImageLoader.get(context).execute(request)
            if (imageResult is SuccessResult) {
                val computed = withContext(Dispatchers.Default) {
                    val src = imageResult.image.toBitmap()
                    if (src.width <= 0 || src.height <= 0) return@withContext null
                    val side = min(src.width, src.height)
                    val left = (src.width - side) / 2
                    val top = (src.height - side) / 2
                    val srcRect = Rect(left, top, left + side, top + side)
                    val dstRect = Rect(0, 0, 32, 32)
                    val dst = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
                    try {
                        val paint = Paint().apply { isFilterBitmap = false }
                        Canvas(dst).drawBitmap(src, srcRect, dstRect, paint)
                        val pixels = IntArray(32 * 32)
                        dst.getPixels(pixels, 0, 32, 0, 0, 32, 32)
                        val rgba = ByteArray(pixels.size * 4)
                        for (i in pixels.indices) {
                            val argb = pixels[i]
                            rgba[i * 4] = ((argb ushr 16) and 0xFF).toByte()
                            rgba[i * 4 + 1] = ((argb ushr 8) and 0xFF).toByte()
                            rgba[i * 4 + 2] = (argb and 0xFF).toByte()
                            rgba[i * 4 + 3] = ((argb ushr 24) and 0xFF).toByte()
                        }
                        sampleCoverRgba(rgba)
                    } finally {
                        dst.recycle()
                    }
                }
                coroutineContext.ensureActive()
                coverSampleCache.put(coverUrl, CachedSample(computed))
                sampled = computed
            } else {
                coroutineContext.ensureActive()
                sampled = null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 加载期复用旧色，失败后回退当前主题，取消的旧请求不能覆盖新歌。
            coroutineContext.ensureActive()
            sampled = null
        }
    }
    return sampled
}
