package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * 收藏分组多维度排序字段。
 */
@Serializable
enum class FavoriteSortBy(
    val displayName: String,
    val shortLabel: String,
    val description: String
) {
    MANUAL("手动排序", "手动", "按自定义整理顺序排列"),
    TITLE("按歌曲名称", "歌名", "按歌名拼音 / 字母顺序排列"),
    ARTIST("按歌手名称", "歌手", "按歌手名拼音 / 字母顺序排列"),
    ALBUM("按专辑名称", "专辑", "按专辑名拼音 / 字母顺序排列");

    /** 返回包含升降序信息的完整可读标签。 */
    fun fullLabel(order: FavoriteSortOrder): String = when (this) {
        MANUAL -> displayName
        else -> "$displayName（${order.displayName}）"
    }
}

/**
 * 收藏分组排序方向。
 */
@Serializable
enum class FavoriteSortOrder(val displayName: String) {
    ASC("升序"),
    DESC("降序");

    fun toggled(): FavoriteSortOrder = if (this == ASC) DESC else ASC
}

/**
 * 自定义收藏分组模型。
 */
@Serializable
data class FavoriteCategory(
    val id: String,
    val name: String,
    val tracks: List<Track> = emptyList(),
    val isDefault: Boolean = false,
    val createdAtEpochMs: Long = 0L,
    // 旧版未记录来源，新版显式区分洛雪试听列表和普通同名歌单。
    val lxTrialList: Boolean? = null
) {
    val isLxTrialList: Boolean
        get() = lxTrialList ?: (name == LX_TRIAL_NAME && legacyImportId.matches(id))

    companion object {
        const val DEFAULT_ID = "default"
        const val LX_TRIAL_NAME = "试听列表 (LX)"
        private val legacyImportId = Regex("cat_[0-9]+_[0-9]+_[0-9]+")
        const val DEFAULT_NAME = "默认收藏"
    }
}
