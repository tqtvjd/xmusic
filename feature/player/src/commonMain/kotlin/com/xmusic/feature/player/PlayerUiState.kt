package com.xmusic.feature.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.PlaybackState

/**
 * 播放器页面不可变 UI 状态。
 */
data class PlayerUiState(
    val playback: PlaybackState = PlaybackState(),
    val lyricLines: List<LyricLine> = emptyList(),
    val activeLyricIndex: Int = -1,
    /** 当前曲目的用户级歌词偏移（毫秒），正值表示歌词整体延后，负方向同为 ±10 秒可调。 */
    val lyricOffsetMs: Long = 0L,
    val isLyricLoading: Boolean = false,
    val lyricError: String? = null,
    val showLyrics: Boolean = false,
    val playbackNotice: PlaybackNotice? = null
)

data class PlaybackNotice(val message: String, val revision: Long, val repeatError: Boolean)

/**
 * 根据当前播放时间定位应高亮的歌词行索引（纯函数，便于单测）。
 *
 * 显示定位统一使用 `播放进度 − 总偏移`，与点击歌词跳转共用 [LyricTimeline]。
 */
fun findActiveLyricIndex(
    lines: List<LyricLine>,
    positionMs: Long,
    offsetMs: Long = 0L
): Int {
    if (lines.isEmpty()) return -1
    val lookupPositionMs = LyricTimeline(offsetMs).lookupPositionMs(positionMs)
    if (lookupPositionMs < lines.first().timeMs) return -1
    var low = 0
    var high = lines.lastIndex
    var result = -1
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (lines[mid].timeMs <= lookupPositionMs) {
            result = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return result
}

/**
 * 将毫秒时长格式化为 mm:ss。
 */
fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = (totalSec / 60L).toString().padStart(2, '0')
    val sec = (totalSec % 60L).toString().padStart(2, '0')
    return "$min:$sec"
}

/**
 * 过滤多行 JS 堆栈，返回简短可读的中文错误提示。
 */
fun formatFriendlyError(error: AppError): String {
    val firstLine = error.message
        .lineSequence()
        .map { it.trim() }
        .firstOrNull { it.isNotEmpty() }
        .orEmpty()
    return when {
        error is AppError.ScriptInitFailed &&
            error.message.contains(NO_SOURCE_FAILURE_MESSAGE) ->
            "请先在「设置 - 自定义音源」中导入音源。"
        error is AppError.ScriptInitFailed -> "音源初始化失败，请检查脚本后重试。"
        firstLine.startsWith("Error:") -> firstLine.removePrefix("Error:").trim()
        firstLine.isBlank() -> "播放失败，请稍后重试"
        else -> firstLine
    }
}

private const val NO_SOURCE_FAILURE_MESSAGE = "尚未加载并初始化音源脚本"
