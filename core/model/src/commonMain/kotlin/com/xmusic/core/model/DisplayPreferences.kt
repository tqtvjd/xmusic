package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * 主流主题色预设（动态取色关闭或低版本系统回退使用）。
 */
@Serializable
enum class ThemePreset(val displayName: String) {
    CORAL("珊瑚红"),
    BLUE("碧空蓝"),
    EMERALD("翡翠绿"),
    VIOLET("星云紫"),
    AMBER("琥珀橙"),
    MONOCHROME("极简墨")
}

/**
 * 外观模式：跟随系统、浅色、深色与 OLED 纯黑。
 */
@Serializable
enum class ThemeMode(val displayName: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色"),
    AMOLED("纯黑")
}

/**
 * 歌词字号档位。
 */
@Serializable
enum class LyricFontSize(val displayName: String) {
    SMALL("小"),
    NORMAL("标准"),
    LARGE("大")
}

/**
 * 歌词正文对齐方式。
 */
@Serializable
enum class LyricTextAlign(val displayName: String) {
    LEFT("左对齐"),
    CENTER("居中"),
    RIGHT("右对齐")
}

/** 封面动效互相独立，关闭双线时仍保留配色选择。 */
@Serializable
data class CoverEffects(
    val ring: Boolean = false,
    val ambient: Boolean = true,
    val colorful: Boolean = true
)

/** 用户外观与显示偏好设置。 */
@Serializable
data class DisplayPreferences(
    val playlistColumns: Int = 3,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val themePreset: ThemePreset = ThemePreset.CORAL,
    val dynamicColorEnabled: Boolean = true,
    val compactNavigationBar: Boolean = false,
    val showOriginalPlatformName: Boolean = false,
    val lastSongListPlatform: MusicPlatform = MusicPlatform.KG,
    val lastLeaderboardPlatform: MusicPlatform = MusicPlatform.KG,
    val lastSearchPlatform: MusicPlatform? = null,
    val lyricTextAlign: LyricTextAlign = LyricTextAlign.LEFT,
    val lyricFontSize: LyricFontSize = LyricFontSize.NORMAL,
    val showLyricTranslation: Boolean = true,
    val coverEffects: CoverEffects = CoverEffects()
) {
    /**
     * 规范化字段边界，确保歌单列数始终在 2..4 之间。
     */
    fun normalized(): DisplayPreferences {
        return copy(playlistColumns = playlistColumns.coerceIn(2, 4))
    }
}
