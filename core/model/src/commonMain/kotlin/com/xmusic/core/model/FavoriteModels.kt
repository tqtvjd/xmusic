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
    val createdAtEpochMs: Long = 0L
) {
    companion object {
        const val DEFAULT_ID = "default"
        const val DEFAULT_NAME = "默认收藏"
    }
}
