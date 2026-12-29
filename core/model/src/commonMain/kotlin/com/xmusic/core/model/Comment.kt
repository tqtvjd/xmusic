package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * 评论列表排序维度。
 */
@Serializable
enum class CommentSort {
    HOT,
    NEW
}

/**
 * 单条公开评论领域模型（UI 与上游平台接口之间的唯一解耦契约）。
 */
@Serializable
data class CommentItem(
    val id: String,
    val userName: String,
    val avatarUrl: String? = null,
    val content: String,
    val timeText: String = "",
    val location: String? = null,
    val likedCount: Int? = null,
    val replyToUser: String? = null,
    val images: List<String> = emptyList(),
    val replies: List<CommentItem> = emptyList(),
    val replyTotalCount: Int = 0,
    val replyTargetId: String? = null
)

/**
 * 标准化评论分页结果，通过不透明的 [nextCursor] 统一兼容页码与游标分页。
 */
@Serializable
data class CommentPage(
    val platform: MusicPlatform,
    val sort: CommentSort,
    val items: List<CommentItem>,
    val totalCount: Int? = null,
    val nextCursor: String? = null,
    val hasMore: Boolean = false
)
