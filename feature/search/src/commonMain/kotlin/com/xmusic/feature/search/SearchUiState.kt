package com.xmusic.feature.search

import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track

/**
 * 音乐搜索页面不可变 UI 状态。
 */
data class SearchUiState(
    val keyword: String = "",
    /** 选中搜索平台；`null` 表示“聚合搜索”全平台并发查找。 */
    val selectedPlatform: MusicPlatform? = null,
    val availablePlatforms: List<MusicPlatform> = listOf(MusicPlatform.KW, MusicPlatform.WY),
    val tracks: List<Track> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val currentPage: Int = 1,
    val errorMessage: String? = null,
    val hasSearched: Boolean = false,
    val keywordError: String? = null,
    val loadMoreError: String? = null,
    val history: List<SearchHistoryEntry> = emptyList(),
    val showHistory: Boolean = true
) {
    /** 当前是否处于聚合搜索模式。 */
    val isAggregateSearch: Boolean get() = selectedPlatform == null
}
