package com.xmusic.feature.player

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
    val showLyrics: Boolean = false
)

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
