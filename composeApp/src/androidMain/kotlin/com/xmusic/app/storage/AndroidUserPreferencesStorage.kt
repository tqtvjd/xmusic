package com.xmusic.app.storage

import android.content.Context
import com.xmusic.app.sync.RestorePlan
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
    private val logger: AppLogger,
    private val restoreAccess: AndroidRestoreAccess
) : UserPreferencesStorage {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val webDavStorage = AndroidWebDavConfigStorage(context, prefs, logger)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    override fun <T> withRestoreLock(block: () -> T): T = synchronized(restoreAccess.lock, block)

    private fun readRestorable(key: String): String? = withRestoreLock {
        val previous = restoreAccess.old?.previousPreferences
        if (previous != null && previous.containsKey(key)) previous[key] else prefs.getString(key, null)
    }

    private fun saveRestorable(key: String, data: () -> String) {
        withRestoreLock {
            if (restoreAccess.blocked ||
                (key == KEY_PLAYBACK_SNAPSHOT && restoreAccess.snapshotInFlight)
            ) return@withRestoreLock
            runCatching {
                prefs.edit().putString(key, data()).apply()
            }.onFailure { logger.w(TAG, "保存本地数据失败", it) }
        }
    }

    internal fun encodeRestore(plan: RestorePlan): Map<String, String?> = buildMap {
        plan.display?.let { put(KEY_DISPLAY_PREFS, json.encodeToString(it)) }
        plan.playback?.let { put(KEY_PLAYBACK_PREFS, json.encodeToString(it)) }
        plan.categories?.let { put(KEY_FAVORITE_CATEGORIES, json.encodeToString(it)) }
        plan.favoriteTracks?.let { put(KEY_FAVORITE_TRACKS, json.encodeToString(it)) }
        plan.songLists?.let { put(KEY_FAVORITE_SONG_LISTS, json.encodeToString(it)) }
        plan.history?.let { put(KEY_LISTENING_HISTORY, json.encodeToString(it)) }
        plan.snapshot?.let { put(KEY_PLAYBACK_SNAPSHOT, json.encodeToString(it)) }
        put(KEY_RESTORE_TIME, plan.completedAtEpochMs.toString())
    }

    internal fun previousValues(keys: Set<String>): Map<String, String?> = keys.associateWith {
        prefs.getString(it, null)
    }

    internal fun committedRestoreId(): String? = prefs.getString(KEY_RESTORE_ID, null)

    internal fun writeRestore(values: Map<String, String?>, id: String?): Boolean {
        require(values.keys.all(RESTORABLE_KEYS::contains))
        val editor = prefs.edit()
        values.forEach { (key, value) -> editor.putString(key, value) }
        return editor.putString(KEY_RESTORE_ID, id).commit()
    }

    override fun loadDisplayPreferences(): DisplayPreferences {
        val raw = readRestorable(KEY_DISPLAY_PREFS) ?: return DisplayPreferences()
        return runCatching {
            json.decodeFromString<DisplayPreferences>(raw).normalized()
        }.getOrElse { error ->
            logger.w(TAG, "读取显示偏好失败，回退默认配置: ${error.message}")
            DisplayPreferences()
        }
    }

    override fun saveDisplayPreferences(preferences: DisplayPreferences) {
        saveRestorable(KEY_DISPLAY_PREFS) { json.encodeToString(preferences.normalized()) }
    }

    override fun hasSeenSkinInvite(id: String): Boolean = prefs.getBoolean("skin_invite_seen_$id", false)

    override fun markSkinInviteSeen(id: String) {
        prefs.edit().putBoolean("skin_invite_seen_$id", true).apply()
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
        val raw = readRestorable(KEY_FAVORITE_TRACKS) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<Track>>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取收藏歌曲失败，回退空列表: ${error.message}")
            emptyList()
        }
    }

    override fun saveFavoriteTracks(tracks: List<Track>) {
        saveRestorable(KEY_FAVORITE_TRACKS) { json.encodeToString(tracks) }
    }

    override fun loadFavoriteCategories(): List<FavoriteCategory> {
        val raw = readRestorable(KEY_FAVORITE_CATEGORIES) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<FavoriteCategory>>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取收藏分组失败，回退空列表: ${error.message}")
            emptyList()
        }
    }

    override fun saveFavoriteCategories(categories: List<FavoriteCategory>) {
        saveRestorable(KEY_FAVORITE_CATEGORIES) { json.encodeToString(categories) }
    }

    override fun saveFavoriteCollection(categories: List<FavoriteCategory>, tracks: List<Track>, history: List<Track>?): Boolean =
        withRestoreLock {
            if (restoreAccess.blocked) return@withRestoreLock false
            runCatching {
                val categoriesJson = json.encodeToString(categories)
                val tracksJson = json.encodeToString(tracks)
                val oldCategories = prefs.getString(KEY_FAVORITE_CATEGORIES, null)
                val oldTracks = prefs.getString(KEY_FAVORITE_TRACKS, null)
                val oldHistory = history?.let { prefs.getString(KEY_LISTENING_HISTORY, null) }
                val saved = prefs.edit()
                    .apply { if (history != null) putString(KEY_LISTENING_HISTORY, json.encodeToString(history)) }
                    .putString(KEY_FAVORITE_CATEGORIES, categoriesJson)
                    .putString(KEY_FAVORITE_TRACKS, tracksJson)
                    .commit()
                if (!saved) {
                    // 提交失败时 SharedPreferences 仍可能更新内存，先恢复旧视图供后续读取。
                    prefs.edit()
                        .putString(KEY_FAVORITE_CATEGORIES, oldCategories)
                        .putString(KEY_FAVORITE_TRACKS, oldTracks)
                        .apply { if (history != null) putString(KEY_LISTENING_HISTORY, oldHistory) }
                        .apply()
                    logger.w(TAG, "保存收藏数据失败")
                }
                saved
            }.getOrElse {
                logger.w(TAG, "保存收藏数据失败")
                false
            }
        }

    override fun loadFavoriteSongLists(): List<SongListItem> {
        val raw = readRestorable(KEY_FAVORITE_SONG_LISTS) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<SongListItem>>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取收藏歌单失败，回退空列表: ${error.message}")
            emptyList()
        }
    }

    override fun saveFavoriteSongLists(lists: List<SongListItem>) {
        saveRestorable(KEY_FAVORITE_SONG_LISTS) { json.encodeToString(lists) }
    }

    override fun loadListeningHistory(): List<Track> {
        val raw = readRestorable(KEY_LISTENING_HISTORY) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<Track>>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取试听记录失败，回退空列表: ${error.message}")
            emptyList()
        }
    }

    override fun saveListeningHistory(tracks: List<Track>) {
        saveRestorable(KEY_LISTENING_HISTORY) { json.encodeToString(tracks) }
    }

    override fun loadPlaybackPreferences(): PlaybackPreferences {
        val raw = readRestorable(KEY_PLAYBACK_PREFS) ?: return PlaybackPreferences()
        return runCatching {
            json.decodeFromString<PlaybackPreferences>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取播放偏好失败，回退默认配置: ${error.message}")
            PlaybackPreferences()
        }
    }

    override fun savePlaybackPreferences(preferences: PlaybackPreferences) {
        saveRestorable(KEY_PLAYBACK_PREFS) { json.encodeToString(preferences) }
    }

    override fun loadPlaybackSnapshot(): PlaybackSnapshot? {
        val raw = readRestorable(KEY_PLAYBACK_SNAPSHOT) ?: return null
        return runCatching {
            json.decodeFromString<PlaybackSnapshot>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取播放快照失败: ${error.message}")
            null
        }
    }

    override fun savePlaybackSnapshot(snapshot: PlaybackSnapshot) {
        saveRestorable(KEY_PLAYBACK_SNAPSHOT) { json.encodeToString(snapshot) }
    }

    override suspend fun loadWebDavConfig(): StoredWebDavConfig {
        val stored = webDavStorage.load()
        val committedTime = readRestorable(KEY_RESTORE_TIME)?.toLongOrNull() ?: return stored
        return stored.copy(config = stored.config.copy(lastRestoreTimeMs = committedTime))
    }

    override suspend fun saveWebDavConfig(config: WebDavConfig, recoverCredentials: Boolean): Boolean =
        webDavStorage.save(config, recoverCredentials)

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
        const val KEY_RESTORE_ID = "webdav_restore_commit_id"
        const val KEY_RESTORE_TIME = "webdav_restore_time"
        val RESTORABLE_KEYS = setOf(
            KEY_DISPLAY_PREFS, KEY_PLAYBACK_PREFS, KEY_PLAYBACK_SNAPSHOT, KEY_FAVORITE_CATEGORIES,
            KEY_FAVORITE_TRACKS, KEY_FAVORITE_SONG_LISTS, KEY_LISTENING_HISTORY, KEY_RESTORE_TIME
        )
    }
}
