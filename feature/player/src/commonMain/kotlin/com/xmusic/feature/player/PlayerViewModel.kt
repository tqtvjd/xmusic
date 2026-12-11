package com.xmusic.feature.player

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.source.MusicSourceRepository
import com.xmusic.core.source.metadataCacheKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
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

    private var loadedLyricTrackKey: String? = null
    private var lyricJob: Job? = null
    private var coverTrackKey: String? = null
    private var resolvedCoverUrl: String? = null
    private var coverJob: Job? = null
    private var noticeJob: Job? = null

    init {
        scope.launch {
            playerController.state.collect { playback ->
                val error = playback.error
                if (error != null && _state.value.playback.errorRevision != playback.errorRevision) {
                    val message = formatFriendlyError(error)
                    val repeated = _state.value.playbackNotice?.message == message
                    noticeJob?.cancel()
                    _state.update {
                        it.copy(playbackNotice = PlaybackNotice(message, playback.errorRevision, repeated))
                    }
                    noticeJob = scope.launch {
                        delay(4_000)
                        _state.update { it.copy(playbackNotice = null) }
                    }
                } else if (playback.status == PlaybackStatus.PLAYING || playback.currentTrack == null) {
                    clearPlaybackNotice()
                }
                val track = playback.currentTrack
                val trackKey = track?.metadataCacheKey()
                if (trackKey != coverTrackKey) {
                    coverTrackKey = trackKey
                    resolvedCoverUrl = null
                    coverJob?.cancel()
                    if (track != null && (track.coverUrl.isNullOrBlank() || track.coverResolvedByRepository)) {
                        loadCoverForTrack(track)
                    }
                }
                val cachedCover = resolvedCoverUrl
                val displayPlayback = if (track != null && track.coverUrl.isNullOrBlank() && cachedCover != null) {
                    playback.copy(currentTrack = track.copy(coverUrl = cachedCover))
                } else {
                    playback
                }
                if (trackKey != loadedLyricTrackKey) {
                    loadedLyricTrackKey = trackKey
                    if (track == null) {
                        lyricJob?.cancel()
                        _state.update {
                            it.copy(
                                playback = displayPlayback,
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
                        playback = displayPlayback,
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

    fun clearPlaybackNotice() {
        noticeJob?.cancel()
        noticeJob = null
        _state.update { it.copy(playbackNotice = null) }
    }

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
            val trackKey = track.metadataCacheKey()
            val result = sourceRepository.getLyricWithCache(track) { cached ->
                if (isActive && loadedLyricTrackKey == trackKey) {
                    applyLyrics(cached)
                }
            }
            ensureActive()
            if (loadedLyricTrackKey != trackKey) return@launch
            when (result) {
                is AppResult.Success -> applyLyrics(result.data)
                is AppResult.Failure -> {
                    _state.update {
                        it.copy(
                            lyricLines = emptyList(),
                            activeLyricIndex = -1,
                            isLyricLoading = false,
                            lyricError = result.error.message
                        )
                    }
                }
            }
        }
    }

    private fun applyLyrics(lyric: LyricData) {
        val lines = lyric.lines
        _state.update { current ->
            current.copy(
                lyricLines = lines,
                activeLyricIndex = findActiveLyricIndex(lines, current.playback.positionMs),
                isLyricLoading = false,
                lyricError = if (lines.isEmpty()) "暂无歌词" else null
            )
        }
    }

    private fun loadCoverForTrack(track: Track) {
        coverJob = scope.launch {
            val trackKey = track.metadataCacheKey()
            val result = sourceRepository.getCoverWithCache(track) { cached ->
                if (isActive && coverTrackKey == trackKey) applyCover(track, cached)
            }
            ensureActive()
            if (coverTrackKey != trackKey) return@launch
            if (result !is AppResult.Success) return@launch
            val coverUrl = result.data.trim()
            if (coverUrl.isEmpty() || coverUrl == resolvedCoverUrl) return@launch
            applyCover(track, coverUrl)
        }
    }

    /**
     * 统一写入封面：同时更新播放页状态与播控层元数据（通知栏/锁屏）。
     */
    private fun applyCover(track: Track, coverUrl: String) {
        resolvedCoverUrl = coverUrl
        val updatedTrack = track.copy(coverUrl = coverUrl, coverResolvedByRepository = true)
        playerController.updateCurrentTrackMetadata(updatedTrack)
        _state.update { current ->
            val playback = current.playback
            val currentTrack = playback.currentTrack
            if (currentTrack?.metadataCacheKey() == track.metadataCacheKey()) {
                current.copy(
                    playback = playback.copy(currentTrack = updatedTrack)
                )
            } else {
                current
            }
        }
    }
}
