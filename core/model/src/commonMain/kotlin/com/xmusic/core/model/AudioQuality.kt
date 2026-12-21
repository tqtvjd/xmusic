package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * 音频音质枚举（映射 LX 自定义源协议中的音质 key）。
 */
@Serializable
enum class AudioQuality(val lxKey: String, val displayName: String) {
    STANDARD_128K("128k", "标准 128k"),
    HIGH_320K("320k", "高品 320k"),
    FLAC("flac", "无损 FLAC"),
    FLAC_24BIT("flac24bit", "Hi-Res 24bit");

    /**
     * 生成以当前偏好音质为起点的双向就近回退顺序：先向下就近降级，全部不可用后再向上就近补位。
     */
    fun fallbackOrder(): List<AudioQuality> = when (this) {
        FLAC_24BIT -> listOf(FLAC_24BIT, FLAC, HIGH_320K, STANDARD_128K)
        FLAC -> listOf(FLAC, HIGH_320K, STANDARD_128K, FLAC_24BIT)
        HIGH_320K -> listOf(HIGH_320K, STANDARD_128K, FLAC, FLAC_24BIT)
        STANDARD_128K -> listOf(STANDARD_128K, HIGH_320K, FLAC, FLAC_24BIT)
    }

    companion object {
        /**
         * 根据 LX 协议中的音质 key（忽略大小写）查找对应的音质枚举。
         */
        fun fromLxKey(key: String): AudioQuality? {
            val normalized = key.trim().lowercase()
            return entries.firstOrNull { it.lxKey == normalized }
        }
    }
}
