package com.xmusic.app.ui

import androidx.compose.runtime.Composable
import com.xmusic.app.storage.FavoriteTrackKey
import com.xmusic.app.storage.favoriteTrackKey
import com.xmusic.core.model.Track

internal sealed interface FavoriteTrackEdit {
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
        val keys: Set<FavoriteTrackKey> = emptySet()
    ) : FavoriteTrackEdit {
        fun select(key: FavoriteTrackKey, checked: Boolean): Selection =
            copy(keys = if (checked) keys + key else keys - key)

        fun selectAll(available: Set<FavoriteTrackKey>): Selection =
            copy(keys = if (keys.containsAll(available)) emptySet() else available)
    }
}

@Composable
internal expect fun FavoriteTrackEditBackHandler(enabled: Boolean, onBack: () -> Unit)
