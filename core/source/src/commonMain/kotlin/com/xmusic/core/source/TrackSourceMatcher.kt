package com.xmusic.core.source

import com.xmusic.core.model.SwitchSourceCandidate
import com.xmusic.core.model.Track
import kotlin.math.abs

/**
 * 跨平台同曲匹配打分与候选排序器（供自动/手动换源与歌词兜底复用）。
 */
object TrackSourceMatcher {

    const val MIN_SWITCH_MATCH_SCORE: Int = 5
    const val MIN_LYRIC_MATCH_SCORE: Int = 4

    /**
     * 计算候选曲目与目标曲目的同曲匹配分数；返回 -1 表示不匹配。
     */
    fun matchScore(target: Track, candidate: Track): Int {
        val targetName = normalize(target.name)
        val candidateName = normalize(candidate.name)
        if (targetName.isEmpty() || candidateName.isEmpty()) return -1

        val nameScore = when {
            targetName == candidateName -> 4
            targetName.contains(candidateName) || candidateName.contains(targetName) -> 2
            else -> return -1
        }

        val targetSingers = splitSingers(target.artist)
        val candidateSingers = splitSingers(candidate.artist)
        val singerScore = when {
            targetSingers.isEmpty() || candidateSingers.isEmpty() -> 1
            targetSingers.any { t ->
                candidateSingers.any { c -> c == t || c.contains(t) || t.contains(c) }
            } -> 3
            else -> 0
        }
        if (nameScore <= 2 && singerScore == 0) return -1

        val albumScore = if (
            target.album.isNotBlank() &&
            normalize(target.album) == normalize(candidate.album)
        ) 1 else 0

        val durationScore = if (target.durationMs > 0L && candidate.durationMs > 0L) {
            val diff = abs(target.durationMs - candidate.durationMs)
            when {
                diff <= 5_000L -> 2
                diff <= 15_000L -> 1
                else -> 0
            }
        } else {
            0
        }

        return nameScore + singerScore + albumScore + durationScore
    }

    /**
     * 按匹配分数生成展示标签。
     */
    fun matchLabel(score: Int): String = when {
        score >= 9 -> "最佳匹配"
        score >= 7 -> "高匹配"
        else -> "同曲候选"
    }

    /**
     * 对跨平台搜索到的候选曲目进行过滤、去重与排序（每个平台最多保留 2 首最佳候选）。
     */
    fun rankCandidates(
        target: Track,
        candidates: List<Track>,
        minScore: Int = MIN_SWITCH_MATCH_SCORE,
        maxPerPlatform: Int = 2
    ): List<SwitchSourceCandidate> {
        val scored = candidates
            .asSequence()
            .filterNot { it.platform == target.platform && it.id == target.id }
            .distinctBy { it.platform to it.id }
            .mapNotNull { candidate ->
                val score = matchScore(target, candidate)
                if (score >= minScore) {
                    SwitchSourceCandidate(
                        track = candidate,
                        score = score,
                        matchLabel = matchLabel(score)
                    )
                } else {
                    null
                }
            }
            .sortedWith(
                compareByDescending<SwitchSourceCandidate> { it.score }
                    .thenBy { candidate ->
                        if (target.durationMs > 0L && candidate.track.durationMs > 0L) {
                            abs(target.durationMs - candidate.track.durationMs)
                        } else {
                            Long.MAX_VALUE
                        }
                    }
            )
            .toList()

        val perPlatformCount = mutableMapOf<com.xmusic.core.model.MusicPlatform, Int>()
        return scored.filter { candidate ->
            val current = perPlatformCount[candidate.track.platform] ?: 0
            if (current < maxPerPlatform) {
                perPlatformCount[candidate.track.platform] = current + 1
                true
            } else {
                false
            }
        }
    }

    private fun normalize(text: String): String =
        text.lowercase().filter { it.isLetterOrDigit() }

    private fun splitSingers(artist: String): List<String> =
        artist.split('/', '、', '&', ',', '，', ';', '；', '|')
            .map { normalize(it) }
            .filter { it.isNotEmpty() }
}
