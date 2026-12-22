package com.xmusic.core.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.google.common.util.concurrent.SettableFuture
import java.util.concurrent.Executors

/**
 * 送入系统媒体通知的封面位图来源。
 *
 * 系统媒体容器（快捷设置媒体卡片、通知栏大图、锁屏控件）的尺寸与裁剪方式由各家 ROM 自行决定，
 * 应用能控制的只有交给系统的这张位图。Media3 默认把原图解码后直接 `setLargeIcon`，非正方形源图
 * 会被系统按容器比例铺满，表现为横向拉宽、四周贴边。因此这里统一在解码后处理：
 * 1. 居中裁切成正方形（等价 `centerCrop`），不做压缩变形；
 * 2. 满画布纯方图输出（不预烘焙圆角与透明内边距），把圆角或圆形裁切权完全交给系统与各厂商岛容器（原子岛 / 流体云 / 超级岛），
 *    避免在圆形或自定义超椭圆胶囊槽位里出现透明暗角或二次裁切留边。
 *
 * 解码长边限制在 [ARTWORK_DECODE_LIMIT] 像素，封面超过该尺寸时由 `inSampleSize` 采样，避免超大图整幅
 * 解码造成 OOM；结果按 URI 缓存在进程内，同一 URI 的并发加载合并为一次解码，通知频繁刷新时不会重复请求网络。
 */
@OptIn(UnstableApi::class)
internal class NotificationArtworkBitmapLoader(
    context: Context,
    dataSourceFactory: DataSource.Factory,
    private val onUnexpectedError: (Throwable) -> Unit = {},
    private val sharedBitmapLoader: ((Uri, Int, (Bitmap?) -> Unit) -> Unit)? = null
) : BitmapLoader {

    private val delegate = DataSourceBitmapLoader(
        artworkExecutor,
        DefaultDataSource.Factory(context.applicationContext, dataSourceFactory),
        null,
        ARTWORK_DECODE_LIMIT
    )

    private val placeholderArtwork: Bitmap by lazy { createPlaceholderArtwork() }
    private val artworkCache = LruCache<String, Bitmap>(ARTWORK_CACHE_ENTRIES)

    /** 通知一次刷新会并发触发多次同一 URI 的加载，合并为一次解码，其余等待同一结果。 */
    private val inFlightLoads = InFlightArtworkLoads<Uri, Bitmap> { uri ->
        val sharedLoader = sharedBitmapLoader
        if (sharedLoader != null) {
            val resultFuture = SettableFuture.create<Bitmap>()
            runCatching {
                sharedLoader(uri, ARTWORK_DECODE_LIMIT) { shared ->
                    if (shared != null && !shared.isRecycled) {
                        // 共享缓存返回的 Bitmap 可能被 UI 持有，此处绝不主动 recycle。
                        artworkExecutor.execute {
                            runCatching {
                                shared.toSquareArtwork().also { artworkCache.put(uri.toString(), it) }
                            }.onSuccess(resultFuture::set)
                                .onFailure(resultFuture::setException)
                        }
                    } else {
                        resultFuture.setFuture(
                            decorate(delegate.loadBitmap(uri)) { artworkCache.put(uri.toString(), it) }
                        )
                    }
                }
            }.onFailure {
                resultFuture.setFuture(
                    decorate(delegate.loadBitmap(uri)) { artworkCache.put(uri.toString(), it) }
                )
            }
            resultFuture
        } else {
            decorate(delegate.loadBitmap(uri)) { artworkCache.put(uri.toString(), it) }
        }
    }

    fun clearCache() {
        artworkCache.evictAll()
    }

    override fun supportsMimeType(mimeType: String): Boolean = delegate.supportsMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        Futures.catching(
            decorate(delegate.decodeBitmap(data)),
            Throwable::class.java,
            { error ->
                reportIfUnexpected(error)
                placeholderArtwork
            },
            artworkExecutor
        )

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        artworkCache.get(uri.toString())?.let { return Futures.immediateFuture(it) }
        // 网络异常、解码失败或极端内存不足(OOM)时退回占位封面，避免通知残留上一首的大图或崩溃。
        return Futures.catching(
            inFlightLoads.load(uri),
            Throwable::class.java,
            { error ->
                reportIfUnexpected(error)
                placeholderArtwork
            },
            artworkExecutor
        )
    }

    private fun reportIfUnexpected(error: Throwable?) {
        val cause = error ?: return
        // 普通网络/IO 失败属于弱网常态不上报，仅上报 OOM 或运行时解码异常。
        if (cause is Error || cause is RuntimeException) {
            runCatching { onUnexpectedError(cause) }
        }
    }

    override fun loadBitmapFromMetadata(metadata: MediaMetadata): ListenableFuture<Bitmap> {
        metadata.artworkData?.let { return decodeBitmap(it) }
        metadata.artworkUri?.let { return loadBitmap(it) }
        return Futures.immediateFuture(placeholderArtwork)
    }

    private fun decorate(
        source: ListenableFuture<Bitmap>,
        onDecorated: (Bitmap) -> Unit = {}
    ): ListenableFuture<Bitmap> = Futures.transform(
        source,
        { bitmap ->
            try {
                bitmap.toSquareArtwork().also(onDecorated)
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        },
        artworkExecutor
    )
}

/**
 * 同一 key 的在途加载合并：首个请求真正执行 [loadOnce]，其余请求直接复用同一个 future，
 * 因此成功或失败都会一并传播给所有等待者。完成后立即移除，后续请求重新加载
 * （命中上层 LRU 时不会走到这里）。
 */
internal class InFlightArtworkLoads<K : Any, V : Any>(
    private val loadOnce: (K) -> ListenableFuture<V>
) {
    private val inFlight = HashMap<K, ListenableFuture<V>>()

    fun load(key: K): ListenableFuture<V> = synchronized(inFlight) {
        inFlight[key] ?: loadOnce(key).also { future ->
            inFlight[key] = future
            future.addListener(
                {
                    synchronized(inFlight) {
                        if (inFlight[key] === future) inFlight.remove(key)
                    }
                },
                MoreExecutors.directExecutor()
            )
        }
    }
}

/** 通知封面画布边长。系统卡片会放大封面，320 像素够清晰，同时让通知的 Binder 传输保持轻量。 */
private const val ARTWORK_SIZE = 320

/** 单边透明内边距比例；设为 0 以铺满系统锁屏与通知栏的紧凑封面槽位。 */
private const val ARTWORK_INSET_RATIO = 0f

/** 圆角比例；设为 0 输出满画布纯方图，交由系统媒体卡片及厂商原子岛/流体云原生裁切。 */
internal const val ARTWORK_CORNER_RATIO = 0f

/** 解码长边上限，避免超高分辨率封面整幅解码。 */
private const val ARTWORK_DECODE_LIMIT = 1024

private const val ARTWORK_CACHE_ENTRIES = 8

private val artworkExecutor = MoreExecutors.listeningDecorator(
    Executors.newFixedThreadPool(3) { runnable ->
        Thread(runnable, "XMusicArtwork").apply { isDaemon = true }
    }
)

/** 封面正方形变换：先按短边居中裁切，再缩放铺满内边距以内的区域。 */
internal data class ArtworkSquareTransform(
    val scale: Float,
    val translateX: Float,
    val translateY: Float
)

/**
 * 计算把任意比例的源图居中裁成正方形后铺满 [side] 画布（四周各留 [inset]）的缩放与位移。
 */
internal fun artworkSquareTransform(
    sourceWidth: Int,
    sourceHeight: Int,
    side: Int = ARTWORK_SIZE,
    inset: Int = (ARTWORK_SIZE * ARTWORK_INSET_RATIO).toInt()
): ArtworkSquareTransform {
    val cropped = minOf(sourceWidth, sourceHeight)
    val cropLeft = (sourceWidth - cropped) / 2f
    val cropTop = (sourceHeight - cropped) / 2f
    val scale = (side - inset * 2) / cropped.toFloat()
    return ArtworkSquareTransform(
        scale = scale,
        translateX = inset - cropLeft * scale,
        translateY = inset - cropTop * scale
    )
}

/** 居中裁切为正方形并铺满画布（不预烘焙圆角，避免厂商圆形/胶囊槽位出现暗角）。 */
private fun Bitmap.toSquareArtwork(): Bitmap {
    require(width > 0 && height > 0) { "无效封面尺寸: ${width}x${height}" }
    val inset = (ARTWORK_SIZE * ARTWORK_INSET_RATIO).toInt()
    val transform = artworkSquareTransform(width, height)
    val output = Bitmap.createBitmap(ARTWORK_SIZE, ARTWORK_SIZE, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    val bounds = RectF(
        inset.toFloat(),
        inset.toFloat(),
        (ARTWORK_SIZE - inset).toFloat(),
        (ARTWORK_SIZE - inset).toFloat()
    )
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        shader = BitmapShader(this@toSquareArtwork, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(
                Matrix().apply {
                    setScale(transform.scale, transform.scale)
                    postTranslate(transform.translateX, transform.translateY)
                }
            )
        }
    }
    val radius = ARTWORK_SIZE * ARTWORK_CORNER_RATIO
    if (radius > 0f) {
        canvas.drawRoundRect(bounds, radius, radius, paint)
    } else {
        canvas.drawRect(bounds, paint)
    }
    return output
}

/** 无封面或加载失败时的占位：纯方图加音符，由系统容器统一裁切圆角或圆形，深浅色底色下均可辨认。 */
private fun createPlaceholderArtwork(): Bitmap {
    val inset = (ARTWORK_SIZE * ARTWORK_INSET_RATIO).toInt()
    val radius = ARTWORK_SIZE * ARTWORK_CORNER_RATIO
    val output = Bitmap.createBitmap(ARTWORK_SIZE, ARTWORK_SIZE, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    val bounds = RectF(
        inset.toFloat(),
        inset.toFloat(),
        (ARTWORK_SIZE - inset).toFloat(),
        (ARTWORK_SIZE - inset).toFloat()
    )
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = Color.argb(0x1F, 0x80, 0x80, 0x80)
    if (radius > 0f) {
        canvas.drawRoundRect(bounds, radius, radius, paint)
    } else {
        canvas.drawRect(bounds, paint)
    }
    paint.color = Color.argb(0xB3, 0x8A, 0x8A, 0x8A)
    paint.textAlign = Paint.Align.CENTER
    paint.textSize = bounds.width() * 0.44f
    canvas.drawText(
        "\u266A",
        bounds.centerX(),
        bounds.centerY() - (paint.descent() + paint.ascent()) / 2f,
        paint
    )
    return output
}
