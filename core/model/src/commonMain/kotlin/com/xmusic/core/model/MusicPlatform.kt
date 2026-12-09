package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * 支持的音乐平台枚举（与 LX 自定义源平台标识对齐）。
 */
@Serializable
enum class MusicPlatform(val id: String, val displayName: String) {
    KW("kw", "酷我音乐"),
    WY("wy", "网易云音乐"),
    TX("tx", "QQ音乐"),
    KG("kg", "酷狗音乐"),
    MG("mg", "咪咕音乐"),
    QS("qs", "汽水音乐"),
    LOCAL("local", "本地");

    companion object {
        /**
         * 根据平台标识（忽略大小写）查找对应的枚举值。
         */
        fun fromId(id: String): MusicPlatform? {
            val normalized = id.trim().lowercase()
            return entries.firstOrNull { it.id == normalized }
        }
    }
}
