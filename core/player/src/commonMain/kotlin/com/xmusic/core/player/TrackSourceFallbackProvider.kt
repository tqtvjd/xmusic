package com.xmusic.core.player

import com.xmusic.core.model.Track

/**
 * 跨平台换源候选提供者接口（解耦播放器内核与音源调度仓库）。
 */
fun interface TrackSourceFallbackProvider {
    suspend fun findFallbackCandidates(track: Track): List<Track>
}
