package com.xmusic.feature.mine

import com.xmusic.core.designsystem.component.filterTracksLocally
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.FavoriteTrackKey
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.Track
import com.xmusic.core.model.favoriteTrackKey

/** 虚拟「全部收藏」分组标识。 */
const val ALL_FAVORITES_CATEGORY_ID = "__all__"

/**
 * 全部收藏去重条目：记录唯一曲目及其所属分组列表（按分组出现顺序保序）。
 */
data class AllFavoriteTrackEntry(
    val track: Track,
    val categoryIds: List<String>,
    val categoryNames: List<String>
)

/**
 * 合并所有收藏分组并按 [FavoriteTrackKey] 去重，保留首次出现的曲目顺序与全部所属分组信息。
 */
fun buildAllFavoriteEntries(categories: List<FavoriteCategory>): List<AllFavoriteTrackEntry> {
    if (categories.isEmpty()) return emptyList()
    val orderedKeys = ArrayList<FavoriteTrackKey>()
    val trackByKey = LinkedHashMap<FavoriteTrackKey, Track>()
    val catIdsByKey = HashMap<FavoriteTrackKey, MutableList<String>>()
    val catNamesByKey = HashMap<FavoriteTrackKey, MutableList<String>>()

    categories.forEach { category ->
        val seenInCategory = HashSet<FavoriteTrackKey>()
        category.tracks.forEach { track ->
            val key = track.favoriteTrackKey()
            if (!seenInCategory.add(key)) return@forEach
            if (key !in trackByKey) {
                orderedKeys.add(key)
                trackByKey[key] = track
                catIdsByKey[key] = mutableListOf(category.id)
                catNamesByKey[key] = mutableListOf(category.name)
            } else {
                catIdsByKey.getValue(key).add(category.id)
                catNamesByKey.getValue(key).add(category.name)
            }
        }
    }

    return orderedKeys.map { key ->
        AllFavoriteTrackEntry(
            track = trackByKey.getValue(key),
            categoryIds = catIdsByKey.getValue(key),
            categoryNames = catNamesByKey.getValue(key)
        )
    }
}

/** 返回全部收藏去重后的曲目列表。 */
fun buildAllFavoriteTracks(categories: List<FavoriteCategory>): List<Track> =
    buildAllFavoriteEntries(categories).map { it.track }

/**
 * 基于已去重条目预计算「全部收藏」视图每首曲目的所属分组轻标签：
 * 单分组显示分组名，多分组显示「首个分组名 等N个」。
 */
fun buildTrackGroupBadgeMapFromEntries(entries: List<AllFavoriteTrackEntry>): Map<FavoriteTrackKey, String> =
    buildMap(entries.size) {
        entries.forEach { entry ->
            val names = entry.categoryNames
            val badge = when {
                names.isEmpty() -> ""
                names.size == 1 -> names.first()
                else -> "${names.first()} 等${names.size}个"
            }
            if (badge.isNotEmpty()) {
                put(entry.track.favoriteTrackKey(), badge)
            }
        }
    }

/**
 * 为「全部收藏」视图预计算每首曲目的所属分组轻标签。
 */
fun buildTrackGroupBadgeMap(categories: List<FavoriteCategory>): Map<FavoriteTrackKey, String> =
    buildTrackGroupBadgeMapFromEntries(buildAllFavoriteEntries(categories))

/** 基于已去重的全量曲目统计关键词命中数，避免搜索击键重复构建去重表。 */
fun countMatchesInTracks(allUniqueTracks: List<Track>, query: String): Int {
    if (query.trim().isEmpty()) return 0
    return filterTracksLocally(allUniqueTracks, query).size
}

/** 统计关键词在全部收藏（去重后）中的命中曲目数。 */
fun countMatchesInAllCategories(categories: List<FavoriteCategory>, query: String): Int =
    countMatchesInTracks(buildAllFavoriteTracks(categories), query)

/** 基于已去重的全量曲目统计「除当前分组外」其他分组中的额外命中数。 */
fun countExtraMatchesInOtherTracks(
    allUniqueTracks: List<Track>,
    currentCategoryKeys: Set<FavoriteTrackKey>,
    query: String
): Int {
    if (query.trim().isEmpty()) return 0
    val otherTracks = allUniqueTracks.filterNot { it.favoriteTrackKey() in currentCategoryKeys }
    return filterTracksLocally(otherTracks, query).size
}

/**
 * 统计关键词在「除当前分组外」其他分组中的去重额外命中曲目数（排除已在当前分组中的曲目）。
 */
fun countExtraMatchesInOtherCategories(
    categories: List<FavoriteCategory>,
    currentCategory: FavoriteCategory,
    query: String
): Int {
    if (query.trim().isEmpty()) return 0
    val currentKeys = currentCategory.tracks.mapTo(HashSet()) { it.favoriteTrackKey() }
    return countExtraMatchesInOtherTracks(buildAllFavoriteTracks(categories), currentKeys, query)
}

/** 按歌单名称或作者对收藏歌单进行本地不区分大小写过滤。 */
fun filterSongListsLocally(songLists: List<SongListItem>, query: String): List<SongListItem> {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return songLists
    return songLists.filter { item ->
        item.name.contains(trimmed, ignoreCase = true) ||
            item.author.orEmpty().contains(trimmed, ignoreCase = true)
    }
}
