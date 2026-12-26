package com.xmusic.feature.mine

import androidx.compose.runtime.Composable
import com.xmusic.core.model.FavoriteTrackKey
import com.xmusic.core.model.favoriteTrackKey
import com.xmusic.core.model.Track

sealed interface FavoriteTrackEdit {
    val categoryId: String

    data class Order(
        override val categoryId: String,
        val original: List<Track>,
        val draft: List<Track> = original
    ) : FavoriteTrackEdit {
        val changed: Boolean
            get() = draft.map(Track::favoriteTrackKey) != original.map(Track::favoriteTrackKey)

        fun move(from: Int, to: Int): Order {
            if (from !in draft.indices || to !in draft.indices || from == to) return this
            val updated = draft.toMutableList()
            updated.add(to, updated.removeAt(from))
            return copy(draft = updated)
        }
    }

    data class Selection(
        override val categoryId: String,
        val keys: Set<FavoriteTrackKey> = emptySet(),
        val isAllScope: Boolean = false,
        val searchQuery: String = "",
        val scopedTracks: List<Track>? = null
    ) : FavoriteTrackEdit {
        fun select(key: FavoriteTrackKey, checked: Boolean): Selection =
            copy(keys = if (checked) keys + key else keys - key)

        fun selectAll(available: Set<FavoriteTrackKey>): Selection =
            copy(keys = if (keys.containsAll(available)) emptySet() else available)
    }

    data class Dedupe(
        val groups: List<DuplicateFavoriteGroup>,
        val keys: Set<FavoriteTrackKey> = emptySet()
    ) : FavoriteTrackEdit {
        override val categoryId: String = ALL_FAVORITES_CATEGORY_ID

        fun select(key: FavoriteTrackKey, checked: Boolean): Dedupe =
            copy(keys = if (checked) keys + key else keys - key)

        fun smartSelectOrClear(): Dedupe {
            if (keys.isNotEmpty()) return copy(keys = emptySet())
            val recommendedRemove = buildSet {
                groups.forEach { group ->
                    group.entries.forEach { entry ->
                        val key = entry.track.favoriteTrackKey()
                        if (key != group.recommendedKeepKey) add(key)
                    }
                }
            }
            return copy(keys = recommendedRemove)
        }
    }
}

@Composable
internal expect fun FavoriteTrackEditBackHandler(enabled: Boolean, onBack: () -> Unit)
