package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * 缓存上限档位描述。
 */
data class CacheSizeOption(
    val bytes: Long,
    val label: String
)

/**
 * 自动换源策略。
 */
@Serializable
enum class AutoSwitchSourceMode(
    val displayName: String,
    val description: String
) {
    /** 能播优先（默认）：优先保证完整播放，允许就近回退其他音质并并行查找同曲音源。 */
    PLAYABLE_FIRST(
        displayName = "能播优先",
        description = "优先保证完整播放，不可用或仅试听时自动尝试其他音质与音源"
    ),

    /** 音质优先：优先在各平台查找当前偏好音质，均不可用时再回退其他音质。 */
    QUALITY_FIRST(
        displayName = "音质优先",
        description = "优先在各平台查找当前偏好音质，均不可用时再回退其他音质"
    ),

    /** 禁止换源：仅在原平台解析播放，不自动切换到其他平台音源。 */
    DISABLED(
        displayName = "禁止换源",
        description = "仅在原平台解析播放，不自动切换到其他平台音源"
    )
}

/**
 * 均衡器预设方案（5 段中心频率：60Hz / 230Hz / 910Hz / 3.6kHz / 14kHz）。
 */
@Serializable
enum class EqualizerPreset(
    val displayName: String,
    val defaultBandsDb: List<Float>
) {
    POP("流行", listOf(2.0f, 1.0f, 0.0f, 1.5f, 2.5f)),
    ROCK("摇滚", listOf(4.5f, 2.0f, -1.0f, 2.5f, 4.0f)),
    CLASSICAL("古典", listOf(3.0f, 1.5f, 0.0f, 2.0f, 3.5f)),
    JAZZ("爵士", listOf(2.5f, 1.0f, 1.5f, 1.0f, 2.0f)),
    VOCAL("人声", listOf(-1.5f, 1.0f, 4.0f, 2.5f, 0.5f)),
    BASS("重低音", listOf(6.0f, 4.0f, 0.0f, 0.0f, 0.5f)),
    ELECTRONIC("电子", listOf(5.0f, 2.5f, -1.5f, 2.0f, 4.5f)),
    CUSTOM("自定义", listOf(0.0f, 0.0f, 0.0f, 0.0f, 0.0f))
}

/**
 * 响度均衡强度档位（单位：毫贝 mB，100 mB = 1 dB）。
 */
@Serializable
enum class LoudnessLevel(
    val displayName: String,
    val badge: String,
    val gainMillibels: Int
) {
    LIGHT("轻度", "+2 dB", 200),
    STANDARD("标准", "+4 dB", 400),
    STRONG("强力", "+6 dB", 600)
}

/**
 * 播放音效与听感增强偏好（均衡器 / 响度均衡 / 切歌渐入渐出）。
 */
@Serializable
data class AudioEffectPreferences(
    val equalizerEnabled: Boolean = false,
    val preset: EqualizerPreset = EqualizerPreset.POP,
    val bandLevelsDb: List<Float> = EqualizerPreset.POP.defaultBandsDb,
    val loudnessEnabled: Boolean = false,
    val loudnessLevel: LoudnessLevel = LoudnessLevel.STANDARD,
    val crossfadeSeconds: Int = 0
) {
    /** 任一音效或切歌过渡已开启。 */
    val isAnyEnabled: Boolean
        get() = equalizerEnabled || loudnessEnabled || normalizedCrossfadeSeconds > 0

    /** 开启均衡器或响度均衡时需要走常规软件音频通路（暂停硬件 Audio Offload）。 */
    val requiresSoftwareAudioPath: Boolean
        get() = equalizerEnabled || loudnessEnabled

    /** 归整后的切歌渐入渐出秒数（仅允许 0 / 2 / 4 / 6）。 */
    val normalizedCrossfadeSeconds: Int
        get() = when {
            crossfadeSeconds <= 0 -> 0
            crossfadeSeconds <= 2 -> 2
            crossfadeSeconds <= 4 -> 4
            else -> 6
        }

    /** 始终返回长度为 5 且各频段钳制在 [-12, +12] dB 的有效增益列表。 */
    fun normalizedBandLevelsDb(): List<Float> {
        val fallback = preset.defaultBandsDb
        return List(BAND_COUNT) { index ->
            val raw = bandLevelsDb.getOrElse(index) { fallback.getOrElse(index) { 0f } }
            val safe = if (raw.isFinite()) raw else 0f
            safe.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
        }
    }

    /** 设置页副标题摘要文案。 */
    fun summaryText(): String {
        val parts = buildList {
            if (equalizerEnabled) add("均衡器 · ${preset.displayName}")
            if (loudnessEnabled) add("响度 ${loudnessLevel.badge}")
            if (normalizedCrossfadeSeconds > 0) add("渐入渐出 ${normalizedCrossfadeSeconds}s")
        }
        return if (parts.isEmpty()) "均衡器、响度均衡与切歌渐入渐出" else parts.joinToString(" · ")
    }

    companion object {
        const val BAND_COUNT: Int = 5
        const val MIN_GAIN_DB: Float = -12f
        const val MAX_GAIN_DB: Float = 12f
        val BAND_LABELS: List<String> = listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz")
        val BAND_CENTER_FREQUENCIES_HZ: List<Int> = listOf(60, 230, 910, 3600, 14000)
        val CROSSFADE_OPTIONS: List<Pair<Int, String>> = listOf(
            0 to "直接切换",
            2 to "轻柔衔接",
            4 to "平滑过渡",
            6 to "舒缓渐变"
        )
    }
}

/**
 * 蜂窝移动网络下的独立播放音质策略（仅在移动流量环境生效，Wi-Fi 下仍使用偏好音质）。
 */
@Serializable
enum class MobileNetworkQuality(
    val displayName: String,
    val description: String,
    val badge: String,
    val quality: AudioQuality?
) {
    FOLLOW_PREFERRED(
        displayName = "跟随偏好音质",
        description = "与 Wi-Fi 下偏好音质保持一致",
        badge = "默认",
        quality = null
    ),
    STANDARD_128K(
        displayName = "标准音质 128k",
        description = "省流量，弱网与通勤场景最流畅",
        badge = "128k",
        quality = AudioQuality.STANDARD_128K
    ),
    HIGH_320K(
        displayName = "高品音质 320k",
        description = "兼顾听感与移动流量消耗",
        badge = "HQ",
        quality = AudioQuality.HIGH_320K
    ),
    FLAC(
        displayName = "无损音质 FLAC",
        description = "单曲约 30-50MB，仅在流量充足时建议开启",
        badge = "SQ",
        quality = AudioQuality.FLAC
    );

    /** 根据当前是否处于计费蜂窝网络，计算本次解析实际采用的请求音质。 */
    fun resolveFor(preferredQuality: AudioQuality, isCellularMetered: Boolean): AudioQuality {
        if (!isCellularMetered) return preferredQuality
        return quality ?: preferredQuality
    }

    /** 设置页副标题摘要文案。 */
    fun summaryText(preferredQuality: AudioQuality): String = when (this) {
        FOLLOW_PREFERRED -> "跟随偏好音质（当前：${preferredQuality.displayName}）"
        else -> "使用流量时：$displayName"
    }
}

/**
 * 播放与缓存偏好设置。
 */
@Serializable
data class PlaybackPreferences(
    /** 下次打开 App 时是否自动从上次断点继续播放 */
    val autoPlayOnLaunch: Boolean = false,
    /** 本地音频最大缓存字节数（0 表示关闭缓存，-1 表示不限，默认 512MB） */
    val maxCacheSizeBytes: Long = DEFAULT_MAX_CACHE_BYTES,
    /** 自动换源开关兼容字段：旧版持久化与仅读写布尔开关的调用方沿用此值 */
    val autoSwitchSource: Boolean = true,
    /** 自动换源策略；为空时按旧字段 autoSwitchSource 映射（true -> 能播优先，false -> 禁止换源） */
    val autoSwitchSourceMode: AutoSwitchSourceMode? = null,
    /** 智能跳过：实际音频时长与标称时长相差超过 30 秒且换源失败时自动跳过 */
    val smartSkipDurationMismatch: Boolean = false,
    /** 允许在设备与音频格式兼容时优先使用省电播放。 */
    val audioOffload: Boolean = false,
    /** 播放音效与听感增强偏好（均衡器 / 响度均衡 / 切歌渐入渐出）。 */
    val audioEffects: AudioEffectPreferences = AudioEffectPreferences(),
    /** 蜂窝移动网络下的独立播放音质策略（默认跟随偏好音质，向后兼容历史备份）。 */
    val mobileNetworkQuality: MobileNetworkQuality = MobileNetworkQuality.FOLLOW_PREFERRED
) {
    /** 当前生效的自动换源策略（兼容未写入新字段的旧配置）。 */
    val effectiveAutoSwitchSourceMode: AutoSwitchSourceMode
        get() = autoSwitchSourceMode ?: if (autoSwitchSource) {
            AutoSwitchSourceMode.PLAYABLE_FIRST
        } else {
            AutoSwitchSourceMode.DISABLED
        }

    companion object {
        const val CACHE_DISABLED: Long = 0L
        const val CACHE_UNLIMITED: Long = -1L
        const val DEFAULT_MAX_CACHE_BYTES: Long = 512L * 1024L * 1024L

        val CACHE_SIZE_OPTIONS: List<CacheSizeOption> = listOf(
            CacheSizeOption(CACHE_DISABLED, "关闭"),
            CacheSizeOption(256L * 1024L * 1024L, "256 MB"),
            CacheSizeOption(512L * 1024L * 1024L, "512 MB"),
            CacheSizeOption(1024L * 1024L * 1024L, "1 GB"),
            CacheSizeOption(2L * 1024L * 1024L * 1024L, "2 GB"),
            CacheSizeOption(CACHE_UNLIMITED, "不限")
        )

        fun formatCacheLimit(bytes: Long): String {
            return when {
                bytes == CACHE_DISABLED -> "已关闭"
                bytes < 0L -> "不限"
                bytes >= 1024L * 1024L * 1024L -> {
                    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
                    if (gb % 1.0 == 0.0) "${gb.toInt()} GB" else "${(gb * 10).toInt() / 10.0} GB"
                }
                else -> "${(bytes / (1024L * 1024L)).coerceAtLeast(1L)} MB"
            }
        }
    }
}

/**
 * 播放进度与队列快照，用于杀掉应用后冷启动恢复。
 */
@Serializable
data class PlaybackSnapshot(
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val positionMs: Long = 0L,
    val playbackMode: PlaybackMode = PlaybackMode.REPEAT_ALL,
    val preferredQuality: AudioQuality = AudioQuality.STANDARD_128K,
    val savedAtEpochMs: Long = 0L,
    /** 旧快照按原始条目顺序生成标识，重复歌曲的标识也各自独立。 */
    val entryIds: List<Long> = queue.indices.map { it.toLong() + 1 },
    val playedEntryIds: List<Long> = emptyList(),
    /** 保留末尾画面，下一次显式播放从零开始。旧快照按普通暂停处理。 */
    val ended: Boolean = false
)
