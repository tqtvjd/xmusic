package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * 支持的音乐平台枚举（与 LX 自定义源平台标识对齐）。
 */
@Serializable
enum class MusicPlatform(
    val id: String,
    val aliasName: String,
    val originalName: String
) {
    KW("kw", "小蜗音乐", "酷我音乐"),
    WY("wy", "小云音乐", "网易云音乐"),
    TX("tx", "小企音乐", "QQ音乐"),
    KG("kg", "小枸音乐", "酷狗音乐"),
    MG("mg", "小咪音乐", "咪咕音乐"),
    QS("qs", "小汽音乐", "汽水音乐"),
    LOCAL("local", "本地", "本地");

    /**
     * 默认外显名称（自定义别名）。
     */
    val displayName: String
        get() = aliasName

    /**
     * 根据用户设置返回平台名称。
     */
    fun resolveDisplayName(showOriginal: Boolean): String {
        return if (showOriginal) originalName else aliasName
    }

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
