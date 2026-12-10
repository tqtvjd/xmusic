package com.xmusic.core.source

import com.xmusic.core.model.MusicPlatform
import com.xmusic.core.model.Track

/**
 * 聚合搜索结果合并与相关性排序器（参考洛雪音乐多源聚合搜索排序策略）：
 * 按歌名/歌手/专辑的匹配度、多词项命中率以及平台内原排名先验综合打分，
 * 在高相关度优先的基础上使各平台优质结果自然交错，并按平台与曲目 ID 去重。
 */
internal object AggregateSearchSorter {

    private val whitespaceRegex = Regex("\\s+")

    private data class ScoredTrack(
        val track: Track,
        val score: Double,
        val indexInPlatform: Int,
        val platformOrder: Int
    )

    fun mergeAndSort(
        keyword: String,
        platformResults: List<Pair<MusicPlatform, List<Track>>>
    ): List<Track> {
        val normKeyword = keyword.trim().lowercase()
        if (normKeyword.isEmpty() || platformResults.isEmpty()) {
            return platformResults.flatMap { it.second }
                .distinctBy { "${it.platform.id}_${it.id}" }
        }

        val tokens = normKeyword.split(whitespaceRegex).filter { it.isNotEmpty() }
        val keywordChars = normKeyword.filterNot { it.isWhitespace() }.toSet()

        val scored = buildList {
            platformResults.forEachIndexed { platformOrder, (_, tracks) ->
                tracks.forEachIndexed { indexInPlatform, track ->
                    val score = computeScore(
                        track = track,
                        normKeyword = normKeyword,
                        tokens = tokens,
                        keywordChars = keywordChars,
                        indexInPlatform = indexInPlatform
                    )
                    add(
                        ScoredTrack(
                            track = track,
                            score = score,
                            indexInPlatform = indexInPlatform,
                            platformOrder = platformOrder
                        )
                    )
                }
            }
        }

        return scored
            .sortedWith(
                compareByDescending<ScoredTrack> { it.score }
                    .thenBy { it.indexInPlatform }
                    .thenBy { it.platformOrder }
            )
            .map { it.track }
            .distinctBy { "${it.platform.id}_${it.id}" }
    }

    private fun computeScore(
        track: Track,
        normKeyword: String,
        tokens: List<String>,
        keywordChars: Set<Char>,
        indexInPlatform: Int
    ): Double {
        val name = track.name.trim().lowercase()
        val artist = track.artist.trim().lowercase()
        val album = track.album.trim().lowercase()

        var score = 0.0

        // 1. 整体关键词精确/前缀/包含匹配
        when {
            name == normKeyword -> score += 120.0
            name.startsWith(normKeyword) -> score += 75.0
            name.contains(normKeyword) -> score += 55.0
        }
        when {
            artist == normKeyword -> score += 50.0
            artist.contains(normKeyword) -> score += 30.0
        }
        if (album.isNotEmpty() && album.contains(normKeyword)) {
            score += 12.0
        }

        // 2. 多词项命中（如“周杰伦 晴天”）
        if (tokens.size > 1) {
            val combined = "$name $artist $album"
            var allHit = true
            for (token in tokens) {
                var tokenHit = false
                if (name == token) {
                    score += 40.0
                    tokenHit = true
                } else if (name.contains(token)) {
                    score += 25.0
                    tokenHit = true
                }
                if (artist.contains(token)) {
                    score += 20.0
                    tokenHit = true
                }
                if (album.isNotEmpty() && album.contains(token)) {
                    score += 8.0
                    tokenHit = true
                }
                if (!tokenHit && !combined.contains(token)) {
                    allHit = false
                }
            }
            if (allHit) {
                score += 45.0
            }
        }

        // 3. 字符覆盖率微调
        if (keywordChars.isNotEmpty()) {
            val targetChars = "$name$artist".toSet()
            val hitCount = keywordChars.count { it in targetChars }
            score += (hitCount.toDouble() / keywordChars.size) * 20.0
        }

        // 4. 平台内原排名先验（同分时各平台头部结果自然交错）
        score += 20.0 / (indexInPlatform + 1)

        return score
    }
}
