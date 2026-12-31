package com.xmusic.feature.discover

import com.xmusic.core.model.LeaderboardItem
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.SongListSort
import com.xmusic.core.model.SongListSortOption
import com.xmusic.core.model.SongListTag
import com.xmusic.core.model.SongListTags
import com.xmusic.core.model.Track

/**
 * 歌单广场不可变 UI 状态。
 */
data class SongListUiState(
    val selectedPlatform: MusicPlatform = MusicPlatform.defaultDiscoverPlatform,
    val availablePlatforms: List<MusicPlatform> = MusicPlatform.defaultDiscoverPlatforms,
    val sort: SongListSort = SongListSort.HOT,
    val availableSorts: List<SongListSortOption> = listOf(
        SongListSortOption("hot", "最热"),
        SongListSortOption("new", "最新")
    ),
    val selectedSortId: String = "hot",
    val tags: SongListTags = SongListTags(),
    val selectedTag: SongListTag? = null,
    val items: List<SongListItem> = emptyList(),
    val isLoading: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val currentPage: Int = 1,
    val errorMessage: String? = null,
    val loadMoreError: String? = null
)

/**
 * 歌单详情页不可变 UI 状态。
 */
data class SongListDetailUiState(
    val songList: SongListItem? = null,
    val tracks: List<Track> = emptyList(),
    val isLoading: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val errorMessage: String? = null
)

/**
 * 排行榜页面不可变 UI 状态。
 */
data class LeaderboardUiState(
    val selectedPlatform: MusicPlatform = MusicPlatform.defaultDiscoverPlatform,
    val availablePlatforms: List<MusicPlatform> = MusicPlatform.defaultDiscoverPlatforms,
    val boards: List<LeaderboardItem> = emptyList(),
    val selectedBoardId: String? = null,
    val tracks: List<Track> = emptyList(),
    val isLoading: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val errorMessage: String? = null
)

/**
 * 格式化播放量（如 125000 -> "12.5万"）。
 */
fun formatPlayCount(count: Long): String {
    if (count <= 0L) return ""
    return when {
        count >= 100_000_000L -> "${(count / 10_000_000L) / 10.0}亿"
        count >= 10_000L -> "${(count / 1_000L) / 10.0}万"
        else -> count.toString()
    }
}
