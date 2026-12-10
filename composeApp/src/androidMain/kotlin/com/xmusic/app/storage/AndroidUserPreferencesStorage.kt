package com.xmusic.app.storage

import android.content.Context
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.DisplayPreferences
import com.xmusic.core.model.FavoriteCategory
import com.xmusic.core.model.PlaybackPreferences
import com.xmusic.core.model.PlaybackSnapshot
import com.xmusic.core.model.SongListItem
import com.xmusic.core.model.Track
import com.xmusic.core.model.WebDavConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Android 端用户偏好、播放快照、收藏分组、试听记录与 WebDAV 配置本地持久化实现（SharedPreferences + JSON）。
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

    override fun loadAcceptedAgreementVersion(): Int {
        return prefs.getInt(KEY_AGREEMENT_VERSION, 0)
    }

    override fun saveAcceptedAgreementVersion(version: Int) {
        runCatching {
            prefs.edit()
                .putInt(KEY_AGREEMENT_VERSION, version)
                .apply()
        }.onFailure { error ->
            logger.e(TAG, "保存许可协议同意状态失败", error)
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

    override fun loadFavoriteCategories(): List<FavoriteCategory> {
        val raw = prefs.getString(KEY_FAVORITE_CATEGORIES, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<FavoriteCategory>>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取收藏分组失败，回退空列表: ${error.message}")
            emptyList()
        }
    }

    override fun saveFavoriteCategories(categories: List<FavoriteCategory>) {
        runCatching {
            prefs.edit()
                .putString(KEY_FAVORITE_CATEGORIES, json.encodeToString(categories))
                .apply()
        }.onFailure { error ->
            logger.e(TAG, "保存收藏分组失败", error)
        }
    }

    override fun loadFavoriteSongLists(): List<SongListItem> {
        val raw = prefs.getString(KEY_FAVORITE_SONG_LISTS, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<SongListItem>>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取收藏歌单失败，回退空列表: ${error.message}")
            emptyList()
        }
    }

    override fun saveFavoriteSongLists(lists: List<SongListItem>) {
        runCatching {
            prefs.edit()
                .putString(KEY_FAVORITE_SONG_LISTS, json.encodeToString(lists))
                .apply()
        }.onFailure { error ->
            logger.e(TAG, "保存收藏歌单失败", error)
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

    override fun loadPlaybackPreferences(): PlaybackPreferences {
        val raw = prefs.getString(KEY_PLAYBACK_PREFS, null) ?: return PlaybackPreferences()
        return runCatching {
            json.decodeFromString<PlaybackPreferences>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取播放偏好失败，回退默认配置: ${error.message}")
            PlaybackPreferences()
        }
    }

    override fun savePlaybackPreferences(preferences: PlaybackPreferences) {
        runCatching {
            prefs.edit()
                .putString(KEY_PLAYBACK_PREFS, json.encodeToString(preferences))
                .apply()
        }.onFailure { error ->
            logger.e(TAG, "保存播放偏好失败", error)
        }
    }

    override fun loadPlaybackSnapshot(): PlaybackSnapshot? {
        val raw = prefs.getString(KEY_PLAYBACK_SNAPSHOT, null) ?: return null
        return runCatching {
            json.decodeFromString<PlaybackSnapshot>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取播放快照失败: ${error.message}")
            null
        }
    }

    override fun savePlaybackSnapshot(snapshot: PlaybackSnapshot) {
        runCatching {
            prefs.edit()
                .putString(KEY_PLAYBACK_SNAPSHOT, json.encodeToString(snapshot))
                .commit()
        }.onFailure { error ->
            logger.e(TAG, "保存播放快照失败", error)
        }
    }

    override fun loadWebDavConfig(): WebDavConfig {
        val raw = prefs.getString(KEY_WEBDAV_CONFIG, null) ?: return WebDavConfig()
        return runCatching {
            json.decodeFromString<WebDavConfig>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取 WebDAV 配置失败，回退默认配置: ${error.message}")
            WebDavConfig()
        }
    }

    override fun saveWebDavConfig(config: WebDavConfig) {
        runCatching {
            prefs.edit()
                .putString(KEY_WEBDAV_CONFIG, json.encodeToString(config))
                .apply()
        }.onFailure { error ->
            logger.e(TAG, "保存 WebDAV 配置失败", error)
        }
    }

    private companion object {
        const val TAG = "AndroidUserPrefs"
        const val PREFS_NAME = "xmusic_user_prefs"
        const val KEY_DISPLAY_PREFS = "display_preferences"
        const val KEY_AGREEMENT_VERSION = "agreement_accepted_version"
        const val KEY_FAVORITE_TRACKS = "favorite_tracks"
        const val KEY_FAVORITE_CATEGORIES = "favorite_categories"
        const val KEY_FAVORITE_SONG_LISTS = "favorite_song_lists"
        const val KEY_LISTENING_HISTORY = "listening_history"
        const val KEY_PLAYBACK_PREFS = "playback_preferences"
        const val KEY_PLAYBACK_SNAPSHOT = "playback_snapshot"
        const val KEY_WEBDAV_CONFIG = "webdav_config"
    }
}
