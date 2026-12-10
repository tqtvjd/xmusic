package com.xmusic.feature.discover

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
 * 排行榜 ViewModel。
 */
class LeaderboardViewModel(
    private val sourceRepository: MusicSourceRepository,
    private val playerController: AudioPlayerController,
    private val scope: CoroutineScope,
    initialPlatform: MusicPlatform? = null,
    private val cacheStorage: LeaderboardCacheStorage = NoOpLeaderboardCacheStorage
) {
    private val _state = MutableStateFlow(
        run {
            val platforms = sourceRepository.supportedSearchPlatforms()
                .ifEmpty { listOf(MusicPlatform.WY, MusicPlatform.KW) }
            val defaultPlatform = initialPlatform?.takeIf { it in platforms }
                ?: MusicPlatform.WY.takeIf { it in platforms }
                ?: platforms.first()
            LeaderboardUiState(
                selectedPlatform = defaultPlatform,
                availablePlatforms = platforms
            )
        }
    )
    val state: StateFlow<LeaderboardUiState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private val memoryCache = mutableMapOf<String, List<Track>>()

    fun ensureLoaded() {
        val current = _state.value
        if (current.boards.isEmpty() || (current.tracks.isEmpty() && !current.isLoading)) {
            loadPlatformBoards(current.selectedPlatform)
        }
    }

    fun selectPlatform(platform: MusicPlatform) {
        if (_state.value.selectedPlatform == platform && _state.value.boards.isNotEmpty()) return
        loadPlatformBoards(platform)
    }

    fun selectBoard(bangId: String) {
        if (_state.value.selectedBoardId == bangId && _state.value.tracks.isNotEmpty()) return
        _state.update { it.copy(selectedBoardId = bangId) }
        loadBoardTracks(_state.value.selectedPlatform, bangId)
    }

    fun refresh() {
        val current = _state.value
        val bangId = current.selectedBoardId ?: return
        loadBoardTracks(current.selectedPlatform, bangId)
    }

    fun playAll() {
        val tracks = _state.value.tracks
        if (tracks.isNotEmpty()) {
            playerController.playQueue(tracks, startIndex = 0)
        }
    }

    fun playTrack(track: Track) {
        playerController.playTrack(track, _state.value.tracks)
    }

    fun addToQueue(track: Track) {
        playerController.addToQueue(track)
    }

    private fun loadPlatformBoards(platform: MusicPlatform) {
        val boards = sourceRepository.getLeaderboards(platform)
        val firstBangId = boards.firstOrNull()?.bangId
        _state.update {
            it.copy(
                selectedPlatform = platform,
                boards = boards,
                selectedBoardId = firstBangId,
                errorMessage = null
            )
        }
        if (firstBangId != null) {
            loadBoardTracks(platform, firstBangId)
        } else {
            _state.update { it.copy(tracks = emptyList()) }
        }
    }

    private fun buildCacheKey(platform: MusicPlatform, bangId: String): String =
        "${platform.id}_$bangId"

    private fun loadBoardTracks(platform: MusicPlatform, bangId: String) {
        loadJob?.cancel()
        val cacheKey = buildCacheKey(platform, bangId)
        val cachedTracks = memoryCache[cacheKey] ?: cacheStorage.load(cacheKey).also { loaded ->
            if (loaded.isNotEmpty()) {
                memoryCache[cacheKey] = loaded
            }
        }
        _state.update {
            it.copy(
                tracks = cachedTracks,
                isLoading = true,
                errorMessage = null
            )
        }

        loadJob = scope.launch {
            when (val res = fetchBoardTracks(platform, bangId)) {
                is AppResult.Success -> {
                    val freshTracks = res.data
                    if (freshTracks.isNotEmpty()) {
                        memoryCache[cacheKey] = freshTracks
                        cacheStorage.save(cacheKey, freshTracks)
                    }
                    _state.update {
                        val nextTracks = if (freshTracks != it.tracks) freshTracks else it.tracks
                        it.copy(
                            tracks = nextTracks,
                            isLoading = false,
                            hasLoadedOnce = true,
                            errorMessage = null
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            hasLoadedOnce = true,
                            errorMessage = if (it.tracks.isNotEmpty()) null else res.error.message
                        )
                    }
                }
            }
        }
    }

    private suspend fun fetchBoardTracks(platform: MusicPlatform, bangId: String): AppResult<List<Track>> {
        val pageSize = 100
        val first = when (val result = sourceRepository.getLeaderboardTracks(platform, bangId, 1, pageSize)) {
            is AppResult.Failure -> return result
            is AppResult.Success -> result.data
        }
        if (platform != MusicPlatform.KG || !first.hasMore) return AppResult.Success(first.tracks)

        // 酷狗 TOP500、网络红歌榜等榜单需要继续取后续页，整榜可直接播放。
        val tracks = first.tracks.toMutableList()
        val lastPage = (first.total - 1) / pageSize + 1
        for (page in 2..lastPage) {
            when (val result = sourceRepository.getLeaderboardTracks(platform, bangId, page, pageSize)) {
                is AppResult.Failure -> return result
                is AppResult.Success -> {
                    tracks += result.data.tracks
                    if (!result.data.hasMore) break
                }
            }
        }
        return AppResult.Success(tracks.distinctBy { it.id })
    }
}
