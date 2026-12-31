package com.xmusic.feature.search

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SearchHotKeyword
import com.xmusic.core.model.SongListPage
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.source.MusicSourceRepository
import com.xmusic.core.source.loadSongListPage
import com.xmusic.core.source.loadTrackPage
import com.xmusic.core.source.SearchResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    private val historyStore: SearchHistoryStore = SearchHistoryStore(NoOpSearchHistoryStorage),
    private val suggestDebounceMs: Long = 220L
) {
    private val _state = MutableStateFlow(
        run {
            val platforms = sourceRepository.supportedSearchPlatforms()
                .ifEmpty { MusicPlatform.defaultSearchPlatforms }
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
    private var hotJob: Job? = null
    private var suggestJob: Job? = null
    private var hotLoadedPlatformKey: String? = null
    private var hotRotationOffset: Int = 0
    private data class SearchQuery(val keyword: String, val platform: MusicPlatform?)
    private var submittedQuery: SearchQuery? = null

    fun onKeywordChange(keyword: String) {
        val trimmed = keyword.trim()
        _state.update {
            it.copy(
                keyword = keyword,
                keywordError = null,
                showHistory = it.showHistory || keyword.isEmpty(),
                suggestions = if (trimmed.isEmpty()) emptyList() else it.suggestions,
                isSuggestionsLoading = trimmed.isNotEmpty()
            )
        }
        if (trimmed.isEmpty()) {
            suggestJob?.cancel()
            ensureHotKeywordsLoaded()
        } else {
            scheduleSuggestions(trimmed, _state.value.selectedPlatform)
        }
    }

    fun showHistory() {
        val current = _state.value
        _state.update { it.copy(showHistory = true) }
        val trimmed = current.keyword.trim()
        if (trimmed.isEmpty()) {
            ensureHotKeywordsLoaded()
        } else if (current.suggestions.isEmpty() && !current.isSuggestionsLoading) {
            scheduleSuggestions(trimmed, current.selectedPlatform)
        }
    }

    fun ensureHotKeywordsLoaded(forceRefresh: Boolean = false) {
        val platform = _state.value.selectedPlatform
        val key = platform?.id ?: "all"
        if (!forceRefresh && hotLoadedPlatformKey == key && _state.value.hotKeywords.isNotEmpty()) {
            return
        }
        if (forceRefresh && hotLoadedPlatformKey == key) {
            hotRotationOffset += 2
        } else if (hotLoadedPlatformKey != key) {
            hotRotationOffset = 0
        }
        hotJob?.cancel()
        _state.update { it.copy(isHotKeywordsLoading = true) }
        hotJob = scope.launch {
            val result = sourceRepository.getHotSearchKeywords(
                platform = platform,
                forceRefresh = forceRefresh
            )
            ensureActive()
            if (_state.value.selectedPlatform != platform) return@launch
            when (result) {
                is AppResult.Success -> {
                    val raw = result.data
                    val display = rotateHotKeywords(raw, hotRotationOffset)
                    hotLoadedPlatformKey = key
                    _state.update {
                        it.copy(
                            hotKeywords = display,
                            isHotKeywordsLoading = false
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update {
                        it.copy(
                            hotKeywords = if (hotLoadedPlatformKey == key) it.hotKeywords else emptyList(),
                            isHotKeywordsLoading = false
                        )
                    }
                }
            }
        }
    }

    fun onSelectHotKeyword(keyword: String) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return
        startSearch(SearchQuery(trimmed, _state.value.selectedPlatform))
    }

    fun onSelectSuggestion(keyword: String) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return
        startSearch(SearchQuery(trimmed, _state.value.selectedPlatform))
    }

    fun onFillSuggestion(keyword: String) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return
        _state.update {
            it.copy(
                keyword = trimmed,
                keywordError = null,
                showHistory = true,
                isSuggestionsLoading = true
            )
        }
        scheduleSuggestions(trimmed, _state.value.selectedPlatform)
    }

    private fun scheduleSuggestions(keyword: String, platform: MusicPlatform?) {
        suggestJob?.cancel()
        suggestJob = scope.launch {
            if (suggestDebounceMs > 0L) {
                delay(suggestDebounceMs)
            }
            ensureActive()
            val result = sourceRepository.getSearchSuggestions(keyword = keyword, platform = platform)
            ensureActive()
            if (_state.value.keyword.trim() != keyword || _state.value.selectedPlatform != platform) {
                return@launch
            }
            when (result) {
                is AppResult.Success -> {
                    _state.update {
                        it.copy(
                            suggestions = result.data,
                            isSuggestionsLoading = false
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update {
                        it.copy(
                            suggestions = emptyList(),
                            isSuggestionsLoading = false
                        )
                    }
                }
            }
        }
    }

    private fun rotateHotKeywords(
        items: List<SearchHotKeyword>,
        offset: Int
    ): List<SearchHotKeyword> {
        if (items.size <= 2 || offset <= 0) return items
        val shift = offset % items.size
        return items.drop(shift) + items.take(shift)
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
        val changed = _state.value.selectedPlatform != platform
        _state.update { it.copy(selectedPlatform = platform) }
        if (!changed) return
        val current = _state.value
        if (current.showHistory) {
            val trimmed = current.keyword.trim()
            if (trimmed.isEmpty()) {
                ensureHotKeywordsLoaded()
            } else {
                scheduleSuggestions(trimmed, platform)
            }
        }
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
        suggestJob?.cancel()
        val history = if (recordHistory) historyStore.record(query.keyword, query.platform) else _state.value.history
        submittedQuery = query
        val activeCategory = _state.value.selectedCategory
        _state.update {
            it.copy(
                submissionId = it.submissionId + 1,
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
                showHistory = false,
                isSuggestionsLoading = false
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
                                    currentPage = result.data.page,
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
                                    playlistCurrentPage = result.data.page,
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
                            currentPage = result.data.page,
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
                            playlistCurrentPage = result.data.page,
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
        loadTrackPage(page) { requested ->
            if (query.platform == null) {
                sourceRepository.searchAll(query.keyword, page = requested, limit = 20)
            } else {
                sourceRepository.search(query.platform, query.keyword, page = requested, limit = 20)
            }
        }

    private suspend fun fetchPlaylists(query: SearchQuery, page: Int): AppResult<SongListPage> =
        loadSongListPage(page) { requested ->
            if (query.platform == null) {
                sourceRepository.searchSongListsAll(query.keyword, page = requested, limit = 20)
            } else {
                sourceRepository.searchSongLists(query.platform, query.keyword, page = requested, limit = 20)
            }
        }

    fun onTrackClick(track: Track) {
        playerController.playTrackInQueue(track)
    }

    fun onAddToQueue(track: Track) {
        playerController.addToQueue(track)
    }
}
