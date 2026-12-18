package com.xmusic.feature.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.LyricLine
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
    private val scope: CoroutineScope,
    private val lyricOffsetStore: LyricOffsetStore = LyricOffsetStore(NoOpLyricOffsetStorage)
) {
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val _switchSourceState = MutableStateFlow(SwitchSourceUiState())
    val switchSourceState: StateFlow<SwitchSourceUiState> = _switchSourceState.asStateFlow()

    private var loadedLyricTrackKey: String? = null
    private var loadedOffsetTrackKey: String? = null
    /** 用户点击歌词后的高亮接管区间；为空时高亮完全由播放位置推导。 */
    private var lyricPin: LyricHighlightPin? = null
    private var lyricJob: Job? = null
    private var coverTrackKey: String? = null
    private var resolvedCoverUrl: String? = null
    private var coverJob: Job? = null
    private var noticeJob: Job? = null
    private var switchSourceJob: Job? = null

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
                    val previousResolved = resolvedCoverUrl
                    val inheritedResolvedCover = track != null &&
                        playback.isSourceSwitched &&
                        !track.coverUrl.isNullOrBlank() &&
                        track.coverUrl == previousResolved
                    coverTrackKey = trackKey
                    coverJob?.cancel()
                    if (inheritedResolvedCover) {
                        // 自动换源保留了刚解析的原曲封面，直接复用，避免二次拉取导致迷你播放器封面闪变。
                        resolvedCoverUrl = track.coverUrl
                    } else {
                        resolvedCoverUrl = null
                        if (track != null && (track.coverUrl.isNullOrBlank() || track.coverResolvedByRepository)) {
                            loadCoverForTrack(track)
                        }
                    }
                }
                val cachedCover = resolvedCoverUrl
                val displayPlayback = if (track != null && track.coverUrl.isNullOrBlank() && cachedCover != null) {
                    playback.copy(currentTrack = track.copy(coverUrl = cachedCover))
                } else {
                    playback
                }
                // 切歌时按「平台 + 曲目标识」恢复用户偏移；无曲目时归零
                val offsetKey = track?.lyricOffsetKey()
                if (offsetKey != loadedOffsetTrackKey) {
                    loadedOffsetTrackKey = offsetKey
                    lyricPin = null
                    _state.update {
                        it.copy(lyricOffsetMs = track?.let(lyricOffsetStore::offsetFor) ?: 0L)
                    }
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
                        activeLyricIndex = resolveActiveLyricIndex(
                            current.lyricLines,
                            playback.positionMs,
                            current.lyricOffsetMs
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

    fun setPlaybackSpeed(speed: Float) = playerController.setPlaybackSpeed(speed)

    fun insertNext(track: Track): Boolean = playerController.insertNext(track)

    fun toggleLyricsView() {
        _state.update { it.copy(showLyrics = !it.showLyrics) }
    }

    /** 手动重试拉取当前曲目歌词。 */
    fun retryLoadLyric() {
        val track = _state.value.playback.currentTrack ?: return
        loadedLyricTrackKey = track.metadataCacheKey()
        loadLyricForTrack(track)
    }

    fun playQueueIndex(index: Int) {
        val queue = _state.value.playback.queue
        if (index in queue.indices) {
            playerController.playQueue(queue, startIndex = index)
        }
    }

    fun removeQueueIndex(index: Int) = playerController.removeFromQueue(index)

    fun clearQueue() = playerController.clearQueue()

    /**
     * 点击第 i 行歌词跳转：跳转位置 = 该行时间戳 + 总偏移，与显示定位共用 [LyricTimeline]。
     *
     * 点击同时接管高亮：该行保持高亮直到播放位置走到下一行为止；
     * 即使偏移较大导致该行显示时刻为负（跳转被钳到 0），刚点的那一行同样会正确高亮。
     */
    fun seekToLyricLine(index: Int) {
        val current = _state.value
        val line = current.lyricLines.getOrNull(index) ?: return
        lyricPin = lyricHighlightPin(current.lyricLines, index, current.lyricOffsetMs)
        // 暂停状态下播控不会回传新进度，这里直接落一次高亮，保证点击立即生效
        _state.update { it.copy(activeLyricIndex = index) }
        playerController.seekTo(LyricTimeline(current.lyricOffsetMs).seekPositionMs(line.timeMs))
    }

    /** 微调当前曲目的歌词偏移（正值表示歌词整体延后），吸附 0.5 秒步进并钳制到 ±10 秒。 */
    fun nudgeLyricOffset(deltaMs: Long) {
        updateLyricOffset(_state.value.lyricOffsetMs + deltaMs)
    }

    /** 一键归零，不二次确认；0 值会从本地存储中移除。 */
    fun resetLyricOffset() {
        updateLyricOffset(0L)
    }

    /**
     * 调整偏移会改变整个时间轴，因此一并结束点击接管，高亮回到按播放位置推导。
     */
    private fun updateLyricOffset(requestedMs: Long) {
        val current = _state.value
        val track = current.playback.currentTrack ?: return
        val applied = lyricOffsetStore.set(track, requestedMs)
        lyricPin = null
        _state.update {
            it.copy(
                lyricOffsetMs = applied,
                activeLyricIndex = findActiveLyricIndex(
                    it.lyricLines,
                    it.playback.positionMs,
                    applied
                )
            )
        }
    }

    /** 接管区间仍覆盖当前进度时保持被点的行，否则交回播放位置推导。 */
    private fun resolveActiveLyricIndex(
        lines: List<LyricLine>,
        positionMs: Long,
        offsetMs: Long
    ): Int {
        val pin = lyricPin
        if (pin != null && pin.index < lines.size && pin.holdsAt(positionMs)) {
            return pin.index
        }
        lyricPin = null
        return findActiveLyricIndex(lines, positionMs, offsetMs)
    }

    private fun loadLyricForTrack(track: Track) {
        lyricJob?.cancel()
        lyricPin = null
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
                    val friendlyError = when (result.error) {
                        is AppError.Timeout -> "网络请求超时，请检查网络连接后重试。"
                        else -> "请检查网络连接后重试。"
                    }
                    _state.update { current ->
                        // 已经通过缓存展示了有效歌词时，网络刷新失败不抹除缓存歌词。
                        if (current.lyricLines.isNotEmpty()) {
                            current.copy(isLyricLoading = false, lyricError = null)
                        } else {
                            current.copy(
                                lyricLines = emptyList(),
                                activeLyricIndex = -1,
                                isLyricLoading = false,
                                lyricError = friendlyError
                            )
                        }
                    }
                }
            }
        }
    }

    private fun applyLyrics(lyric: LyricData) {
        val lines = lyric.lines
        _state.update { state ->
            state.copy(
                lyricLines = lines,
                activeLyricIndex = resolveActiveLyricIndex(
                    lines,
                    state.playback.positionMs,
                    state.lyricOffsetMs
                ),
                isLyricLoading = false,
                lyricError = null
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
        val currentTrackInState = _state.value.playback.currentTrack
        if (currentTrackInState?.metadataCacheKey() == track.metadataCacheKey() &&
            currentTrackInState.coverUrl == coverUrl &&
            currentTrackInState.coverResolvedByRepository
        ) {
            return
        }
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

    fun openSwitchSource(track: Track) {
        switchSourceJob?.cancel()
        _switchSourceState.value = SwitchSourceUiState(
            targetTrack = track,
            isLoading = true,
            candidates = emptyList(),
            errorMessage = null
        )
        loadSwitchSourceCandidates(track)
    }

    fun dismissSwitchSource() {
        switchSourceJob?.cancel()
        _switchSourceState.value = SwitchSourceUiState()
    }

    fun retrySwitchSource() {
        val target = _switchSourceState.value.targetTrack ?: return
        switchSourceJob?.cancel()
        _switchSourceState.update { it.copy(isLoading = true, errorMessage = null) }
        loadSwitchSourceCandidates(target)
    }

    fun selectSwitchSourceCandidate(candidate: Track) {
        val target = _switchSourceState.value.targetTrack
        dismissSwitchSource()
        playerController.switchTrackSource(replacement = candidate, targetTrack = target)
    }

    private fun loadSwitchSourceCandidates(target: Track) {
        switchSourceJob = scope.launch {
            try {
                val result = sourceRepository.findSwitchSourceCandidates(target)
                ensureActive()
                if (_switchSourceState.value.targetTrack?.metadataCacheKey() != target.metadataCacheKey()) {
                    return@launch
                }
                when (result) {
                    is AppResult.Success -> {
                        _switchSourceState.update {
                            it.copy(
                                isLoading = false,
                                candidates = result.data,
                                errorMessage = null
                            )
                        }
                    }
                    is AppResult.Failure -> {
                        _switchSourceState.update {
                            it.copy(
                                isLoading = false,
                                errorMessage = result.error.message.ifBlank { "搜索其他平台候选失败" }
                            )
                        }
                    }
                }
            } finally {
                if (_switchSourceState.value.targetTrack?.metadataCacheKey() == target.metadataCacheKey() &&
                    _switchSourceState.value.isLoading
                ) {
                    _switchSourceState.update { it.copy(isLoading = false) }
                }
            }
        }
    }
}
