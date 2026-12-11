package com.xmusic.feature.player

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.source.MusicSourceRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    private var coverTrackId: String? = null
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
                if (track?.id != coverTrackId) {
                    coverTrackId = track?.id
                    resolvedCoverUrl = null
                    coverJob?.cancel()
                    if (track != null && track.coverUrl.isNullOrBlank()) loadCoverForTrack(track)
                }
                val cachedCover = resolvedCoverUrl
                val displayPlayback = if (track != null && track.coverUrl.isNullOrBlank() && cachedCover != null) {
                    playback.copy(currentTrack = track.copy(coverUrl = cachedCover))
                } else {
                    playback
                }
                if (track?.id != loadedLyricTrackId) {
                    loadedLyricTrackId = track?.id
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
        // 缓存优先：命中即停止，不再发起请求。
        val cached = sourceRepository.getCachedLyric(track)
        if (cached != null) {
            val lines = cached.lines
            _state.update {
                it.copy(
                    lyricLines = lines,
                    activeLyricIndex = findActiveLyricIndex(lines, it.playback.positionMs),
                    isLyricLoading = false,
                    lyricError = null
                )
            }
            return
        }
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
                    if (loadedLyricTrackId != track.id) return@launch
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
                    if (loadedLyricTrackId != track.id) return@launch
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

    private fun loadCoverForTrack(track: Track) {
        // 缓存优先：命中即停止，不再发起请求。
        val cached = sourceRepository.getCachedCover(track)?.trim()
        if (!cached.isNullOrEmpty()) {
            applyCover(track, cached)
            return
        }
        coverJob = scope.launch {
            val result = sourceRepository.getCover(track)
            if (coverTrackId != track.id) return@launch
            if (result !is AppResult.Success) return@launch
            val coverUrl = result.data.trim()
            if (coverUrl.isEmpty()) return@launch
            applyCover(track, coverUrl)
        }
    }

    /**
     * 统一写入封面：同时更新播放页状态与播控层元数据（通知栏/锁屏）。
     */
    private fun applyCover(track: Track, coverUrl: String) {
        resolvedCoverUrl = coverUrl
        playerController.updateCurrentTrackMetadata(track.copy(coverUrl = coverUrl))
        _state.update { current ->
            val playback = current.playback
            val currentTrack = playback.currentTrack
            if (currentTrack?.id == track.id) {
                current.copy(
                    playback = playback.copy(currentTrack = currentTrack.copy(coverUrl = coverUrl))
                )
            } else {
                current
            }
        }
    }
}
