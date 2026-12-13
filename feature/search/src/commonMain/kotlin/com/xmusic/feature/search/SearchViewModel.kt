package com.xmusic.feature.search

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.source.MusicSourceRepository
import com.xmusic.core.source.SearchResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 搜索页面 ViewModel，负责关键词搜索、平台切换、分页加载与点击播放。
 */
class SearchViewModel(
    private val sourceRepository: MusicSourceRepository,
    private val playerController: AudioPlayerController,
    private val scope: CoroutineScope,
    initialPlatform: MusicPlatform? = null,
    private val historyStore: SearchHistoryStore = SearchHistoryStore(NoOpSearchHistoryStorage)
) {
    private val _state = MutableStateFlow(
        run {
            val platforms = sourceRepository.supportedSearchPlatforms()
                .ifEmpty { listOf(MusicPlatform.KW, MusicPlatform.WY) }
            SearchUiState(
                selectedPlatform = initialPlatform?.takeIf { it in platforms },
                availablePlatforms = platforms,
                history = historyStore.load()
            )
        }
    )
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var searchJob: Job? = null
    private data class SearchQuery(val keyword: String, val platform: MusicPlatform?)
    private var submittedQuery: SearchQuery? = null

    fun onKeywordChange(keyword: String) {
        _state.update { it.copy(keyword = keyword, keywordError = null, showHistory = it.showHistory || keyword.isEmpty()) }
    }

    fun showHistory() {
        _state.update { it.copy(showHistory = true) }
    }

    fun removeHistoryEntry(entry: SearchHistoryEntry) {
        val remaining = historyStore.remove(entry)
        _state.update { it.copy(history = remaining) }
    }

    fun clearHistory() {
        historyStore.clear()
        _state.update { it.copy(history = emptyList()) }
    }

    fun searchHistoryEntry(entry: SearchHistoryEntry) {
        startSearch(SearchQuery(entry.keyword, entry.platform))
    }

    fun onSelectPlatform(platform: MusicPlatform?) {
        _state.update { it.copy(selectedPlatform = platform) }
    }

    fun search() {
        val current = _state.value
        val keyword = current.keyword.trim()
        if (keyword.isEmpty()) {
            _state.update { it.copy(keywordError = "请输入歌曲、歌手或专辑关键词") }
            return
        }
        startSearch(SearchQuery(keyword, current.selectedPlatform))
    }

    fun retrySearch() {
        submittedQuery?.let { startSearch(it, recordHistory = false) }
    }

    private fun startSearch(query: SearchQuery, recordHistory: Boolean = true) {
        searchJob?.cancel()
        val history = if (recordHistory) historyStore.record(query.keyword, query.platform) else _state.value.history
        submittedQuery = query
        _state.update {
            it.copy(
                keyword = query.keyword,
                selectedPlatform = query.platform,
                tracks = emptyList(),
                isLoading = true,
                isLoadingMore = false,
                hasMore = false,
                errorMessage = null,
                keywordError = null,
                loadMoreError = null,
                currentPage = 1,
                history = history,
                showHistory = false
            )
        }
        searchJob = scope.launch {
            val result = fetch(query, page = 1)
            ensureActive()
            when (result) {
                is AppResult.Success -> {
                    _state.update {
                        it.copy(
                            tracks = result.data.tracks,
                            hasMore = result.data.hasMore,
                            currentPage = 1,
                            isLoading = false,
                            hasSearched = true,
                            errorMessage = null
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            hasSearched = true,
                            errorMessage = result.error.message
                        )
                    }
                }
            }
        }
    }

    fun loadMore() {
        val current = _state.value
        if (current.isLoading || current.isLoadingMore || !current.hasMore) return
        val query = submittedQuery ?: return

        val nextPage = current.currentPage + 1
        _state.update { it.copy(isLoadingMore = true, loadMoreError = null) }
        searchJob = scope.launch {
            val result = fetch(query, page = nextPage)
            ensureActive()
            when (result) {
                is AppResult.Success -> {
                    _state.update {
                        it.copy(
                            tracks = (it.tracks + result.data.tracks).distinctBy { track ->
                                "${track.platform.id}_${track.id}"
                            },
                            hasMore = result.data.hasMore,
                            currentPage = nextPage,
                            isLoadingMore = false
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update {
                        it.copy(
                            isLoadingMore = false,
                            loadMoreError = result.error.message
                        )
                    }
                }
            }
        }
    }

    private suspend fun fetch(query: SearchQuery, page: Int): AppResult<SearchResult> =
        if (query.platform == null) {
            sourceRepository.searchAll(query.keyword, page = page, limit = 20)
        } else {
            sourceRepository.search(query.platform, query.keyword, page = page, limit = 20)
        }

    fun onTrackClick(track: Track) {
        playerController.playTrack(track, _state.value.tracks)
    }

    fun onAddToQueue(track: Track) {
        playerController.addToQueue(track)
    }
}
