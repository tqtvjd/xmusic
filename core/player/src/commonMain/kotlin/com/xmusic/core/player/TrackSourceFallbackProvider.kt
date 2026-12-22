package com.xmusic.core.player

import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track

/**
 * 单个候选平台的搜源结果：用显式结果类型区分命中、平台失败（计入熔断分）与可忽略错误（如断网/脚本未就绪）。
 */
sealed interface CandidateSearchResult {
    data class Found(val tracks: List<Track>) : CandidateSearchResult
    data object Failed : CandidateSearchResult
    data object Ignored : CandidateSearchResult
}

class CandidateSearch(
    val platform: MusicPlatform?,
    val query: suspend () -> CandidateSearchResult
)

/**
 * 跨平台换源候选提供者接口（解耦播放器内核与音源调度仓库）。
 */
fun interface TrackSourceFallbackProvider {
    suspend fun findFallbackCandidates(track: Track): List<Track>

    /** 分平台实现可独立交付。旧提供方仍以单批返回。 */
    fun searches(original: Track): List<CandidateSearch> =
        listOf(CandidateSearch(null) { CandidateSearchResult.Found(findFallbackCandidates(original)) })
}
