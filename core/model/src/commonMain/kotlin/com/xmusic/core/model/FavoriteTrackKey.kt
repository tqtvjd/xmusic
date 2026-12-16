package com.xmusic.core.model

/**
 * 收藏曲目跨平台去重键（平台 + 曲目 ID）。
 */
data class FavoriteTrackKey(
    val platform: MusicPlatform,
    val id: String
)

fun Track.favoriteTrackKey(): FavoriteTrackKey = FavoriteTrackKey(platform, id)

fun List<FavoriteCategory>.containsDefaultFavorite(track: Track): Boolean = any { category ->
    (category.isDefault || category.id == FavoriteCategory.DEFAULT_ID) &&
        category.tracks.any { it.favoriteTrackKey() == track.favoriteTrackKey() }
}
