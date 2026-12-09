package com.xmusic.app.storage

import android.content.Context
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.DisplayPreferences
import com.xmusic.core.model.Track
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Android 端用户显示偏好与收藏歌曲本地持久化实现（SharedPreferences + JSON）。
 */
class AndroidUserPreferencesStorage(
    context: Context,
    private val logger: AppLogger
) : UserPreferencesStorage {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override fun loadDisplayPreferences(): DisplayPreferences {
        val raw = prefs.getString(KEY_DISPLAY_PREFS, null) ?: return DisplayPreferences()
        return runCatching {
            json.decodeFromString<DisplayPreferences>(raw).normalized()
        }.getOrElse { error ->
            logger.w(TAG, "读取显示偏好失败，回退默认配置: ${error.message}")
            DisplayPreferences()
        }
    }

    override fun saveDisplayPreferences(preferences: DisplayPreferences) {
        runCatching {
            prefs.edit()
                .putString(KEY_DISPLAY_PREFS, json.encodeToString(preferences.normalized()))
                .apply()
        }.onFailure { error ->
            logger.e(TAG, "保存显示偏好失败", error)
        }
    }

    override fun loadFavoriteTracks(): List<Track> {
        val raw = prefs.getString(KEY_FAVORITE_TRACKS, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<Track>>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取收藏歌曲失败，回退空列表: ${error.message}")
            emptyList()
        }
    }

    override fun saveFavoriteTracks(tracks: List<Track>) {
        runCatching {
            prefs.edit()
                .putString(KEY_FAVORITE_TRACKS, json.encodeToString(tracks))
                .apply()
        }.onFailure { error ->
            logger.e(TAG, "保存收藏歌曲失败", error)
        }
    }

    override fun loadListeningHistory(): List<Track> {
        val raw = prefs.getString(KEY_LISTENING_HISTORY, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<Track>>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取试听记录失败，回退空列表: ${error.message}")
            emptyList()
        }
    }

    override fun saveListeningHistory(tracks: List<Track>) {
        runCatching {
            prefs.edit()
                .putString(KEY_LISTENING_HISTORY, json.encodeToString(tracks))
                .apply()
        }.onFailure { error ->
            logger.e(TAG, "保存试听记录失败", error)
        }
    }

    private companion object {
        const val TAG = "AndroidUserPrefs"
        const val PREFS_NAME = "xmusic_user_prefs"
        const val KEY_DISPLAY_PREFS = "display_preferences"
        const val KEY_FAVORITE_TRACKS = "favorite_tracks"
        const val KEY_LISTENING_HISTORY = "listening_history"
    }
}
