package com.xmusic.core.model

import kotlinx.serialization.Serializable

/**
 * 歌单排序方式。
 */
@Serializable
enum class SongListSort(val id: String, val displayName: String) {
    HOT("hot", "最热"),
    NEW("new", "最新")
}

/**
 * 歌单摘要模型。
 */
@Serializable
data class SongListItem(
    val id: String,
    val name: String,
    val coverUrl: String? = null,
    val author: String = "",
    val playCount: Long = 0L,
    val trackCount: Int = 0,
    val description: String = "",
    val platform: MusicPlatform
)

/**
 * 歌单广场分页结果。
 */
@Serializable
data class SongListPage(
    val items: List<SongListItem>,
    val total: Int,
    val page: Int,
    val pageSize: Int,
    val hasMore: Boolean
)

/**
 * 歌单详情结果。
 */
@Serializable
data class SongListDetail(
    val info: SongListItem,
    val tracks: List<Track>,
    val total: Int,
    val page: Int,
    val pageSize: Int,
    val hasMore: Boolean
)

/**
 * 排行榜条目模型。
 */
@Serializable
data class LeaderboardItem(
    val id: String,
    val bangId: String,
    val name: String,
    val platform: MusicPlatform,
    val updateFrequency: String = ""
)

/**
 * 歌单动态排序选项。
 */
@Serializable
data class SongListSortOption(
    val id: String,
    val name: String
)

/**
 * 歌单分类筛选标签。
 */
@Serializable
data class SongListTag(
    val id: String,
    val name: String
)

/**
 * 歌单分类标签分组（如语种、风格、场景等）。
 */
@Serializable
data class SongListTagGroup(
    val name: String,
    val tags: List<SongListTag>
)

/**
 * 平台歌单分类筛选集合。
 */
@Serializable
data class SongListTags(
    val hotTags: List<SongListTag> = emptyList(),
    val groups: List<SongListTagGroup> = emptyList()
)
