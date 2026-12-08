package com.xmusic.feature.player

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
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
 * 播放器 ViewModel，负责订阅播控状态流、按歌曲自动加载歌词并同步高亮歌词行。
 */
class PlayerViewModel(
    private val playerController: AudioPlayerController,
    private val sourceRepository: MusicSourceRepository,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var loadedLyricTrackId: String? = null
    private var lyricJob: Job? = null

    init {
        scope.launch {
            playerController.state.collect { playback ->
                val track = playback.currentTrack
                if (track?.id != loadedLyricTrackId) {
                    loadedLyricTrackId = track?.id
                    if (track == null) {
                        lyricJob?.cancel()
                        _state.update {
                            it.copy(
                                playback = playback,
                                lyricLines = emptyList(),
                                activeLyricIndex = -1,
                                isLyricLoading = false,
                                lyricError = null
                            )
                        }
                        return@collect
                    } else {
                        loadLyricForTrack(track)
                    }
                }

                _state.update { current ->
                    current.copy(
                        playback = playback,
                        activeLyricIndex = findActiveLyricIndex(
                            current.lyricLines,
                            playback.positionMs
                        )
                    )
                }
            }
        }
    }

    fun togglePlayPause() = playerController.togglePlayPause()

    fun skipToNext() = playerController.skipToNext()

    fun skipToPrevious() = playerController.skipToPrevious()

    fun seekTo(positionMs: Long) = playerController.seekTo(positionMs)

    fun cyclePlaybackMode() = playerController.cyclePlaybackMode()

    fun setPreferredQuality(quality: AudioQuality) = playerController.setPreferredQuality(quality)

    fun toggleLyricsView() {
        _state.update { it.copy(showLyrics = !it.showLyrics) }
    }

    fun playQueueIndex(index: Int) {
        val queue = _state.value.playback.queue
        if (index in queue.indices) {
            playerController.playQueue(queue, startIndex = index)
        }
    }

    fun removeQueueIndex(index: Int) = playerController.removeFromQueue(index)

    fun clearQueue() = playerController.clearQueue()

    private fun loadLyricForTrack(track: Track) {
        lyricJob?.cancel()
        _state.update {
            it.copy(
                lyricLines = emptyList(),
                activeLyricIndex = -1,
                isLyricLoading = true,
                lyricError = null
            )
        }
        lyricJob = scope.launch {
            when (val res = sourceRepository.getLyric(track)) {
                is AppResult.Success -> {
                    val lines = res.data.lines
                    _state.update { current ->
                        current.copy(
                            lyricLines = lines,
                            activeLyricIndex = findActiveLyricIndex(lines, current.playback.positionMs),
                            isLyricLoading = false,
                            lyricError = if (lines.isEmpty()) "暂无歌词" else null
                        )
                    }
                }
                is AppResult.Failure -> {
                    _state.update {
                        it.copy(
                            lyricLines = emptyList(),
                            activeLyricIndex = -1,
                            isLyricLoading = false,
                            lyricError = res.error.message
                        )
                    }
                }
            }
        }
    }
}
