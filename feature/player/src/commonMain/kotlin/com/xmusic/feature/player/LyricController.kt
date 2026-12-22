package com.xmusic.feature.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.AppResult
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.Track
import com.xmusic.core.source.MusicSourceRepository
import com.xmusic.core.source.metadataCacheKey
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
 * 独立歌词会话状态快照，可供播放页、桌面歌词或锁屏歌词复用。
 */
data class LyricSessionState(
    val lyricLines: List<LyricLine> = emptyList(),
    val activeLyricIndex: Int = -1,
    val isLyricLoading: Boolean = false,
    val lyricError: String? = null,
    val lyricOffsetMs: Long = 0L
)

/**
 * 独立歌词管理控制器：负责切歌拉词（SWR 缓存优先）、按需加载门控、
 * 曲目级时间偏移管理以及点击歌词的高亮接管推导。
 */
class LyricController(
    private val sourceRepository: MusicSourceRepository,
    private val scope: CoroutineScope,
    private val lyricOffsetStore: LyricOffsetStore = LyricOffsetStore(NoOpLyricOffsetStorage),
    initialDemandActive: Boolean = true
) {
    private val _state = MutableStateFlow(LyricSessionState())
    val state: StateFlow<LyricSessionState> = _state.asStateFlow()

    private var demandActive: Boolean = initialDemandActive
    private var currentTrack: Track? = null
    private var lastPositionMs: Long = 0L
    private var loadedLyricTrackKey: String? = null
    private var loadedOffsetTrackKey: String? = null

    /** 用户点击歌词后的高亮接管区间；为空时高亮完全由播放位置推导。 */
    private var lyricPin: LyricHighlightPin? = null
    private var lyricJob: Job? = null

    /**
     * 控制是否允许主动拉取歌词（例如应用退至后台时暂停无谓的跨平台搜词，回前台立即按需补拉）。
     */
    fun setDemandActive(active: Boolean) {
        if (demandActive == active) return
        demandActive = active
        if (!active) {
            // 退后台时若仍在拉词，立即取消在途跨平台搜词并复位已加载键，回前台后重新拉取；
            // 若歌词已加载完成，则保留当前歌词，切多任务返回时不闪白。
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
        val key = track.metadataCacheKey()
        if (loadedLyricTrackKey != key) {
            loadedLyricTrackKey = key
            loadLyricForTrack(track)
        }
    }

    /** 响应播控曲目或进度变化。 */
    fun onPlaybackChanged(track: Track?, positionMs: Long) {
        currentTrack = track
        lastPositionMs = positionMs
        val trackKey = track?.metadataCacheKey()

        // 切歌时按「平台 + 曲目标识」恢复用户偏移；无曲目时归零
        val offsetKey = track?.lyricOffsetKey()
        if (offsetKey != loadedOffsetTrackKey) {
            loadedOffsetTrackKey = offsetKey
            lyricPin = null
            _state.update {
                it.copy(lyricOffsetMs = track?.let(lyricOffsetStore::offsetFor) ?: 0L)
            }
        }

        if (track == null) {
            loadedLyricTrackKey = null
            lyricJob?.cancel()
            lyricJob = null
            _state.update {
                it.copy(
                    lyricLines = emptyList(),
                    activeLyricIndex = -1,
                    isLyricLoading = false,
                    lyricError = null
                )
            }
            return
        }

        if (trackKey != loadedLyricTrackKey) {
            if (demandActive) {
                loadedLyricTrackKey = trackKey
                loadLyricForTrack(track)
            } else {
                // 后台切歌时清空上一首歌词、取消旧请求并复位 loadedLyricTrackKey，
                // 避免「A -> 后台切 B -> 后台切回 A -> 回前台」误判已加载导致永久空白。
                val needClear = loadedLyricTrackKey != null ||
                    lyricJob != null ||
                    _state.value.lyricLines.isNotEmpty() ||
                    _state.value.isLyricLoading ||
                    _state.value.lyricError != null
                loadedLyricTrackKey = null
                if (needClear) {
                    lyricJob?.cancel()
                    lyricJob = null
                    lyricPin = null
                    _state.update {
                        it.copy(
                            lyricLines = emptyList(),
                            activeLyricIndex = -1,
                            isLyricLoading = false,
                            lyricError = null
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
        loadedLyricTrackKey = track.metadataCacheKey()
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
                    lastPositionMs,
                    state.lyricOffsetMs
                ),
                isLyricLoading = false,
                lyricError = null
            )
        }
    }
}
