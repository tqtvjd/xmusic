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

/**
 * 迷你播放器背景材质档位（全皮肤与默认主题通用）。
 */
@Serializable
enum class MiniPlayerTexture(val displayName: String) {
    PLAIN("原版纯色"),
    VINYL("黑胶流光"),
    WAVE("流动声波")
}

/** 封面动效互相独立，关闭双线时仍保留配色选择。 */
@Serializable
data class CoverEffects(
    val ring: Boolean = false,
    val ambient: Boolean = true,
    val colorful: Boolean = true
)

/**
 * 桌面悬浮歌词显示与交互偏好设置。
 */
@Serializable
data class DesktopLyricPreferences(
    val enabled: Boolean = false,
    val locked: Boolean = false,
    val yFraction: Float = DEFAULT_Y_FRACTION,
    val fontSizeSp: Int = DEFAULT_FONT_SIZE_SP,
    val highlightColorArgb: Long = DEFAULT_HIGHLIGHT_COLOR_ARGB,
    val doubleLine: Boolean = true,
    val showTranslation: Boolean = true,
    val switchAnimation: Boolean = true,
    val followCover: Boolean = false
) {
    fun effectiveHighlight(coverAccent: Long?): Long =
        if (followCover && coverAccent != null) coverAccent else highlightColorArgb

    fun normalized(): DesktopLyricPreferences = copy(
        yFraction = yFraction.coerceIn(MIN_Y_FRACTION, MAX_Y_FRACTION),
        fontSizeSp = fontSizeSp.coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP)
    )

    companion object {
        const val DEFAULT_Y_FRACTION: Float = 0.56f
        const val MIN_Y_FRACTION: Float = 0.05f
        const val MAX_Y_FRACTION: Float = 0.92f
        const val DEFAULT_FONT_SIZE_SP: Int = 18
        const val MIN_FONT_SIZE_SP: Int = 14
        const val MAX_FONT_SIZE_SP: Int = 28
        const val FONT_SIZE_STEP_SP: Int = 2

        /** 预设 5 色（红 / 蓝 / 绿 / 琥珀金 / 紫），均带深色描边保障浅深壁纸可读性。 */
        const val COLOR_CORAL_ARGB: Long = 0xFFFF5A5FL
        const val COLOR_SKY_ARGB: Long = 0xFF4FC3F7L
        const val COLOR_MINT_ARGB: Long = 0xFF5CE08AL
        const val COLOR_AMBER_ARGB: Long = 0xFFF5B73BL
        const val COLOR_VIOLET_ARGB: Long = 0xFFBA68C8L

        const val DEFAULT_HIGHLIGHT_COLOR_ARGB: Long = COLOR_AMBER_ARGB
    }
}

/** 用户外观与显示偏好设置。 */
@Serializable
data class DisplayPreferences(
    val playlistColumns: Int = 3,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val themePreset: ThemePreset = ThemePreset.CORAL,
    val dynamicColorEnabled: Boolean = true,
    val compactNavigationBar: Boolean = false,
    val showOriginalPlatformName: Boolean = false,
    val showCommentEntry: Boolean = true,
    val lastSongListPlatform: MusicPlatform = MusicPlatform.KG,
    val lastLeaderboardPlatform: MusicPlatform = MusicPlatform.KG,
    val lastSearchPlatform: MusicPlatform? = null,
    val lyricTextAlign: LyricTextAlign = LyricTextAlign.LEFT,
    val lyricFontSize: LyricFontSize = LyricFontSize.NORMAL,
    val showLyricTranslation: Boolean = true,
    val showLyricRomaji: Boolean = false,
    val bluetoothLyricEnabled: Boolean = false,
    val coverEffects: CoverEffects = CoverEffects(),
    val miniPlayerTexture: MiniPlayerTexture = MiniPlayerTexture.PLAIN,
    val miniFloatingNotes: Boolean = false,
    val desktopLyric: DesktopLyricPreferences = DesktopLyricPreferences(),
    val favoriteSortBy: FavoriteSortBy = FavoriteSortBy.MANUAL,
    val favoriteSortOrder: FavoriteSortOrder = FavoriteSortOrder.ASC,
    // 单独记录皮肤，退出皮肤时恢复原有的动态取色和预设。
    val skinId: String = "default"
) {
    /**
     * 规范化字段边界，确保歌单列数与桌面歌词参数始终在合法区间内。
     */
    fun normalized(): DisplayPreferences {
        return copy(
            playlistColumns = playlistColumns.coerceIn(2, 4),
            desktopLyric = desktopLyric.normalized(),
            favoriteSortOrder = if (favoriteSortBy == FavoriteSortBy.MANUAL) {
                FavoriteSortOrder.ASC
            } else {
                favoriteSortOrder
            }
        )
    }
}
