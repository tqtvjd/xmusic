package com.xmusic.feature.search

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.source.MusicSourceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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
    initialPlatform: MusicPlatform? = null
) {
    private val _state = MutableStateFlow(
        run {
            val platforms = sourceRepository.supportedSearchPlatforms()
                .ifEmpty { listOf(MusicPlatform.KW, MusicPlatform.WY) }
            SearchUiState(
                selectedPlatform = initialPlatform?.takeIf { it in platforms },
                availablePlatforms = platforms
            )
        }
    )
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    private var searchJob: Job? = null

    fun onKeywordChange(keyword: String) {
        _state.update { it.copy(keyword = keyword, errorMessage = null) }
    }

    fun onSelectPlatform(platform: MusicPlatform?) {
        if (_state.value.selectedPlatform == platform) return
        _state.update { it.copy(selectedPlatform = platform) }
        if (_state.value.keyword.isNotBlank()) {
            search()
        }
    }

    fun search() {
        val keyword = _state.value.keyword.trim()
        if (keyword.isEmpty()) {
            _state.update { it.copy(errorMessage = "请输入歌曲、歌手或专辑关键词") }
            return
        }
        searchJob?.cancel()
        val platform = _state.value.selectedPlatform
        searchJob = scope.launch {
            _state.update {
                it.copy(
                    isLoading = true,
                    isLoadingMore = false,
                    errorMessage = null,
                    currentPage = 1
                )
            }
            val result = if (platform == null) {
                sourceRepository.searchAll(keyword, page = 1, limit = 20)
            } else {
                sourceRepository.search(platform, keyword, page = 1, limit = 20)
            }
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
        val keyword = current.keyword.trim()
        if (keyword.isEmpty()) return

        val nextPage = current.currentPage + 1
        val platform = current.selectedPlatform
        searchJob = scope.launch {
            _state.update { it.copy(isLoadingMore = true, errorMessage = null) }
            val result = if (platform == null) {
                sourceRepository.searchAll(keyword, page = nextPage, limit = 20)
            } else {
                sourceRepository.search(platform, keyword, page = nextPage, limit = 20)
            }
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
                            errorMessage = result.error.message
                        )
                    }
                }
            }
        }
    }

    fun onTrackClick(track: Track) {
        playerController.playTrack(track, _state.value.tracks)
    }

    fun onAddToQueue(track: Track) {
        playerController.addToQueue(track)
    }
}
