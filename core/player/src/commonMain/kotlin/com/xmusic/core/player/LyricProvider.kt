package com.xmusic.core.player

import com.xmusic.core.model.AppResult
import com.xmusic.core.model.LyricData
import com.xmusic.core.model.Track

/**
 * 跨平台歌曲歌词提供者（遵循 [TrackCoverProvider] 同款解耦契约，
 * 使 `core:player` 无需反向依赖 `core:source`）。
 */
fun interface LyricProvider {
    /**
     * 获取歌曲歌词；若存在过期缓存可先通过 [onStale] 回调立即展示，再返回最新结果。
     */
    suspend fun resolveLyric(track: Track, onStale: (LyricData) -> Unit): AppResult<LyricData>
}

/**
 * 歌词按需拉取消费者来源。
 *
 * 只要至少有一个消费者处于活跃状态，[LyricController] 就会在切歌时自动拉词并维护高亮行；
 * 全部消费者都不活跃时暂停后台无谓的跨平台搜词。
 */
enum class LyricDemandSource {
    /** 应用主界面处于前台。 */
    APP_FOREGROUND,
    /** 桌面悬浮歌词处于显示态。 */
    DESKTOP_LYRIC,
    /** 蓝牙 AVRCP 车载歌词等外部消费方（预留）。 */
    BLUETOOTH_AVRCP
}

/**
 * 底层播放引擎进度校准消费者来源。
 *
 * 只要至少有一个消费者处于活跃状态，播放中就会保持定时进度锚点校准，
 * 避免退后台后桌面歌词进度停滞。
 */
enum class ProgressDemandSource {
    /** 应用主界面处于前台。 */
    APP_FOREGROUND,
    /** 桌面悬浮歌词处于显示态。 */
    DESKTOP_LYRIC,
    /** 蓝牙车载 AVRCP 歌词推送活跃态。 */
    BLUETOOTH_AVRCP
}
