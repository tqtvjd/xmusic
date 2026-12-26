package com.xmusic.feature.mine

import com.xmusic.core.model.AudioQuality
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.FavoriteTrackKey
import com.xmusic.core.model.Track
import com.xmusic.core.model.favoriteTrackKey

/**
 * 曲目在单个收藏分组中的位置快照，用于删除后按原顺序精确撤销还原。
 */
data class FavoriteTrackPlacement(
    val categoryId: String,
    val categoryName: String,
    val index: Int
)

/**
 * 单首曲目跨分组移除快照。
 */
data class FavoriteTrackRemovalSnapshot(
    val track: Track,
    val placements: List<FavoriteTrackPlacement>
)

/**
 * 疑似重复歌曲分组（按归一化歌名与歌手聚合）。
 */
data class DuplicateFavoriteGroup(
    val key: String,
    val displayTitle: String,
    val displayArtist: String,
    val recommendedKeepKey: FavoriteTrackKey,
    val entries: List<AllFavoriteTrackEntry>
)

private val TRAILING_PARENS_REGEX = Regex("(?:\\s*[（(][^）)]*[）)])+\\s*$")
private val TITLE_NOISE_REGEX = Regex("[\\s·\\-_.,，。!?！？'\"“”‘’]+")
private val ARTIST_NOISE_REGEX = Regex("[\\s·/,，&]+")

/**
 * 归一化曲目标题：转小写、去除末尾括号附注（如 `(Live)`、`（伴奏）`）以及空白与常见标点。
 */
fun normalizeDedupeTitle(name: String): String =
    name.trim()
        .lowercase()
        .replace(TRAILING_PARENS_REGEX, "")
        .replace(TITLE_NOISE_REGEX, "")

/**
 * 归一化歌手名：转小写并去除分隔符与空白。
 */
fun normalizeDedupeArtist(artist: String): String =
    artist.trim()
        .lowercase()
        .replace(ARTIST_NOISE_REGEX, "")

/**
 * 估算曲目的最高可用音质等级，供重复歌曲推荐保留排序使用。
 */
private fun Track.highestQualityRank(): Int = when {
    AudioQuality.FLAC_24BIT in availableQualities -> 4
    AudioQuality.FLAC in availableQualities -> 3
    AudioQuality.HIGH_320K in availableQualities -> 2
    AudioQuality.STANDARD_128K in availableQualities -> 1
    else -> 0
}

/**
 * 为一组疑似重复曲目挑选建议保留曲目：
 * 优先级：最高可用音质 -> 所属分组数量更多 -> 原始出现顺序靠前。
 */
fun pickRecommendedKeepKey(entries: List<AllFavoriteTrackEntry>): FavoriteTrackKey {
    require(entries.isNotEmpty()) { "重复曲目分组不能为空" }
    var best = entries.first()
    var bestQuality = best.track.highestQualityRank()
    var bestCatCount = best.categoryIds.size
    for (i in 1 until entries.size) {
        val candidate = entries[i]
        val q = candidate.track.highestQualityRank()
        val c = candidate.categoryIds.size
        if (q > bestQuality || (q == bestQuality && c > bestCatCount)) {
            best = candidate
            bestQuality = q
            bestCatCount = c
        }
    }
    return best.track.favoriteTrackKey()
}

/**
 * 扫描全部收藏曲目并按归一化 `(歌名, 歌手)` 聚合出至少包含 2 首的疑似重复分组。
 */
fun findDuplicateFavoriteGroups(categories: List<FavoriteCategory>): List<DuplicateFavoriteGroup> {
    val entries = buildAllFavoriteEntries(categories)
    if (entries.size < 2) return emptyList()
    val buckets = LinkedHashMap<String, MutableList<AllFavoriteTrackEntry>>()
    entries.forEach { entry ->
        val titleKey = normalizeDedupeTitle(entry.track.name)
        if (titleKey.isEmpty()) return@forEach
        val artistKey = normalizeDedupeArtist(entry.track.artist)
        val bucketKey = "$titleKey::$artistKey"
        buckets.getOrPut(bucketKey) { mutableListOf() }.add(entry)
    }
    return buckets.entries
        .filter { it.value.size >= 2 }
        .map { (bucketKey, groupEntries) ->
            val first = groupEntries.first().track
            val cleanTitle = first.name.trim().replace(TRAILING_PARENS_REGEX, "").ifEmpty { first.name }
            DuplicateFavoriteGroup(
                key = bucketKey,
                displayTitle = cleanTitle,
                displayArtist = first.artist,
                recommendedKeepKey = pickRecommendedKeepKey(groupEntries),
                entries = groupEntries
            )
        }
}

/**
 * 捕获指定曲目集合在全部分组中的出现位置快照。
 */
fun captureTrackRemovalSnapshots(
    categories: List<FavoriteCategory>,
    keys: Set<FavoriteTrackKey>
): List<FavoriteTrackRemovalSnapshot> {
    if (categories.isEmpty() || keys.isEmpty()) return emptyList()
    val trackByKey = LinkedHashMap<FavoriteTrackKey, Track>()
    val placementsByKey = HashMap<FavoriteTrackKey, MutableList<FavoriteTrackPlacement>>()
    categories.forEach { category ->
        category.tracks.forEachIndexed { index, track ->
            val key = track.favoriteTrackKey()
            if (key !in keys) return@forEachIndexed
            trackByKey.putIfAbsent(key, track)
            placementsByKey.getOrPut(key) { mutableListOf() }
                .add(FavoriteTrackPlacement(category.id, category.name, index))
        }
    }
    return trackByKey.entries.map { (key, track) ->
        FavoriteTrackRemovalSnapshot(
            track = track,
            placements = placementsByKey.getValue(key)
        )
    }
}

/**
 * 捕获单首曲目在指定分组中的位置快照。
 */
fun captureSingleCategoryRemovalSnapshot(
    category: FavoriteCategory,
    key: FavoriteTrackKey
): FavoriteTrackRemovalSnapshot? {
    val index = category.tracks.indexOfFirst { it.favoriteTrackKey() == key }
    if (index < 0) return null
    val track = category.tracks[index]
    return FavoriteTrackRemovalSnapshot(
        track = track,
        placements = listOf(FavoriteTrackPlacement(category.id, category.name, index))
    )
}

/**
 * 将移除快照转换为按分组 ID 归类的 `(原下标, 曲目)` 还原映射（按原下标升序排列）。
 */
fun buildRestorationMap(
    snapshots: List<FavoriteTrackRemovalSnapshot>
): Map<String, List<Pair<Int, Track>>> {
    if (snapshots.isEmpty()) return emptyMap()
    val grouped = LinkedHashMap<String, MutableList<Pair<Int, Track>>>()
    snapshots.forEach { snapshot ->
        snapshot.placements.forEach { placement ->
            grouped.getOrPut(placement.categoryId) { mutableListOf() }
                .add(placement.index to snapshot.track)
        }
    }
    return grouped.mapValues { (_, items) -> items.sortedBy { it.first } }
}

/**
 * 将毫秒时长格式化为 `mm:ss`；非正数返回空串。
 */
fun formatTrackDuration(durationMs: Long): String {
    if (durationMs <= 0L) return ""
    val totalSeconds = durationMs / 1000L
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    val minStr = if (minutes < 10L) "0$minutes" else "$minutes"
    val secStr = if (seconds < 10L) "0$seconds" else "$seconds"
    return "$minStr:$secStr"
}
