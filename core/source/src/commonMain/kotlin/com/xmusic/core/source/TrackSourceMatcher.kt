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

        // 版本一致性校验：拦截伴奏/纯音乐错配，并压低 Live/DJ/Remix/翻唱等异版本优先级。
        val targetAccompaniment = hasAnyTag(target.name, ACCOMPANIMENT_TAGS)
        val candidateAccompaniment = hasAnyTag(candidate.name, ACCOMPANIMENT_TAGS)
        if (targetAccompaniment != candidateAccompaniment) return -1

        val baseScore = nameScore + singerScore + albumScore + durationScore
        val targetVariant = variantKind(target.name)
        val candidateVariant = variantKind(candidate.name)
        return when {
            targetVariant == candidateVariant -> baseScore + if (targetVariant != null) 1 else 0
            candidateVariant == VariantKind.REMIX_OR_COVER || targetVariant == VariantKind.REMIX_OR_COVER ->
                (baseScore - 2).coerceAtLeast(0)
            else -> {
                // 同歌手 Live 版保留为低优先级兜底候选，但压低在录音室版之后。
                if (baseScore > MIN_SWITCH_MATCH_SCORE) (baseScore - 2).coerceAtLeast(MIN_SWITCH_MATCH_SCORE)
                else baseScore
            }
        }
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

    private enum class VariantKind { LIVE, REMIX_OR_COVER }

    private val ACCOMPANIMENT_TAGS = listOf(
        "伴奏", "纯音乐", "消音", "卡拉ok", "karaoke", "instrumental", "accompaniment", "offvocal", "inst"
    )
    private val LIVE_TAGS = listOf("live", "现场", "演唱会", "音乐节")
    private val REMIX_OR_COVER_TAGS = listOf("dj", "remix", "翻唱", "cover", "电音", "串烧")

    private fun hasAnyTag(rawName: String, tags: List<String>): Boolean {
        val lower = rawName.lowercase()
        val normalized = normalize(rawName)
        return tags.any { tag ->
            if (tag.all { it.isLetter() && it.code < 128 }) {
                Regex("(?<![a-z0-9])$tag(?![a-z0-9])").containsMatchIn(lower)
            } else {
                normalized.contains(tag)
            }
        }
    }

    private fun variantKind(rawName: String): VariantKind? = when {
        hasAnyTag(rawName, REMIX_OR_COVER_TAGS) -> VariantKind.REMIX_OR_COVER
        hasAnyTag(rawName, LIVE_TAGS) -> VariantKind.LIVE
        else -> null
    }

    private fun normalize(text: String): String =
        text.lowercase().filter { it.isLetterOrDigit() }

    private fun splitSingers(artist: String): List<String> =
        artist.split('/', '、', '&', ',', '，', ';', '；', '|')
            .map { normalize(it) }
            .filter { it.isNotEmpty() }
}
