package com.xmusic.feature.mine

import com.xmusic.core.model.FavoriteSortBy
import com.xmusic.core.model.FavoriteSortOrder
import com.xmusic.core.model.Track

/**
 * 跨平台可比较文本排序键：通过平台 Collator 预计算，避免排序比较期间重复做区域化开销。
 */
internal interface FavoriteTextSortKey : Comparable<FavoriteTextSortKey>

/**
 * 创建单次排序使用的文本排序键工厂（`zh-Hans-CN` 拼音 + 自然数排序，忽略大小写与声调差异）。
 */
internal expect fun createFavoriteTextSortKeyFactory(): (String) -> FavoriteTextSortKey

internal data class IndexedTrackSortEntry(
    val track: Track,
    val originalIndex: Int,
    val primaryEmpty: Boolean,
    val primaryKey: FavoriteTextSortKey?,
    val secondaryEmpty: Boolean,
    val secondaryKey: FavoriteTextSortKey?
)

/**
 * 预计算完成的收藏曲目排序索引：按 `(tracks, sortBy)` 一次性构建 `CollationKey`，
 * 仅切换升/降序时复用索引直接比较，避免重建 `Collator` 与重复计算键。
 */
internal class FavoriteTrackSortIndex(
    private val sourceTracks: List<Track>,
    private val sortBy: FavoriteSortBy,
    private val entries: List<IndexedTrackSortEntry>
) {
    fun sort(sortOrder: FavoriteSortOrder): List<Track> {
        if (sortBy == FavoriteSortBy.MANUAL || sourceTracks.size <= 1) return sourceTracks
        val factor = if (sortOrder == FavoriteSortOrder.DESC) -1 else 1
        val needSeparateSecondary = sortBy != FavoriteSortBy.TITLE
        return entries
            .sortedWith { a, b ->
                // 空主排序字段无论升序还是降序始终沉底
                if (a.primaryEmpty != b.primaryEmpty) {
                    return@sortedWith if (a.primaryEmpty) 1 else -1
                }
                if (!a.primaryEmpty) {
                    val primaryCmp = a.primaryKey!!.compareTo(b.primaryKey!!)
                    if (primaryCmp != 0) return@sortedWith primaryCmp * factor
                }
                if (needSeparateSecondary) {
                    if (a.secondaryEmpty != b.secondaryEmpty) {
                        return@sortedWith if (a.secondaryEmpty) 1 else -1
                    }
                    if (!a.secondaryEmpty) {
                        val secondaryCmp = a.secondaryKey!!.compareTo(b.secondaryKey!!)
                        if (secondaryCmp != 0) return@sortedWith secondaryCmp * factor
                    }
                }
                a.originalIndex.compareTo(b.originalIndex)
            }
            .map { it.track }
    }
}

/**
 * 预计算指定维度的排序索引（纯函数，可在 `Dispatchers.Default` 后台线程执行）。
 */
internal fun buildFavoriteTrackSortIndex(
    tracks: List<Track>,
    sortBy: FavoriteSortBy
): FavoriteTrackSortIndex {
    if (sortBy == FavoriteSortBy.MANUAL || tracks.size <= 1) {
        return FavoriteTrackSortIndex(tracks, sortBy, emptyList())
    }
    val keyFactory = createFavoriteTextSortKeyFactory()
    val needSeparateSecondary = sortBy != FavoriteSortBy.TITLE
    val entries = tracks.mapIndexed { index, track ->
        val rawPrimary = when (sortBy) {
            FavoriteSortBy.MANUAL -> ""
            FavoriteSortBy.TITLE -> track.name
            FavoriteSortBy.ARTIST -> track.artist
            FavoriteSortBy.ALBUM -> track.album
        }.trim()
        val primaryKey = if (rawPrimary.isNotEmpty()) keyFactory(rawPrimary) else null

        val secondaryKey = if (needSeparateSecondary) {
            val rawSecondary = track.name.trim()
            if (rawSecondary.isNotEmpty()) keyFactory(rawSecondary) else null
        } else {
            null
        }

        IndexedTrackSortEntry(
            track = track,
            originalIndex = index,
            primaryEmpty = primaryKey == null,
            primaryKey = primaryKey,
            secondaryEmpty = secondaryKey == null,
            secondaryKey = secondaryKey
        )
    }
    return FavoriteTrackSortIndex(tracks, sortBy, entries)
}

/**
 * 按指定维度与方向对收藏曲目排序（纯函数、稳定排序）：
 * 1. `MANUAL` 直接返回原列表，零额外排序开销；
 * 2. 空主排序字段无论升序还是降序始终沉底；
 * 3. 主排序字段相同时按歌曲名称次排序（空歌名同样沉底）；
 * 4. 仍相同时按原索引升序保持稳定，不发生无谓跳动。
 */
internal fun sortFavoriteTracks(
    tracks: List<Track>,
    sortBy: FavoriteSortBy,
    sortOrder: FavoriteSortOrder
): List<Track> = buildFavoriteTrackSortIndex(tracks, sortBy).sort(sortOrder)
