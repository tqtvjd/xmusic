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
 * 播放与缓存偏好设置。
 */
@Serializable
data class PlaybackPreferences(
    /** 下次打开 App 时是否自动从上次断点继续播放 */
    val autoPlayOnLaunch: Boolean = false,
    /** 本地音频最大缓存字节数（0 表示关闭缓存，-1 表示不限，默认 512MB） */
    val maxCacheSizeBytes: Long = DEFAULT_MAX_CACHE_BYTES,
    /** 自动换源播放：解析失败或仅 30 秒试听时，自动匹配其他平台同曲播放 */
    val autoSwitchSource: Boolean = true,
    /** 智能跳过：实际音频时长与标称时长相差超过 30 秒且换源失败时自动跳过 */
    val smartSkipDurationMismatch: Boolean = false,
    /** 允许在设备与音频格式兼容时优先使用省电播放。 */
    val audioOffload: Boolean = false
) {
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
