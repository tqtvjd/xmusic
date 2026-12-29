package com.xmusic.core.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 独立歌词会话状态快照，供全屏播放页、桌面悬浮歌词、锁屏与蓝牙歌词共同消费。
 */
data class LyricSessionState(
    val trackKey: String? = null,
    val lyricLines: List<LyricLine> = emptyList(),
    val activeLyricIndex: Int = -1,
    val isLyricLoading: Boolean = false,
    val lyricError: String? = null,
    val lyricOffsetMs: Long = 0L,
    /** 当前歌词是否包含逐字卡拉 OK 时间轴。 */
    val isWordByWord: Boolean = false,
    /** 用户手动选定的歌词来源曲目（未手选或切歌后为 null）。 */
    val manualLyricSource: Track? = null
)

/**
 * 独立歌词管理控制器：负责切歌拉词（SWR 缓存优先）、多消费者按需加载门控、
 * 曲目级时间偏移管理以及点击歌词的高亮接管推导。
 */
class LyricController(
    private val lyricProvider: LyricProvider,
    private val scope: CoroutineScope,
    private val lyricOffsetStore: LyricOffsetStore = LyricOffsetStore(NoOpLyricOffsetStorage),
    initialDemandActive: Boolean = true
) {
    private val _state = MutableStateFlow(LyricSessionState())
    val state: StateFlow<LyricSessionState> = _state.asStateFlow()

    private val activeDemands = MutableStateFlow(
        if (initialDemandActive) setOf(LyricDemandSource.APP_FOREGROUND) else emptySet()
    )

    private val demandActive: Boolean get() = activeDemands.value.isNotEmpty()

    private var currentTrack: Track? = null
    private var lastPositionMs: Long = 0L
    private var loadedLyricTrackKey: String? = null
    private var loadedOffsetTrackKey: String? = null
    private var manualLyricTrackKey: String? = null

    /** 用户点击歌词后的高亮接管区间；为空时高亮完全由播放位置推导。 */
    private var lyricPin: LyricHighlightPin? = null
    private var lyricJob: Job? = null
    private var playbackCollectJob: Job? = null

    /**
     * 绑定到全局 [AudioPlayerController]，在应用级自动响应切歌与进度变化，
     * 使后台冷启动桌面歌词（无 [PlayerViewModel] 场景）也能独立运行。
     */
    fun attach(playerController: AudioPlayerController) {
        if (playbackCollectJob?.isActive == true) return
        val initial = playerController.state.value
        onPlaybackChanged(initial.activeSourceTrack ?: initial.currentTrack, initial.positionMs)
        playbackCollectJob = scope.launch {
            playerController.state.collect { playback ->
                onPlaybackChanged(playback.activeSourceTrack ?: playback.currentTrack, playback.positionMs)
            }
        }
    }

    /**
     * 兼容单消费者门控入口：默认映射到 [LyricDemandSource.APP_FOREGROUND]。
     */
    fun setDemandActive(active: Boolean) {
        setDemandActive(LyricDemandSource.APP_FOREGROUND, active)
    }

    /**
     * 按消费者来源更新歌词按需门控（如应用前台、桌面悬浮歌词、蓝牙歌词）。
     *
     * 只要仍有任一消费者活跃，后台切歌就会继续拉词与更新活跃行；
     * 所有消费者都失活时，取消在途搜词，但保留已加载完成的歌词防止切回闪白。
     */
    fun setDemandActive(source: LyricDemandSource, active: Boolean) {
        var wasActive = false
        var nowActive = false
        var changed = false
        activeDemands.update { current ->
            wasActive = current.isNotEmpty()
            val updated = if (active) current + source else current - source
            changed = updated != current
            nowActive = updated.isNotEmpty()
            updated
        }
        if (!changed || wasActive == nowActive) return

        if (!nowActive) {
            if (lyricJob?.isActive == true) {
                lyricJob?.cancel()
                lyricJob = null
                loadedLyricTrackKey = null
                _state.update { current ->
                    if (current.lyricLines.isEmpty()) {
                        current.copy(isLyricLoading = false, lyricError = null)
                    } else {
                        current.copy(isLyricLoading = false)
                    }
                }
            }
            return
        }
        val track = currentTrack ?: return
        val key = track.lyricOffsetKey()
        if (manualLyricTrackKey == key) {
            loadedLyricTrackKey = key
            return
        }
        if (loadedLyricTrackKey != key) {
            loadedLyricTrackKey = key
            loadLyricForTrack(track)
        }
    }

    /** 当前是否至少有一个消费者处于活跃状态。 */
    fun hasActiveDemand(): Boolean = demandActive

    /** 响应播控曲目或进度变化。 */
    fun onPlaybackChanged(track: Track?, positionMs: Long) {
        currentTrack = track
        lastPositionMs = positionMs
        val trackKey = track?.lyricOffsetKey()

        // 切歌时按「平台 + 曲目标识」恢复用户偏移；无曲目时归零
        if (trackKey != loadedOffsetTrackKey) {
            loadedOffsetTrackKey = trackKey
            lyricPin = null
            _state.update {
                it.copy(
                    trackKey = trackKey,
                    lyricOffsetMs = track?.let(lyricOffsetStore::offsetFor) ?: 0L
                )
            }
        }

        if (track == null) {
            loadedLyricTrackKey = null
            manualLyricTrackKey = null
            lyricJob?.cancel()
            lyricJob = null
            _state.update {
                it.copy(
                    trackKey = null,
                    lyricLines = emptyList(),
                    activeLyricIndex = -1,
                    isLyricLoading = false,
                    lyricError = null,
                    isWordByWord = false,
                    manualLyricSource = null
                )
            }
            return
        }

        if (trackKey != loadedLyricTrackKey) {
            if (manualLyricTrackKey != null && manualLyricTrackKey != trackKey) {
                manualLyricTrackKey = null
                _state.update { it.copy(manualLyricSource = null) }
            }
            if (manualLyricTrackKey == trackKey) {
                loadedLyricTrackKey = trackKey
            } else if (demandActive) {
                loadedLyricTrackKey = trackKey
                loadLyricForTrack(track)
            } else {
                // 后台无消费者且切歌时清空上一首歌词、取消旧请求并复位 loadedLyricTrackKey，
                // 避免「A -> 后台切 B -> 后台切回 A -> 回前台」误判已加载导致永久空白。
                val needClear = loadedLyricTrackKey != null ||
                    lyricJob != null ||
                    _state.value.lyricLines.isNotEmpty() ||
                    _state.value.isLyricLoading ||
                    _state.value.lyricError != null ||
                    _state.value.manualLyricSource != null
                loadedLyricTrackKey = null
                if (needClear) {
                    lyricJob?.cancel()
                    lyricJob = null
                    lyricPin = null
                    _state.update {
                        it.copy(
                            trackKey = trackKey,
                            lyricLines = emptyList(),
                            activeLyricIndex = -1,
                            isLyricLoading = false,
                            lyricError = null,
                            isWordByWord = false,
                            manualLyricSource = null
                        )
                    }
                }
                return
            }
        }

        if (!demandActive && _state.value.lyricLines.isEmpty()) return

        val nextActiveIndex = resolveActiveLyricIndex(
            _state.value.lyricLines,
            positionMs,
            _state.value.lyricOffsetMs
        )
        if (nextActiveIndex != _state.value.activeLyricIndex) {
            _state.update { it.copy(activeLyricIndex = nextActiveIndex) }
        }
    }

    /** 手动重试拉取当前曲目歌词。 */
    fun retryLoadLyric() {
        val track = currentTrack ?: return
        manualLyricTrackKey = null
        loadedLyricTrackKey = track.lyricOffsetKey()
        loadLyricForTrack(track)
    }

    /**
     * 应用用户手动选定的歌词源，不覆盖自动缓存且仅对当前曲目会话生效；切歌时自动清空。
     */
    fun applyManualLyric(sourceTrack: Track, lyric: LyricData) {
        val track = currentTrack ?: return
        val key = track.lyricOffsetKey()
        lyricJob?.cancel()
        lyricJob = null
        lyricPin = null
        manualLyricTrackKey = key
        loadedLyricTrackKey = key
        _state.update { state ->
            state.copy(
                trackKey = key,
                lyricLines = lyric.lines,
                activeLyricIndex = resolveActiveLyricIndex(
                    lyric.lines,
                    lastPositionMs,
                    state.lyricOffsetMs
                ),
                isLyricLoading = false,
                lyricError = null,
                isWordByWord = lyric.isWordByWord,
                manualLyricSource = sourceTrack
            )
        }
    }

    /** 清除手动选定的歌词源并恢复默认歌词加载。 */
    fun clearManualLyric() {
        val track = currentTrack ?: return
        manualLyricTrackKey = null
        loadedLyricTrackKey = track.lyricOffsetKey()
        loadLyricForTrack(track)
    }

    /**
     * 点击第 [index] 行歌词跳转：跳转位置 = 该行时间戳 + 总偏移，与显示定位共用 [LyricTimeline]。
     * 同时接管高亮，直到播放位置走到下一行为止。
     */
    fun seekToLyricLine(index: Int, onSeek: (Long) -> Unit) {
        val current = _state.value
        val line = current.lyricLines.getOrNull(index) ?: return
        lyricPin = lyricHighlightPin(current.lyricLines, index, current.lyricOffsetMs)
        // 暂停状态下播控不会回传新进度，这里直接落一次高亮，保证点击立即生效
        _state.update { it.copy(activeLyricIndex = index) }
        onSeek(LyricTimeline(current.lyricOffsetMs).seekPositionMs(line.timeMs))
    }

    /** 微调当前曲目的歌词偏移（正值表示歌词整体延后），吸附 0.5 秒步进并钳制到 ±10 秒。 */
    fun nudgeLyricOffset(deltaMs: Long) {
        updateLyricOffset(_state.value.lyricOffsetMs + deltaMs)
    }

    /** 一键归零，不二次确认；0 值会从本地存储中移除。 */
    fun resetLyricOffset() {
        updateLyricOffset(0L)
    }

    private fun updateLyricOffset(requestedMs: Long) {
        val track = currentTrack ?: return
        val applied = lyricOffsetStore.set(track, requestedMs)
        lyricPin = null
        _state.update {
            it.copy(
                lyricOffsetMs = applied,
                activeLyricIndex = findActiveLyricIndex(
                    it.lyricLines,
                    lastPositionMs,
                    applied
                )
            )
        }
    }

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
        val trackKey = track.lyricOffsetKey()
        _state.update {
            it.copy(
                trackKey = trackKey,
                lyricLines = emptyList(),
                activeLyricIndex = -1,
                isLyricLoading = true,
                lyricError = null,
                isWordByWord = false,
                manualLyricSource = null
            )
        }
        lyricJob = scope.launch {
            val result = lyricProvider.resolveLyric(track) { cached ->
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
                                lyricError = friendlyError,
                                isWordByWord = false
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
                    lastPositionMs,
                    state.lyricOffsetMs
                ),
                isLyricLoading = false,
                lyricError = null,
                isWordByWord = lyric.isWordByWord
            )
        }
    }
}
