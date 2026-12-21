package com.xmusic.core.model

import kotlinx.serialization.Serializable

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
