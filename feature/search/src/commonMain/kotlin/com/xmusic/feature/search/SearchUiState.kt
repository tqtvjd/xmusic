package com.xmusic.feature.search

import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track

/**
 * 音乐搜索页面不可变 UI 状态。
 */
data class SearchUiState(
    val keyword: String = "",
    val selectedPlatform: MusicPlatform = MusicPlatform.KW,
    val availablePlatforms: List<MusicPlatform> = listOf(MusicPlatform.KW, MusicPlatform.WY),
    val tracks: List<Track> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val currentPage: Int = 1,
    val errorMessage: String? = null,
    val hasSearched: Boolean = false
)
