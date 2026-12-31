package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * 支持的音乐平台枚举（与 LX 自定义源平台标识对齐）。
 */
@Serializable
enum class MusicPlatform(
    val id: String,
    val aliasName: String,
    val originalName: String,
    val shortAliasName: String,
    val shortOriginalName: String,
    val compactAliasChar: String,
    val compactOriginalChar: String
) {
    KW("kw", "小蜗音乐", "酷我音乐", "小蜗", "酷我", "蜗", "我"),
    WY("wy", "小云音乐", "网易云音乐", "小云", "网易", "云", "网"),
    TX("tx", "小企音乐", "QQ音乐", "小企", "QQ", "企", "Q"),
    KG("kg", "小枸音乐", "酷狗音乐", "小枸", "酷狗", "枸", "狗"),
    MG("mg", "小咪音乐", "咪咕音乐", "小咪", "咪咕", "咪", "咪"),
    QS("qs", "小汽音乐", "汽水音乐", "小汽", "汽水", "汽", "汽"),
    LOCAL("local", "本地", "本地", "本地", "本地", "本", "本");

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

    /**
     * 根据用户设置返回 2 字紧凑简称（如「小蜗」/「酷我」）。
     */
    fun resolveShortName(showOriginal: Boolean): String {
        return if (showOriginal) shortOriginalName else shortAliasName
    }

    /**
     * 根据用户设置返回单字紧凑标识（如「蜗」/「我」）。
     */
    fun resolveCompactChar(showOriginal: Boolean): String {
        return if (showOriginal) compactOriginalChar else compactAliasChar
    }

    companion object {
        /** 平台清单未就绪时的默认顺序，正常展示以已注册的数据源为准。 */
        val defaultDiscoverPlatforms = listOf(WY, KW)
        val defaultSearchPlatforms = listOf(KW, WY)
        val defaultDiscoverPlatform: MusicPlatform get() = defaultDiscoverPlatforms.first()

        /**
         * 根据平台标识（忽略大小写）查找对应的枚举值。
         */
        fun fromId(id: String): MusicPlatform? {
            val normalized = id.trim().lowercase()
            return entries.firstOrNull { it.id == normalized }
        }
    }
}
