package com.xmusic.core.designsystem.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.xmusic.core.model.SkinImageHeaderValidator
import com.xmusic.core.model.SkinSchemaConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.net.URI

private object SkinBitmapPool {
    private const val MAX_CACHE_BYTES = 8 * 1024 * 1024 // 只限制按需位图引用，当前可见图层由各自的绘制节点持有。
    private val cache = object : LruCache<String, SceneBitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: SceneBitmap): Int {
            return value.image.asAndroidBitmap().allocationByteCount.coerceAtLeast(1)
        }
    }

    fun get(key: String): SceneBitmap? = cache.get(key)

    fun put(key: String, bitmap: SceneBitmap) {
        cache.put(key, bitmap)
    }

    fun evictExcept(keepSkinId: String?) {
        if (keepSkinId == null) {
            cache.evictAll()
            return
        }
        val prefix = "$keepSkinId|"
        val keys = cache.snapshot().keys
        for (key in keys) {
            if (!key.startsWith(prefix)) {
                cache.remove(key)
            }
        }
    }
}

private fun bucketDimension(px: Int): Int {
    val clamped = px.coerceIn(128, SkinSchemaConstants.MAX_IMAGE_DIMENSION)
    return ((clamped + 127) / 128) * 128
}

@Composable
actual fun rememberSkinSlotBitmap(
    skin: FestivalSkin?,
    slot: String,
    maxWidthPx: Int,
    maxHeightPx: Int
): ImageBitmap? {
    if (skin == null) return null
    val eager = skin.image(slot)
    if (eager != null) return eager

    val uri = skin.imageUri(slot) ?: return null
    return rememberTexture("${skin.id}|${skin.version}", uri, maxWidthPx, maxHeightPx, false)?.image
}

@Composable
internal actual fun rememberSceneBitmap(skin: FestivalSkin, slot: String): SceneBitmap? {
    skin.image(slot)?.let { return remember(it) { SceneBitmap(it) } }
    val uri = skin.imageUri(slot) ?: return null
    return rememberTexture("${skin.id}|${skin.version}", uri, 1080, 1080, true)
}

@Composable
internal actual fun rememberSceneVignette(): ImageBitmap? =
    rememberTexture("vignette", "file:///android_asset/scene/vignette.png", 1080, 73, false)?.image

@Composable
private fun rememberTexture(
    owner: String,
    uri: String,
    maxWidthPx: Int,
    maxHeightPx: Int,
    trim: Boolean
): SceneBitmap? {
    val reqW = bucketDimension(maxWidthPx)
    val reqH = bucketDimension(maxHeightPx)
    val cacheKey = "$owner|$reqW|$reqH|$trim|$uri"

    var bitmap by remember(cacheKey) { mutableStateOf(SkinBitmapPool.get(cacheKey)) }
    val context = LocalContext.current

    LaunchedEffect(cacheKey, uri) {
        if (bitmap != null) return@LaunchedEffect
        val decoded = withContext(Dispatchers.IO) {
            decodeSkinUriDownsampled(context, uri, reqW, reqH, trim)
        }
        if (decoded != null) {
            SkinBitmapPool.put(cacheKey, decoded)
            bitmap = decoded
        }
    }
    return bitmap
}

actual fun evictSkinBitmapCache(keepSkinId: String?) {
    SkinBitmapPool.evictExcept(keepSkinId)
}

internal fun resolveLocalSkinFile(uriString: String): File? {
    if (!uriString.startsWith("file:") || uriString.startsWith("file:///android_asset/")) return null
    return runCatching { File(URI(uriString)) }.getOrNull()
}

private fun decodeSkinUriDownsampled(
    context: Context,
    uriString: String,
    reqWidth: Int,
    reqHeight: Int,
    trim: Boolean
): SceneBitmap? = runCatching {
    val ext = uriString.substringAfterLast('.', "").lowercase()
    if (ext != "webp" && ext != "png") return null

    fun openStream(): InputStream? = when {
        uriString.startsWith("file:///android_asset/") -> {
            val assetPath = uriString.removePrefix("file:///android_asset/")
            context.assets.open(assetPath)
        }
        uriString.startsWith("file:") -> {
            resolveLocalSkinFile(uriString)?.takeIf { it.isFile }?.let(::FileInputStream)
        }
        else -> null
    }

    val header = ByteArray(32)
    val read = openStream()?.use { it.read(header) } ?: return null
    if (read <= 0 || !SkinImageHeaderValidator.isValidStaticImage(header.copyOf(read), ext)) {
        return null
    }

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openStream()?.use { BitmapFactory.decodeStream(it, null, bounds) }
    val w = bounds.outWidth
    val h = bounds.outHeight
    if (w !in 1..SkinSchemaConstants.MAX_IMAGE_DIMENSION ||
        h !in 1..SkinSchemaConstants.MAX_IMAGE_DIMENSION ||
        w.toLong() * h > SkinSchemaConstants.MAX_IMAGE_PIXELS
    ) return null

    val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = computeSampleSize(w, h, reqWidth, reqHeight)
    }
    val bitmap = openStream()?.use { BitmapFactory.decodeStream(it, null, decodeOpts) } ?: return null
    if (trim && bitmap.hasAlpha() && bitmap.width * bitmap.height >= 16_384) {
        val bounds = opaqueBounds(bitmap.width, bitmap.height) { y, row ->
            bitmap.getPixels(row, 0, bitmap.width, 0, y, bitmap.width, 1)
        }
        if (bounds != null) {
            val cropped = Bitmap.createBitmap(bitmap, bounds.left, bounds.top, bounds.width, bounds.height)
            return@runCatching SceneBitmap(
                cropped.asImageBitmap(), bitmap.width, bitmap.height, bounds.left, bounds.top
            )
        }
    }
    SceneBitmap(bitmap.asImageBitmap())
}.getOrNull()
