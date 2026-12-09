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
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(
        LeaderboardUiState(
            availablePlatforms = sourceRepository.supportedSearchPlatforms()
                .ifEmpty { listOf(MusicPlatform.WY, MusicPlatform.KW) }
        )
    )
    val state: StateFlow<LeaderboardUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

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
        _state.update { it.copy(selectedBoardId = bangId, tracks = emptyList()) }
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
                tracks = emptyList(),
                errorMessage = null
            )
        }
        if (firstBangId != null) {
            loadBoardTracks(platform, firstBangId)
        }
    }

    private fun loadBoardTracks(platform: MusicPlatform, bangId: String) {
        loadJob?.cancel()
        loadJob = scope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            when (val res = sourceRepository.getLeaderboardTracks(platform, bangId, page = 1, limit = 100)) {
                is AppResult.Success -> {
                    _state.update {
                        it.copy(
                            tracks = res.data.tracks,
                            isLoading = false,
                            errorMessage = null
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = res.error.message
                        )
                    }
                }
            }
        }
    }
}
