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
    const val DEFAULT_MAX_PER_PLATFORM: Int = 6
    private const val TRIAL_DURATION_CEILING_MS: Long = 32_000L
    private const val DURATION_MISMATCH_THRESHOLD_MS: Long = 30_000L
    private const val PARTIAL_SINGER_MAX_DURATION_DIFF_MS: Long = 6_000L
    private const val REMIX_MAX_DURATION_DIFF_MS: Long = 10_000L

    /**
     * 换源搜索词对：`primary` 为“清洗后歌名 + 主歌手”，`fallbackNameOnly` 为“清洗后纯歌名”（仅在两者不同时非空）。
     */
    data class SearchKeywords(
        val primary: String,
        val fallbackNameOnly: String?
    )

    /**
     * 构造清洗后的换源搜索关键词：
     * - 剥离非版本类装饰括号与破折号副标题（如影视 OST 说明），保留核心歌名；
     * - 歌手仅取首位主歌手并去掉括号英文别名，避免长词/多歌手在部分平台搜空。
     */
    fun buildSearchKeywords(track: Track): SearchKeywords {
        val cleanName = stripDecorativeSuffix(track.name, preserveVersionTags = true).ifBlank { track.name.trim() }
        val primaryArtist = extractPrimaryArtist(track.artist)
        val primary = listOf(cleanName, primaryArtist)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()
        val fallback = cleanName.takeIf { it.isNotBlank() && it != primary }
        return SearchKeywords(primary = primary, fallbackNameOnly = fallback)
    }

    /**
     * 计算候选曲目与目标曲目的同曲匹配分数；返回 -1 表示不匹配。
     * @param strictDurationFilter 为 true 时启用标称时长硬筛（自动/手动换源与跨平台歌词匹配均默认启用，剔除 30 秒试听切片与非异版本异时长错歌）。
     * @param allowSingerMismatch 为 true 时，当双方均有歌手但歌手完全不匹配时，仅在非单曲同名专辑完全一致且时长高度接近（≤ 3s）的极强证据下放行（用于跨语种艺名换源）；歌词匹配应保持 false，严禁同名异歌手错配。
     */
    fun matchScore(
        target: Track,
        candidate: Track,
        strictDurationFilter: Boolean = true,
        allowSingerMismatch: Boolean = false
    ): Int {
        val targetRaw = normalize(target.name)
        val candidateRaw = normalize(candidate.name)
        if (targetRaw.isEmpty() || candidateRaw.isEmpty()) return -1

        val targetCore = normalize(stripDecorativeSuffix(target.name, preserveVersionTags = false)).ifEmpty { targetRaw }
        val candidateCore = normalize(stripDecorativeSuffix(candidate.name, preserveVersionTags = false)).ifEmpty { candidateRaw }

        val targetSingerGroups = splitSingerGroups(target.artist)
        val candidateSingerGroups = splitSingerGroups(candidate.artist)
        val targetSingers = targetSingerGroups.flatten().distinct()
        val candidateSingers = candidateSingerGroups.flatten().distinct()
        val matchedTargetGroups = targetSingerGroups.count { group ->
            group.any { t ->
                candidateSingers.any { c -> c == t || c.contains(t) || t.contains(c) }
            }
        }
        val matchedCandidateGroups = candidateSingerGroups.count { group ->
            group.any { c ->
                targetSingers.any { t -> c == t || c.contains(t) || t.contains(c) }
            }
        }
        val isPartialSingerOverlap = targetSingerGroups.isNotEmpty() &&
            candidateSingerGroups.isNotEmpty() &&
            matchedTargetGroups > 0 &&
            (matchedTargetGroups < targetSingerGroups.size || matchedCandidateGroups < candidateSingerGroups.size)

        val singerScore = when {
            targetSingers.isEmpty() || candidateSingers.isEmpty() -> 1
            matchedTargetGroups > 0 -> 3
            else -> 0
        }

        // 版本一致性校验：拦截伴奏/纯音乐错配，并识别 Live/DJ/Remix/翻唱异版本。
        val targetAccompaniment = hasAnyTag(target.name, ACCOMPANIMENT_TAGS)
        val candidateAccompaniment = hasAnyTag(candidate.name, ACCOMPANIMENT_TAGS)
        if (targetAccompaniment != candidateAccompaniment) return -1

        val targetVariant = variantKind(target.name)
        val candidateVariant = variantKind(candidate.name)
        if (targetVariant != candidateVariant && singerScore == 0) return -1

        val nameScore = when {
            targetRaw == candidateRaw -> 4
            targetCore == candidateCore && (targetVariant == candidateVariant || singerScore > 0) -> 4
            targetCore.contains(candidateCore) || candidateCore.contains(targetCore) ||
                targetRaw.contains(candidateRaw) || candidateRaw.contains(targetRaw) -> 2
            else -> return -1
        }
        if (nameScore <= 2 && singerScore == 0) return -1

        val normTargetAlbum = normalize(target.album)
        val normCandidateAlbum = normalize(candidate.album)
        val albumMatched = normTargetAlbum.isNotEmpty() && normTargetAlbum == normCandidateAlbum
        val albumScore = if (albumMatched) 1 else 0

        // 双方均有歌手且完全不匹配时，严防同名异歌手错配（如《水星逆行》不同歌手单曲）：
        // 歌词匹配等场景直接拦截；换源场景仅在非单曲同名专辑完全一致且时长差 ≤ 3s 的极强证据下才允许跨语种艺名兜底。
        if (singerScore == 0) {
            val albumCore = normalize(stripSingleAlbumSuffix(target.album))
            val strongAlbumEvidence = albumMatched &&
                normTargetAlbum != targetRaw &&
                normTargetAlbum != targetCore &&
                albumCore.isNotEmpty() &&
                albumCore != targetRaw &&
                albumCore != targetCore
            val strongDurationEvidence = target.durationMs > 0L &&
                candidate.durationMs > 0L &&
                abs(target.durationMs - candidate.durationMs) <= 3_000L
            if (!allowSingerMismatch || !strongAlbumEvidence || !strongDurationEvidence) {
                return -1
            }
        }

        // 元数据标称时长预筛：零成本剔除 30 秒试听切片及非异版本异时长错歌。
        // 仅当目标曲目自身标称 > 32s 时启用，防止目标曲目元数据被标为试听时长时误杀完整版。
        if (strictDurationFilter &&
            target.durationMs > TRIAL_DURATION_CEILING_MS &&
            candidate.durationMs > 0L
        ) {
            if (candidate.durationMs <= TRIAL_DURATION_CEILING_MS) {
                return -1
            }
            val diff = abs(target.durationMs - candidate.durationMs)
            // 合唱 vs 独唱等部分歌手重叠时，若时长差超过 6s，极可能是同名异曲（如《月亮照山川 - 窝窝/如風》vs《月亮照山川 - 窝窝》）。
            if (isPartialSingerOverlap && diff > PARTIAL_SINGER_MAX_DURATION_DIFF_MS) {
                return -1
            }
            val hasVariantDifference = targetVariant != null || candidateVariant != null
            if (!hasVariantDifference && diff >= DURATION_MISMATCH_THRESHOLD_MS) {
                return -1
            }
            // 同属 DJ / Remix 变体时，时长差超过 10s 视为不同混音编曲版本。
            if (targetVariant == VariantKind.REMIX_OR_COVER &&
                candidateVariant == VariantKind.REMIX_OR_COVER &&
                diff > REMIX_MAX_DURATION_DIFF_MS
            ) {
                return -1
            }
        }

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

        val effectiveSingerScore = if (
            isPartialSingerOverlap &&
            target.durationMs > 0L &&
            candidate.durationMs > 0L &&
            abs(target.durationMs - candidate.durationMs) > 3_000L
        ) {
            2
        } else {
            singerScore
        }
        val baseScore = nameScore + effectiveSingerScore + albumScore + durationScore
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
     * 对跨平台搜索到的候选曲目进行过滤、去重与排序（默认每平台最多保留 6 首，支持单平台多版本动态浮动）。
     */
    fun rankCandidates(
        target: Track,
        candidates: List<Track>,
        minScore: Int = MIN_SWITCH_MATCH_SCORE,
        maxPerPlatform: Int = DEFAULT_MAX_PER_PLATFORM
    ): List<SwitchSourceCandidate> {
        val scored = candidates
            .asSequence()
            .filterNot { it.platform == target.platform && it.id == target.id }
            .distinctBy { it.platform to it.id }
            .mapNotNull { candidate ->
                val score = matchScore(target, candidate, strictDurationFilter = true, allowSingerMismatch = true)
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
    private val ALL_VERSION_TAGS = ACCOMPANIMENT_TAGS + LIVE_TAGS + REMIX_OR_COVER_TAGS
    private val DECORATIVE_DASH_KEYWORDS = listOf(
        "主题曲", "插曲", "片尾曲", "片头曲", "宣传曲", "推广曲", "概念曲", "印象曲",
        "电影", "影视", "剧集", "动画", "网剧", "原声", "ost",
        "国语", "粤语", "完整版", "专辑版", "单曲版", "重制", "remaster", "remastered"
    )
    private val PAREN_BRACKET_REGEX = Regex("[\\(\\[（【]([^\\(\\[（【\\)\\]）】]*)[\\)\\]）】]")
    private val SPACED_DASH_SUFFIX_REGEX = Regex("\\s+[-—–]\\s+(.+)$")
    private val SINGLE_ALBUM_TAIL_REGEX = Regex("(?:\\s*[-—–]\\s*|\\s+)(?:single|ep|单曲)\\s*$", RegexOption.IGNORE_CASE)

    /** 剥离单曲专辑常见的括号/连字符装饰与 Single/EP/单曲后缀，避免单曲同名专辑绕过同名异歌手拦截。 */
    private fun stripSingleAlbumSuffix(rawAlbum: String): String {
        val withoutParens = stripDecorativeSuffix(rawAlbum, preserveVersionTags = false)
        return SINGLE_ALBUM_TAIL_REGEX.replace(withoutParens, "").trim()
    }

    private fun stripDecorativeSuffix(rawName: String, preserveVersionTags: Boolean): String {
        var current = rawName.trim()
        if (current.isEmpty()) return ""

        // 迭代剥离最内层圆/方括号（最多 3 轮，兼容 "(《某某剧集》主题曲)" 等嵌套结构）；
        // 不移除书名号本身（如 "《孤勇者》Live"），且在 preserveVersionTags=true 时保留含版本词的括号。
        repeat(3) {
            val next = PAREN_BRACKET_REGEX.replace(current) { match ->
                val inner = match.groupValues[1]
                if (preserveVersionTags && hasAnyTag(inner, ALL_VERSION_TAGS)) {
                    match.value
                } else {
                    " "
                }
            }.replace(Regex("\\s+"), " ").trim()
            if (next == current) return@repeat
            current = next
        }

        // 仅在破折号两侧有空白且右侧命中装饰性副标题词时才剥离，避免误伤 "Anti-Hero"、"Love - Part 2" 或 "歌手 - 歌名"。
        val dashMatch = SPACED_DASH_SUFFIX_REGEX.find(current)
        if (dashMatch != null) {
            val right = dashMatch.groupValues[1]
            val rightLower = right.lowercase()
            val rightNorm = normalize(right)
            val isDecorative = DECORATIVE_DASH_KEYWORDS.any { kw ->
                rightLower.contains(kw) || rightNorm.contains(kw)
            }
            val hasVersion = hasAnyTag(right, ALL_VERSION_TAGS)
            if (isDecorative && (!preserveVersionTags || !hasVersion)) {
                val left = current.substring(0, dashMatch.range.first).trim()
                if (left.isNotEmpty()) {
                    current = left
                }
            }
        }
        return current
    }

    internal fun extractPrimaryArtist(rawArtist: String): String {
        val first = rawArtist.split('/', '、', '&', ',', '，', ';', '；', '|')
            .firstOrNull { it.isNotBlank() }
            ?.trim()
            .orEmpty()
        if (first.isEmpty()) return ""
        val cleaned = PAREN_BRACKET_REGEX.replace(first, " ").replace(Regex("\\s+"), " ").trim()
        return cleaned.ifEmpty { first }
    }

    private fun hasAnyTag(rawName: String, tags: List<String>): Boolean {
        val lower = rawName.lowercase()
        val normalized = normalize(rawName)
        return tags.any { tag ->
            if (tag == "dj") {
                Regex("(?<![a-z0-9])dj(?![a-z0-9])").containsMatchIn(lower) ||
                    Regex("(?<![A-Za-z0-9])DJ(?=[A-Z0-9]|[^A-Za-z0-9]|$)").containsMatchIn(rawName)
            } else if (tag.all { it.isLetter() && it.code < 128 }) {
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

    internal fun normalize(text: String): String {
        if (text.isEmpty()) return ""
        val sb = StringBuilder(text.length)
        for (ch in text) {
            val mapped = TRADITIONAL_TO_SIMPLIFIED[ch] ?: ch
            val lower = mapped.lowercaseChar()
            if (lower.isLetterOrDigit()) {
                sb.append(lower)
            }
        }
        return sb.toString()
    }

    internal fun splitSingers(artist: String): List<String> =
        splitSingerGroups(artist).flatten().distinct()

    private fun splitSingerGroups(artist: String): List<List<String>> {
        val groups = mutableListOf<List<String>>()
        for (part in artist.split('/', '、', '&', ',', '，', ';', '；', '|')) {
            val trimmed = part.trim()
            if (trimmed.isEmpty()) continue
            val groupTokens = mutableListOf<String>()
            val full = normalize(trimmed)
            if (full.isNotEmpty()) groupTokens += full
            // 同时提取括号外主名与括号内别名（如 "陈奕迅 (Eason Chan)"），提升跨平台中英文歌手召回。
            val outside = normalize(PAREN_BRACKET_REGEX.replace(trimmed, " "))
            if (outside.isNotEmpty() && outside != full) groupTokens += outside
            PAREN_BRACKET_REGEX.findAll(trimmed).forEach { match ->
                val inside = normalize(match.groupValues[1])
                if (inside.isNotEmpty() && inside != full) groupTokens += inside
            }
            if (groupTokens.isNotEmpty()) {
                groups += groupTokens.distinct()
            }
        }
        return groups
    }

    /** 高频华语歌名与歌手繁体转简体映射表（纯 Kotlin，零平台依赖）。 */
    private val TRADITIONAL_TO_SIMPLIFIED: Map<Char, Char> = mapOf(
        '愛' to '爱', '夢' to '梦', '淚' to '泪', '風' to '风', '雲' to '云', '飛' to '飞',
        '戀' to '恋', '傷' to '伤', '聽' to '听', '說' to '说', '話' to '话',
        '聲' to '声', '響' to '响', '樂' to '乐', '獨' to '独', '離' to '离',
        '別' to '别', '過' to '过', '錯' to '错', '對' to '对', '無' to '无', '盡' to '尽',
        '遠' to '远', '邊' to '边', '開' to '开', '關' to '关', '門' to '门', '間' to '间',
        '時' to '时', '陽' to '阳', '陰' to '阴', '藍' to '蓝',
        '紅' to '红', '綠' to '绿', '黃' to '黄', '顏' to '颜',
        '歲' to '岁', '華' to '华', '國' to '国', '語' to '语', '粵' to '粤', '臺' to '台',
        '灣' to '湾', '東' to '东', '來' to '来', '還' to '还', '這' to '这', '個' to '个',
        '們' to '们', '妳' to '你', '為' to '为', '與' to '与', '從' to '从',
        '讓' to '让', '給' to '给', '變' to '变', '覺' to '觉', '見' to '见', '親' to '亲',
        '願' to '愿', '難' to '难', '記' to '记', '憶' to '忆', '懷' to '怀',
        '舊' to '旧', '歸' to '归', '終' to '终', '點' to '点',
        '線' to '线', '網' to '网', '約' to '约', '會' to '会', '歡' to '欢', '誰' to '谁',
        '麼' to '么', '寫' to '写', '畫' to '画', '書' to '书', '紙' to '纸',
        '倫' to '伦', '傑' to '杰', '陳' to '陈', '張' to '张', '劉' to '刘', '楊' to '杨',
        '趙' to '赵', '吳' to '吴', '孫' to '孙', '鄭' to '郑', '謝' to '谢',
        '鄧' to '邓', '許' to '许', '蕭' to '萧', '葉' to '叶', '蘇' to '苏',
        '盧' to '卢', '蔣' to '蒋', '賈' to '贾', '羅' to '罗', '韓' to '韩',
        '馮' to '冯', '賴' to '赖', '龔' to '龚', '齊' to '齐', '譚' to '谭', '鍾' to '钟',
        '偉' to '伟', '榮' to '荣', '學' to '学', '輝' to '辉', '賢' to '贤', '龍' to '龙',
        '鳳' to '凤', '麗' to '丽', '靜' to '静', '潔' to '洁', '純' to '纯', '韻' to '韵',
        '軒' to '轩', '澤' to '泽', '銘' to '铭', '鈞' to '钧', '凱' to '凯', '達' to '达',
        '慶' to '庆', '聖' to '圣', '傳' to '传', '俠' to '侠', '劍' to '剑',
        '塵' to '尘', '煙' to '烟', '燈' to '灯', '燒' to '烧', '熱' to '热',
        '溫' to '温', '凍' to '冻', '飄' to '飘',
        '墜' to '坠', '樹' to '树', '橋' to '桥', '樓' to '楼',
        '鐵' to '铁', '車' to '车', '輪' to '轮', '轉' to '转', '載' to '载',
        '輕' to '轻', '裝' to '装', '飾' to '饰', '鏡' to '镜', '雙' to '双', '隻' to '只',
        '鳥' to '鸟', '魚' to '鱼', '貓' to '猫', '馬' to '马', '驚' to '惊', '動' to '动',
        '劇' to '剧', '場' to '场', '現' to '现', '實' to '实',
        '虛' to '虚', '滅' to '灭', '絕' to '绝', '斷' to '断', '續' to '续',
        '萬' to '万', '億' to '亿', '兩' to '两', '裡' to '里', '裏' to '里', '後' to '后',
        '發' to '发', '髮' to '发', '乾' to '干', '幹' to '干', '復' to '复', '複' to '复',
        '總' to '总', '結' to '结', '經' to '经', '歷' to '历', '氣' to '气', '體' to '体',
        '當' to '当', '應' to '应', '該' to '该', '須' to '须', '選' to '选',
        '擇' to '择', '決' to '决', '執' to '执', '著' to '着', '擁' to '拥',
        '牽' to '牵', '掛' to '挂', '捨' to '舍', '棄' to '弃', '尋' to '寻',
        '問' to '问', '題' to '题'
    )
}
