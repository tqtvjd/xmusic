package com.xmusic.app.storage

import com.xmusic.core.model.DisplayPreferences
import com.xmusic.core.model.ThemePreset
import com.xmusic.core.model.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 用户显示偏好与收藏歌曲跨平台持久化接口。
 */
interface UserPreferencesStorage {
    fun loadDisplayPreferences(): DisplayPreferences
    fun saveDisplayPreferences(preferences: DisplayPreferences)
    fun loadFavoriteTracks(): List<Track>
    fun saveFavoriteTracks(tracks: List<Track>)
    fun loadListeningHistory(): List<Track>
    fun saveListeningHistory(tracks: List<Track>)
}

/**
 * 用户显示偏好与收藏状态管理（UDF 单向数据流）。
 */
class UserPreferencesViewModel(
    private val storage: UserPreferencesStorage
) {
    private val _displayPreferences = MutableStateFlow(storage.loadDisplayPreferences().normalized())
    val displayPreferences: StateFlow<DisplayPreferences> = _displayPreferences.asStateFlow()

    private val _favoriteTracks = MutableStateFlow(storage.loadFavoriteTracks())
    val favoriteTracks: StateFlow<List<Track>> = _favoriteTracks.asStateFlow()

    private val _listeningHistory = MutableStateFlow(storage.loadListeningHistory())
    val listeningHistory: StateFlow<List<Track>> = _listeningHistory.asStateFlow()

    fun setPlaylistColumns(columns: Int) {
        updateDisplay { it.copy(playlistColumns = columns).normalized() }
    }

    fun setThemePreset(preset: ThemePreset) {
        updateDisplay { it.copy(themePreset = preset, dynamicColorEnabled = false) }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        updateDisplay { it.copy(dynamicColorEnabled = enabled) }
    }

    fun setCompactNavigationBar(compact: Boolean) {
        updateDisplay { it.copy(compactNavigationBar = compact) }
    }

    fun isFavorite(trackId: String?): Boolean {
        if (trackId == null) return false
        return _favoriteTracks.value.any { it.id == trackId }
    }

    fun toggleFavorite(track: Track) {
        _favoriteTracks.update { current ->
            val exists = current.any { it.id == track.id }
            val updated = if (exists) {
                current.filterNot { it.id == track.id }
            } else {
                listOf(track) + current
            }
            storage.saveFavoriteTracks(updated)
            updated
        }
    }

    fun recordListeningHistory(track: Track) {
        _listeningHistory.update { current ->
            val updated = (listOf(track) + current.filterNot {
                it.platform == track.platform && it.id == track.id
            }).take(MAX_HISTORY_SIZE)
            storage.saveListeningHistory(updated)
            updated
        }
    }

    fun clearListeningHistory() {
        _listeningHistory.value = emptyList()
        storage.saveListeningHistory(emptyList())
    }

    private companion object {
        const val MAX_HISTORY_SIZE = 100
    }

    private fun updateDisplay(transform: (DisplayPreferences) -> DisplayPreferences) {
        _displayPreferences.update { current ->
            val updated = transform(current)
            storage.saveDisplayPreferences(updated)
            updated
        }
    }
}
