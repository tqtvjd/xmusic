package com.xmusic.app

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import com.xmusic.app.skin.buildFestivalSkinFromManifest
import com.xmusic.core.designsystem.theme.FestivalSkin
import com.xmusic.core.model.SkinImageHeaderValidator
import com.xmusic.core.model.SkinIndex
import com.xmusic.core.model.SkinManifest
import com.xmusic.core.model.SkinManifestValidator
import com.xmusic.core.model.SkinSchemaConstants
import kotlinx.serialization.json.Json
import java.io.IOException

private val skinJson = Json { ignoreUnknownKeys = true }

// 内置皮肤只读取构建时打包的静态资源，不解释页面结构或脚本。
internal fun AssetManager.readBundledSkin(): FestivalSkin? = try {
    val index = skinJson.decodeFromString<SkinIndex>(open("skins.json").bufferedReader().use { it.readText() })
    require(index.schemaVersion == SkinSchemaConstants.SCHEMA_VERSION)
    val entry = index.skins.first { it.id == "spring-2027" }
    val id = entry.id
    require(entry.minSchemaVersion == SkinSchemaConstants.SCHEMA_VERSION && entry.manifest == "$id/manifest.json")
    val data = skinJson.decodeFromString<SkinManifest>(open("$id/manifest.json").bufferedReader().use { it.readText() })
    SkinManifestValidator.validate(data, expectedId = id, expectedVersion = entry.version).getOrThrow()

    val validAssets = data.assets.filterKeys { it in SkinSchemaConstants.ASSET_SLOTS }
        .filterValues { SkinSchemaConstants.ASSET_PATH_REGEX.matches(it) }
        .toMutableMap()
    if ("preview" !in validAssets) {
        val fallbackPreview = entry.preview?.removePrefix("$id/").orEmpty()
        if (SkinSchemaConstants.ASSET_PATH_REGEX.matches(fallbackPreview)) {
            validAssets["preview"] = fallbackPreview
        }
    }

    val imageUris = validAssets.mapValues { (_, path) -> "file:///android_asset/$id/$path" }
    buildFestivalSkinFromManifest(
        data = data,
        entryName = entry.name,
        entryDescription = entry.description,
        validAssets = validAssets,
        imageUris = imageUris
    ) { _, path ->
        try {
            val ext = path.substringAfterLast('.', "")
            val header = ByteArray(32)
            val headerRead = open("$id/$path").use { it.read(header) }
            if (headerRead <= 0 || !SkinImageHeaderValidator.isValidStaticImage(header.copyOf(headerRead), ext)) {
                return@buildFestivalSkinFromManifest null
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open("$id/$path").use { BitmapFactory.decodeStream(it, null, bounds) }
            val w = bounds.outWidth
            val h = bounds.outHeight
            if (w !in 1..SkinSchemaConstants.MAX_IMAGE_DIMENSION ||
                h !in 1..SkinSchemaConstants.MAX_IMAGE_DIMENSION ||
                w.toLong() * h > SkinSchemaConstants.MAX_IMAGE_PIXELS
            ) return@buildFestivalSkinFromManifest null
            open("$id/$path").use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
        } catch (_: IOException) {
            null
        }
    }
} catch (failure: Exception) {
    android.util.Log.w("XMusic", "内置皮肤加载失败，保留基础主题", failure)
    null
}

internal fun cssColor(value: String): Color {
    require(SkinSchemaConstants.HEX_COLOR_REGEX.matches(value))
    val hex = value.drop(1)
    return Color((if (hex.length == 8) hex.takeLast(2) + hex.take(6) else "ff$hex").toLong(16))
}
