package com.xmusic.feature.search

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListPage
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
 * 搜索页面 ViewModel，负责歌曲/歌单分类搜索、平台切换、分页自动加载与点击播放。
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

    private var songJob: Job? = null
    private var playlistJob: Job? = null
    private data class SearchQuery(val keyword: String, val platform: MusicPlatform?)
    private var submittedQuery: SearchQuery? = null

    fun onKeywordChange(keyword: String) {
        _state.update {
            it.copy(
                keyword = keyword,
                keywordError = null,
                showHistory = it.showHistory || keyword.isEmpty()
            )
        }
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

    fun onSelectCategory(category: SearchCategory) {
        val current = _state.value
        if (current.selectedCategory == category) return
        _state.update { it.copy(selectedCategory = category) }
        val query = submittedQuery ?: return
        if (current.showHistory) return

        val needsLoad = when (category) {
            SearchCategory.SONG -> !current.hasLoadedSongs && !current.isLoading
            SearchCategory.PLAYLIST -> !current.hasLoadedPlaylists && !current.isPlaylistLoading
        }
        if (needsLoad) {
            fetchCategoryFirstPage(query, category)
        }
    }

    fun search() {
        val current = _state.value
        val keyword = current.keyword.trim()
        if (keyword.isEmpty()) {
            _state.update { it.copy(keywordError = "请输入歌曲、歌手、专辑或歌单关键词") }
            return
        }
        startSearch(SearchQuery(keyword, current.selectedPlatform))
    }

    fun retrySearch() {
        val query = submittedQuery ?: return
        _state.update {
            it.copy(
                keyword = query.keyword,
                selectedPlatform = query.platform,
                showHistory = false
            )
        }
        fetchCategoryFirstPage(query, _state.value.selectedCategory)
    }

    private fun startSearch(query: SearchQuery, recordHistory: Boolean = true) {
        songJob?.cancel()
        playlistJob?.cancel()
        val history = if (recordHistory) historyStore.record(query.keyword, query.platform) else _state.value.history
        submittedQuery = query
        val activeCategory = _state.value.selectedCategory
        _state.update {
            it.copy(
                keyword = query.keyword,
                selectedPlatform = query.platform,
                tracks = emptyList(),
                isLoading = activeCategory == SearchCategory.SONG,
                isLoadingMore = false,
                hasMore = false,
                currentPage = 1,
                errorMessage = null,
                keywordError = null,
                loadMoreError = null,
                hasLoadedSongs = false,
                playlists = emptyList(),
                isPlaylistLoading = activeCategory == SearchCategory.PLAYLIST,
                isPlaylistLoadingMore = false,
                playlistHasMore = false,
                playlistCurrentPage = 1,
                playlistErrorMessage = null,
                playlistLoadMoreError = null,
                hasLoadedPlaylists = false,
                history = history,
                showHistory = false
            )
        }
        fetchCategoryFirstPage(query, activeCategory)
    }

    private fun fetchCategoryFirstPage(query: SearchQuery, category: SearchCategory) {
        when (category) {
            SearchCategory.SONG -> {
                songJob?.cancel()
                _state.update {
                    it.copy(
                        tracks = emptyList(),
                        isLoading = true,
                        isLoadingMore = false,
                        hasMore = false,
                        currentPage = 1,
                        errorMessage = null,
                        loadMoreError = null
                    )
                }
                songJob = scope.launch {
                    val result = fetchSongs(query, page = 1)
                    ensureActive()
                    if (submittedQuery != query) return@launch
                    when (result) {
                        is AppResult.Success -> {
                            _state.update {
                                it.copy(
                                    tracks = result.data.tracks,
                                    hasMore = result.data.hasMore && result.data.tracks.isNotEmpty(),
                                    currentPage = 1,
                                    isLoading = false,
                                    hasSearched = true,
                                    hasLoadedSongs = true,
                                    errorMessage = null
                                )
                            }
                        }
                        is AppResult.Failure -> {
                            _state.update {
                                it.copy(
                                    isLoading = false,
                                    hasSearched = true,
                                    hasLoadedSongs = false,
                                    errorMessage = result.error.message
                                )
                            }
                        }
                    }
                }
            }
            SearchCategory.PLAYLIST -> {
                playlistJob?.cancel()
                _state.update {
                    it.copy(
                        playlists = emptyList(),
                        isPlaylistLoading = true,
                        isPlaylistLoadingMore = false,
                        playlistHasMore = false,
                        playlistCurrentPage = 1,
                        playlistErrorMessage = null,
                        playlistLoadMoreError = null
                    )
                }
                playlistJob = scope.launch {
                    val result = fetchPlaylists(query, page = 1)
                    ensureActive()
                    if (submittedQuery != query) return@launch
                    when (result) {
                        is AppResult.Success -> {
                            _state.update {
                                it.copy(
                                    playlists = result.data.items,
                                    playlistHasMore = result.data.hasMore && result.data.items.isNotEmpty(),
                                    playlistCurrentPage = 1,
                                    isPlaylistLoading = false,
                                    hasSearched = true,
                                    hasLoadedPlaylists = true,
                                    playlistErrorMessage = null
                                )
                            }
                        }
                        is AppResult.Failure -> {
                            _state.update {
                                it.copy(
                                    isPlaylistLoading = false,
                                    hasSearched = true,
                                    hasLoadedPlaylists = false,
                                    playlistErrorMessage = result.error.message
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun loadMore() {
        val current = _state.value
        val query = submittedQuery ?: return
        when (current.selectedCategory) {
            SearchCategory.SONG -> loadMoreSongs(query, current)
            SearchCategory.PLAYLIST -> loadMorePlaylists(query, current)
        }
    }

    private fun loadMoreSongs(query: SearchQuery, current: SearchUiState) {
        if (current.isLoading || current.isLoadingMore || !current.hasMore) return
        val nextPage = current.currentPage + 1
        _state.update { it.copy(isLoadingMore = true, loadMoreError = null) }
        songJob = scope.launch {
            val result = fetchSongs(query, page = nextPage)
            ensureActive()
            if (submittedQuery != query) return@launch
            when (result) {
                is AppResult.Success -> {
                    _state.update { prev ->
                        val merged = (prev.tracks + result.data.tracks).distinctBy { track ->
                            "${track.platform.id}_${track.id}"
                        }
                        val hasNewItems = merged.size > prev.tracks.size
                        prev.copy(
                            tracks = merged,
                            hasMore = result.data.hasMore && hasNewItems,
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

    private fun loadMorePlaylists(query: SearchQuery, current: SearchUiState) {
        if (current.isPlaylistLoading || current.isPlaylistLoadingMore || !current.playlistHasMore) return
        val nextPage = current.playlistCurrentPage + 1
        _state.update { it.copy(isPlaylistLoadingMore = true, playlistLoadMoreError = null) }
        playlistJob = scope.launch {
            val result = fetchPlaylists(query, page = nextPage)
            ensureActive()
            if (submittedQuery != query) return@launch
            when (result) {
                is AppResult.Success -> {
                    _state.update { prev ->
                        val merged = (prev.playlists + result.data.items).distinctBy { item ->
                            "${item.platform.id}_${item.id}"
                        }
                        val hasNewItems = merged.size > prev.playlists.size
                        prev.copy(
                            playlists = merged,
                            playlistHasMore = result.data.hasMore && hasNewItems,
                            playlistCurrentPage = nextPage,
                            isPlaylistLoadingMore = false
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update {
                        it.copy(
                            isPlaylistLoadingMore = false,
                            playlistLoadMoreError = result.error.message
                        )
                    }
                }
            }
        }
    }

    private suspend fun fetchSongs(query: SearchQuery, page: Int): AppResult<SearchResult> =
        if (query.platform == null) {
            sourceRepository.searchAll(query.keyword, page = page, limit = 20)
        } else {
            sourceRepository.search(query.platform, query.keyword, page = page, limit = 20)
        }

    private suspend fun fetchPlaylists(query: SearchQuery, page: Int): AppResult<SongListPage> =
        if (query.platform == null) {
            sourceRepository.searchSongListsAll(query.keyword, page = page, limit = 20)
        } else {
            sourceRepository.searchSongLists(query.platform, query.keyword, page = page, limit = 20)
        }

    fun onTrackClick(track: Track) {
        playerController.playTrack(track, _state.value.tracks)
    }

    fun onAddToQueue(track: Track) {
        playerController.addToQueue(track)
    }
}
