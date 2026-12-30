package com.xmusic.app.skin

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.xmusic.app.cssColor
import com.xmusic.core.designsystem.theme.FestivalSkin
import com.xmusic.core.designsystem.theme.RadialSkinGradient
import com.xmusic.core.designsystem.theme.SkinGradient
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.PlayerPalettePolicy
import com.xmusic.core.model.SkinImageHeaderValidator
import com.xmusic.core.model.SkinLayoutPresets
import com.xmusic.core.model.SkinManifest
import com.xmusic.core.model.SkinManifestValidator
import com.xmusic.core.model.SkinScenesPolicy
import com.xmusic.core.model.SkinSchemaConstants
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.IOException

private val directorySkinJson = Json { ignoreUnknownKeys = true }

/** 高频常驻核心贴图槽位；低频预览/场景图走 URI 按需加载，避免 17 张全量常驻内存。 */
internal val EAGER_DECODE_SLOTS = setOf(
    "headerHome", "headerLite", "headerChart", "headerLibrary",
    "miniVinyl", "vinylTexture", "vinylFrame", "tonearm", "playerDecor"
)

/**
 * 从已校验的 [SkinManifest] 与资源解析回调构建统一的 [FestivalSkin]（内置包与目录包共用）。
 */
internal fun buildFestivalSkinFromManifest(
    data: SkinManifest,
    entryName: String,
    entryDescription: String,
    validAssets: Map<String, String>,
    imageUris: Map<String, String>,
    decodeEagerBitmap: (slot: String, relPath: String) -> ImageBitmap?
): FestivalSkin {
    val palettes = mapOf(
        "light" to data.colors.light.filterKeys { it in SkinSchemaConstants.COLOR_ROLES }.mapValues { cssColor(it.value) },
        "dark" to data.colors.dark.filterKeys { it in SkinSchemaConstants.COLOR_ROLES }.mapValues { cssColor(it.value) },
        "amoled" to data.colors.amoled.filterKeys { it in SkinSchemaConstants.COLOR_ROLES }.mapValues { cssColor(it.value) }
    )

    val accents = buildMap {
        data.components.categorySelector["selectedText"]?.let { put("categorySelector.selectedText", cssColor(it)) }
        listOf("borderColor", "progressColor", "foreground", "secondary").forEach { role ->
            data.components.miniPlayer[role]?.let { put("miniPlayer.$role", cssColor(it)) }
        }
        listOf("ringColor", "glowColor").forEach { role ->
            data.components.playButton[role]?.let { put("playButton.$role", cssColor(it)) }
        }
        listOf("activeColor", "inactiveColor").forEach { role ->
            data.components.lyrics[role]?.let { put("lyrics.$role", cssColor(it)) }
        }
        data.components.player?.foreground?.let { put("player.foreground", cssColor(it)) }
        data.components.player?.accent?.let { put("player.accent", cssColor(it)) }
        listOf("foreground", "glass", "outline").forEach { role ->
            data.components.header[role]?.let { put("header.$role", cssColor(it)) }
        }
        listOf("start", "end", "foreground", "highlight").forEach { role ->
            data.components.scene[role]?.let { put("scene.$role", cssColor(it)) }
        }
    }

    val brushes = buildMap<String, Brush> {
        for (slot in listOf("header", "miniPlayer", "player", "selected", "playButton")) {
            val material = data.materials[slot] ?: continue
            val values = material.colors.map(::cssColor)
            val brush = when (material.type) {
                "linearGradient" -> SkinGradient(values, material.angle)
                "radialGradient" -> RadialSkinGradient(values)
                else -> continue
            }
            put(slot, brush)
        }
    }

    val images = buildMap {
        for ((slot, relPath) in validAssets) {
            if (slot !in EAGER_DECODE_SLOTS) continue
            decodeEagerBitmap(slot, relPath)?.let { put(slot, it) }
        }
    }

    val rawRatio = data.components.player?.coverRatio ?: 1f
    val coverRatio = if ("vinylTexture" in images && rawRatio in 0.55f..1f) rawRatio else 1f
    return FestivalSkin(
        id = data.id,
        name = entryName.ifBlank { data.name },
        description = entryDescription,
        version = data.version,
        palettes = palettes,
        components = accents,
        materials = brushes,
        images = images,
        coverRatio = coverRatio,
        imageUris = imageUris,
        layout = data.components.layout ?: SkinLayoutPresets(),
        scenes = data.components.scenes ?: SkinScenesPolicy(),
        playerPalette = data.playerPalette ?: PlayerPalettePolicy(),
        hasPlayerPalette = data.playerPalette != null,
        isGlassCategorySelector = data.components.categorySelector["style"] == "glass",
        isDoubleRingPlayButton = data.components.playButton["style"] == "doubleRing"
    )
}

/**
 * 将本地皮肤文件转为规范三斜杠 `file:///` URI，兼容各类 URI 解析器。
 */
internal fun File.toSkinFileUri(): String {
    val raw = toURI().toString()
    return if (raw.startsWith("file:/") && !raw.startsWith("file:///")) {
        "file:///" + raw.removePrefix("file:/")
    } else {
        raw
    }
}

/**
 * 从已安装的本地皮肤目录读取并构造 [FestivalSkin]。
 */
internal fun loadSkinFromDirectory(
    dir: File,
    entryName: String,
    entryDescription: String,
    logger: AppLogger? = null
): FestivalSkin? = try {
    val manifestFile = File(dir, "manifest.json")
    if (!manifestFile.isFile) null
    else {
        val data = directorySkinJson.decodeFromString<SkinManifest>(manifestFile.readText(Charsets.UTF_8))
        SkinManifestValidator.validate(data).getOrThrow()

        val validAssets = data.assets.filterKeys { SkinSchemaConstants.acceptsAsset(it) }
            .filterValues { SkinSchemaConstants.ASSET_PATH_REGEX.matches(it) }
        val imageUris = buildMap {
            for ((slot, relPath) in validAssets) {
                val file = File(dir, relPath)
                if (file.isFile) put(slot, file.toSkinFileUri())
            }
        }
        buildFestivalSkinFromManifest(
            data = data,
            entryName = entryName,
            entryDescription = entryDescription,
            validAssets = validAssets,
            imageUris = imageUris
        ) { _, relPath ->
            val file = File(dir, relPath)
            if (!file.isFile) return@buildFestivalSkinFromManifest null
            try {
                val ext = relPath.substringAfterLast('.', "")
                val header = ByteArray(32)
                val read = FileInputStream(file).use { it.read(header) }
                if (read <= 0 || !SkinImageHeaderValidator.isValidStaticImage(header.copyOf(read), ext)) {
                    return@buildFestivalSkinFromManifest null
                }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                if (bounds.outWidth !in 1..SkinSchemaConstants.MAX_IMAGE_DIMENSION ||
                    bounds.outHeight !in 1..SkinSchemaConstants.MAX_IMAGE_DIMENSION ||
                    bounds.outWidth.toLong() * bounds.outHeight > SkinSchemaConstants.MAX_IMAGE_PIXELS
                ) return@buildFestivalSkinFromManifest null
                BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()
            } catch (_: IOException) {
                null
            }
        }
    }
} catch (e: Exception) {
    logger?.w("SkinDirectoryLoader", "从目录加载皮肤失败: ${dir.name}", e)
    null
}
