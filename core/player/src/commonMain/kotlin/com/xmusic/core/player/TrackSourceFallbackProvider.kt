package com.xmusic.core.player

import com.xmusic.core.model.Track
import com.xmusic.core.model.MusicPlatform

class CandidateSearch(val platform: MusicPlatform?, val query: suspend () -> List<Track>)


/**
 * 跨平台换源候选提供者接口（解耦播放器内核与音源调度仓库）。
 */
fun interface TrackSourceFallbackProvider {
    suspend fun findFallbackCandidates(track: Track): List<Track>

    /** 分平台实现可独立交付。旧提供方仍以单批返回。 */
    fun searches(original: Track): List<CandidateSearch> =
        listOf(CandidateSearch(null) { findFallbackCandidates(original) })
}
