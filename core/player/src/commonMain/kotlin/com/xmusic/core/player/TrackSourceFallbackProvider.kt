package com.xmusic.core.player

import com.xmusic.core.model.AudioQuality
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

    /** 支持按目标音质前置裁剪候选平台（如音质优先一阶段跳过不支持目标高音质的平台）。 */
    fun searches(original: Track, requiredQuality: AudioQuality?): List<CandidateSearch> =
        searches(original)

    /** 仅查询已持久化的跨平台异源映射，不发起任何网络请求。 */
    suspend fun cachedCandidates(
        original: Track,
        requiredQuality: AudioQuality? = null
    ): List<Track> = emptyList()
}
