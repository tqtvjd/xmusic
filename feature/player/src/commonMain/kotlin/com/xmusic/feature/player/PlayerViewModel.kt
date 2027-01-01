package com.xmusic.feature.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.LyricSearchCandidate
import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.NetworkStatus
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.PlaybackStatus
import com.xmusic.core.model.Track
import com.xmusic.core.player.AudioPlayerController
import com.xmusic.core.player.LyricController
import com.xmusic.core.player.LyricDemandSource
import com.xmusic.core.player.LyricOffsetStore
import com.xmusic.core.player.LyricProvider
import com.xmusic.core.player.NoOpLyricOffsetStorage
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
import kotlinx.coroutines.launch

/**
 * 播放器 ViewModel，负责聚合播控状态、错误提示定时、手动换源弹窗，并将歌词管理委托给全局 [LyricController]。
 */
class PlayerViewModel(
    private val playerController: AudioPlayerController,
    private val sourceRepository: MusicSourceRepository,
    private val scope: CoroutineScope,
    lyricOffsetStore: LyricOffsetStore = LyricOffsetStore(NoOpLyricOffsetStorage),
    sharedLyricController: LyricController? = null,
    private val supportedSwitchPlatforms: () -> Set<MusicPlatform>? = { null },
    private val networkStatus: StateFlow<NetworkStatus>? = null,
    private val supportedScriptQualities: (MusicPlatform) -> Set<AudioQuality>? = { null }
) {
    private val ownsLyricController: Boolean = sharedLyricController == null
    private val lyricController: LyricController = sharedLyricController ?: LyricController(
        lyricProvider = LyricProvider { track, onStale ->
            sourceRepository.getLyricWithCache(track, onStale)
        },
        scope = scope,
        lyricOffsetStore = lyricOffsetStore
    )

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val _switchSourceState = MutableStateFlow(SwitchSourceUiState())
    val switchSourceState: StateFlow<SwitchSourceUiState> = _switchSourceState.asStateFlow()

    private var noticeJob: Job? = null
    private var switchSourceJob: Job? = null
    private var dismissedWeakHintTrackKey: String? = null
    private var lastObservedTrackKey: String? = null

    init {
        scope.launch {
            playerController.state.collect { playback ->
                if (_switchSourceState.value.targetTrack != null) {
                    _switchSourceState.update { it.withActiveSource(playback) }
                }
                val trackKey = playback.currentTrack?.let { "${it.platform.id}:${it.id}" }
                if (trackKey != lastObservedTrackKey) {
                    lastObservedTrackKey = trackKey
                    dismissedWeakHintTrackKey = null
                }
                val error = playback.error
                if (error != null && _state.value.playback.errorRevision != playback.errorRevision) {
                    val message = formatFriendlyError(error)
                    val repeated = _state.value.playbackNotice?.message == message
                    noticeJob?.cancel()
                    _state.update {
                        it.copy(
                            playbackNotice = PlaybackNotice(message, playback.errorRevision, repeated),
                            showWeakNetworkQualityHint = false
                        )
                    }
                    noticeJob = scope.launch {
                        delay(4_000)
                        _state.update { current ->
                            current.copy(
                                playbackNotice = null,
                                showWeakNetworkQualityHint = computeShowWeakQualityHint(current.playback, null)
                            )
                        }
                    }
                } else if ((playback.status == PlaybackStatus.PLAYING && error == null) || playback.currentTrack == null) {
                    clearPlaybackNotice()
                }
                if (ownsLyricController) {
                    lyricController.onPlaybackChanged(
                        playback.activeSourceTrack ?: playback.currentTrack,
                        playback.positionMs
                    )
                }
                val lyric = lyricController.state.value
                _state.update { current ->
                    current.copy(
                        playback = playback,
                        lyricLines = lyric.lyricLines,
                        activeLyricIndex = lyric.activeLyricIndex,
                        isLyricLoading = lyric.isLyricLoading,
                        lyricError = lyric.lyricError,
                        lyricOffsetMs = lyric.lyricOffsetMs,
                        manualLyricSource = lyric.manualLyricSource,
                        showWeakNetworkQualityHint = computeShowWeakQualityHint(playback, current.playbackNotice)
                    )
                }
            }
        }
        networkStatus?.let { statusFlow ->
            scope.launch {
                statusFlow.collect {
                    _state.update { current ->
                        current.copy(
                            showWeakNetworkQualityHint = computeShowWeakQualityHint(current.playback, current.playbackNotice)
                        )
                    }
                }
            }
        }
        scope.launch {
            lyricController.state.collect { lyric ->
                _state.update { current ->
                    current.copy(
                        lyricLines = lyric.lyricLines,
                        activeLyricIndex = lyric.activeLyricIndex,
                        isLyricLoading = lyric.isLyricLoading,
                        lyricError = lyric.lyricError,
                        lyricOffsetMs = lyric.lyricOffsetMs,
                        manualLyricSource = lyric.manualLyricSource
                    )
                }
            }
        }
    }

    /** 控制应用前台对歌词的按需拉取态（如退后台暂停主动拉词，回前台立即按需补拉；若桌面歌词活跃则保持拉取）。 */
    fun setLyricDemandActive(active: Boolean) {
        lyricController.setDemandActive(LyricDemandSource.APP_FOREGROUND, active)
        syncLyricState()
    }

    fun clearPlaybackNotice() {
        noticeJob?.cancel()
        noticeJob = null
        _state.update { current ->
            current.copy(
                playbackNotice = null,
                showWeakNetworkQualityHint = computeShowWeakQualityHint(current.playback, null)
            )
        }
    }

    /** 弱网下为当前曲目临时降低音质（由低到高选择严格更低的可用档位，不影响默认偏好）。 */
    fun downgradeCurrentTrackQuality() {
        val track = _state.value.playback.currentTrack
        if (track != null) {
            dismissedWeakHintTrackKey = "${track.platform.id}:${track.id}"
        }
        _state.update { it.copy(showWeakNetworkQualityHint = false) }
        playerController.downgradeCurrentTrackQuality()
    }

    /** 本曲不再弹出弱网降级轻提示条。 */
    fun dismissWeakNetworkQualityHint() {
        val track = _state.value.playback.currentTrack ?: return
        dismissedWeakHintTrackKey = "${track.platform.id}:${track.id}"
        _state.update { it.copy(showWeakNetworkQualityHint = false) }
    }

    private fun computeShowWeakQualityHint(
        playback: PlaybackState,
        notice: PlaybackNotice?
    ): Boolean {
        if (notice != null) return false
        val track = playback.currentTrack ?: return false
        if (playback.isWeakQualityDowngraded) return false
        val net = networkStatus?.value ?: return false
        if (!net.isWeakNetwork || net.isOffline) return false
        if (playback.status != PlaybackStatus.PLAYING && playback.status != PlaybackStatus.BUFFERING) return false
        val effectiveQuality = playback.activeQuality ?: playback.currentQuality
        if (!effectiveQuality.isLossless) return false
        val trackKey = "${track.platform.id}:${track.id}"
        if (dismissedWeakHintTrackKey == trackKey) return false
        val lowerCandidates = effectiveQuality.lowerQualitiesAscending()
        if (lowerCandidates.isEmpty()) return false
        val effectivePlatform = playback.activeSourcePlatform ?: track.platform
        val scriptDeclared = runCatching { supportedScriptQualities(effectivePlatform) }.getOrNull()
        val trackDeclared = track.availableQualities.takeIf { it.isNotEmpty() }?.toSet()
        return lowerCandidates.any { q ->
            (scriptDeclared == null || q in scriptDeclared) &&
                (trackDeclared == null || q in trackDeclared)
        }
    }

    fun seekTo(positionMs: Long) = playerController.seekTo(positionMs)

    fun setPreferredQuality(quality: AudioQuality) = playerController.setPreferredQuality(quality)

    fun setPlaybackSpeed(speed: Float) = playerController.setPlaybackSpeed(speed)

    fun insertNext(track: Track): Boolean = playerController.insertNext(track)

    fun toggleLyricsView() {
        _state.update { it.copy(showLyrics = !it.showLyrics) }
    }

    /** 手动重试拉取当前曲目歌词。 */
    fun retryLoadLyric() {
        lyricController.retryLoadLyric()
        syncLyricState()
    }

    fun playQueueIndex(index: Int) {
        val queue = _state.value.playback.queue
        if (index in queue.indices) {
            playerController.playQueue(queue, startIndex = index)
        }
    }

    fun removeQueueIndex(index: Int) = playerController.removeFromQueue(index)

    fun clearQueue() = playerController.clearQueue()

    /** 点击第 [index] 行歌词跳转并接管高亮。 */
    fun seekToLyricLine(index: Int) {
        lyricController.seekToLyricLine(index, playerController::seekTo)
        syncLyricState()
    }

    /** 微调当前曲目的歌词偏移（正值表示歌词整体延后），吸附 0.5 秒步进并钳制到 ±10 秒。 */
    fun nudgeLyricOffset(deltaMs: Long) {
        lyricController.nudgeLyricOffset(deltaMs)
        syncLyricState()
    }

    /** 一键归零，不二次确认；0 值会从本地存储中移除。 */
    fun resetLyricOffset() {
        lyricController.resetLyricOffset()
        syncLyricState()
    }

    /** 预留能力：为当前播放曲目搜索多平台歌词候选（不限定原平台，支持自定义关键词）。 */
    suspend fun searchLyricCandidates(
        keyword: String? = null,
        platforms: List<MusicPlatform>? = null
    ): AppResult<List<LyricSearchCandidate>> {
        val target = _state.value.playback.activeSourceTrack
            ?: _state.value.playback.currentTrack
            ?: return AppResult.Failure(AppError.UnsupportedAction("当前无正在播放的曲目"))
        return sourceRepository.searchLyricCandidates(
            track = target,
            keyword = keyword,
            platforms = platforms
        )
    }

    /** 预留能力：手动选定指定曲目作为当前歌词来源。 */
    suspend fun selectManualLyricCandidate(candidate: Track): AppResult<LyricData> {
        val targetBefore = _state.value.playback.activeSourceTrack
            ?: _state.value.playback.currentTrack
            ?: return AppResult.Failure(AppError.UnsupportedAction("当前无正在播放的曲目"))
        val targetKeyBefore = "${targetBefore.platform.id}:${targetBefore.id}"
        val result = sourceRepository.getLyricDirect(candidate)
        val targetAfter = _state.value.playback.activeSourceTrack ?: _state.value.playback.currentTrack
        val targetKeyAfter = targetAfter?.let { "${it.platform.id}:${it.id}" }
        if (result is AppResult.Success && targetKeyAfter == targetKeyBefore) {
            lyricController.applyManualLyric(candidate, result.data)
            syncLyricState()
        }
        return result
    }

    /** 预留能力：清除手选歌词源，恢复自动匹配歌词。 */
    fun resetManualLyric() {
        lyricController.clearManualLyric()
        syncLyricState()
    }

    private fun syncLyricState() {
        val lyric = lyricController.state.value
        _state.update { current ->
            current.copy(
                lyricLines = lyric.lyricLines,
                activeLyricIndex = lyric.activeLyricIndex,
                isLyricLoading = lyric.isLyricLoading,
                lyricError = lyric.lyricError,
                lyricOffsetMs = lyric.lyricOffsetMs,
                manualLyricSource = lyric.manualLyricSource
            )
        }
    }

    private fun SwitchSourceUiState.withActiveSource(playback: PlaybackState): SwitchSourceUiState {
        val original = targetTrack ?: return this
        val active = playback.activeSourceTrack?.takeIf {
            playback.isSourceSwitched && playback.currentTrack?.metadataCacheKey() == original.metadataCacheKey()
        }
        return if (activeTrack == active) this else copy(activeTrack = active)
    }

    fun openSwitchSource(track: Track) {
        switchSourceJob?.cancel()
        _switchSourceState.value = SwitchSourceUiState(
            targetTrack = track,
            isLoading = true,
            candidates = emptyList(),
            errorMessage = null
        ).withActiveSource(playerController.state.value)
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
        loadSwitchSourceCandidates(target, forceRefresh = true)
    }

    fun selectSwitchSourceCandidate(candidate: Track) {
        val target = _switchSourceState.value.targetTrack
        dismissSwitchSource()
        playerController.switchTrackSource(replacement = candidate, targetTrack = target)
    }

    private fun loadSwitchSourceCandidates(target: Track, forceRefresh: Boolean = false) {
        switchSourceJob = scope.launch {
            try {
                // 按当前已初始化脚本声明的支持平台剪枝，避免展示脚本不支持的平台导致点击换源必失败。
                val scriptPlatforms = supportedSwitchPlatforms()
                _switchSourceState.update { it.copy(originalSupported = scriptPlatforms?.contains(target.platform) != false) }
                val targetPlatforms = scriptPlatforms?.filter { it != target.platform }
                if (targetPlatforms != null && targetPlatforms.isEmpty()) {
                    _switchSourceState.update {
                        it.copy(
                            isLoading = false,
                            candidates = emptyList(),
                            errorMessage = null
                        )
                    }
                    return@launch
                }
                val result = sourceRepository.findSwitchSourceCandidates(
                    track = target,
                    platforms = targetPlatforms,
                    forceRefresh = forceRefresh
                )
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
