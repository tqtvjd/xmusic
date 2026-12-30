package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * 皮肤协议常量与安全校验边界。
 */
object SkinSchemaConstants {
    const val SCHEMA_VERSION: Int = 1
    const val BUILTIN_SKIN_ID: String = "default"

    /** ZIP 原始包体上限（8 MB）。 */
    const val MAX_ZIP_BYTES: Long = 8L * 1024 * 1024

    /** 解压时单文件最大字节数（2 MB）。 */
    const val MAX_ENTRY_BYTES: Long = 2L * 1024 * 1024

    /** 清单文件最大字节数（128 KB）。 */
    const val MAX_MANIFEST_BYTES: Long = 128L * 1024

    /** 整包累计最大解压字节数（15 MB）。 */
    const val MAX_TOTAL_UNCOMPRESSED_BYTES: Long = 15L * 1024 * 1024

    /** 单个 ZIP 允许的最大条目数。 */
    const val MAX_ZIP_ENTRIES: Int = 50

    /** 单张图片最大边长与总像素上限（防 PNG/WebP 像素炸弹）。 */
    const val MAX_IMAGE_DIMENSION: Int = 2048
    const val MAX_IMAGE_PIXELS: Long = 2_097_152L

    val SKIN_ID_REGEX: Regex = Regex("^[a-z][a-z0-9-]{0,47}$")
    val ASSET_PATH_REGEX: Regex = Regex("^assets/[a-z0-9_-]+\\.(webp|png)$")
    val HEX_COLOR_REGEX: Regex = Regex("^#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?$")
    val OPAQUE_HEX_COLOR_REGEX: Regex = Regex("^#[0-9a-fA-F]{6}$")
    val SHA256_REGEX: Regex = Regex("^[0-9a-fA-F]{64}$")

    val COLOR_ROLES: Set<String> = setOf(
        "primary", "onPrimary", "background", "surface", "onSurface", "onSurfaceVariant",
        "selectedContainer", "onSelected", "container", "high",
        "dockSurface", "dockInk", "dockAccent", "dockLine", "dockShadow", "dockTint",
        "dockPanelSurface", "dockSecondaryInk", "dockHighlight"
    )

    private val sceneSlot = Regex("^scene[A-Z][a-zA-Z0-9]{1,31}$")
    fun acceptsAsset(slot: String): Boolean = slot in ASSET_SLOTS || sceneSlot.matches(slot)

    val ASSET_SLOTS: Set<String> = setOf(
        "preview", "headerHome", "headerLite", "playerDecor", "vinylTexture", "vinylFrame",
        "tonearm", "miniVinyl", "headerChart", "headerLibrary", "coverA", "coverB", "coverC",
        "emptyDecor", "featureDecor", "chartDecor", "libraryDecor",
        "sceneChartHanging", "sceneMineHanging"
    )
}

/**
 * 远程 / 本地皮肤索引根节点。
 */
@Serializable
data class SkinIndex(
    val schemaVersion: Int,
    val generatedAt: String? = null,
    val skins: List<SkinIndexEntry> = emptyList()
)

/**
 * 皮肤条目的远端发布状态。
 */
object SkinPublishStatus {
    const val AVAILABLE: String = "available"
    const val COMING_SOON: String = "coming_soon"
    const val DEPRECATED: String = "deprecated"
}

/**
 * 皮肤索引条目。
 */
@Serializable
data class SkinIndexEntry(
    val id: String,
    val name: String,
    val description: String = "",
    val builtin: Boolean = false,
    val status: String = SkinPublishStatus.AVAILABLE,
    val statusText: String? = null,
    val badge: String? = null,
    val sortOrder: Int = 100,
    val releaseAt: String? = null,
    val version: Int = 1,
    val minSchemaVersion: Int = 1,
    val maxSchemaVersion: Int? = null,
    val minAppVersion: String? = null,
    val manifest: String? = null,
    val preview: String? = null,
    val previewUrl: String? = null,
    val downloadUrl: String? = null,
    val sha256: String? = null,
    val sizeBytes: Long? = null,
    val updatedAt: String? = null
)

/**
 * 皮肤渐变材质描述。
 */
@Serializable
data class SkinMaterial(
    val type: String,
    val angle: Double = 0.0,
    val colors: List<String> = emptyList()
)

/**
 * V4 客户端既有布局白名单预设。
 */
@Serializable
data class SkinLayoutPresets(
    val feature: String = "standard",
    val chartArt: String = "covers",
    val ornamentMotion: String = "still"
)

/**
 * V7 播放器融合取色权重（0.0..1.0）。
 */
@Serializable
data class PlayerPaletteWeight(
    val mini: Double = 0.8,
    val fullscreen: Double = 0.6
)

/**
 * V7 播放器动态取色策略。
 */
@Serializable
data class PlayerPalettePolicy(
    val mode: String = "adaptive",
    val baseColor: String? = null,
    val accentColor: String? = null,
    val themeWeight: PlayerPaletteWeight? = null
)

/**
 * 首页三页沉浸场景模板配置（由应用内置渲染器按预设与色值驱动）。
 */
@Serializable
data class SkinHomeScenePolicy(
    val preset: String = "none",
    val immersiveStatusBar: Boolean = false,
    val controlSurface: String? = null,
    val titleShadow: String? = null,
    val bottomPaddingDp: Map<String, Int> = emptyMap(),
    val discoverSky: List<String> = emptyList(),
    val chartSky: List<String> = emptyList(),
    val mineSky: List<String> = emptyList(),
    val accentColor: String? = null
)

/**
 * 全局可复用氛围粒子遮罩配置（飘雪、花瓣、星尘）。
 */
@Serializable
data class SkinAmbientOverlayPolicy(
    val preset: String = "none",
    val color: String? = null,
    val targets: List<String> = emptyList()
)

/**
 * 全屏播放器场景与特效模板配置。
 */
@Serializable
data class SkinPlayerScenePolicy(
    val preset: String = "none",
    val backdropMode: String = "legacy",
    val ambientPreset: String = "wave",
    val ringPreset: String = "interlace",
    val favoriteBurst: String = "none",
    val accentColor: String? = null
)

/** 缺省或未知预设沿用页面原有贴图，只有显式 none 才关闭装饰。 */
@Serializable
data class SkinSecondaryHeaderPolicy(val preset: String = "")

/** 声明式多皮肤场景模板聚合策略。 */
@Serializable
data class SkinScenesPolicy(
    val layers: Map<String, List<SceneLayer>> = emptyMap(),
    val home: SkinHomeScenePolicy = SkinHomeScenePolicy(),
    val ambientOverlay: SkinAmbientOverlayPolicy = SkinAmbientOverlayPolicy(),
    val player: SkinPlayerScenePolicy = SkinPlayerScenePolicy(),
    val secondaryHeader: SkinSecondaryHeaderPolicy = SkinSecondaryHeaderPolicy()
)

/**
 * 皮肤组件级覆盖配置。
 */
@Serializable
data class SkinComponents(
    val layout: SkinLayoutPresets? = null,
    val scenes: SkinScenesPolicy? = null,
    val scene: Map<String, String> = emptyMap(),
    val categorySelector: Map<String, String> = emptyMap(),
    val miniPlayer: Map<String, String> = emptyMap(),
    val playButton: Map<String, String> = emptyMap(),
    val lyrics: Map<String, String> = emptyMap(),
    val player: SkinPlayerComponent? = null,
    val header: Map<String, String> = emptyMap()
)

/**
 * 播放器组件配色与封面缩放比例。
 */
@Serializable
data class SkinPlayerComponent(
    val foreground: String? = null,
    val accent: String? = null,
    val coverRatio: Float = 1.0f
)

/**
 * 皮肤色彩映射表（浅色 / 深色 / 纯黑）。
 */
@Serializable
data class SkinColors(
    val light: Map<String, String> = emptyMap(),
    val dark: Map<String, String> = emptyMap(),
    val amoled: Map<String, String> = emptyMap()
)

/**
 * 皮肤包根目录 `manifest.json` 完整数据模型。
 */
@Serializable
data class SkinManifest(
    val schemaVersion: Int,
    val id: String,
    val version: Int,
    val name: String = "",
    val playerPalette: PlayerPalettePolicy? = null,
    val colors: SkinColors = SkinColors(),
    val materials: Map<String, SkinMaterial> = emptyMap(),
    val components: SkinComponents = SkinComponents(),
    val assets: Map<String, String> = emptyMap()
)

/**
 * 本地已安装皮肤持久化记录。
 */
@Serializable
data class InstalledSkinRecord(
    val id: String,
    val name: String,
    val version: Int,
    val description: String = "",
    val sizeBytes: Long = 0L,
    val installedAtEpochMs: Long = 0L,
    val previewRelPath: String? = null
)

/**
 * 备份恢复或旧版升级时本地缺失的皮肤提示信息。
 */
@Serializable
data class MissingSkinHint(
    val id: String,
    val name: String
)

/**
 * 皮肤条目的安装与激活状态机。
 */
sealed interface SkinInstallState {
    data object BuiltIn : SkinInstallState
    data object RemoteAvailable : SkinInstallState
    data class ComingSoon(val label: String, val releaseAtEpochMs: Long? = null) : SkinInstallState
    data class RequiresAppUpgrade(val minAppVersion: String) : SkinInstallState
    data class Downloading(val progress: Int) : SkinInstallState
    data object Installing : SkinInstallState
    data class Installed(val version: Int, val hasUpdate: Boolean, val removable: Boolean = true) : SkinInstallState
    data class Active(val version: Int, val hasUpdate: Boolean, val removable: Boolean = true) : SkinInstallState
    data class Failed(val reason: String) : SkinInstallState
}

/**
 * 纯 Kotlin 皮肤上线时间解析与分档倒计时格式化工具（零平台/JDK 依赖）。
 */
object SkinReleaseSchedule {
    private val ISO_REGEX = Regex(
        """^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2}):(\d{2})(?:\.\d+)?(Z|[+-]\d{2}:\d{2})$"""
    )

    fun parseIso8601EpochMs(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val m = ISO_REGEX.matchEntire(text) ?: return null
        val year = m.groupValues[1].toInt()
        val month = m.groupValues[2].toInt()
        val day = m.groupValues[3].toInt()
        val hour = m.groupValues[4].toInt()
        val minute = m.groupValues[5].toInt()
        val second = m.groupValues[6].toInt()
        val tz = m.groupValues[7]
        if (year !in 1970..2100 || month !in 1..12 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) {
            return null
        }
        val maxDay = daysInMonth(year, month)
        if (day !in 1..maxDay) return null

        val offsetSec = if (tz == "Z") {
            0L
        } else {
            val isPositive = tz[0] == '+'
            val sign = if (isPositive) 1L else -1L
            val tzHour = tz.substring(1, 3).toInt()
            val tzMin = tz.substring(4, 6).toInt()
            val validRange = if (isPositive) {
                tzHour in 0..14 && tzMin in 0..59 && (tzHour < 14 || tzMin == 0)
            } else {
                tzHour in 0..12 && tzMin in 0..59 && (tzHour < 12 || tzMin == 0)
            }
            if (!validRange) return null
            sign * (tzHour * 3600L + tzMin * 60L)
        }

        val days = daysSinceEpoch(year, month, day)
        val localEpochSec = days * 86_400L + hour * 3600L + minute * 60L + second
        return (localEpochSec - offsetSec) * 1000L
    }

    fun formatCountdownLabel(
        releaseAtEpochMs: Long?,
        fallbackLabel: String,
        nowEpochMs: Long
    ): String {
        val fallback = fallbackLabel.trim().ifEmpty { "待发布" }
        if (releaseAtEpochMs == null || nowEpochMs <= 0L) return fallback
        val diffMs = releaseAtEpochMs - nowEpochMs
        if (diffMs <= 0L) return fallback
        val totalMinutes = ((diffMs + 59_999L) / 60_000L).coerceAtLeast(1L)
        if (totalMinutes >= 24L * 60L) {
            val days = totalMinutes / (24L * 60L)
            return "还有 $days 天上线"
        }
        if (totalMinutes >= 60L) {
            val hours = totalMinutes / 60L
            val mins = totalMinutes % 60L
            return if (mins > 0L) "${hours} 小时 ${mins} 分钟后上线" else "${hours} 小时后上线"
        }
        return "${totalMinutes} 分钟后上线"
    }

    private fun isLeapYear(year: Int): Boolean =
        (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

    private fun daysInMonth(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if (isLeapYear(year)) 29 else 28
        else -> 0
    }

    private fun daysSinceEpoch(year: Int, month: Int, day: Int): Long {
        var days = 0L
        if (year >= 1970) {
            for (y in 1970 until year) days += if (isLeapYear(y)) 366L else 365L
        } else {
            for (y in year until 1970) days -= if (isLeapYear(y)) 366L else 365L
        }
        for (m in 1 until month) days += daysInMonth(year, m)
        return days + (day - 1)
    }
}

/**
 * 应用版本号比较工具（纯 Kotlin，对齐 `composeApp/build.gradle.kts` 的 `versionCodeFor` 分段权重）。
 */
object SkinVersionComparator {
    private val VERSION_REGEX = Regex("""^(0|[1-9]\d{0,2})\.(0|[1-9]\d?)\.(0|[1-9]\d?)(?:-(alpha|beta|rc)(\d{1,2}))?$""")

    /**
     * 将语义化版本转换为单调递增的整数权重，非法格式返回 `null`。
     */
    fun parseVersionWeight(version: String): Long? {
        val match = VERSION_REGEX.matchEntire(version.trim()) ?: return null
        val major = match.groupValues[1].toLong()
        if (major > 209L) return null
        val minor = match.groupValues[2].toLong()
        val patch = match.groupValues[3].toLong()
        val stageTag = match.groupValues[4]
        val serial = match.groupValues[5].toLongOrNull() ?: 0L
        if (stageTag.isNotEmpty() && serial <= 0L) return null
        val stage = when (stageTag) {
            "alpha" -> serial
            "beta" -> 100L + serial
            "rc" -> 200L + serial
            else -> 999L
        }
        return ((major * 100L + minor) * 100L + patch) * 1000L + stage
    }

    /**
     * 判断当前应用版本是否满足皮肤条目要求的最低版本；任一为空或无法解析时返回 `true` 以避免误拦截。
     */
    fun isAppVersionSupported(currentVersion: String?, minAppVersion: String?): Boolean {
        if (minAppVersion.isNullOrBlank() || currentVersion.isNullOrBlank()) return true
        val current = parseVersionWeight(currentVersion) ?: return true
        val required = parseVersionWeight(minAppVersion) ?: return true
        return current >= required
    }
}

/**
 * 皮肤清单白名单硬校验器（供内置皮肤与远程 ZIP 解压共用）。
 */
object SkinManifestValidator {
    private val LAYOUT_FEATURE = setOf("standard", "compact", "grid")
    private val LAYOUT_CHART_ART = setOf("covers", "record")
    private val LAYOUT_MOTION = setOf("still", "reveal")
    private val MATERIAL_TYPES = setOf("linearGradient", "radialGradient")
    private val MATERIAL_SLOTS = setOf("header", "miniPlayer", "player", "selected", "playButton")
    private val PALETTE_MODES = setOf("adaptive", "blended", "fixed")
    private val SCENE_HOME_PRESETS = setOf("none", "spring")
    private val SCENE_AMBIENT_OVERLAY_PRESETS = setOf("none", "snowfall", "petals", "stardust")
    private val SCENE_AMBIENT_TARGETS = setOf("minePinned", "playlistDetail")
    private val SCENE_PLAYER_PRESETS = setOf("none", "spring")
    private val SCENE_BACKDROP_MODES = setOf("legacy", "independent")
    private val SCENE_PLAYER_AMBIENT_PRESETS = setOf("wave", "warm_glow")
    private val SCENE_PLAYER_RING_PRESETS = setOf("interlace", "golden_pulse")
    private val SCENE_FAVORITE_BURSTS = setOf("none", "firework")

    /**
     * 校验 [manifest] 所有声明字段是否符合协议白名单与安全边界，失败返回 [Result.failure]。
     */
    fun validate(
        manifest: SkinManifest,
        expectedId: String? = null,
        expectedVersion: Int? = null
    ): Result<Unit> = runCatching {
        require(manifest.schemaVersion == SkinSchemaConstants.SCHEMA_VERSION) { "不支持的清单协议版本" }
        require(SkinSchemaConstants.SKIN_ID_REGEX.matches(manifest.id)) { "皮肤 ID 非法" }
        require(manifest.version >= 1) { "皮肤版本号必须为正整数" }
        if (expectedId != null) require(manifest.id == expectedId) { "清单 ID 与索引不一致" }
        if (expectedVersion != null) require(manifest.version == expectedVersion) { "清单版本与索引不一致" }

        for (palette in listOf(manifest.colors.light, manifest.colors.dark, manifest.colors.amoled)) {
            for ((role, color) in palette) {
                if (role in SkinSchemaConstants.COLOR_ROLES) {
                    require(SkinSchemaConstants.HEX_COLOR_REGEX.matches(color)) { "颜色格式非法: $role=$color" }
                }
            }
        }

        for ((slot, material) in manifest.materials) {
            if (slot !in MATERIAL_SLOTS) continue
            require(material.type in MATERIAL_TYPES) { "不支持的材质类型: ${material.type}" }
            require(material.angle.isFinite()) { "材质角度必须为有限数值" }
            require(material.colors.size in 2..6) { "材质色标数量须为 2..6" }
            require(material.colors.all { SkinSchemaConstants.HEX_COLOR_REGEX.matches(it) }) { "材质包含非法颜色" }
        }

        manifest.components.layout?.let { layout ->
            require(layout.feature in LAYOUT_FEATURE) { "非法的推荐布局预设: ${layout.feature}" }
            require(layout.chartArt in LAYOUT_CHART_ART) { "非法的榜单封面预设: ${layout.chartArt}" }
            require(layout.ornamentMotion in LAYOUT_MOTION) { "非法的装饰动效预设: ${layout.ornamentMotion}" }
        }

        manifest.components.scenes?.let { scenes ->
            validateScenes(scenes)
            scenes.validateLayers()
        }

        manifest.components.player?.let { player ->
            require(player.coverRatio.isFinite() && player.coverRatio in 0.55f..1.0f) {
                "coverRatio 越界: ${player.coverRatio}"
            }
            player.foreground?.let {
                require(SkinSchemaConstants.HEX_COLOR_REGEX.matches(it)) { "player.foreground 非法" }
            }
            player.accent?.let {
                require(SkinSchemaConstants.HEX_COLOR_REGEX.matches(it)) { "player.accent 非法" }
            }
        }

        validateComponentColors(
            "categorySelector",
            manifest.components.categorySelector,
            listOf("selectedText")
        )
        validateComponentColors(
            "miniPlayer",
            manifest.components.miniPlayer,
            listOf("borderColor", "progressColor", "foreground", "secondary")
        )
        validateComponentColors(
            "playButton",
            manifest.components.playButton,
            listOf("ringColor", "glowColor")
        )
        validateComponentColors(
            "lyrics",
            manifest.components.lyrics,
            listOf("activeColor", "inactiveColor")
        )
        validateComponentColors(
            "header",
            manifest.components.header,
            listOf("foreground", "glass", "outline")
        )
        validateComponentColors(
            "scene",
            manifest.components.scene,
            listOf("start", "end", "foreground", "highlight")
        )

        require(manifest.assets.values.distinct().size < SkinSchemaConstants.MAX_ZIP_ENTRIES) {
            "皮肤文件数超出上限"
        }
        for ((slot, path) in manifest.assets) {
            if (SkinSchemaConstants.acceptsAsset(slot)) {
                require(SkinSchemaConstants.ASSET_PATH_REGEX.matches(path)) { "非法的资源路径: $path" }
            }
        }

        manifest.playerPalette?.let { policy ->
            require(policy.mode in PALETTE_MODES) { "非法的 playerPalette 模式: ${policy.mode}" }
            policy.baseColor?.let {
                require(SkinSchemaConstants.OPAQUE_HEX_COLOR_REGEX.matches(it)) { "baseColor 须为 6 位不透明十六进制色" }
            }
            policy.accentColor?.let {
                require(SkinSchemaConstants.OPAQUE_HEX_COLOR_REGEX.matches(it)) { "accentColor 须为 6 位不透明十六进制色" }
            }
            if (policy.mode == "fixed" || policy.mode == "blended") {
                require(policy.baseColor != null) { "${policy.mode} 模式必须提供 baseColor" }
            }
            if (policy.mode == "blended" || policy.themeWeight != null) {
                val weight = policy.themeWeight ?: error("blended 模式必须提供 themeWeight")
                require(weight.mini.isFinite() && weight.mini in 0.0..1.0) { "themeWeight.mini 越界" }
                require(weight.fullscreen.isFinite() && weight.fullscreen in 0.0..1.0) { "themeWeight.fullscreen 越界" }
            }
        }
    }

    private fun validateScenes(scenes: SkinScenesPolicy) {
        val home = scenes.home
        require(home.preset in SCENE_HOME_PRESETS) { "非法的首页场景预设: ${home.preset}" }
        validateSkyStops("discoverSky", home.discoverSky)
        validateSkyStops("chartSky", home.chartSky)
        validateSkyStops("mineSky", home.mineSky)
        home.accentColor?.let {
            require(SkinSchemaConstants.HEX_COLOR_REGEX.matches(it)) { "home.accentColor 非法: $it" }
        }

        val ambient = scenes.ambientOverlay
        require(ambient.preset in SCENE_AMBIENT_OVERLAY_PRESETS) { "非法的氛围粒子预设: ${ambient.preset}" }
        ambient.color?.let {
            require(SkinSchemaConstants.HEX_COLOR_REGEX.matches(it)) { "ambientOverlay.color 非法: $it" }
        }
        require(ambient.targets.size <= 8) { "ambientOverlay.targets 数量超出上限" }
        for (target in ambient.targets) {
            require(target in SCENE_AMBIENT_TARGETS) { "非法的氛围粒子目标: $target" }
        }

        val player = scenes.player
        require(player.preset in SCENE_PLAYER_PRESETS) { "非法的播放器场景预设: ${player.preset}" }
        require(player.backdropMode in SCENE_BACKDROP_MODES) { "非法的播放器背景模式: ${player.backdropMode}" }
        require(player.ambientPreset in SCENE_PLAYER_AMBIENT_PRESETS) { "非法的播放器氛围预设: ${player.ambientPreset}" }
        require(player.ringPreset in SCENE_PLAYER_RING_PRESETS) { "非法的播放器光环预设: ${player.ringPreset}" }
        require(player.favoriteBurst in SCENE_FAVORITE_BURSTS) { "非法的收藏粒子预设: ${player.favoriteBurst}" }
        player.accentColor?.let {
            require(SkinSchemaConstants.HEX_COLOR_REGEX.matches(it)) { "player.accentColor 非法: $it" }
        }
    }

    private fun validateSkyStops(name: String, stops: List<String>) {
        if (stops.isEmpty()) return
        require(stops.size in 2..6) { "$name 色标数量须为 2..6" }
        require(stops.all { SkinSchemaConstants.HEX_COLOR_REGEX.matches(it) }) { "$name 包含非法颜色" }
    }

    private fun validateComponentColors(
        component: String,
        values: Map<String, String>,
        colorKeys: List<String>
    ) {
        for (key in colorKeys) {
            val raw = values[key] ?: continue
            require(SkinSchemaConstants.HEX_COLOR_REGEX.matches(raw)) {
                "组件颜色格式非法: $component.$key=$raw"
            }
        }
    }
}

/**
 * 皮肤静态图片头部魔数与 WebP 动图拦截器。
 */
object SkinImageHeaderValidator {
    private val PNG_MAGIC = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    /**
     * 校验 [headerBytes] 是否符合 [extension]（`png` / `webp`）对应的纯静态图片魔数。
     * 若为包含 `VP8X` Animation 标志（bit 1）的 WebP 动图则直接拒绝。
     */
    fun isValidStaticImage(headerBytes: ByteArray, extension: String): Boolean {
        return when (extension.lowercase()) {
            "png" -> headerBytes.size >= 8 && PNG_MAGIC.indices.all { headerBytes[it] == PNG_MAGIC[it] }
            "webp" -> {
                if (headerBytes.size < 16) return false
                val isRiff = headerBytes[0] == 'R'.code.toByte() &&
                    headerBytes[1] == 'I'.code.toByte() &&
                    headerBytes[2] == 'F'.code.toByte() &&
                    headerBytes[3] == 'F'.code.toByte()
                val isWebp = headerBytes[8] == 'W'.code.toByte() &&
                    headerBytes[9] == 'E'.code.toByte() &&
                    headerBytes[10] == 'B'.code.toByte() &&
                    headerBytes[11] == 'P'.code.toByte()
                if (!isRiff || !isWebp) return false
                val isVp8x = headerBytes[12] == 'V'.code.toByte() &&
                    headerBytes[13] == 'P'.code.toByte() &&
                    headerBytes[14] == '8'.code.toByte() &&
                    headerBytes[15] == 'X'.code.toByte()
                if (isVp8x) {
                    if (headerBytes.size < 21) return false
                    val flags = headerBytes[20].toInt() and 0xFF
                    if ((flags and 0x02) != 0) return false
                }
                true
            }
            else -> false
        }
    }
}
