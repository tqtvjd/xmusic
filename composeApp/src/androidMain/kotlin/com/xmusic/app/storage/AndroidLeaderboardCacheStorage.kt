package com.xmusic.app.storage

import android.content.Context
import com.xmusic.core.model.AppLogger
import com.xmusic.core.model.Track
import com.xmusic.feature.discover.LeaderboardCacheStorage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Android 端排行榜曲目列表本地缓存持久化实现（SharedPreferences + JSON）。
 */
class AndroidLeaderboardCacheStorage(
    context: Context,
    private val logger: AppLogger
) : LeaderboardCacheStorage {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override fun load(key: String): List<Track> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<Track>>(raw)
        }.getOrElse { error ->
            logger.w(TAG, "读取排行榜缓存失败 ($key): ${error.message}")
            emptyList()
        }
    }

    override fun save(key: String, tracks: List<Track>) {
        runCatching {
            prefs.edit()
                .putString(key, json.encodeToString(tracks))
                .apply()
        }.onFailure { error ->
            logger.e(TAG, "保存排行榜缓存失败 ($key)", error)
        }
    }

    private companion object {
        const val TAG = "AndroidLeaderboardCache"
        const val PREFS_NAME = "xmusic_leaderboard_cache"
    }
}
