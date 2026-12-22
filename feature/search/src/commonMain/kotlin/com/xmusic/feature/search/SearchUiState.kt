package com.xmusic.feature.search

import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SearchHotKeyword
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.Track

/**
 * 搜索结果分类。
 */
enum class SearchCategory(val label: String) {
    SONG("歌曲"),
    PLAYLIST("歌单")
}

/**
 * 音乐搜索页面不可变 UI 状态。
 */
data class SearchUiState(
    /** 只在提交新查询时改变，分类切换、重试和返回时保留各自列表位置。 */
    val submissionId: Long = 0L,
    val keyword: String = "",
    /** 选中搜索平台；`null` 表示“聚合搜索”全平台并发查找。 */
    val selectedPlatform: MusicPlatform? = null,
    val availablePlatforms: List<MusicPlatform> = listOf(MusicPlatform.KW, MusicPlatform.WY),
    val selectedCategory: SearchCategory = SearchCategory.SONG,
    val tracks: List<Track> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val currentPage: Int = 1,
    val errorMessage: String? = null,
    val hasSearched: Boolean = false,
    val keywordError: String? = null,
    val loadMoreError: String? = null,
    val hasLoadedSongs: Boolean = false,
    val playlists: List<SongListItem> = emptyList(),
    val isPlaylistLoading: Boolean = false,
    val isPlaylistLoadingMore: Boolean = false,
    val playlistHasMore: Boolean = false,
    val playlistCurrentPage: Int = 1,
    val playlistErrorMessage: String? = null,
    val playlistLoadMoreError: String? = null,
    val hasLoadedPlaylists: Boolean = false,
    val history: List<SearchHistoryEntry> = emptyList(),
    val showHistory: Boolean = true,
    val hotKeywords: List<SearchHotKeyword> = emptyList(),
    val isHotKeywordsLoading: Boolean = false,
    val suggestions: List<String> = emptyList(),
    val isSuggestionsLoading: Boolean = false
) {
    /** 当前是否处于聚合搜索模式。 */
    val isAggregateSearch: Boolean get() = selectedPlatform == null

    /** 当前选中分类是否处于首屏加载中。 */
    val activeIsLoading: Boolean
        get() = when (selectedCategory) {
            SearchCategory.SONG -> isLoading
            SearchCategory.PLAYLIST -> isPlaylistLoading
        }

    /** 当前选中分类是否处于自动加载下一页中。 */
    val activeIsLoadingMore: Boolean
        get() = when (selectedCategory) {
            SearchCategory.SONG -> isLoadingMore
            SearchCategory.PLAYLIST -> isPlaylistLoadingMore
        }

    /** 当前选中分类是否还有下一页。 */
    val activeHasMore: Boolean
        get() = when (selectedCategory) {
            SearchCategory.SONG -> hasMore
            SearchCategory.PLAYLIST -> playlistHasMore
        }

    /** 当前选中分类首屏错误信息。 */
    val activeErrorMessage: String?
        get() = when (selectedCategory) {
            SearchCategory.SONG -> errorMessage
            SearchCategory.PLAYLIST -> playlistErrorMessage
        }

    /** 当前选中分类加载更多错误信息。 */
    val activeLoadMoreError: String?
        get() = when (selectedCategory) {
            SearchCategory.SONG -> loadMoreError
            SearchCategory.PLAYLIST -> playlistLoadMoreError
        }
}
