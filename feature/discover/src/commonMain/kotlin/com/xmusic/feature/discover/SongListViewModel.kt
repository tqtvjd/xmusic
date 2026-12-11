package com.xmusic.feature.discover

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.SongListSort
import com.xmusic.core.model.SongListTag
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.source.MusicSourceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 歌单广场与歌单详情 ViewModel。
 */
class SongListViewModel(
    private val sourceRepository: MusicSourceRepository,
    private val playerController: AudioPlayerController,
    private val scope: CoroutineScope,
    initialPlatform: MusicPlatform? = null,
    private val cacheStorage: SongListCacheStorage = NoOpSongListCacheStorage
) {
    private val _state = MutableStateFlow(
        run {
            val platforms = sourceRepository.supportedSearchPlatforms()
                .ifEmpty { listOf(MusicPlatform.WY, MusicPlatform.KW) }
            val defaultPlatform = initialPlatform?.takeIf { it in platforms }
                ?: MusicPlatform.WY.takeIf { it in platforms }
                ?: platforms.first()
            val sorts = sourceRepository.getSongListSorts(defaultPlatform)
            val tags = sourceRepository.getSongListTags(defaultPlatform)
            val firstSortId = sorts.firstOrNull()?.id ?: "hot"
            SongListUiState(
                selectedPlatform = defaultPlatform,
                availablePlatforms = platforms,
                availableSorts = sorts,
                selectedSortId = firstSortId,
                sort = if (firstSortId == "new") SongListSort.NEW else SongListSort.HOT,
                tags = tags
            )
        }
    )
    val state: StateFlow<SongListUiState> = _state.asStateFlow()

    private val _detailState = MutableStateFlow(SongListDetailUiState())
    val detailState: StateFlow<SongListDetailUiState> = _detailState.asStateFlow()

    private var listJob: Job? = null
    private var detailJob: Job? = null
    private val memoryCache = mutableMapOf<String, List<SongListItem>>()

    fun ensureLoaded() {
        val current = _state.value
        if (!current.hasLoadedOnce && !current.isLoading) {
            loadFirstPage()
        }
    }

    fun selectPlatform(platform: MusicPlatform) {
        if (_state.value.selectedPlatform == platform) return
        val sorts = sourceRepository.getSongListSorts(platform)
        val firstSortId = sorts.firstOrNull()?.id ?: "hot"
        val tags = sourceRepository.getSongListTags(platform)
        _state.update {
            it.copy(
                selectedPlatform = platform,
                availableSorts = sorts,
                selectedSortId = firstSortId,
                sort = if (firstSortId == "new") SongListSort.NEW else SongListSort.HOT,
                tags = tags,
                selectedTag = null
            )
        }
        loadFirstPage()
    }

    fun selectSort(sort: SongListSort) {
        val targetSortId = if (sort == SongListSort.NEW) "new" else "hot"
        if (_state.value.sort == sort && _state.value.selectedSortId == targetSortId) return
        _state.update { it.copy(sort = sort, selectedSortId = targetSortId) }
        loadFirstPage()
    }

    fun selectSortId(sortId: String) {
        if (_state.value.selectedSortId == sortId) return
        val mappedSort = if (sortId == "new") SongListSort.NEW else SongListSort.HOT
        _state.update { it.copy(selectedSortId = sortId, sort = mappedSort) }
        loadFirstPage()
    }

    fun selectTag(tag: SongListTag?) {
        if (_state.value.selectedTag?.id == tag?.id) return
        _state.update { it.copy(selectedTag = tag) }
        loadFirstPage()
    }

    fun refresh() = loadFirstPage()

    fun loadMore() {
        val current = _state.value
        if (current.isLoading || current.isLoadingMore || !current.hasMore) return
        val nextPage = current.currentPage + 1
        _state.update { it.copy(isLoadingMore = true, loadMoreError = null) }
        listJob = scope.launch {
            val res = sourceRepository.getSongLists(
                platform = current.selectedPlatform,
                sort = current.sort,
                page = nextPage,
                limit = 30,
                sortId = current.selectedSortId,
                tagId = current.selectedTag?.id
            )
            ensureActive()
            when (res) {
                is AppResult.Success -> {
                    _state.update {
                        it.copy(
                            items = (it.items + res.data.items).distinctBy { item -> item.id },
                            hasMore = res.data.hasMore,
                            currentPage = nextPage,
                            isLoadingMore = false
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update { it.copy(isLoadingMore = false, loadMoreError = res.error.message) }
                }
            }
        }
    }

    fun openDetail(item: SongListItem) {
        detailJob?.cancel()
        _detailState.value = SongListDetailUiState(songList = item, isLoading = true)
        detailJob = scope.launch {
            val res = sourceRepository.getSongListDetail(item.platform, item.id, page = 1, limit = 100)
            ensureActive()
            when (res) {
                is AppResult.Success -> {
                    val mergedInfo = res.data.info.copy(
                        id = item.id,
                        platform = item.platform,
                        name = res.data.info.name.ifBlank { item.name },
                        coverUrl = item.coverUrl?.takeIf { it.isNotBlank() } ?: res.data.info.coverUrl,
                        author = res.data.info.author?.takeIf { it.isNotBlank() } ?: item.author,
                        playCount = res.data.info.playCount.takeIf { it > 0L } ?: item.playCount,
                        description = res.data.info.description?.takeIf { it.isNotBlank() } ?: item.description
                    )
                    _detailState.value = SongListDetailUiState(
                        songList = mergedInfo,
                        tracks = res.data.tracks,
                        isLoading = false
                    )
                }
                is AppResult.Failure -> {
                    _detailState.value = SongListDetailUiState(
                        songList = item,
                        isLoading = false,
                        errorMessage = res.error.message
                    )
                }
            }
        }
    }

    fun retryDetail() {
        _detailState.value.songList?.let(::openDetail)
    }

    fun clearDetail() {
        detailJob?.cancel()
        _detailState.value = SongListDetailUiState()
    }

    fun playAllDetailTracks() {
        val tracks = _detailState.value.tracks
        if (tracks.isNotEmpty()) {
            playerController.playQueue(tracks, startIndex = 0)
        }
    }

    fun playDetailTrack(track: Track) {
        val tracks = _detailState.value.tracks
        playerController.playTrack(track, tracks)
    }

    fun addToQueue(track: Track) {
        playerController.addToQueue(track)
    }

    private fun buildCacheKey(
        platform: MusicPlatform,
        sortId: String,
        tagId: String?
    ): String = "${platform.id}_${sortId}_${tagId.orEmpty()}"

    private fun loadFirstPage() {
        listJob?.cancel()
        val current = _state.value
        val cacheKey = buildCacheKey(
            platform = current.selectedPlatform,
            sortId = current.selectedSortId,
            tagId = current.selectedTag?.id
        )
        val cachedItems = memoryCache[cacheKey] ?: cacheStorage.load(cacheKey).also { loaded ->
            if (loaded.isNotEmpty()) {
                memoryCache[cacheKey] = loaded
            }
        }

        _state.update {
            it.copy(
                items = cachedItems,
                isLoading = true,
                isLoadingMore = false,
                hasMore = false,
                errorMessage = null,
                loadMoreError = null,
                currentPage = 1
            )
        }

        listJob = scope.launch {
            val res = sourceRepository.getSongLists(
                platform = current.selectedPlatform,
                sort = current.sort,
                page = 1,
                limit = 30,
                sortId = current.selectedSortId,
                tagId = current.selectedTag?.id
            )
            ensureActive()
            when (res) {
                is AppResult.Success -> {
                    val freshItems = res.data.items
                    memoryCache[cacheKey] = freshItems
                    cacheStorage.save(cacheKey, freshItems)
                    _state.update {
                        it.copy(
                            items = freshItems,
                            hasMore = res.data.hasMore,
                            currentPage = 1,
                            isLoading = false,
                            hasLoadedOnce = true
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            hasLoadedOnce = true,
                            errorMessage = res.error.message
                        )
                    }
                }
            }
        }
    }
}
