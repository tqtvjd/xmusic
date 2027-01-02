package com.xmusic.feature.player

import com.xmusic.core.model.AppError
import com.xmusic.core.model.LyricLine
import com.xmusic.core.model.PlaybackState
import com.xmusic.core.model.Track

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
    val manualLyricSource: Track? = null,
    val showLyrics: Boolean = false,
    val playbackNotice: PlaybackNotice? = null,
    /** 弱网下正在播放无损音质且存在更低可用音质时展示一键降级轻提示条。 */
    val showWeakNetworkQualityHint: Boolean = false
)

data class PlaybackNotice(val message: String, val revision: Long, val repeatError: Boolean)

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
 * 剩余时长（毫秒，按秒向上取整）：以「显示总时长（向下取整）」减「已播（向下取整）」得出，
 * 保证「已播 + 剩余 = 总时长」恒成立，不会出现已播 04:28 而剩余 00:00 的情况。
 */
fun remainingTimeMs(durationMs: Long, positionMs: Long): Long {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val elapsedSec = (positionMs / 1000L).coerceIn(0L, totalSec)
    return (totalSec - elapsedSec) * 1000L
}

/**
 * 将剩余时长格式化为 `-mm:ss`，负号是剩余模式的视觉标识；格式与 [formatTimeMs] 完全一致，不另设格式化路径。
 */
fun formatRemainingTimeMs(durationMs: Long, positionMs: Long): String =
    "-" + formatTimeMs(remainingTimeMs(durationMs, positionMs))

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
