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
    val isLyricLoading: Boolean = false,
    val lyricError: String? = null,
    val showLyrics: Boolean = false,
    val playbackNotice: PlaybackNotice? = null
)

data class PlaybackNotice(val message: String, val revision: Long, val repeatError: Boolean)

/**
 * 根据当前播放时间定位应高亮的歌词行索引（纯函数，便于单测）。
 */
fun findActiveLyricIndex(lines: List<LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty() || positionMs < lines.first().timeMs) return -1
    var low = 0
    var high = lines.lastIndex
    var result = -1
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (lines[mid].timeMs <= positionMs) {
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
